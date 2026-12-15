package com.itmzh.backend.document;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.ai.deepseek.api-key=test-only-not-a-real-key"})
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "studyhub.integration", matches = "true")
class DocumentIntegrationTests {
    private static final Path STORAGE = createDirectory();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("studyhub.documents.storage-directory", STORAGE::toString);
    }
    @Autowired MockMvc mvc;
    @Autowired DocumentRepository repository;
    @Autowired PdfParser parser;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @MockitoBean EmbeddingService embeddings;
    private final List<UUID> created = new ArrayList<>();
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach void embeddings() {
        when(embeddings.model()).thenReturn("integration-test");
        when(embeddings.dimensions()).thenReturn(3);
        when(embeddings.embed(anyList())).thenAnswer(invocation -> {
            List<String> inputs = invocation.getArgument(0);
            return inputs.stream().map(x -> new float[]{1, 0, 0}).toList();
        });
    }
    @AfterEach void cleanRows() { created.forEach(repository::delete); }
    @AfterAll static void cleanFiles() throws Exception {
        try (var paths = Files.walk(STORAGE)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
    private static Path createDirectory() {
        try { return Files.createTempDirectory("studyhub-document-tests-"); }
        catch (Exception exception) { throw new IllegalStateException(exception); }
    }
    private UUID upload(String name, String... pages) throws Exception {
        String body = mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", name,
                        "application/pdf", PdfFixtures.pdf(pages))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("UPLOADED"))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(json.readTree(body).get("id").asString()); created.add(id); return id;
    }
    private void process(UUID id) throws Exception {
        mvc.perform(post("/api/documents/{id}/process", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARSED"));
    }
    private void embed(UUID id) throws Exception {
        mvc.perform(post("/api/documents/{id}/embeddings", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));
    }

    @Test void threeDocumentsCanBeUploadedParsedAndTracedToRealPageText() throws Exception {
        for (String topic : List.of("Java dependency injection", "PostgreSQL pgvector", "Solar system planets")) {
            UUID id = upload(topic.replace(' ', '-') + ".pdf", (topic + ". ").repeat(100), "", "Third page " + topic);
            process(id);
            var document = repository.find(id).orElseThrow();
            assertEquals(3, document.view().pageCount());
            var pages = parser.parse(Path.of(document.storagePath())).pages();
            var chunks = repository.chunks(id, 100, 0);
            assertTrue(chunks.size() > 2);
            for (var chunk : chunks) {
                String page = pages.stream().filter(p -> p.pageNumber() == chunk.pageNumber()).findFirst().orElseThrow().text();
                int[] points = page.codePoints().toArray();
                assertEquals(chunk.content(), new String(points, chunk.startOffset(), chunk.endOffset() - chunk.startOffset()));
                assertFalse(chunk.embedded());
            }
            mvc.perform(get("/api/documents/{id}", id)).andExpect(status().isOk()).andExpect(jsonPath("$.pageCount").value(3));
            mvc.perform(get("/api/documents/{id}/chunks", id)).andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].documentId").value(id.toString()));
        }
        mvc.perform(get("/api/documents")).andExpect(status().isOk());
    }

    @Test void rejectsWrongTypeDamagedEncryptedEmptyAndOversizeUploads() throws Exception {
        for (MockMultipartFile file : List.of(
                new MockMultipartFile("file", "x.txt", "text/plain", "hello".getBytes()),
                new MockMultipartFile("file", "x.pdf", "application/pdf", "not pdf".getBytes()))) {
            mvc.perform(multipart("/api/documents").file(file)).andExpect(status().isUnsupportedMediaType());
        }
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", "x.pdf", "application/pdf", new byte[0])))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", "x.pdf", "application/pdf", new byte[10 * 1024 * 1024 + 1])))
                .andExpect(status().is(413));
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", "x.pdf", "application/pdf", "%PDF-broken".getBytes())))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("INVALID_PDF"));
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", "x.pdf", "application/pdf", PdfFixtures.encrypted())))
                .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("ENCRYPTED_PDF"));
    }

    @Test void blankPdfHasExplicitFailureStateAndConcurrentProcessingIsRejected() throws Exception {
        UUID blank = upload("scan.pdf", "");
        mvc.perform(post("/api/documents/{id}/process", blank)).andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("NO_EXTRACTABLE_TEXT"));
        assertEquals("FAILED", repository.find(blank).orElseThrow().view().status());
        UUID busy = upload("busy.pdf", "normal text");
        assertTrue(repository.claimProcessing(busy));
        mvc.perform(post("/api/documents/{id}/process", busy)).andExpect(status().isConflict());
    }

    @Test void embeddingsAndPgvectorSearchRespectScopeAndReprocessingInvalidatesVectors() throws Exception {
        UUID first = upload("first.pdf", "dependency injection"); process(first); embed(first);
        UUID second = upload("second.pdf", "planet earth"); process(second); embed(second);
        mvc.perform(post("/api/search").contentType("application/json")
                        .content("{\"query\":\"question\",\"topK\":1,\"documentIds\":[\"" + first + "\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hits.length()").value(1))
                .andExpect(jsonPath("$.hits[0].documentId").value(first.toString()))
                .andExpect(jsonPath("$.hits[0].pageNumber").value(1))
                .andExpect(jsonPath("$.hits[0].score").value(1.0));
        assertEquals(0, repository.search(new float[]{1,0,0}, "other-model", 3, 5, null).size());
        mvc.perform(post("/api/search").contentType("application/json")
                        .content("{\"query\":\"q\",\"documentIds\":[]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hits.length()").value(0));
        process(first);
        assertEquals(1, repository.chunks(first, 100, 0).size());
        assertFalse(repository.chunks(first, 100, 0).getFirst().embedded());
        assertEquals(0, repository.search(new float[]{1,0,0}, "integration-test", 3, 5, List.of(first)).size());
    }

    @Test void embeddingFailureCanBeRetriedWithoutPartialVectors() throws Exception {
        UUID id = upload("retry.pdf", "some study notes"); process(id);
        when(embeddings.embed(anyList())).thenThrow(new DocumentError(HttpStatus.BAD_GATEWAY, "EMBEDDING_UNAVAILABLE", "unavailable"));
        mvc.perform(post("/api/documents/{id}/embeddings", id)).andExpect(status().isBadGateway());
        assertEquals("PARSED", repository.find(id).orElseThrow().view().status());
        assertFalse(repository.chunks(id, 100, 0).getFirst().embedded());
        doReturn(List.of(new float[]{1,0,0})).when(embeddings).embed(anyList());
        embed(id);
        assertTrue(repository.chunks(id, 100, 0).getFirst().embedded());
    }

    @Test void databaseRejectsMissingOrIncorrectEmbeddingDimensions() throws Exception {
        UUID id = upload("dimension-check.pdf", "schema validation"); process(id);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE document_chunks SET embedding='[1,0,0]'::vector,embedding_model='m',embedding_dimensions=NULL WHERE document_id=?", id));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE document_chunks SET embedding='[1,0,0]'::vector,embedding_model='m',embedding_dimensions=4 WHERE document_id=?", id));
    }

    @Test void deletingRemovesFileChunksAndSearchResults() throws Exception {
        UUID id=upload("delete.pdf","document for deletion");process(id);embed(id);
        Path file=Path.of(repository.find(id).orElseThrow().storagePath());
        UUID runId=UUID.randomUUID();
        repository.saveAgentRun(runId,"delete-history","[\""+id+"\"]","q","a","COMPLETED","[]");
        mvc.perform(delete("/api/documents/{id}",id)).andExpect(status().isNoContent());
        assertFalse(Files.exists(file));assertTrue(repository.find(id).isEmpty());
        assertTrue(repository.agentRun(runId).isEmpty());
        assertTrue(repository.chunks(id,100,0).isEmpty());
        assertTrue(repository.search(new float[]{1,0,0},"integration-test",3,5,List.of(id)).isEmpty());
    }
    @Test void cannotDeleteDocumentWhileProcessing() throws Exception {
        UUID id=upload("busy-delete.pdf","busy document");repository.claimProcessing(id);
        mvc.perform(delete("/api/documents/{id}",id)).andExpect(status().isConflict());
        assertTrue(repository.find(id).isPresent());
    }

    @Test void agentExecutionHistoryPersistsStructuredResults() {
        UUID id=UUID.randomUUID();
        try {
            repository.saveAgentRun(id,"test-conversation","[]","test question","test answer","COMPLETED","[{\"tool\":\"searchDocuments\",\"result\":[]}]");
            var history=json.readTree(repository.agentRun(id).orElseThrow());
            assertEquals("test-conversation",history.get("conversationId").asString());
            assertEquals("searchDocuments",history.get("executions").get(0).get("tool").asString());
        } finally {jdbc.update("DELETE FROM agent_runs WHERE id=?",id);}
    }

    @Test void apiValidatesIdsAndSearchBounds() throws Exception {
        mvc.perform(get("/api/documents/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/documents/not-a-uuid")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/documents?limit=101")).andExpect(status().isBadRequest());
        for (String body : List.of("{\"query\":\" \"}", "{\"query\":\"q\",\"topK\":21}", "{\"query\":\"q\",\"topK\":0}")) {
            mvc.perform(post("/api/search").contentType("application/json").content(body)).andExpect(status().isBadRequest());
        }
    }
}

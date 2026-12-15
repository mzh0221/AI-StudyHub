package com.itmzh.backend.document;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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

@SpringBootTest(properties="spring.ai.deepseek.api-key=test-only-placeholder")
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named="studyhub.integration",matches="true")
class OfficeIntegrationTests {
    static final Path STORAGE=directory();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r){r.add("studyhub.documents.storage-directory",STORAGE::toString);}
    static Path directory(){try{return Files.createTempDirectory("studyhub-office-tests-");}catch(Exception e){throw new RuntimeException(e);}}
    @Autowired MockMvc mvc;
    @Autowired DocumentRepository repository;
    @Autowired DocumentParser parser;
    @MockitoBean EmbeddingService embeddings;
    final List<UUID> created=new ArrayList<>();
    final JsonMapper json=JsonMapper.builder().build();
    @BeforeEach void model(){when(embeddings.model()).thenReturn("office-test");when(embeddings.dimensions()).thenReturn(3);when(embeddings.embed(anyList())).thenAnswer(i->{List<String> input=i.getArgument(0);return input.stream().map(s->new float[]{1,0,0}).toList();});}
    @AfterEach void cleanup()throws Exception{
        for(var id:created){var doc=repository.find(id);if(doc.isPresent())Files.deleteIfExists(Path.of(doc.get().storagePath()));repository.delete(id);}
    }
    @AfterAll static void files()throws Exception{try(var paths=Files.walk(STORAGE)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    UUID upload(DocumentFormat format,byte[] bytes)throws Exception{
        String body=mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","中文资料."+format.extension(),format.mediaType(),bytes)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id=UUID.fromString(json.readTree(body).get("id").asString());created.add(id);return id;
    }
    @ParameterizedTest @EnumSource(value=DocumentFormat.class,names={"DOC","DOCX","PPT","PPTX"})
    void fullIngestionSearchPreviewAndDeletionRetainCorrectLocations(DocumentFormat format)throws Exception{
        byte[] bytes=OfficeFixtures.create(format);UUID id=upload(format,bytes);
        var document=repository.find(id).orElseThrow();assertTrue(document.storagePath().endsWith("."+format.extension()));
        mvc.perform(get("/api/documents/{id}/excerpt",id)).andExpect(status().isConflict());
        mvc.perform(get("/api/documents/{id}/file",id)).andExpect(status().isOk()).andExpect(content().contentType(format.mediaType()))
            .andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.startsWith("attachment;"))).andExpect(content().bytes(bytes));
        mvc.perform(post("/api/documents/{id}/process",id)).andExpect(status().isOk());
        var parsed=parser.parse(Path.of(document.storagePath()),format);
        for(var chunk:repository.chunks(id,100,0)){
            int[] source=parsed.pages().stream().filter(p->p.pageNumber()==chunk.pageNumber()).findFirst().orElseThrow().text().codePoints().toArray();
            assertEquals(chunk.content(),new String(source,chunk.startOffset(),chunk.endOffset()-chunk.startOffset()));
        }
        mvc.perform(get("/api/documents/{id}/excerpt?location=3",id)).andExpect(status().isOk())
            .andExpect(jsonPath("$.locationLabel").value(format.locationLabel(3)))
            .andExpect(jsonPath("$.text").value(parsed.pages().get(1).text()));
        mvc.perform(get("/api/documents/{id}/excerpt?location=2",id)).andExpect(status().isOk()).andExpect(jsonPath("$.text").value(""));
        mvc.perform(get("/api/documents/{id}/excerpt?location=0",id)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/documents/{id}/excerpt?location=9999",id)).andExpect(status().isNotFound());
        mvc.perform(post("/api/documents/{id}/embeddings",id)).andExpect(status().isOk());
        String result=mvc.perform(post("/api/search").contentType("application/json").content("{\"query\":\"依赖注入\",\"documentIds\":[\""+id+"\"]}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.hits[0].documentId").value(id.toString()))
            .andReturn().getResponse().getContentAsString();
        for(var hit:json.readTree(result).get("hits"))assertEquals(format.locationLabel(hit.get("pageNumber").asInt()),hit.get("locationLabel").asString());
        Path path=Path.of(document.storagePath());mvc.perform(delete("/api/documents/{id}",id)).andExpect(status().isNoContent());
        assertFalse(Files.exists(path));assertTrue(repository.chunks(id,100,0).isEmpty());
    }
    @Test void rejectsFakeOfficeFilesAndCleansStoredUploads()throws Exception{
        for(var format:List.of(DocumentFormat.DOC,DocumentFormat.DOCX,DocumentFormat.PPT,DocumentFormat.PPTX))
            mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","fake."+format.extension(),format.mediaType(),"fake".getBytes())))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","renamed.docx",DocumentFormat.DOCX.mediaType(),OfficeFixtures.create(DocumentFormat.PPTX))))
            .andExpect(status().is(422));
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","macro.docm","application/octet-stream",OfficeFixtures.create(DocumentFormat.DOCX))))
            .andExpect(status().isUnsupportedMediaType());
        try(var paths=Files.list(STORAGE)){assertEquals(0,paths.count());}
    }
    @Test void excerptReconstructsLongUnicodeTextWithoutRepeatingChunkOverlap()throws Exception{
        byte[] bytes;try(var doc=new org.apache.poi.xwpf.usermodel.XWPFDocument();var out=new java.io.ByteArrayOutputStream()){
            doc.createParagraph().createRun().setText("知识😀".repeat(700));doc.write(out);bytes=out.toByteArray();}
        UUID id=upload(DocumentFormat.DOCX,bytes);mvc.perform(post("/api/documents/{id}/process",id)).andExpect(status().isOk());
        assertTrue(repository.chunks(id,100,0).size()>2);
        mvc.perform(get("/api/documents/{id}/excerpt",id)).andExpect(status().isOk()).andExpect(jsonPath("$.text").value("知识😀".repeat(700)));
    }
}

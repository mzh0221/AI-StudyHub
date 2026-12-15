package com.itmzh.backend.document;

import org.junit.jupiter.api.*;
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
import java.nio.charset.StandardCharsets;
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
class MarkdownIntegrationTests {
    static final Path STORAGE=directory();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r){r.add("studyhub.documents.storage-directory",STORAGE::toString);}
    static Path directory(){try{return Files.createTempDirectory("studyhub-markdown-tests-");}catch(Exception e){throw new RuntimeException(e);}}
    @Autowired MockMvc mvc;
    @Autowired DocumentRepository repository;
    @Autowired MarkdownParser parser;
    @MockitoBean EmbeddingService embeddings;
    final List<UUID> created=new ArrayList<>();
    final JsonMapper json=JsonMapper.builder().build();
    @BeforeEach void model(){when(embeddings.model()).thenReturn("markdown-test");when(embeddings.dimensions()).thenReturn(3);when(embeddings.embed(anyList())).thenAnswer(i->{List<String> input=i.getArgument(0);return input.stream().map(s->new float[]{1,0,0}).toList();});}
    @AfterEach void cleanup()throws Exception{for(var id:created){var doc=repository.find(id);if(doc.isPresent())Files.deleteIfExists(Path.of(doc.get().storagePath()));repository.delete(id);}}
    @AfterAll static void files()throws Exception{try(var paths=Files.walk(STORAGE)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    UUID upload(byte[] bytes,String type)throws Exception{
        String body=mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","学习笔记.MD",type,bytes)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id=UUID.fromString(json.readTree(body).get("id").asString());created.add(id);return id;
    }
    @Test void markdownSupportsUploadChunksPreviewSearchDownloadAndCleanup()throws Exception{
        byte[] bytes=("\uFEFF# 学习笔记\r\n\r\n"+"知识😀".repeat(700)+"\r\n\r\n```java\r\nfirst();\r\n\r\nsecond();\r\n```\r\n").getBytes(StandardCharsets.UTF_8);
        UUID id=upload(bytes,"text/markdown");var stored=repository.find(id).orElseThrow();Path path=Path.of(stored.storagePath());assertTrue(path.toString().endsWith(".md"));
        mvc.perform(post("/api/documents/{id}/process",id)).andExpect(status().isOk()).andExpect(jsonPath("$.pageCount").value(3));
        var parsed=parser.parse(path);
        for(var chunk:repository.chunks(id,100,0)){
            int[] text=parsed.pages().get(chunk.pageNumber()-1).text().codePoints().toArray();
            assertEquals(chunk.content(),new String(text,chunk.startOffset(),chunk.endOffset()-chunk.startOffset()));
        }
        mvc.perform(get("/api/documents/{id}/excerpt?location=2",id)).andExpect(status().isOk()).andExpect(jsonPath("$.locationLabel").value("正文块 2")).andExpect(jsonPath("$.text").value("知识😀".repeat(700)));
        mvc.perform(post("/api/documents/{id}/embeddings",id)).andExpect(status().isOk());
        String result=mvc.perform(post("/api/search").contentType("application/json").content("{\"query\":\"知识\",\"documentIds\":[\""+id+"\"]}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.hits[0].documentId").value(id.toString())).andReturn().getResponse().getContentAsString();
        for(var hit:json.readTree(result).get("hits"))assertEquals("正文块 "+hit.get("pageNumber").asInt(),hit.get("locationLabel").asString());
        mvc.perform(get("/api/documents/{id}/file",id)).andExpect(status().isOk()).andExpect(content().contentType("text/markdown"))
            .andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.startsWith("attachment;"))).andExpect(content().bytes(bytes));
        mvc.perform(delete("/api/documents/{id}",id)).andExpect(status().isNoContent());assertFalse(Files.exists(path));assertTrue(repository.chunks(id,100,0).isEmpty());
    }
    @Test void browsersWithoutMarkdownMimeAreAcceptedAndBadUploadsLeaveNoFiles()throws Exception{
        for(String type:new String[]{null,"text/plain","application/octet-stream"}){
            UUID id=upload("# 中文笔记".getBytes(StandardCharsets.UTF_8),type);mvc.perform(delete("/api/documents/{id}",id)).andExpect(status().isNoContent());
        }
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","wrong.md","application/pdf","# 笔记".getBytes(StandardCharsets.UTF_8)))).andExpect(status().isUnsupportedMediaType());
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","wrong.md","text/markdown",new byte[]{(byte)0xFF,(byte)0xFE}))).andExpect(status().is(422)).andExpect(jsonPath("$.code").value("INVALID_MARKDOWN_ENCODING"));
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file","wrong.md","text/plain","%PDF-1.4\nfile".getBytes(StandardCharsets.UTF_8)))).andExpect(status().isUnsupportedMediaType());
        try(var paths=Files.list(STORAGE)){assertEquals(0,paths.count());}
    }
}

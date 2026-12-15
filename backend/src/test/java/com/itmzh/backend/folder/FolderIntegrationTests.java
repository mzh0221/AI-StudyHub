package com.itmzh.backend.folder;

import com.itmzh.backend.document.*;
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
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.ai.deepseek.api-key=test-only-placeholder")
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named="studyhub.integration",matches="true")
class FolderIntegrationTests {
    static final Path STORAGE=directory();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r){r.add("studyhub.documents.storage-directory",STORAGE::toString);}
    static Path directory(){try{return Files.createTempDirectory("studyhub-folder-tests-");}catch(Exception e){throw new RuntimeException(e);}}
    @Autowired MockMvc mvc;
    @Autowired FolderRepository repository;
    @Autowired FolderService service;
    @Autowired DocumentRepository documents;
    @Autowired NamedParameterJdbcTemplate jdbc;
    @MockitoBean EmbeddingService embedding;
    final List<UUID> folderIds=new ArrayList<>(),documentIds=new ArrayList<>();
    final JsonMapper json=JsonMapper.builder().build();
    final String prefix="test-"+UUID.randomUUID().toString().substring(0,8)+"-";
    @BeforeEach void model(){
        when(embedding.model()).thenReturn("folder-test");when(embedding.dimensions()).thenReturn(3);
        when(embedding.embed(anyList())).thenAnswer(i->((List<String>)i.getArgument(0)).stream().map(x->new float[]{1,0,0}).toList());
    }
    @AfterEach void cleanup(){
        if(!documentIds.isEmpty())jdbc.update("DELETE FROM documents WHERE id IN (:ids)",Map.of("ids",documentIds));
        if(!folderIds.isEmpty())for(int i=0;i<12;i++) {
            int count=jdbc.update("DELETE FROM document_folders f WHERE f.id IN (:ids) AND NOT EXISTS(SELECT 1 FROM document_folders child WHERE child.parent_id=f.id)",Map.of("ids",folderIds));
            if(count==0)break;
        }
    }
    @AfterAll static void files()throws Exception{try(var files=Files.walk(STORAGE)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    UUID folder(String name,UUID parent)throws Exception{
        var body=new HashMap<String,Object>();body.put("name",name);body.put("parentId",parent);
        var response=mvc.perform(post("/api/folders").contentType("application/json").content(json.writeValueAsString(body)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id=UUID.fromString(json.readTree(response).get("id").asString());folderIds.add(id);return id;
    }
    UUID upload(UUID folder)throws Exception{
        var request=multipart("/api/documents").file(new MockMultipartFile("file","notes.pdf","application/pdf",PdfFixtures.pdf("Moon orbits Earth")));
        if(folder!=null)request.param("folderId",folder.toString());
        var response=mvc.perform(request).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id=UUID.fromString(json.readTree(response).get("id").asString());documentIds.add(id);return id;
    }
    void moveDocs(List<UUID> ids,UUID target,int expected)throws Exception{
        var body=new HashMap<String,Object>();body.put("documentIds",ids);body.put("folderId",target);
        mvc.perform(patch("/api/documents/folder").contentType("application/json").content(json.writeValueAsString(body))).andExpect(status().is(expected));
    }
    @Test void createsRenamesAndMovesHierarchy()throws Exception{
        UUID root=folder(prefix+"课程",null),chapter=folder("第一章",root),other=folder(prefix+"其他",null);
        mvc.perform(patch("/api/folders/{id}",chapter).contentType("application/json").content("{\"name\":\" 第二章 \"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("第二章"));
        mvc.perform(post("/api/folders/{id}/move",chapter).contentType("application/json").content("{\"parentId\":\""+other+"\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.parentId").value(other.toString()));
        mvc.perform(get("/api/folders")).andExpect(status().isOk());
    }
    @Test void duplicateSiblingAndInvalidNamesAreRejected()throws Exception{
        UUID root=folder(prefix+"root",null);folder("Topic",root);
        mvc.perform(post("/api/folders").contentType("application/json").content("{\"name\":\"topic\",\"parentId\":\""+root+"\"}"))
            .andExpect(status().isConflict());
        for(String name:List.of(" ","../bad","bad\\name","a".repeat(81)))
            mvc.perform(post("/api/folders").contentType("application/json").content(json.writeValueAsString(Map.of("name",name)))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/folders").contentType("application/json").content("{\"name\":\"missing\",\"parentId\":\""+UUID.randomUUID()+"\"}"))
            .andExpect(status().isNotFound());
    }
    @Test void rejectsCyclesAndTooDeepFolders()throws Exception{
        UUID root=folder(prefix+"root",null),child=folder("child",root);
        for(UUID parent:List.of(root,child))mvc.perform(post("/api/folders/{id}/move",root).contentType("application/json").content("{\"parentId\":\""+parent+"\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FOLDER_CYCLE"));
        UUID current=child;for(int i=3;i<=8;i++)current=folder("level"+i,current);
        mvc.perform(post("/api/folders").contentType("application/json").content("{\"name\":\"too-deep\",\"parentId\":\""+current+"\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FOLDER_DEPTH_LIMIT"));
    }
    @Test void movingDocumentsPreservesTheirVectorsAndOriginalFiles()throws Exception{
        UUID first=folder(prefix+"first",null),second=folder(prefix+"second",null),id=upload(first);
        assertEquals(first,documents.find(id).orElseThrow().view().folderId());
        mvc.perform(post("/api/documents/{id}/process",id)).andExpect(status().isOk());
        mvc.perform(post("/api/documents/{id}/embeddings",id)).andExpect(status().isOk());
        var chunks=documents.chunks(id,100,0);String path=documents.find(id).orElseThrow().storagePath();
        moveDocs(List.of(id),second,204);
        var view=documents.find(id).orElseThrow();assertEquals(second,view.view().folderId());assertEquals("READY",view.view().status());
        assertEquals(chunks,documents.chunks(id,100,0));assertEquals(path,view.storagePath());assertTrue(Files.isRegularFile(Path.of(path)));
        assertEquals(id,documents.search(new float[]{1,0,0},"folder-test",3,5,List.of(id)).getFirst().documentId());
    }
    @Test void deletingLeafFolderUnfilesDocumentsWithoutDeletingContent()throws Exception{
        UUID root=folder(prefix+"root",null),child=folder("chapter",root),id=upload(child);
        mvc.perform(delete("/api/folders/{id}",root)).andExpect(status().isConflict());
        mvc.perform(delete("/api/folders/{id}",child)).andExpect(status().isNoContent());
        assertNull(documents.find(id).orElseThrow().view().folderId());
        mvc.perform(get("/api/documents/{id}/file",id)).andExpect(status().isOk());
    }
    @Test void batchMoveIsAtomicWhenOneDocumentIsMissing()throws Exception{
        UUID first=folder(prefix+"first",null),second=folder(prefix+"second",null),id=upload(first);
        moveDocs(List.of(id,UUID.randomUUID()),second,404);
        assertEquals(first,documents.find(id).orElseThrow().view().folderId());
        moveDocs(List.of(id),null,204);assertNull(documents.find(id).orElseThrow().view().folderId());
        moveDocs(List.of(id),UUID.randomUUID(),404);
    }
    @Test void concurrentMovesCannotCreateACycle()throws Exception{
        UUID a=folder(prefix+"a",null),b=folder(prefix+"b",null);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{
            var f1=pool.submit(()->attempt(start,a,b));var f2=pool.submit(()->attempt(start,b,a));start.countDown();
            assertEquals(1,(f1.get(10,TimeUnit.SECONDS)?1:0)+(f2.get(10,TimeUnit.SECONDS)?1:0));
        }finally{pool.shutdownNow();}
    }
    boolean attempt(CountDownLatch start,UUID id,UUID parent)throws Exception{
        start.await();try{service.move(id,parent);return true;}catch(DocumentError e){assertEquals("FOLDER_CYCLE",e.code());return false;}
    }
    @Test void folderCountsAndUnknownFolderUploadAreAccurate()throws Exception{
        UUID id=folder(prefix+"counts",null);upload(id);upload(null);
        var folder=repository.list().stream().filter(f->f.id().equals(id)).findFirst().orElseThrow();assertEquals(1,folder.documentCount());assertEquals(0,folder.readyCount());
        mvc.perform(multipart("/api/documents").param("folderId",UUID.randomUUID().toString()).file(new MockMultipartFile("file","x.pdf","application/pdf",PdfFixtures.pdf("test"))))
            .andExpect(status().isNotFound());
    }
}

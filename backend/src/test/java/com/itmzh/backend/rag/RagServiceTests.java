package com.itmzh.backend.rag;
import com.itmzh.backend.document.*;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.*;
import jakarta.validation.Validation;
import java.util.*;
import static com.itmzh.backend.rag.RagData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class RagServiceTests {
    DocumentService docs; ChatModel model; RagService service;
    DocumentData.SearchHit hit=new DocumentData.SearchHit(UUID.randomUUID(),UUID.randomUUID(),"notes.pdf",3,0,"依赖注入由容器提供对象",0.9);
    @BeforeEach void setup(){
        docs=mock(DocumentService.class);model=mock(ChatModel.class);
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        service=new RagService(docs,ChatClient.builder(model),Validation.buildDefaultValidatorFactory().getValidator(),0.45);
        when(docs.search(any())).thenReturn(new DocumentData.SearchResponse("q","m",List.of(hit)));
    }
    @Test void sourcesKeepRealMetadataAndScope(){
        var scope=List.of(hit.documentId());var sources=service.retrieve(new Request("q",scope,3));
        assertEquals(3,sources.getFirst().source().pageNumber());assertEquals("S1",sources.getFirst().id());
        verify(docs).search(new DocumentData.SearchRequest("q",3,scope));
    }
    @Test void officeEvidenceUsesRealLocationKindsInsteadOfPdfPageLabels(){
        for(String name:List.of("notes.docx","notes.doc","notes.md","slides.pptx","slides.ppt")){
            var office=new DocumentData.SearchHit(hit.chunkId(),hit.documentId(),name,3,0,"原文",0.9);
            String context=service.context(List.of(new Citation("S1",office)));
            assertTrue(context.contains(name.startsWith("notes")?"正文块 3":"幻灯片 3"));
            assertFalse(context.contains("页码:"));
        }
    }
    @Test void noEvidenceRefusesWithoutModelCall(){
        when(docs.search(any())).thenReturn(new DocumentData.SearchResponse("q","m",List.of()));
        assertTrue(service.answer(new Request("q",List.of(),5)).refused());verify(model,never()).call(any(Prompt.class));
    }
    @Test void acceptsRealReferencesButRejectsInventedOrMissingReferences(){
        var sources=List.of(new Citation("S1",hit));
        assertTrue(RagService.validCitations("回答 [S1]",sources));
        assertFalse(RagService.validCitations("回答 [S2]",sources));
        assertFalse(RagService.validCitations("回答无引用",sources));
        assertFalse(RagService.validCitations("[S1] [S99]",sources));
    }
    @Test void passesEvidenceToModelAndReturnsTraceableAnswer(){
        when(model.call(any(Prompt.class))).thenAnswer(i->{Prompt p=i.getArgument(0);assertTrue(p.getSystemMessage().getText().contains(hit.content()));return response("容器提供对象 [S1]");});
        var answer=service.answer(new Request("问题",null,5));assertFalse(answer.refused());assertEquals(hit,answer.citations().getFirst().source());
    }
    @Test void refusalWithValidCitationIsStillFlaggedAsRefused(){
        when(model.call(any(Prompt.class))).thenReturn(response("资料不足，片段只提及数据库 [S1]"));
        assertTrue(service.answer(new Request("q",null,5)).refused());
    }
    @Test void inventedCitationProducesRefusal(){when(model.call(any(Prompt.class))).thenReturn(response("错误 [S9]"));assertTrue(service.answer(new Request("q",null,5)).refused());}
    @Test void lowScoreEvidenceDoesNotReachModel(){
        when(docs.search(any())).thenReturn(new DocumentData.SearchResponse("q","m",List.of(new DocumentData.SearchHit(hit.chunkId(),hit.documentId(),"x",1,0,"irrelevant",0.2))));
        assertTrue(service.answer(new Request("q",null,5)).refused());verify(model,never()).call(any(Prompt.class));
    }
    @Test void quizRejectsNullOptions(){
        var quiz=new Quiz(List.of(new Question("问题",null,0,"解释","S1")));
        assertFalse(Validation.buildDefaultValidatorFactory().getValidator().validate(quiz).isEmpty());
    }
    @Test void invalidQuizIsRejected(){when(model.call(any(Prompt.class))).thenReturn(response("{\"questions\":[]}"));assertThrows(DocumentError.class,()->service.quiz(new Request("q",null,5)));}
    @Test void toolsKeepServerScopeAndLimitExecutions(){
        var calls=new ArrayList<AgentService.Execution>();var tools=new AgentService.StudyTools(service,List.of(hit.documentId()),calls);
        for(int i=0;i<4;i++)tools.searchDocuments("q",2);
        assertEquals(4,calls.size());assertThrows(IllegalArgumentException.class,()->tools.searchDocuments("q",2));
        verify(docs,times(4)).search(new DocumentData.SearchRequest("q",2,List.of(hit.documentId())));
    }
    @Test void toolsRejectInvalidArguments(){
        var tools=new AgentService.StudyTools(service,List.of(),new ArrayList<>());
        assertThrows(IllegalArgumentException.class,()->tools.searchDocuments("",1));
        assertThrows(IllegalArgumentException.class,()->tools.searchDocuments("q",21));
        assertThrows(IllegalArgumentException.class,()->tools.generateQuiz(" "));
    }
    private ChatResponse response(String text){return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));}
}

package com.itmzh.backend.rag;

import com.itmzh.backend.document.DocumentData.*;
import com.itmzh.backend.document.DocumentService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.*;
import java.util.*;
import java.util.regex.Pattern;
import static com.itmzh.backend.rag.RagData.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AgentCitationTests {
    private DocumentService documents;
    private RagService rag;
    private ValidatorFactory validators;
    private final SearchHit first=new SearchHit(UUID.randomUUID(),UUID.randomUUID(),"first.pdf",1,0,"first evidence",.9);
    private final SearchHit second=new SearchHit(UUID.randomUUID(),UUID.randomUUID(),"second.pdf",3,0,"second evidence",.9);
    @BeforeEach void setup() {
        documents=mock(DocumentService.class);
        when(documents.search(any())).thenReturn(new SearchResponse("q","m",List.of(first)),new SearchResponse("q","m",List.of(second)));
        ChatModel model=mock(ChatModel.class);when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenAnswer(invocation->{
            Prompt prompt=invocation.getArgument(0);
            var matcher=Pattern.compile("\\n\\[(S\\d+)\\] 文件:").matcher(prompt.getSystemMessage().getText());
            assertTrue(matcher.find());String id=matcher.group(1);
            String json="{\"questions\":[{\"question\":\"question\",\"options\":[\"a\",\"b\",\"c\",\"d\"],\"answerIndex\":0,\"explanation\":\"explanation ["+id+"]\",\"citationId\":\""+id+"\"}]}";
            return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
        });
        validators=Validation.buildDefaultValidatorFactory();
        rag=new RagService(documents,ChatClient.builder(model),validators.getValidator(),.45);
    }
    @AfterEach void close() {validators.close();}
    private AgentService.StudyTools tools(List<AgentService.Execution> calls) {
        return new AgentService.StudyTools(rag,List.of(first.documentId(),second.documentId()),calls);
    }
    @Test void twoSearchesPreserveDifferentSourcesWithUniqueIds() {
        var calls=new ArrayList<AgentService.Execution>();var tools=tools(calls);
        var a=tools.searchDocuments("first",1);var b=tools.searchDocuments("second",1);
        assertEquals("S1",a.getFirst().id());assertEquals("S2",b.getFirst().id());
        assertEquals(first,a.getFirst().source());assertEquals(second,b.getFirst().source());
        assertEquals(a,calls.get(0).result());assertEquals(b,calls.get(1).result());
        verify(documents).search(new SearchRequest("first",1,List.of(first.documentId(),second.documentId())));
    }
    @Test void searchThenQuizAllocatesIdsBeforeQuizGeneration() {
        var calls=new ArrayList<AgentService.Execution>();var tools=tools(calls);
        var search=tools.searchDocuments("first",1);var quiz=tools.generateQuiz("second");
        assertEquals("S1",search.getFirst().id());assertQuiz(quiz,"S2",second);
        assertEquals(quiz,calls.get(1).result());
    }
    @Test void quizThenSearchDoesNotChangeQuizCitationOrExplanation() {
        var calls=new ArrayList<AgentService.Execution>();var tools=tools(calls);
        var quiz=tools.generateQuiz("first");var search=tools.searchDocuments("second",1);
        assertQuiz(quiz,"S1",first);assertEquals("S2",search.getFirst().id());assertEquals(second,search.getFirst().source());
        assertEquals(quiz,calls.get(0).result());
    }
    @Test void multipleQuizzesPreserveEachQuestionSource() {
        var tools=tools(new ArrayList<>());
        assertQuiz(tools.generateQuiz("first"),"S1",first);
        assertQuiz(tools.generateQuiz("second"),"S2",second);
    }
    @Test void citationAllocatorIsNotSharedBetweenTurns() {
        assertEquals("S1",tools(new ArrayList<>()).searchDocuments("first",1).getFirst().id());
        assertEquals("S1",tools(new ArrayList<>()).searchDocuments("second",1).getFirst().id());
    }
    private void assertQuiz(QuizAnswer quiz,String id,SearchHit source) {
        assertEquals(id,quiz.citations().getFirst().id());assertEquals(source,quiz.citations().getFirst().source());
        assertEquals(id,quiz.quiz().questions().getFirst().citationId());
        assertEquals("explanation ["+id+"]",quiz.quiz().questions().getFirst().explanation());
    }
}

package com.itmzh.backend.rag;
import com.itmzh.backend.document.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
class RerankTests {
    @Test void invalidModelOutputFallsBackToVectorResults(){
        var docs=mock(DocumentService.class);var model=mock(ChatModel.class);when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        var hit=new DocumentData.SearchHit(UUID.randomUUID(),UUID.randomUUID(),"x.pdf",1,0,"evidence",.8);
        when(docs.search(any())).thenReturn(new DocumentData.SearchResponse("q","m",List.of(hit)));
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{\"indices\":[99]}")))));
        var result=new RerankService(ChatClient.builder(model),docs).search(new DocumentData.SearchRequest("q",5,List.of(hit.documentId())));
        assertFalse(result.rerankApplied());assertEquals("INVALID_RERANK",result.warning());assertEquals(List.of(hit),result.hits());
    }
}

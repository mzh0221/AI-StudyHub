package com.itmzh.backend.rag;
import com.itmzh.backend.service.BoundedChatMemoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class MemoryTests {
    @Test void evictsOldestConversationsAndCopiesInput(){
        var memory=new BoundedChatMemoryRepository();
        for(int i=0;i<201;i++)memory.saveAll("c"+i,List.of(new UserMessage("消息"+i)));
        assertEquals(200,memory.findConversationIds().size());assertTrue(memory.findByConversationId("c0").isEmpty());
        assertEquals("消息200",memory.findByConversationId("c200").getFirst().getText());memory.deleteByConversationId("c200");assertTrue(memory.findByConversationId("c200").isEmpty());
    }
}

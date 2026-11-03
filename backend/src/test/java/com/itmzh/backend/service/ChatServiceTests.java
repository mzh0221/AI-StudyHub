package com.itmzh.backend.service;

import com.itmzh.backend.exception.ChatServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.ChatOptions;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ChatServiceTests {
    @Test
    void memoryIncludesPreviousTurnsAndSeparatesConversations() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        List<Prompt> prompts = new ArrayList<>();
        when(model.call(any(Prompt.class))).thenAnswer(invocation -> {
            prompts.add(invocation.getArgument(0));
            return new ChatResponse(List.of(new Generation(new AssistantMessage("收到"))));
        });
        ChatService service = new ChatService(ChatClient.builder(model));
        service.chat("a", "暗号蓝鲸742");
        service.chat("a", "暗号是什么");
        service.chat("b", "暗号是什么");
        assertTrue(prompts.get(1).getInstructions().stream().anyMatch(m -> m.getText().contains("蓝鲸742")));
        assertFalse(prompts.get(2).getInstructions().stream().anyMatch(m -> m.getText().contains("蓝鲸742")));
        for (int i = 0; i < 8; i++) service.chat("a", "后续消息" + i);
        Prompt last = prompts.getLast();
        assertFalse(last.getInstructions().stream().anyMatch(m -> m.getText().contains("蓝鲸742")));
        // 本次 Prompt 包含最多 10 条已存历史 + system + 当前问题。
        assertTrue(last.getInstructions().size() <= 12);
    }

    @Test
    void wrapsSynchronousModelFailure() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenThrow(new IllegalStateException("upstream"));
        ChatService service = new ChatService(ChatClient.builder(model));
        ChatServiceException failure = assertThrows(ChatServiceException.class, () -> service.chat("a", "你好"));
        assertEquals("upstream", failure.getCause().getMessage());
        verify(model).call(any(Prompt.class));
    }

    @Test
    void wrapsReactiveModelFailure() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.stream(any(Prompt.class))).thenReturn(Flux.error(new IllegalStateException("upstream")));
        ChatService service = new ChatService(ChatClient.builder(model));
        ChatServiceException failure = assertThrows(ChatServiceException.class,
                () -> service.streamChat("a", "你好").collectList().block(Duration.ofSeconds(5)));
        assertEquals("upstream", failure.getCause().getMessage());
        verify(model).stream(any(Prompt.class));
    }
}

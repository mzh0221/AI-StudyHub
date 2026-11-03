package com.itmzh.backend.controller;

import com.itmzh.backend.dto.ChatRequest;
import com.itmzh.backend.dto.ChatResponse;
import com.itmzh.backend.dto.ErrorResponse;
import com.itmzh.backend.exception.ChatServiceException;
import org.springframework.http.codec.ServerSentEvent;
import com.itmzh.backend.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        String answer = chatService.chat(
                request.conversationId(),
                request.message()
        );
        return new ChatResponse(answer);
    }
    @PostMapping(
            value = "/chat/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8"
    )
    public Flux<ServerSentEvent<Object>> streamChat(@Valid @RequestBody ChatRequest request) {
        return chatService.streamChat(
                request.conversationId(),
                request.message()
        ).map(chunk -> ServerSentEvent.<Object>builder(chunk).build())
                .onErrorResume(ChatServiceException.class, exception -> Flux.just(
                        ServerSentEvent.<Object>builder(new ErrorResponse(
                                        ChatServiceException.CODE, ChatServiceException.USER_MESSAGE))
                                .event("error")
                                .build()));
    }
}

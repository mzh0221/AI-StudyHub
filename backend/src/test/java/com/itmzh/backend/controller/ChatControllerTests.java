package com.itmzh.backend.controller;

import com.itmzh.backend.exception.ChatServiceException;
import com.itmzh.backend.service.ChatService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.itmzh.backend.document.DocumentRepository;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import reactor.core.publisher.Flux;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.ai.deepseek.api-key=test-only-not-a-real-key",
        "spring.flyway.enabled=false",
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration"
})
@AutoConfigureMockMvc
class ChatControllerTests {
    @MockitoBean
    private com.itmzh.backend.folder.FolderRepository folderRepository;
    @MockitoBean
    private DocumentRepository documentRepository;
    @MockitoBean
    private ChatService service;
    @Autowired
    private MockMvc mvc;
    private static final String VALID = "{\"conversationId\":\"test-a\",\"message\":\"你好\"}";

    @Test
    void health() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void chatPreservesParameterOrderAndReturnsAnswer() throws Exception {
        when(service.chat("test-a", "你好")).thenReturn("你好，同学");
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("你好，同学"));
        verify(service).chat("test-a", "你好");
    }

    @Test
    void validationForBothEndpointsDoesNotCallModel() throws Exception {
        String[] invalid = {
                "{\"conversationId\":\"a\",\"message\":\"   \"}",
                "{\"message\":\"hello\"}",
                "{\"conversationId\":\"" + "a".repeat(101) + "\",\"message\":\"hello\"}",
                "{\"conversationId\":\"a\",\"message\":\"" + "好".repeat(2001) + "\"}"
        };
        for (String endpoint : new String[]{"/api/chat", "/api/chat/stream"}) {
            for (String body : invalid) {
                mvc.perform(post(endpoint).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            }
        }
        verifyNoInteractions(service);
    }

    @Test
    void malformedOrMissingJsonReturnsSafeErrorEvenWithSseAccept() throws Exception {
        for (String body : new String[]{"{", "", "{\"message\":[]}"}) {
            mvc.perform(post("/api/chat/stream").accept(MediaType.TEXT_EVENT_STREAM)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
        }
        verifyNoInteractions(service);
    }

    @Test
    void upstreamFailureIs502WithoutInternalDetails() throws Exception {
        when(service.chat(anyString(), anyString())).thenThrow(
                new ChatServiceException(new RuntimeException("secret-upstream-body")));
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("MODEL_SERVICE_ERROR"))
                .andExpect(content().string(not(containsString("secret-upstream-body"))));
    }

    @Test
    void unexpectedErrorIs500() throws Exception {
        when(service.chat(anyString(), anyString())).thenThrow(new IllegalStateException("secret"));
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("secret"))));
    }

    @Test
    void wrongMethodKeeps405() throws Exception {
        mvc.perform(get("/api/chat")).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void streamReturnsSeparateDataEvents() throws Exception {
        when(service.streamChat("test-a", "你好")).thenReturn(Flux.just("你", "好"));
        MvcResult pending = mvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(pending)).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().bytes("data:你\n\ndata:好\n\n".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void streamFailureAfterChunkReturnsNamedErrorEvent() throws Exception {
        when(service.streamChat(anyString(), anyString())).thenReturn(Flux.concat(
                Flux.just("已生成内容"), Flux.error(new ChatServiceException(new RuntimeException("secret")))));
        MvcResult pending = mvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(pending)).andExpect(status().isOk())
                .andExpect(result -> {
                    String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
                    assertTrue(body.contains("data:已生成内容\n\n"));
                    assertTrue(body.contains("event:error\ndata:{\"code\":\"MODEL_SERVICE_ERROR\""));
                    assertTrue(body.contains("模型服务暂时不可用"));
                    assertFalse(body.contains("secret"));
                });
    }

    @Test
    void streamFailureBeforeFirstChunkAlsoReturnsErrorEvent() throws Exception {
        when(service.streamChat(anyString(), anyString())).thenReturn(
                Flux.error(new ChatServiceException(new RuntimeException("secret"))));
        MvcResult pending = mvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(pending)).andExpect(status().isOk())
                .andExpect(content().string(containsString("event:error")));
    }
}

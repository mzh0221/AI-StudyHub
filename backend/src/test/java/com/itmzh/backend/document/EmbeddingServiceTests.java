package com.itmzh.backend.document;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import tools.jackson.databind.json.JsonMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class EmbeddingServiceTests {
    private HttpServer server;
    private EmbeddingSettings settings;
    private final AtomicInteger calls = new AtomicInteger();
    @BeforeEach void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        settings = new EmbeddingSettings(); settings.setDimensions(3); settings.setBatchSize(2);
        settings.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        settings.setMaxAttempts(2); settings.setTimeoutSeconds(1);
    }
    @AfterEach void stop() { server.stop(0); }
    private void responder(int failStatus, boolean badDimensions) {
        server.createContext("/api/embed", exchange -> {
            int call = calls.incrementAndGet();
            var request = JsonMapper.builder().build().readTree(exchange.getRequestBody());
            assertFalse(request.get("truncate").asBoolean());
            int status = failStatus != 0 && call == 1 ? failStatus : 200;
            String vector = badDimensions ? "[1,0]" : "[1,0,0]";
            String body = status == 200 ? "{\"embeddings\":[" + String.join(",",
                    java.util.Collections.nCopies(request.get("input").size(), vector)) + "]}" : "{\"error\":\"private upstream text\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.start();
    }
    @Test void batchesAndRetriesTransientFailures() {
        responder(503, false);
        var vectors = new EmbeddingService(settings).embed(List.of("one", "two", "three"));
        assertEquals(3, vectors.size()); assertEquals(3, calls.get());
    }
    @Test void rejectsWrongDimensionWithoutRetry() {
        responder(0, true);
        assertEquals("INVALID_EMBEDDING", assertThrows(DocumentError.class,
                () -> new EmbeddingService(settings).embed(List.of("one"))).code());
        assertEquals(1, calls.get());
    }
    @Test void doesNotRetryPermanent400OrExposeUpstreamBody() {
        responder(400, false);
        var error = assertThrows(DocumentError.class, () -> new EmbeddingService(settings).embed(List.of("one")));
        assertEquals("EMBEDDING_UNAVAILABLE", error.code());
        assertFalse(error.getMessage().contains("private")); assertEquals(1, calls.get());
    }
}

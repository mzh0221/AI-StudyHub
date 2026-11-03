package com.itmzh.backend.document;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class EmbeddingService {
    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    private final EmbeddingSettings settings;
    private final RestClient client;

    public EmbeddingService(EmbeddingSettings settings) {
        this.settings = settings;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(settings.getTimeoutSeconds()));
        client = RestClient.builder().baseUrl(settings.getBaseUrl()).requestFactory(factory).build();
    }

    public String model() { return settings.getModel(); }
    public int dimensions() { return settings.getDimensions(); }

    public List<float[]> embed(List<String> texts) {
        if (texts.isEmpty()) return List.of();
        if (settings.getBatchSize() < 1 || settings.getMaxAttempts() < 1 || settings.getDimensions() < 1) {
            throw new IllegalStateException("Embedding 参数必须为正数");
        }
        var result = new ArrayList<float[]>();
        for (int start = 0; start < texts.size(); start += settings.getBatchSize()) {
            var batch = texts.subList(start, Math.min(start + settings.getBatchSize(), texts.size()));
            result.addAll(requestWithRetry(batch));
        }
        return List.copyOf(result);
    }

    private List<float[]> requestWithRetry(List<String> texts) {
        for (int attempt = 1; attempt <= settings.getMaxAttempts(); attempt++) {
            try {
                EmbedResponse response = client.post().uri("/api/embed")
                        .body(Map.of("model", settings.getModel(), "input", texts, "truncate", false))
                        .retrieve().body(EmbedResponse.class);
                if (response == null || response.embeddings() == null || response.embeddings().size() != texts.size()) {
                    throw invalidResponse();
                }
                for (float[] vector : response.embeddings()) {
                    if (vector == null || vector.length != settings.getDimensions()) throw invalidResponse();
                    double norm = 0;
                    for (float value : vector) {
                        if (!Float.isFinite(value)) throw invalidResponse();
                        norm += (double) value * value;
                    }
                    if (norm == 0) throw invalidResponse();
                }
                return response.embeddings();
            } catch (ResourceAccessException exception) {
                if (attempt == settings.getMaxAttempts()) throw unavailable();
                pause(attempt);
            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();
                if ((status != 429 && status < 500) || attempt == settings.getMaxAttempts()) throw unavailable();
                pause(attempt);
            } catch (RestClientException exception) {
                throw invalidResponse();
            }
        }
        throw unavailable();
    }

    private void pause(int attempt) {
        log.warn("Embedding request retry attempt={}", attempt);
        try { Thread.sleep(500L * attempt); }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
    }
    private DocumentError invalidResponse() {
        return new DocumentError(HttpStatus.BAD_GATEWAY, "INVALID_EMBEDDING", "向量服务返回的数量、维度或数值不符合配置");
    }
    private DocumentError unavailable() {
        return new DocumentError(HttpStatus.BAD_GATEWAY, "EMBEDDING_UNAVAILABLE", "向量服务不可用，请确认 Ollama 已启动且模型已下载后重试");
    }
    public record EmbedResponse(List<float[]> embeddings) { }
}

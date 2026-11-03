package com.itmzh.backend.document;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "studyhub.embedding")
public class EmbeddingSettings {
    private String baseUrl = "http://127.0.0.1:11434";
    private String model = "bge-m3";
    private int dimensions = 1024;
    private int batchSize = 4;
    private int maxAttempts = 3;
    private long timeoutSeconds = 120;
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String value) { baseUrl = value; }
    public String getModel() { return model; }
    public void setModel(String value) { model = value; }
    public int getDimensions() { return dimensions; }
    public void setDimensions(int value) { dimensions = value; }
    public int getBatchSize() { return batchSize; }
    public void setBatchSize(int value) { batchSize = value; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int value) { maxAttempts = value; }
    public long getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(long value) { timeoutSeconds = value; }
}

package com.itmzh.backend.document;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

@Component
@ConfigurationProperties(prefix = "studyhub.documents")
public class DocumentSettings {
    private Path storageDirectory = Path.of("data/uploads");
    private long maxBytes = 10 * 1024 * 1024;
    private int maxPages = 200;
    private int maxWordBlocks = 5000;
    private int maxCharacters = 2_000_000;
    private int chunkSize = 600;
    private int overlap = 100;
    private int maxChunks = 5000;

    public Path getStorageDirectory() { return storageDirectory; }
    public void setStorageDirectory(Path value) { storageDirectory = value; }
    public long getMaxBytes() { return maxBytes; }
    public void setMaxBytes(long value) { maxBytes = value; }
    public int getMaxWordBlocks(){return maxWordBlocks;}
    public void setMaxWordBlocks(int value){maxWordBlocks=value;}
    public int getMaxPages() { return maxPages; }
    public void setMaxPages(int value) { maxPages = value; }
    public int getMaxCharacters() { return maxCharacters; }
    public void setMaxCharacters(int value) { maxCharacters = value; }
    public int getChunkSize() { return chunkSize; }
    public void setChunkSize(int value) { chunkSize = value; }
    public int getOverlap() { return overlap; }
    public void setOverlap(int value) { overlap = value; }
    public int getMaxChunks() { return maxChunks; }
    public void setMaxChunks(int value) { maxChunks = value; }
}

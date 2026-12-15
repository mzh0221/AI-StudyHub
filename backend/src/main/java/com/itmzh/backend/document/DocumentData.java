package com.itmzh.backend.document;

import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class DocumentData {
    private DocumentData() { }

    public record DocumentView(UUID id, String filename, long fileSize, String status,
                               int pageCount, long chunkCount, String errorCode, OffsetDateTime createdAt, UUID folderId) { }
    public record StoredDocument(DocumentView view, String storagePath) { }
    public record PageText(int pageNumber, String text) { }
    public record ParsedDocument(int pageCount, List<PageText> pages) { }
    public record ChunkDraft(int chunkIndex, int pageNumber, int startOffset, int endOffset, String content) { }
    public record ChunkView(UUID id, UUID documentId, int chunkIndex, int pageNumber,
                            int startOffset, int endOffset, String content, boolean embedded) { }
    public record EmbeddingResult(UUID documentId, String status, int chunkCount, String model, int dimensions) { }
    public record SearchRequest(@NotBlank @Size(max = 2000) String query,
                                @Min(1) @Max(20) Integer topK,
                                @Size(max = 100) List<@NotNull UUID> documentIds) { }
    public record SearchHit(UUID chunkId, UUID documentId, String filename, int pageNumber,
                            int chunkIndex, String content, double score) {
        @com.fasterxml.jackson.annotation.JsonProperty("locationLabel")
        public String locationLabel(){try{return DocumentFormat.fromFilename(filename).locationLabel(pageNumber);}
            catch(DocumentError e){return "位置 "+pageNumber;}}
    }
    public record Excerpt(UUID documentId,String filename,int location,int totalLocations,String locationLabel,String text) { }
    public record SearchResponse(String query, String model, List<SearchHit> hits) { }
}

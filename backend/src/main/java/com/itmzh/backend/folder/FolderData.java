package com.itmzh.backend.folder;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.*;
public final class FolderData {
    private FolderData() {}
    public record FolderView(UUID id,String name,UUID parentId,long documentCount,long readyCount,OffsetDateTime createdAt) {}
    public record CreateFolder(@NotBlank @Size(max=80) String name,UUID parentId) {}
    public record RenameFolder(@NotBlank @Size(max=80) String name) {}
    public record MoveFolder(UUID parentId) {}
    public record MoveDocuments(@NotEmpty @Size(max=100) List<@NotNull UUID> documentIds,UUID folderId) {}
}

package com.itmzh.backend.document;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;
import static com.itmzh.backend.document.DocumentData.*;

@RestController
@RequestMapping("/api")
public class DocumentController {
    private final DocumentService service;
    public DocumentController(DocumentService service) { this.service = service; }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentView upload(@RequestParam("file") MultipartFile file,@RequestParam(required=false) UUID folderId) { return service.upload(file,folderId); }

    @GetMapping("/documents")
    public List<DocumentView> list(@RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
                                   @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return service.list(limit, offset);
    }
    @PatchMapping("/documents/folder")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(@Valid @RequestBody com.itmzh.backend.folder.FolderData.MoveDocuments body){service.moveDocuments(body);}

    @GetMapping("/documents/{id}")
    public DocumentView get(@PathVariable UUID id) { return service.get(id); }

    @DeleteMapping("/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) { service.delete(id); }

    @GetMapping("/documents/{id}/file")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> file(@PathVariable UUID id) {
        var resource = new org.springframework.core.io.FileSystemResource(service.filePath(id));
        if (!resource.exists()) return org.springframework.http.ResponseEntity.notFound().build();
        var doc=service.get(id);var format=DocumentFormat.fromFilename(doc.filename());
        var disposition=(format==DocumentFormat.PDF?org.springframework.http.ContentDisposition.inline():org.springframework.http.ContentDisposition.attachment())
            .filename(doc.filename(),java.nio.charset.StandardCharsets.UTF_8).build();
        return org.springframework.http.ResponseEntity.ok().contentType(MediaType.parseMediaType(format.mediaType()))
            .header("Content-Disposition",disposition.toString()).body(resource);
    }

    @GetMapping("/documents/{id}/excerpt")
    public Excerpt excerpt(@PathVariable UUID id,@RequestParam(defaultValue="1") @Min(1) int location){return service.excerpt(id,location);}

    @PostMapping("/documents/{id}/process")
    public DocumentView process(@PathVariable UUID id) { return service.process(id); }

    @GetMapping("/documents/{id}/chunks")
    public List<ChunkView> chunks(@PathVariable UUID id,
                                 @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
                                 @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return service.chunks(id, limit, offset);
    }
    @PostMapping("/documents/{id}/embeddings")
    public EmbeddingResult embed(@PathVariable UUID id) { return service.embed(id); }

    @PostMapping("/search")
    public SearchResponse search(@Valid @RequestBody SearchRequest request) { return service.search(request); }
}

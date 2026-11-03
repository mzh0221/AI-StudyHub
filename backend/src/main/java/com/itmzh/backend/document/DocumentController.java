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
    public DocumentView upload(@RequestParam("file") MultipartFile file) { return service.upload(file); }

    @GetMapping("/documents")
    public List<DocumentView> list(@RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
                                   @RequestParam(defaultValue = "0") @Min(0) int offset) {
        return service.list(limit, offset);
    }
    @GetMapping("/documents/{id}")
    public DocumentView get(@PathVariable UUID id) { return service.get(id); }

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

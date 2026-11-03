package com.itmzh.backend.document;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import static com.itmzh.backend.document.DocumentData.*;

@Service
public class DocumentService {
    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private final DocumentRepository repository;
    private final DocumentSettings settings;
    private final PdfParser parser;
    private final TextChunker chunker;
    private final EmbeddingService embeddings;

    public DocumentService(DocumentRepository repository, DocumentSettings settings,
                           PdfParser parser, TextChunker chunker, EmbeddingService embeddings) {
        this.repository = repository; this.settings = settings;
        this.parser = parser; this.chunker = chunker; this.embeddings = embeddings;
    }

    public DocumentView upload(MultipartFile file) {
        if (file.isEmpty()) throw error(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "上传文件不能为空");
        if (file.getSize() > settings.getMaxBytes()) throw error(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "PDF 文件超过大小限制");
        String filename = file.getOriginalFilename();
        if (filename == null) throw error(HttpStatus.BAD_REQUEST, "INVALID_FILENAME", "文件名不能为空");
        filename = filename.replace('\\', '/');
        filename = filename.substring(filename.lastIndexOf('/') + 1);
        if (filename.isBlank() || filename.length() > 255 || filename.chars().anyMatch(Character::isISOControl)) {
            throw error(HttpStatus.BAD_REQUEST, "INVALID_FILENAME", "文件名不合法或过长");
        }
        String type = file.getContentType();
        if (!filename.toLowerCase(Locale.ROOT).endsWith(".pdf") || type == null ||
                !(type.equalsIgnoreCase("application/pdf") || type.equalsIgnoreCase("application/octet-stream"))) {
            throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "PDF_REQUIRED", "只支持 PDF 文件");
        }
        UUID id = UUID.randomUUID();
        Path directory = settings.getStorageDirectory().toAbsolutePath().normalize();
        Path target = directory.resolve(id + ".pdf");
        boolean saved = false;
        try {
            Files.createDirectories(directory);
            byte[] bytes;
            try (var stream = file.getInputStream()) {
                bytes = stream.readNBytes(Math.toIntExact(settings.getMaxBytes() + 1));
            }
            if (bytes.length > settings.getMaxBytes()) throw error(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "PDF 文件超过大小限制");
            if (bytes.length < 5 || bytes[0] != '%' || bytes[1] != 'P' || bytes[2] != 'D' || bytes[3] != 'F' || bytes[4] != '-') {
                throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "PDF_REQUIRED", "文件内容不是有效的 PDF");
            }
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            parser.validate(target);
            repository.insert(id, filename, bytes.length, target.toString());
            saved = true;
            return get(id);
        } catch (IOException exception) {
            throw error(HttpStatus.INTERNAL_SERVER_ERROR, "FILE_STORAGE_ERROR", "文件保存失败，请稍后重试");
        } finally {
            if (!saved) {
                try { Files.deleteIfExists(target); }
                catch (IOException exception) { log.warn("Upload cleanup failed type={}", exception.getClass().getSimpleName()); }
            }
        }
    }

    public DocumentView get(UUID id) { return stored(id).view(); }
    public List<DocumentView> list(int limit, int offset) { return repository.list(limit, offset); }
    public List<ChunkView> chunks(UUID id, int limit, int offset) {
        stored(id);
        return repository.chunks(id, limit, offset);
    }

    public DocumentView process(UUID id) {
        StoredDocument document = stored(id);
        if (!repository.claimProcessing(id)) throw conflict();
        try {
            if (document.storagePath() == null) throw error(HttpStatus.UNPROCESSABLE_CONTENT, "FILE_NOT_FOUND", "此文档没有已保存的原始 PDF，请重新上传");
            Path path = Path.of(document.storagePath()).toAbsolutePath().normalize();
            if (!path.startsWith(settings.getStorageDirectory().toAbsolutePath().normalize()) || !Files.isRegularFile(path)) {
                throw error(HttpStatus.UNPROCESSABLE_CONTENT, "FILE_NOT_FOUND", "原始 PDF 文件不存在");
            }
            ParsedPdf parsed = parser.parse(path);
            repository.replaceChunks(id, parsed.pageCount(), chunker.split(parsed.pages()));
            log.info("Document parsed pages={}", parsed.pageCount());
            return get(id);
        } catch (DocumentError exception) {
            repository.state(id, "FAILED", exception.code());
            throw exception;
        } catch (RuntimeException exception) {
            repository.state(id, "FAILED", "PROCESSING_FAILED");
            throw exception;
        }
    }

    public EmbeddingResult embed(UUID id) {
        stored(id);
        if (!repository.claimEmbedding(id)) {
            throw error(HttpStatus.CONFLICT, "DOCUMENT_NOT_PARSED", "请先成功解析文档，且不要并发处理同一文档");
        }
        try {
            List<ChunkView> chunks = repository.chunks(id, settings.getMaxChunks(), 0);
            if (chunks.isEmpty()) throw error(HttpStatus.CONFLICT, "NO_CHUNKS", "文档没有文本片段，请重新解析");
            List<float[]> vectors = embeddings.embed(chunks.stream().map(ChunkView::content).toList());
            repository.storeEmbeddings(id, chunks, vectors, embeddings.model(), embeddings.dimensions());
            log.info("Document embedded chunks={} dimensions={}", chunks.size(), embeddings.dimensions());
            return new EmbeddingResult(id, "READY", chunks.size(), embeddings.model(), embeddings.dimensions());
        } catch (RuntimeException exception) {
            repository.state(id, "PARSED", exception instanceof DocumentError e ? e.code() : "EMBEDDING_FAILED");
            throw exception;
        }
    }

    public SearchResponse search(SearchRequest request) {
        if (request.documentIds() != null && request.documentIds().isEmpty()) {
            return new SearchResponse(request.query(), embeddings.model(), List.of());
        }
        float[] query = embeddings.embed(List.of(request.query())).getFirst();
        return new SearchResponse(request.query(), embeddings.model(), repository.search(query, embeddings.model(),
                embeddings.dimensions(), request.topK() == null ? 5 : request.topK(), request.documentIds()));
    }

    private StoredDocument stored(UUID id) {
        return repository.find(id).orElseThrow(() -> error(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "文档不存在"));
    }
    private DocumentError conflict() {
        return error(HttpStatus.CONFLICT, "DOCUMENT_BUSY", "文档正在处理，请稍后重试");
    }
    private DocumentError error(HttpStatus status, String code, String message) {
        return new DocumentError(status, code, message);
    }
}

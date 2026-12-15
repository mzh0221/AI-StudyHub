package com.itmzh.backend.document;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;
import static com.itmzh.backend.document.DocumentData.*;

@Service
public class DocumentService {
    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private final DocumentRepository repository;
    private final DocumentSettings settings;
    private final DocumentParser parser;
    private final TextChunker chunker;
    private final EmbeddingService embeddings;
    private final com.itmzh.backend.folder.FolderRepository folders;

    public DocumentService(DocumentRepository repository, DocumentSettings settings,
                           DocumentParser parser, TextChunker chunker, EmbeddingService embeddings, com.itmzh.backend.folder.FolderRepository folders) {
        this.repository = repository; this.settings = settings;
        this.parser = parser; this.chunker = chunker; this.embeddings = embeddings;this.folders=folders;
    }

    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void recoverInterruptedJobs() {
        int recovered=repository.recoverInterruptedJobs();
        if(recovered>0) log.warn("Recovered interrupted document jobs count={}",recovered);
    }

    public DocumentView upload(MultipartFile file) {return upload(file,null);}
    public DocumentView upload(MultipartFile file,UUID folderId) {
        if(folderId!=null && folders.list().stream().noneMatch(f->f.id().equals(folderId)))
            throw error(HttpStatus.NOT_FOUND,"FOLDER_NOT_FOUND","目标文件夹不存在");
        if (file.isEmpty()) throw error(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "上传文件不能为空");
        if (file.getSize() > settings.getMaxBytes()) throw error(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "文件超过大小限制");
        String filename = file.getOriginalFilename();
        if (filename == null) throw error(HttpStatus.BAD_REQUEST, "INVALID_FILENAME", "文件名不能为空");
        filename = filename.replace('\\', '/');
        filename = filename.substring(filename.lastIndexOf('/') + 1);
        if (filename.isBlank() || filename.length() > 255 || filename.chars().anyMatch(Character::isISOControl)) {
            throw error(HttpStatus.BAD_REQUEST, "INVALID_FILENAME", "文件名不合法或过长");
        }
        var format=DocumentFormat.fromFilename(filename);
        if(!format.accepts(file.getContentType()))throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE,"DOCUMENT_TYPE_MISMATCH","文件类型与扩展名不一致");
        UUID id = UUID.randomUUID();
        Path directory = settings.getStorageDirectory().toAbsolutePath().normalize();
        Path target = directory.resolve(id + "."+format.extension());
        boolean saved = false;
        try {
            Files.createDirectories(directory);
            byte[] bytes;
            try (var stream = file.getInputStream()) {
                bytes = stream.readNBytes(Math.toIntExact(settings.getMaxBytes() + 1));
            }
            if (bytes.length > settings.getMaxBytes()) throw error(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "文件超过大小限制");
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            parser.validate(target,format,bytes);
            try {repository.insert(id, filename, bytes.length, target.toString(),folderId);}
            catch(org.springframework.dao.DataIntegrityViolationException e){throw error(HttpStatus.CONFLICT,"FOLDER_CHANGED","文件夹已变化，请刷新后重试上传");}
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

    @org.springframework.transaction.annotation.Transactional
    public void moveDocuments(com.itmzh.backend.folder.FolderData.MoveDocuments request) {
        if(request.folderId()!=null && !folders.lockForReference(request.folderId()))
            throw error(HttpStatus.NOT_FOUND,"FOLDER_NOT_FOUND","目标文件夹不存在");
        var ids=request.documentIds().stream().distinct().toList();
        if(repository.lockDocuments(ids).size()!=ids.size())throw error(HttpStatus.NOT_FOUND,"DOCUMENT_NOT_FOUND","部分文档不存在，请刷新后重试");
        repository.moveDocuments(ids,request.folderId());
    }

    public void delete(UUID id) {
        StoredDocument document = stored(id);
        if (!repository.claimDeletion(id)) throw conflict();
        try {
            if (document.storagePath() != null) Files.deleteIfExists(filePath(id));
            repository.delete(id);
        } catch (IOException e) {
            throw error(HttpStatus.INTERNAL_SERVER_ERROR, "DELETE_FAILED", "文件清理失败，请重试删除");
        }
    }

    public Path filePath(UUID id) {
        StoredDocument document = stored(id);
        if (document.storagePath() == null) throw error(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "原文件不存在");
        Path path = Path.of(document.storagePath()).toAbsolutePath().normalize();
        if (!path.startsWith(settings.getStorageDirectory().toAbsolutePath().normalize()))
            throw error(HttpStatus.NOT_FOUND, "FILE_NOT_FOUND", "原文件不存在");
        return path;
    }

    public DocumentView get(UUID id) { return stored(id).view(); }
    public List<DocumentView> list(int limit, int offset) { return repository.list(limit, offset); }
    public List<ChunkView> chunks(UUID id, int limit, int offset) {
        stored(id);
        return repository.chunks(id, limit, offset);
    }

    public Excerpt excerpt(UUID id,int location) {
        var doc=stored(id).view();
        if(!List.of("PARSED","EMBEDDING","READY").contains(doc.status()))throw error(HttpStatus.CONFLICT,"DOCUMENT_NOT_PARSED","请先完成资料解析，再查看提取文本");
        if(location<1||location>doc.pageCount())throw error(HttpStatus.NOT_FOUND,"LOCATION_NOT_FOUND","该资料位置不存在");
        var chunks=repository.locationChunks(id,location);
        int length=chunks.stream().mapToInt(ChunkView::endOffset).max().orElse(0);
        int[] points=new int[length];java.util.Arrays.fill(points,' ');
        for(var chunk:chunks){int[] content=chunk.content().codePoints().toArray();System.arraycopy(content,0,points,chunk.startOffset(),content.length);}
        return new Excerpt(id,doc.filename(),location,doc.pageCount(),DocumentFormat.fromFilename(doc.filename()).locationLabel(location),new String(points,0,length));
    }

    public DocumentView process(UUID id) {
        StoredDocument document = stored(id);
        if (!repository.claimProcessing(id)) throw conflict();
        try {
            if (document.storagePath() == null) throw error(HttpStatus.UNPROCESSABLE_CONTENT, "FILE_NOT_FOUND", "此文档没有已保存的原始文件，请重新上传");
            Path path = Path.of(document.storagePath()).toAbsolutePath().normalize();
            if (!path.startsWith(settings.getStorageDirectory().toAbsolutePath().normalize()) || !Files.isRegularFile(path)) {
                throw error(HttpStatus.UNPROCESSABLE_CONTENT, "FILE_NOT_FOUND", "原始文件不存在");
            }
            ParsedDocument parsed = parser.parse(path,DocumentFormat.fromFilename(document.view().filename()));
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

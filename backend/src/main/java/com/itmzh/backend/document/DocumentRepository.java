package com.itmzh.backend.document;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;
import static com.itmzh.backend.document.DocumentData.*;

@Repository
public class DocumentRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private static final String DOCUMENT_SELECT = """
            SELECT d.*, (SELECT count(*) FROM document_chunks c WHERE c.document_id=d.id) AS chunk_count
            FROM documents d
            """;

    public DocumentRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void insert(UUID id, String filename, long size, String path) {
        jdbc.update("INSERT INTO documents(id,filename,file_size,storage_path) VALUES(:id,:name,:size,:path)",
                Map.of("id", id, "name", filename, "size", size, "path", path));
    }

    public Optional<StoredDocument> find(UUID id) {
        return jdbc.query(DOCUMENT_SELECT + " WHERE d.id=:id", Map.of("id", id), (rs, row) ->
                new StoredDocument(view(rs), rs.getString("storage_path"))).stream().findFirst();
    }

    public List<DocumentView> list(int limit, int offset) {
        return jdbc.query(DOCUMENT_SELECT + " ORDER BY d.created_at DESC, d.id LIMIT :limit OFFSET :offset",
                Map.of("limit", limit, "offset", offset), (rs, row) -> view(rs));
    }

    public boolean claimProcessing(UUID id) {
        return jdbc.update("""
                UPDATE documents SET status='PROCESSING',error_code=NULL
                WHERE id=:id AND status IN ('UPLOADED','PARSED','READY','FAILED')
                """, Map.of("id", id)) == 1;
    }
    public boolean claimEmbedding(UUID id) {
        return jdbc.update("""
                UPDATE documents SET status='EMBEDDING',error_code=NULL
                WHERE id=:id AND status IN ('PARSED','READY')
                """, Map.of("id", id)) == 1;
    }
    public void state(UUID id, String status, String errorCode) {
        var params = new HashMap<String, Object>();
        params.put("id", id); params.put("status", status); params.put("error", errorCode);
        jdbc.update("UPDATE documents SET status=:status,error_code=:error WHERE id=:id", params);
    }

    @Transactional
    public void replaceChunks(UUID documentId, int pageCount, List<ChunkDraft> chunks) {
        jdbc.update("DELETE FROM document_chunks WHERE document_id=:id", Map.of("id", documentId));
        var batch = chunks.stream().map(c -> Map.<String,Object>of("id", UUID.randomUUID(), "doc", documentId,
                "index", c.chunkIndex(), "page", c.pageNumber(), "start", c.startOffset(),
                "end", c.endOffset(), "content", c.content())).toArray(Map[]::new);
        jdbc.batchUpdate("""
                INSERT INTO document_chunks(id,document_id,chunk_index,page_number,start_offset,end_offset,content)
                VALUES(:id,:doc,:index,:page,:start,:end,:content)
                """, batch);
        jdbc.update("UPDATE documents SET page_count=:pages,status='PARSED',error_code=NULL WHERE id=:id",
                Map.of("id", documentId, "pages", pageCount));
    }

    public List<ChunkView> chunks(UUID documentId, int limit, int offset) {
        return jdbc.query("""
                SELECT id,document_id,chunk_index,page_number,start_offset,end_offset,content,
                       embedding IS NOT NULL AS embedded
                FROM document_chunks WHERE document_id=:id ORDER BY chunk_index LIMIT :limit OFFSET :offset
                """, Map.of("id", documentId, "limit", limit, "offset", offset), chunkMapper());
    }

    @Transactional
    public void storeEmbeddings(UUID documentId, List<ChunkView> chunks, List<float[]> vectors,
                                String model, int dimensions) {
        for (int i = 0; i < chunks.size(); i++) {
            int updated = jdbc.update("""
                    UPDATE document_chunks SET embedding=CAST(:vector AS vector),
                        embedding_model=:model,embedding_dimensions=:dimensions
                    WHERE id=:id AND document_id=:documentId
                    """, Map.of("id", chunks.get(i).id(), "documentId", documentId,
                    "vector", vectorLiteral(vectors.get(i)), "model", model, "dimensions", dimensions));
            if (updated != 1) throw new IllegalStateException("片段在向量化期间发生变化");
        }
        state(documentId, "READY", null);
    }

    public List<SearchHit> search(float[] query, String model, int dimensions, int topK, List<UUID> documentIds) {
        if (documentIds != null && documentIds.isEmpty()) return List.of();
        String filter = documentIds == null ? "" : " AND d.id IN (:documentIds) ";
        var params = new HashMap<String, Object>();
        params.put("query", vectorLiteral(query)); params.put("model", model);
        params.put("dimensions", dimensions); params.put("topK", topK);
        if (documentIds != null) params.put("documentIds", documentIds);
        return jdbc.query("""
                SELECT c.id,c.document_id,d.filename,c.page_number,c.chunk_index,c.content,
                       1 - (c.embedding <=> CAST(:query AS vector)) AS score
                FROM document_chunks c JOIN documents d ON d.id=c.document_id
                WHERE d.status='READY' AND c.embedding IS NOT NULL
                  AND c.embedding_model=:model AND c.embedding_dimensions=:dimensions
                """ + filter + " ORDER BY c.embedding <=> CAST(:query AS vector),c.id LIMIT :topK", params,
                (rs, row) -> new SearchHit(rs.getObject("id", UUID.class), rs.getObject("document_id", UUID.class),
                        rs.getString("filename"), rs.getInt("page_number"), rs.getInt("chunk_index"),
                        rs.getString("content"), rs.getDouble("score")));
    }

    public void delete(UUID id) {
        jdbc.update("DELETE FROM documents WHERE id=:id", Map.of("id", id));
    }

    private DocumentView view(ResultSet rs) throws SQLException {
        return new DocumentView(rs.getObject("id", UUID.class), rs.getString("filename"),
                rs.getLong("file_size"), rs.getString("status"), rs.getInt("page_count"),
                rs.getLong("chunk_count"), rs.getString("error_code"), rs.getObject("created_at", OffsetDateTime.class));
    }
    private RowMapper<ChunkView> chunkMapper() {
        return (rs, row) -> new ChunkView(rs.getObject("id", UUID.class), rs.getObject("document_id", UUID.class),
                rs.getInt("chunk_index"), rs.getInt("page_number"), rs.getInt("start_offset"),
                rs.getInt("end_offset"), rs.getString("content"), rs.getBoolean("embedded"));
    }
    public static String vectorLiteral(float[] vector) {
        var joiner = new StringJoiner(",", "[", "]");
        for (float value : vector) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("向量包含非法数值");
            joiner.add(Float.toString(value));
        }
        return joiner.toString();
    }
}

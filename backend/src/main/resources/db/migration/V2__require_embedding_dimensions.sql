-- PostgreSQL CHECK 会接受 NULL，必须明确排除不完整的向量元数据。
ALTER TABLE document_chunks DROP CONSTRAINT chunk_embedding_consistency;
ALTER TABLE document_chunks ADD CONSTRAINT chunk_embedding_consistency CHECK (
    (embedding IS NULL AND embedding_model IS NULL AND embedding_dimensions IS NULL)
    OR (embedding IS NOT NULL AND embedding_model IS NOT NULL
        AND embedding_dimensions IS NOT NULL AND embedding_dimensions > 0
        AND vector_dims(embedding) = embedding_dimensions)
);

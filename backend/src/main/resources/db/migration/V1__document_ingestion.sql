CREATE EXTENSION IF NOT EXISTS vector;

-- 兼容 Day 08 已手工建立的两张表，也支持全新数据库。
CREATE TABLE IF NOT EXISTS documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    filename VARCHAR(255) NOT NULL,
    file_size BIGINT NOT NULL CHECK (file_size > 0),
    status VARCHAR(20) NOT NULL DEFAULT 'UPLOADED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS document_chunks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    chunk_index INTEGER NOT NULL CHECK (chunk_index >= 0),
    page_number INTEGER NOT NULL CHECK (page_number >= 1),
    content TEXT NOT NULL CHECK (length(trim(content)) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (document_id, chunk_index)
);
ALTER TABLE documents DROP CONSTRAINT IF EXISTS documents_status_check;
ALTER TABLE documents ADD CONSTRAINT documents_status_check
    CHECK (status IN ('UPLOADED', 'PROCESSING', 'PARSED', 'EMBEDDING', 'READY', 'FAILED'));
ALTER TABLE documents ADD COLUMN storage_path TEXT;
ALTER TABLE documents ADD COLUMN page_count INTEGER NOT NULL DEFAULT 0 CHECK (page_count >= 0);
ALTER TABLE documents ADD COLUMN error_code VARCHAR(60);
ALTER TABLE document_chunks ADD COLUMN start_offset INTEGER NOT NULL DEFAULT 0 CHECK (start_offset >= 0);
ALTER TABLE document_chunks ADD COLUMN end_offset INTEGER NOT NULL DEFAULT 0 CHECK (end_offset >= start_offset);
ALTER TABLE document_chunks ADD COLUMN embedding vector;
ALTER TABLE document_chunks ADD COLUMN embedding_model TEXT;
ALTER TABLE document_chunks ADD COLUMN embedding_dimensions INTEGER;
ALTER TABLE document_chunks ADD CONSTRAINT chunk_embedding_consistency CHECK (
    (embedding IS NULL AND embedding_model IS NULL AND embedding_dimensions IS NULL)
    OR (embedding IS NOT NULL AND embedding_model IS NOT NULL
        AND embedding_dimensions > 0 AND vector_dims(embedding) = embedding_dimensions)
);

CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS kb_document (
    id UUID PRIMARY KEY,
    source_path TEXT NOT NULL UNIQUE,
    file_name TEXT NOT NULL,
    file_ext VARCHAR(16) NOT NULL,
    file_sha256 VARCHAR(64) NOT NULL,
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS kb_chunk (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES kb_document(id) ON DELETE CASCADE,
    chunk_index INT NOT NULL,
    content TEXT NOT NULL,
    content_sha256 VARCHAR(64) NOT NULL,
    page_number INT NULL,
    section_title TEXT NULL,
    embedding_model VARCHAR(128) NOT NULL,
    embedding VECTOR(1024) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_kb_chunk_doc_idx
    ON kb_chunk (document_id, chunk_index);

CREATE INDEX IF NOT EXISTS idx_kb_chunk_embedding_ivfflat
    ON kb_chunk USING ivfflat (embedding vector_cosine_ops)
    WITH (lists = 100);

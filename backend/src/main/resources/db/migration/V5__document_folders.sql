CREATE TABLE document_folders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(80) NOT NULL CHECK (length(trim(name)) > 0),
    parent_id UUID REFERENCES document_folders(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (parent_id IS DISTINCT FROM id)
);
CREATE UNIQUE INDEX folder_root_name_unique ON document_folders(lower(name)) WHERE parent_id IS NULL;
CREATE UNIQUE INDEX folder_child_name_unique ON document_folders(parent_id,lower(name)) WHERE parent_id IS NOT NULL;
CREATE INDEX folder_parent_idx ON document_folders(parent_id);
ALTER TABLE documents ADD COLUMN folder_id UUID REFERENCES document_folders(id) ON DELETE SET NULL;
CREATE INDEX documents_folder_idx ON documents(folder_id);

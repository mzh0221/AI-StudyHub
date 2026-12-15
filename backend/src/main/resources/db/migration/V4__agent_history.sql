CREATE TABLE agent_runs (
    id UUID PRIMARY KEY,
    conversation_id VARCHAR(100) NOT NULL,
    document_ids JSONB NOT NULL,
    user_message TEXT NOT NULL,
    answer TEXT,
    status VARCHAR(16) NOT NULL CHECK(status IN ('COMPLETED','FAILED')),
    executions JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX agent_runs_created_idx ON agent_runs(created_at DESC,id);

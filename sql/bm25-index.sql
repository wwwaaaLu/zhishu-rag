-- Optional setup for the default table AFTER pgvector has created it.
-- Requires a separately provisioned pg_search 0.28+ installation.
-- No data/index deletion and no automatic extension installation.
SELECT extversion FROM pg_extension WHERE extname = 'pg_search';
CREATE INDEX IF NOT EXISTS agent_embedding_bm25_idx
ON agent_embedding USING paradedb (embedding_id, (text::pdb.chinese_compatible));

-- Base de conhecimento da loja (RAG): documentos e trechos com embedding.
-- A extensao vector fica no schema extensions (padrao do Supabase); a aplicacao enxerga o tipo e o
-- operador <=> pelo search_path "public, extensions" (hikari.connection-init-sql no application.yaml).
CREATE SCHEMA IF NOT EXISTS extensions;
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA extensions;

CREATE TABLE documento_loja (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    empresa_id uuid NOT NULL REFERENCES empresa (id),
    titulo     text NOT NULL,
    origem     text NOT NULL CHECK (origem IN ('TEXTO', 'PDF', 'IMAGEM')),
    conteudo   text NOT NULL,
    criado_em  timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_documento_loja_empresa ON documento_loja (empresa_id);

-- Colunas no formato que o PgVectorStore do Spring AI espera (id, content, metadata, embedding).
-- O vinculo com o documento e a empresa vai em metadata (documentoId, empresaId).
CREATE TABLE trecho_documento (
    id        uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    content   text,
    metadata  jsonb,
    embedding extensions.vector(1024)
);

CREATE INDEX ix_trecho_documento_embedding ON trecho_documento USING hnsw (embedding extensions.vector_cosine_ops);

ALTER TABLE documento_loja ENABLE ROW LEVEL SECURITY;
ALTER TABLE trecho_documento ENABLE ROW LEVEL SECURITY;

-- Busca lexical da base de conhecimento (parte da busca hibrida): coluna tsvector gerada em trecho_documento.
-- A extensao unaccent fica no schema extensions, como a vector (V4). A configuracao portugues_sem_acento
-- e uma copia de portuguese que tira o acento antes do radical, entao a busca ignora acento e acha "trocas" a partir de "trocar".
-- Fica no schema public para a aplicacao qualificar o nome sem depender do search_path.
CREATE EXTENSION IF NOT EXISTS unaccent WITH SCHEMA extensions;

CREATE TEXT SEARCH CONFIGURATION public.portugues_sem_acento (COPY = portuguese);

-- O descarte de stopwords tem de vir antes do unaccent: a lista do portuguese traz as palavras com acento
-- ("nao", "voce", "tambem"), e depois de tirar o acento elas deixariam de casar com a lista (RN03).
-- O dicionario simple com ACCEPT = false so descarta as stopwords e deixa as demais palavras para o proximo dicionario.
CREATE TEXT SEARCH DICTIONARY public.portugues_stopwords (TEMPLATE = pg_catalog.simple, STOPWORDS = portuguese, ACCEPT = false);

ALTER TEXT SEARCH CONFIGURATION public.portugues_sem_acento
    ALTER MAPPING FOR hword, hword_part, word WITH public.portugues_stopwords, extensions.unaccent, portuguese_stem;

-- Coluna gerada e armazenada: titulo e secao (metadata) com peso A, conteudo com peso B.
-- Os trechos ja gravados ganham o valor na propria migration; o cadastro nao muda.
ALTER TABLE trecho_documento ADD COLUMN busca_texto tsvector GENERATED ALWAYS AS (
    setweight(to_tsvector('public.portugues_sem_acento',
        coalesce(metadata ->> 'titulo', '') || ' ' || coalesce(metadata ->> 'secao', '')), 'A')
    || setweight(to_tsvector('public.portugues_sem_acento', coalesce(content, '')), 'B')
) STORED;

CREATE INDEX ix_trecho_documento_busca_texto ON trecho_documento USING gin (busca_texto);

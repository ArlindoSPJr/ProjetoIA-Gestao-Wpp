-- Categorias de produto por empresa (spec do cadastro de produtos e categorias, RN01-RN03, D02, D03, D14, D07).

CREATE TABLE categoria (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    empresa_id       uuid NOT NULL REFERENCES empresa (id),
    nome             text NOT NULL CHECK (char_length(nome) BETWEEN 1 AND 60),
    -- minusculas, sem acento e espacos reduzidos a um; preenchido pelo servico (D14: o indice com unaccent exigiria
    -- uma funcao imutavel propria). Garante que dois nomes "iguais" para o atendente nao coexistam na empresa.
    nome_normalizado text NOT NULL,
    descricao        text CHECK (char_length(descricao) <= 300),
    criado_em        timestamptz NOT NULL DEFAULT now(),
    atualizado_em    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, nome_normalizado),
    -- alvo da chave estrangeira composta do produto: a categoria so liga a produto da mesma empresa (ADR 0006)
    UNIQUE (empresa_id, id)
);

ALTER TABLE categoria ENABLE ROW LEVEL SECURITY;

-- Categoria opcional no produto. Com categoria_id nulo a chave composta nao e verificada (MATCH SIMPLE).
-- Apagar a categoria deixa os produtos sem categoria; a lista de colunas do SET NULL deixa empresa_id intacto.
ALTER TABLE produto ADD COLUMN categoria_id uuid;
ALTER TABLE produto ADD CONSTRAINT fk_produto_categoria FOREIGN KEY (empresa_id, categoria_id)
    REFERENCES categoria (empresa_id, id) ON DELETE SET NULL (categoria_id);
CREATE INDEX ix_produto_categoria ON produto (empresa_id, categoria_id);

-- Versao do produto para o salvamento com checagem otimista (D07).
ALTER TABLE produto ADD COLUMN versao int NOT NULL DEFAULT 0;

-- D03: uma categoria por empresa e texto. O nome e o texto com inicial maiuscula; a chave e o texto sem acento,
-- em minusculas e com espacos reduzidos (unaccent do Postgres; letras sem decomposicao, como ø e ß, nao batem com a
-- chave que o servico calcula, o que nao afeta o seed). Textos que so diferem em caixa, acento ou espacos viram uma categoria so.
INSERT INTO categoria (empresa_id, nome, nome_normalizado)
SELECT DISTINCT ON (empresa_id, chave) empresa_id, nome, chave
FROM (
    SELECT empresa_id,
           left(initcap(btrim(categoria)), 60) AS nome,
           left(regexp_replace(lower(extensions.unaccent(btrim(categoria))), '\s+', ' ', 'g'), 60) AS chave
    FROM produto
    WHERE btrim(coalesce(categoria, '')) <> ''
) textos
ORDER BY empresa_id, chave, nome;

UPDATE produto p SET categoria_id = c.id
FROM categoria c
WHERE c.empresa_id = p.empresa_id
  AND btrim(coalesce(p.categoria, '')) <> ''
  AND c.nome_normalizado = left(regexp_replace(lower(extensions.unaccent(btrim(p.categoria))), '\s+', ' ', 'g'), 60);

ALTER TABLE produto DROP COLUMN categoria;

-- Configuração por empresa (spec do cadastro de produtos e categorias, RN18, D13). Uma linha por empresa (1:1); a tabela
-- nasce com o limite de estoque baixo e recebe as próximas configurações da empresa como colunas novas.

CREATE TABLE empresa_configuracao (
    empresa_id          uuid PRIMARY KEY REFERENCES empresa (id),
    -- unidades por variante a partir das quais o catálogo avisa "estoque baixo"; 0 desliga o aviso
    limite_estoque_baixo int NOT NULL DEFAULT 3 CHECK (limite_estoque_baixo BETWEEN 0 AND 9999),
    criado_em           timestamptz NOT NULL DEFAULT now(),
    atualizado_em       timestamptz NOT NULL DEFAULT now()
);

ALTER TABLE empresa_configuracao ENABLE ROW LEVEL SECURITY;

-- Toda empresa que já existe ganha a linha com o padrão. Empresa criada depois não tem linha: o serviço lê o padrão e
-- cria a linha na primeira gravação.
INSERT INTO empresa_configuracao (empresa_id) SELECT id FROM empresa;

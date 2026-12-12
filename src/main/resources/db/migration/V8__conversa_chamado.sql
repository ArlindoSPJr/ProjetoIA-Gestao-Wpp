-- Conversa, mensagens e chamado ao atendente (spec do fluxo de pedido e chamado, RN08-RN16).
-- Isolamento por empresa (RN16e): cada referencia a cliente, conversa e pedido e uma chave
-- estrangeira composta (x_id, empresa_id), entao o banco recusa dado de outra empresa.
-- Toda tabela nova no public liga o RLS na propria migration (ver V3).

CREATE TABLE conversa (
    id                         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    empresa_id                 uuid NOT NULL REFERENCES empresa (id),
    cliente_id                 uuid NOT NULL,
    estado                     text NOT NULL CHECK (estado IN ('BOT', 'AGUARDANDO_HUMANO', 'HUMANO', 'ENCERRADA')),
    ultima_mensagem_cliente_em timestamptz,
    criado_em                  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_conversa_id_empresa UNIQUE (id, empresa_id),
    CONSTRAINT fk_conversa_cliente_empresa FOREIGN KEY (cliente_id, empresa_id) REFERENCES cliente (id, empresa_id)
);

-- No maximo uma conversa nao encerrada por cliente.
CREATE UNIQUE INDEX ux_conversa_por_cliente ON conversa (cliente_id) WHERE estado <> 'ENCERRADA';

CREATE TABLE mensagem_conversa (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    conversa_id uuid NOT NULL REFERENCES conversa (id) ON DELETE CASCADE,
    autor       text NOT NULL CHECK (autor IN ('CLIENTE', 'BOT', 'ATENDENTE')),
    texto       text NOT NULL,
    criado_em   timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_mensagem_conversa_conversa ON mensagem_conversa (conversa_id);

CREATE TABLE chamado (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    empresa_id  uuid NOT NULL REFERENCES empresa (id),
    conversa_id uuid NOT NULL,
    pedido_id   uuid,
    status      text NOT NULL CHECK (status IN ('ABERTO', 'ATENDIDO')),
    criado_em   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_chamado_conversa_empresa FOREIGN KEY (conversa_id, empresa_id)
        REFERENCES conversa (id, empresa_id) ON DELETE CASCADE,
    -- Com pedido_id nulo o Postgres nao confere a chave (MATCH SIMPLE): o pedido e opcional.
    CONSTRAINT fk_chamado_pedido_empresa FOREIGN KEY (pedido_id, empresa_id) REFERENCES pedido (id, empresa_id)
);

CREATE INDEX ix_chamado_empresa ON chamado (empresa_id);

-- No maximo um chamado aberto por conversa.
CREATE UNIQUE INDEX ux_chamado_aberto_por_conversa ON chamado (conversa_id) WHERE status = 'ABERTO';

CREATE TABLE chamado_motivo (
    chamado_id uuid NOT NULL REFERENCES chamado (id) ON DELETE CASCADE,
    ordem      int NOT NULL,
    motivo     text NOT NULL CHECK (motivo IN ('PEDIDO_FINALIZADO', 'CLIENTE_PEDIU', 'FALHA_TECNICA')),
    criado_em  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (chamado_id, ordem)
);

ALTER TABLE conversa ENABLE ROW LEVEL SECURITY;
ALTER TABLE mensagem_conversa ENABLE ROW LEVEL SECURITY;
ALTER TABLE chamado ENABLE ROW LEVEL SECURITY;
ALTER TABLE chamado_motivo ENABLE ROW LEVEL SECURITY;

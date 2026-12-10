-- Pedido, formas de entrega e de pagamento, e endereco do pedido (spec do fluxo de pedido, ADR 0006).
-- Isolamento por empresa (RN16e): cada referencia de pedido a cliente, carrinho e formas e uma
-- chave estrangeira composta (x_id, empresa_id), entao o banco recusa dado de outra empresa.
-- Toda tabela nova no public liga o RLS na propria migration (ver V3).

-- Alvos das chaves compostas. Sao redundantes com a PK (id), mas o Postgres exige UNIQUE para referenciar.
ALTER TABLE cliente ADD CONSTRAINT uq_cliente_id_empresa UNIQUE (id, empresa_id);
ALTER TABLE carrinho ADD CONSTRAINT uq_carrinho_id_empresa UNIQUE (id, empresa_id);

CREATE TABLE forma_entrega (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    empresa_id     uuid NOT NULL REFERENCES empresa (id),
    nome           text NOT NULL,
    ativo          boolean NOT NULL DEFAULT true,
    exige_endereco boolean NOT NULL,
    CONSTRAINT uq_forma_entrega_empresa_nome UNIQUE (empresa_id, nome),
    CONSTRAINT uq_forma_entrega_id_empresa UNIQUE (id, empresa_id)
);

CREATE TABLE forma_pagamento (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    empresa_id uuid NOT NULL REFERENCES empresa (id),
    nome       text NOT NULL,
    ativo      boolean NOT NULL DEFAULT true,
    CONSTRAINT uq_forma_pagamento_empresa_nome UNIQUE (empresa_id, nome),
    CONSTRAINT uq_forma_pagamento_id_empresa UNIQUE (id, empresa_id)
);

CREATE TABLE pedido (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    empresa_id         uuid NOT NULL REFERENCES empresa (id),
    cliente_id         uuid NOT NULL,
    carrinho_id        uuid NOT NULL,
    forma_entrega_id   uuid NOT NULL,
    forma_pagamento_id uuid NOT NULL,
    status             text NOT NULL CHECK (status IN ('AGUARDANDO_VALIDACAO', 'AGUARDANDO_PAGAMENTO', 'CONCLUIDO', 'CANCELADO')),
    criado_em          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_pedido_id_empresa UNIQUE (id, empresa_id),
    CONSTRAINT fk_pedido_cliente_empresa FOREIGN KEY (cliente_id, empresa_id) REFERENCES cliente (id, empresa_id),
    CONSTRAINT fk_pedido_carrinho_empresa FOREIGN KEY (carrinho_id, empresa_id) REFERENCES carrinho (id, empresa_id),
    CONSTRAINT fk_pedido_forma_entrega_empresa FOREIGN KEY (forma_entrega_id, empresa_id) REFERENCES forma_entrega (id, empresa_id),
    CONSTRAINT fk_pedido_forma_pagamento_empresa FOREIGN KEY (forma_pagamento_id, empresa_id) REFERENCES forma_pagamento (id, empresa_id)
);

CREATE INDEX ix_pedido_empresa ON pedido (empresa_id);
CREATE INDEX ix_pedido_cliente ON pedido (cliente_id);
CREATE INDEX ix_pedido_carrinho ON pedido (carrinho_id);

-- No maximo um pedido aguardando validacao por cliente.
CREATE UNIQUE INDEX ux_pedido_aguardando_por_cliente ON pedido (cliente_id) WHERE status = 'AGUARDANDO_VALIDACAO';

CREATE TABLE pedido_endereco (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    pedido_id   uuid NOT NULL UNIQUE REFERENCES pedido (id) ON DELETE CASCADE,
    cep         text NOT NULL CHECK (cep ~ '^[0-9]{8}$'),
    logradouro  text NOT NULL,
    numero      text NOT NULL,
    complemento text,
    bairro      text NOT NULL,
    cidade      text NOT NULL,
    uf          text NOT NULL CHECK (uf IN (
        'AC', 'AL', 'AP', 'AM', 'BA', 'CE', 'DF', 'ES', 'GO', 'MA', 'MT', 'MS', 'MG', 'PA',
        'PB', 'PR', 'PE', 'PI', 'RJ', 'RN', 'RS', 'RO', 'RR', 'SC', 'SP', 'SE', 'TO'))
);

ALTER TABLE forma_entrega ENABLE ROW LEVEL SECURITY;
ALTER TABLE forma_pagamento ENABLE ROW LEVEL SECURITY;
ALTER TABLE pedido ENABLE ROW LEVEL SECURITY;
ALTER TABLE pedido_endereco ENABLE ROW LEVEL SECURITY;

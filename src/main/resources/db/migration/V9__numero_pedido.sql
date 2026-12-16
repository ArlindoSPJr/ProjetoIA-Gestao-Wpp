-- Numero sequencial do pedido por empresa (spec do painel kanban de atendimentos, RN11, ADR 0006).
-- O numero e o identificador que o cliente e o atendente leem; o contador por empresa nunca volta atras,
-- nem quando a demo e reiniciada e os pedidos sao apagados.
-- Toda tabela nova no public liga o RLS na propria migration (ver V3).

ALTER TABLE pedido ADD COLUMN numero integer;

-- Pedidos que ja existem: 1, 2, 3... por empresa, na ordem de criacao (empate pelo id).
UPDATE pedido p SET numero = n.num
FROM (
    SELECT id, row_number() OVER (PARTITION BY empresa_id ORDER BY criado_em, id) AS num
    FROM pedido
) n
WHERE n.id = p.id;

ALTER TABLE pedido ALTER COLUMN numero SET NOT NULL;
ALTER TABLE pedido ADD CONSTRAINT ck_pedido_numero_positivo CHECK (numero > 0);
ALTER TABLE pedido ADD CONSTRAINT uq_pedido_empresa_numero UNIQUE (empresa_id, numero);

-- Uma linha por empresa; a empresa sem pedido ganha a linha no primeiro numero pedido (upsert).
CREATE TABLE pedido_contador (
    empresa_id    uuid PRIMARY KEY REFERENCES empresa (id),
    ultimo_numero integer NOT NULL CHECK (ultimo_numero >= 0)
);

INSERT INTO pedido_contador (empresa_id, ultimo_numero)
SELECT empresa_id, max(numero) FROM pedido GROUP BY empresa_id;

ALTER TABLE pedido_contador ENABLE ROW LEVEL SECURITY;

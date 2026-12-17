-- Aba de Pedidos do painel (spec da aba de pedidos, RN01, RN04, RN05, RN10, RN11, D04).
-- Nenhuma tabela nova, entao nao ha RLS novo (ver V3).

-- Frete e total gravados na validacao do pedido (D02). Nulos ate la: o total e a soma dos itens a preco atual.
ALTER TABLE pedido ADD COLUMN frete numeric(12,2);
ALTER TABLE pedido ADD COLUMN valor_total numeric(12,2);
ALTER TABLE pedido ADD CONSTRAINT ck_pedido_frete_faixa CHECK (frete IS NULL OR (frete >= 0 AND frete <= 99999.99));

-- Lista de pedidos: da empresa, do mais novo para o mais antigo, desempate pelo numero maior (RN01).
CREATE INDEX ix_pedido_empresa_criado_em ON pedido (empresa_id, criado_em DESC, numero DESC);

-- Chamado encerrado quando o pedido e cancelado ou concluido (D05). O nome e o gerado pelo Postgres para o CHECK de V8.
ALTER TABLE chamado DROP CONSTRAINT chamado_status_check;
ALTER TABLE chamado ADD CONSTRAINT chamado_status_check CHECK (status IN ('ABERTO', 'ATENDIDO', 'ENCERRADO'));

-- Carrinho de pedido que ja existe passa a CONVERTIDO (D04): so o ABERTO, para nao desfazer outro status.
UPDATE carrinho SET status = 'CONVERTIDO', atualizado_em = now()
WHERE status = 'ABERTO' AND id IN (SELECT carrinho_id FROM pedido);

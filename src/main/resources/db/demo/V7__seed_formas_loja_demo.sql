-- Formas de entrega e de pagamento da Loja Demo (RN14).
INSERT INTO forma_entrega (empresa_id, nome, exige_endereco)
SELECT id, 'Entrega própria', true FROM empresa WHERE documento = '11222333000181';
INSERT INTO forma_entrega (empresa_id, nome, exige_endereco)
SELECT id, 'Retirada na loja', false FROM empresa WHERE documento = '11222333000181';

INSERT INTO forma_pagamento (empresa_id, nome)
SELECT id, 'Pix' FROM empresa WHERE documento = '11222333000181';
INSERT INTO forma_pagamento (empresa_id, nome)
SELECT id, 'Cartão de crédito (link)' FROM empresa WHERE documento = '11222333000181';
INSERT INTO forma_pagamento (empresa_id, nome)
SELECT id, 'Dinheiro' FROM empresa WHERE documento = '11222333000181';

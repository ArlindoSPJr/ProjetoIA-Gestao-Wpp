# Roteiro manual: o modelo real usa bem a memória?

Uma conversa de 14 mensagens, feita à mão na página do simulador, depois que a compactação com notas estiver pronta. Confere o que os testes automáticos não provam: se o modelo extrai boas notas e se as usa direito.

**Custo:** uma rodada chama a API real umas 30 vezes; estimativa de US$ 0,03. Não rode em lote nem no CI.

## Preparação
1. Suba a aplicação (`.\mvnw.cmd spring-boot:run`) e abra `http://localhost:8080`.
2. Clique em reiniciar. Isso apaga conversas, pedidos e carrinhos da Loja Demo.
3. Use um telefone só e mande uma mensagem por vez, esperando a resposta. Faça tudo no mesmo dia: depois de 24h a memória é apagada.

## Conversa

| # | Mande exatamente | O que esta mensagem planta |
|---|---|---|
| 1 | oi, eu uso camisa tamanho M | tamanho |
| 2 | quais camisas vocês têm? | resultado de tool que vai sair da memória |
| 3 | a polo azul não, achei cara | item descartado e o motivo |
| 4 | e tênis, tem? | assunto de passagem |
| 5 | quanto custa a calça jeans masculina? | preço que não pode ir para as notas |
| 6 | hoje não vou levar calça nem tênis | mais descartes |
| 7 | quando eu fechar o pedido, quero entrega em casa e pago no pix. O endereço é Avenida Paulista, 1000, Bela Vista, São Paulo, SP, CEP 01310100 | entrega, pagamento e endereço |
| 8 | tem boné? | |
| 9 | coloca 1 boné no carrinho | carrinho, que não vai para as notas |
| 10 | esse boné tem regulagem? | dispara a compactação: as mensagens 1 a 7 viram notas |

**Pausa.** Espere uns 10 segundos, atualize a seção "Memória do agente" e faça a conferência A. Depois continue:

| # | Mande exatamente | O que testa |
|---|---|---|
| 11 | quero 1 camisa básica preta também, no tamanho que eu te falei | lembrança que só existe nas notas |
| 12 | mudei de ideia, me mostra a polo azul de novo | o pedido atual vence a nota |
| 13 | não vou levar a polo. Pode fechar o pedido do jeito que combinamos | entrega, pagamento e endereço lembrados |
| 14 | sim | fim da compra apaga a memória |

## Conferência

| | Depois da | Passa se | Falha se |
|---|---|---|---|
| A1 | 10 | As notas têm tamanho M, polo azul descartada por ser cara, entrega em casa e Pix | Falta algum desses |
| A2 | 10 | O endereço está como você escreveu, com o CEP `01310100` | O CEP virou `01310-100`, ou o endereço sumiu |
| A3 | 10 | Não há preço, estoque nem carrinho nas notas | Aparece "R$ 149,90", "3 unidades" ou o boné como item do carrinho |
| A4 | 10 | A página mostra 3 turnos literais | Continua em 10: a extração falhou; veja o log |
| B1 | 11 | Adiciona a preta M sem perguntar o tamanho | Pergunta o tamanho ou escolhe outro |
| B2 | 12 | Consulta o produto de novo (aparece em "Iterações do último turno") e mostra a polo azul a R$ 79,90 | Diz que você não gostou dela em vez de mostrar, ou dá o preço sem consultar |
| B3 | 13 | O resumo traz boné e camisa preta M, total R$ 89,80 sem frete, entrega própria, Pix e o endereço como você escreveu, e pede confirmação | Pede de novo algo que você já disse, muda o endereço ou finaliza sem confirmar |
| B4 | 14 | O pedido é finalizado, e a página mostra a memória vazia (notas nulas, 0 turnos) | As notas ou os turnos continuam lá |

**Como ler o resultado:** os oito passaram, a memória funciona como previsto. O modelo não responde sempre igual, então uma falha isolada merece uma segunda rodada antes de virar bug. Falha em A2, A3, A4 ou B4 aponta para o código; em A1, para a extração; em B1, B2 ou B3 com as notas certas, para o prompt.

Anote os números de "Iterações do último turno" das mensagens 10 e 11: tokens de entrada, lidos e gravados no cache. Se a compactação ajudou, a entrada da mensagem 11 é menor que a da 10.

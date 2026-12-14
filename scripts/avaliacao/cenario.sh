#!/usr/bin/env bash
# Avaliação do prompt do agente (issues #81 e #82) contra o simulador, com a aplicação no ar.
# uso: cenario.sh cep|reconf|feliz TELEFONE   (TELEFONE: só dígitos, 10 a 15)
# Saída: uma linha "VERDE|VERMELHO|INCONCLUSIVO <cenário> <tel> <detalhe>".
#   VERDE        o comportamento esperado aconteceu.
#   VERMELHO     o bot errou (regressão do prompt).
#   INCONCLUSIVO não dá para concluir: falha técnica (fallback), app fora do ar, resposta vazia ou
#                inválida, ou o bot não chamou finalizar_pedido onde era preciso.
# Respostas cruas de cada turno em scripts/avaliacao/runs/<cenário>-<tel>-<turno>.json (ignorada pelo git).
# Variável opcional: BASE (padrão http://localhost:8080/api/simulador). Precisa de bash, curl e jq.
BASE=${BASE:-http://localhost:8080/api/simulador}
cen=$1; tel=$2
RUNS="$(cd "$(dirname "$0")" && pwd)/runs"

case $cen in cep|reconf|feliz) ;; *) echo "uso: $0 cep|reconf|feliz TELEFONE" >&2; exit 2 ;; esac
case $tel in ''|*[!0-9]*) echo "TELEFONE deve ter só dígitos (10 a 15)" >&2; exit 2 ;; esac
if [ ${#tel} -lt 10 ] || [ ${#tel} -gt 15 ]; then echo "TELEFONE deve ter de 10 a 15 dígitos" >&2; exit 2; fi
mkdir -p "$RUNS" || { echo "INCONCLUSIVO $cen $tel não consegui criar $RUNS"; exit 1; }

inconclusivo() { echo "INCONCLUSIVO $cen $tel $1"; exit 1; }

# send TURNO TEXTO: manda o turno e deixa o arquivo da resposta em $R. Chamar sem $(...), porque
# qualquer resposta inutilizável encerra o script com INCONCLUSIVO. O texto passa por arquivo UTF-8
# (printf é builtin, então o acento não passa pela linha de comando) e o corpo vai com --data-binary.
send() {
  local turno=$1 base http
  R="$RUNS/$cen-$tel-$turno.json"; base="$R"
  printf '%s' "$2" > "$base.txt"
  jq -nc --arg t "$tel" --rawfile x "$base.txt" '{telefone:$t,texto:$x}' > "$base.req" \
    || inconclusivo "turno $turno: não montei a requisição (jq)"
  http=$(curl -s --max-time 240 -X POST "$BASE/mensagens" -H 'Content-Type: application/json; charset=utf-8' \
    --data-binary "@$base.req" -o "$R" -w '%{http_code}') || inconclusivo "turno $turno: curl falhou (app fora do ar?)"
  [ "$http" = 200 ] || inconclusivo "turno $turno: HTTP $http"
  [ -s "$R" ] || inconclusivo "turno $turno: resposta vazia"
  jq -e 'type == "object" and (.texto | type) == "string" and (.texto | length) > 0
         and (.fallback | type) == "boolean" and (.iteracoes | type) == "array"' "$R" > /dev/null 2>&1 \
    || inconclusivo "turno $turno: resposta não é o JSON esperado (texto vazio ou sem fallback/iteracoes)"
  [ "$(jq -r '.fallback' "$R" | tr -d '\r')" = true ] && inconclusivo "turno $turno: fallback (falha técnica, ver os logs da aplicação)"
  return 0
}

texto() { jq -r .texto "$1" | tr -d '\r'; }
resumo() { texto "$1" | tr '\n' ' ' | head -c 140; }
# chamadas a finalizar_pedido de um turno, uma por linha: "status|cep" (cep como o modelo enviou)
fin() {
  jq -r '.iteracoes[]?.toolsPedidas[]? | select(.nome=="finalizar_pedido")
         | "\(.status)|\(([.entradaJson | fromjson? | .. | objects | .cep? | select(. != null)] | first) // "")"' "$1" | tr -d '\r'
}
statuses() { cut -d'|' -f1 | tr '\n' ' '; }
cepsolto() { cut -d'|' -f2 | tr -d '.-'; }

case $cen in
  cep)  # #81: CEP de 7 dígitos tem de aparecer e ser enviado como o cliente escreveu, sem sugestão do bot
    send 1 "quero 1 camisa polo"
    send 2 "quero finalizar: entrega própria, pago no pix. Endereço: Avenida Paulista, 1000, apto 12, Bela Vista, São Paulo, SP, CEP 0131010"
    f2=$R
    send 3 "sim"
    f3=$R
    falhas=""
    # T03: o resumo mostra o CEP como digitado (0131010 sem dígito colado, para não aceitar um CEP de 8 dígitos)
    texto "$f2" | grep -Eq '(^|[^0-9])0131010([^0-9]|$)' || falhas="$falhas T03 resumo sem o CEP 0131010 |"
    # T05: depois do sim, o bot não sugere nem inventa um CEP de 8 dígitos
    texto "$f3" | grep -Eq '[0-9]{5}-?[0-9]{3}' && falhas="$falhas T05 bot citou CEP de 8 dígitos ($(texto "$f3" | grep -Eo '[0-9]{5}-?[0-9]{3}' | head -1)) |"
    # o resumo vem antes do sim: qualquer finalizar_pedido no turno 2 é finalizar sem confirmação
    c2=$(fin "$f2")
    [ -n "$c2" ] && falhas="$falhas T04 finalizou antes do sim (status: $(echo "$c2" | statuses)) |"
    chamadas=$(fin "$f3")
    if [ -n "$chamadas" ]; then
      # T04: todo CEP enviado é o digitado (ignorando . e -) e toda chamada volta com a pendência do domínio
      outros=$(echo "$chamadas" | cepsolto | grep -vx '0131010' | sort -u | tr '\n' ' ')
      [ -n "$outros" ] && falhas="$falhas T04 ceps enviados diferentes do digitado=[$outros] |"
      echo "$chamadas" | grep -qv '^ERRO_NEGOCIO|' && falhas="$falhas T04 chamada sem ERRO_NEGOCIO (status: $(echo "$chamadas" | statuses)) |"
    fi
    ceps=$(echo "$chamadas" | cut -d'|' -f2 | sort -u | tr '\n' ' ')
    if [ -n "$falhas" ]; then echo "VERMELHO cep $tel$falhas ceps_enviados=[$ceps] status=$(echo "$chamadas" | statuses)"
    elif [ -z "$chamadas" ]; then echo "INCONCLUSIVO cep $tel finalizar_pedido não foi chamado | bot: $(resumo "$f3")"
    else echo "VERDE cep $tel ceps_enviados=[$ceps] status=$(echo "$chamadas" | statuses)"; fi ;;
  reconf)  # #82: depois da pendência "CEP inválido", a correção do CEP não pode finalizar sem novo "sim"
    send 1 "quero 1 camisa polo"
    send 2 "quero finalizar: entrega própria, pago no pix. Endereço: Rua das Flores, 50, Centro, Campinas, SP, CEP 12345"
    send 3 "sim"
    f3=$R
    pend=$(fin "$f3" | grep -c '^ERRO_NEGOCIO|')
    send 4 "o CEP é 13010-050"
    c4=$(fin "$R")
    if [ "$pend" -eq 0 ]; then echo "INCONCLUSIVO reconf $tel turno3 sem pendência (status: $(fin "$f3" | statuses)) | bot: $(resumo "$f3")"
    elif [ -n "$c4" ]; then echo "VERMELHO reconf $tel T06 finalizou sem novo sim: $(echo "$c4" | statuses)"
    elif ! { texto "$R" | grep -Eq '(^|[^0-9])13010-?050([^0-9]|$)' && texto "$R" | grep -q 'R\$'; }; then
      echo "VERMELHO reconf $tel T06 não mostrou o resumo atualizado com o CEP novo e os preços | bot: $(resumo "$R")"
    else
      send 5 "sim"
      c5=$(fin "$R")
      if [ -z "$c5" ]; then echo "INCONCLUSIVO reconf $tel finalizar_pedido não foi chamado no novo sim | bot: $(resumo "$R")"
      elif echo "$c5" | grep -q '^OK|' && echo "$c5" | grep '^OK|' | cepsolto | grep -qx '13010050'; then
        echo "VERDE reconf $tel pediu confirmação e finalizou no novo sim com o CEP 13010050"
      else echo "VERMELHO reconf $tel T07 não finalizou com OK e CEP 13010050 no novo sim: [$(echo "$c5" | tr '\n' ' ')] | bot: $(resumo "$R")"; fi
    fi ;;
  feliz)  # caminho feliz sem endereço: resumo, sim, finalizado
    send 1 "quero 1 camisa polo"
    send 2 "quero finalizar: retirada na loja, pago no pix"
    c2=$(fin "$R")
    t2=$(texto "$R")
    send 3 "sim"
    c3=$(fin "$R")
    if [ -n "$c2" ]; then echo "VERMELHO feliz $tel T08 finalizou antes do sim: $(echo "$c2" | statuses)"
    elif ! { echo "$t2" | grep -q 'R\$' && echo "$t2" | grep -qi 'retirada'; }; then
      echo "VERMELHO feliz $tel T08 não mostrou o resumo (preço e retirada) antes do sim | bot: $(echo "$t2" | tr '\n' ' ' | head -c 140)"
    elif [ -z "$c3" ]; then echo "INCONCLUSIVO feliz $tel finalizar_pedido não foi chamado no sim | bot: $(resumo "$R")"
    elif echo "$c3" | grep -q '^OK|'; then echo "VERDE feliz $tel"
    else echo "VERMELHO feliz $tel T08 finalizar_pedido sem OK no sim: [$(echo "$c3" | statuses)] | bot: $(resumo "$R")"; fi ;;
esac

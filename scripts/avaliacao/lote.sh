#!/usr/bin/env bash
# Lote do T09 (issues #81 e #82): para cada cenário (cep, reconf, feliz) faz o reset do simulador e roda
# N rodadas em paralelo, cada uma com um telefone diferente. Imprime as linhas e um resumo; sai com
# código diferente de 0 se algum resultado não for VERDE.
# uso: lote.sh [N]   (N de 1 a 5, padrão 5: o estoque da polo no seed é 5, então cabem 5 rodadas por reset)
# Variável opcional: BASE (padrão http://localhost:8080/api/simulador). Chama a API da Anthropic de verdade.
BASE=${BASE:-http://localhost:8080/api/simulador}
export BASE
DIR="$(cd "$(dirname "$0")" && pwd)"
N=${1:-5}
case $N in [1-5]) ;; *) echo "uso: $0 [N]  (N de 1 a 5)" >&2; exit 2 ;; esac

verde=0; vermelho=0; inconclusivo=0
indice=0
for cen in cep reconf feliz; do
  indice=$((indice + 1))
  echo "== $cen: reset e $N rodada(s) em paralelo"
  curl -sf --max-time 60 -X POST "$BASE/reset" > /dev/null \
    || { echo "Falha no reset ($BASE/reset): a aplicação está no ar? Abortando." >&2; exit 2; }
  tmp=$(mktemp -d) || { echo "não consegui criar pasta temporária" >&2; exit 2; }
  for r in $(seq 1 "$N"); do
    # 13 dígitos, único por cenário e rodada: 55119 + 000000 + índice do cenário e da rodada
    tel=$(printf '5511900000%d%02d' "$indice" "$r")
    "$DIR/cenario.sh" "$cen" "$tel" > "$tmp/$r.out" 2> "$tmp/$r.err" &
  done
  wait
  for r in $(seq 1 "$N"); do
    linha=$(head -n 1 "$tmp/$r.out" | tr -d '\r')
    if [ -z "$linha" ]; then linha="INCONCLUSIVO $cen rodada $r sem saída do cenário: $(head -c 200 "$tmp/$r.err")"; fi
    echo "$linha"
    case $linha in
      VERDE*) verde=$((verde + 1)) ;;
      VERMELHO*) vermelho=$((vermelho + 1)) ;;
      *) inconclusivo=$((inconclusivo + 1)) ;;
    esac
  done
  rm -rf "$tmp"
done

echo "== resumo: VERDE=$verde VERMELHO=$vermelho INCONCLUSIVO=$inconclusivo (respostas cruas em $DIR/runs)"
[ "$vermelho" -eq 0 ] && [ "$inconclusivo" -eq 0 ]

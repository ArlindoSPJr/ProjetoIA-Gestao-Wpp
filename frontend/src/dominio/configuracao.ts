// O texto do campo "Limite de estoque baixo" como inteiro sem sinal; nulo se não é (o backend recusa com 400 e a mensagem
// dele aparece no campo, então a faixa de 0 a 9.999 só é conferida lá).
export function lerLimite(texto: string): number | null {
  const aparado = texto.trim()
  if (!/^\d+$/.test(aparado)) {
    return null
  }
  const numero = Number(aparado)
  return Number.isSafeInteger(numero) ? numero : null
}

// A frase que mostra, com o limite digitado, o que o catálogo vai considerar "Estoque baixo" (RN13).
export function explicarLimite(limite: number | null): string | null {
  if (limite === null) {
    return null
  }
  if (limite === 0) {
    return 'Com 0, o aviso de “Estoque baixo” fica desligado.'
  }
  const faixa = limite === 1 ? 'tem 1 unidade' : `tem de 1 a ${limite} unidades`
  return `Com ${limite}, um produto entra em “Estoque baixo” quando alguma variante ativa ${faixa}.`
}

// O texto de um campo de estoque como inteiro sem sinal; nulo se não é (vazio, decimal, letras). A faixa de 0 a 99.999 é
// conferida só no backend (400 com a mensagem no painel).
export function lerEstoque(texto: string): number | null {
  const aparado = texto.trim()
  if (!/^\d+$/.test(aparado)) {
    return null
  }
  const numero = Number(aparado)
  return Number.isSafeInteger(numero) ? numero : null
}

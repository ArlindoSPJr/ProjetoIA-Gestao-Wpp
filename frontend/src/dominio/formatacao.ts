import type {
  EnderecoPedido,
  MotivoChamado,
  StatusPedido,
  UltimaMensagem,
} from '../api/tipos'

const MINUTO = 60_000
const MINUTOS_POR_HORA = 60
const HORAS_POR_DIA = 24

const TEXTO_DO_MOTIVO: Record<MotivoChamado, string> = {
  PEDIDO_FINALIZADO: 'Pedido finalizado',
  CLIENTE_PEDIU: 'Cliente pediu atendente',
  FALHA_TECNICA: 'Falha técnica do bot',
}

const TEXTO_DO_STATUS_PEDIDO: Record<StatusPedido, string> = {
  AGUARDANDO_VALIDACAO: 'Aguardando validação',
  AGUARDANDO_PAGAMENTO: 'Aguardando pagamento',
  CONCLUIDO: 'Concluído',
  CANCELADO: 'Cancelado',
}

const FORMATO_MOEDA = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })

export function tempoRelativo(iso: string, agora: number): string {
  const minutos = Math.floor(Math.max(0, agora - Date.parse(iso)) / MINUTO)
  if (minutos < 1) return 'agora'
  if (minutos < MINUTOS_POR_HORA) return `há ${minutos} min`
  const horas = Math.floor(minutos / MINUTOS_POR_HORA)
  if (horas < HORAS_POR_DIA) return `há ${horas} h`
  return `há ${Math.floor(horas / HORAS_POR_DIA)} d`
}

export function iniciais(nome: string): string {
  const letras = nome
    .trim()
    .split(/\s+/)
    .slice(0, 2)
    .map((palavra) => palavra.charAt(0).toUpperCase())
    .join('')
  return letras || '?'
}

export function previaDaMensagem(mensagem: UltimaMensagem | null): string {
  if (!mensagem) return ''
  return mensagem.autor === 'BOT' ? `Bot: ${mensagem.texto}` : mensagem.texto
}

export function textoMotivo(motivo: MotivoChamado): string {
  return TEXTO_DO_MOTIVO[motivo]
}

export function formatarMoeda(valor: number): string {
  return FORMATO_MOEDA.format(valor)
}

export function textoStatusPedido(status: StatusPedido): string {
  return TEXTO_DO_STATUS_PEDIDO[status]
}

const doisDigitos = (n: number) => String(n).padStart(2, '0')

/** Data de criação do pedido no fuso de quem olha: "hoje 10:14" no mesmo dia, senão "16/12 18:02". */
export function dataDoPedido(iso: string, agora: number): string {
  const data = new Date(iso)
  const hora = `${doisDigitos(data.getHours())}:${doisDigitos(data.getMinutes())}`
  if (data.toDateString() === new Date(agora).toDateString()) {
    return `hoje ${hora}`
  }
  return `${doisDigitos(data.getDate())}/${doisDigitos(data.getMonth() + 1)} ${hora}`
}

/** "Rua das Flores, 120 – Apto 4, Centro, Belo Horizonte/MG, CEP 30130-010" (complemento só se houver). */
export function formatarEndereco(endereco: EnderecoPedido): string {
  const complemento = endereco.complemento === null ? '' : ` – ${endereco.complemento}`
  const cep = endereco.cep.replace(/^(\d{5})(\d{3})$/, '$1-$2')
  return `${endereco.logradouro}, ${endereco.numero}${complemento}, ${endereco.bairro}, ${endereco.cidade}/${endereco.uf}, CEP ${cep}`
}

// Formato pt-BR: vírgula decimal e ponto só como milhar, em grupos de 3 ("1.500", "99.999,99"); sinal opcional.
// Ponto isolado ("15.5") é ambíguo e fica de fora, assim como notação científica.
const FRETE_DIGITADO = /^-?(\d{1,3}(\.\d{3})+|\d+)(,\d+)?$/

/**
 * O frete digitado em pt-BR como número; vazio ou fora desse formato vira `null`.
 * Não valida a faixa nem as casas: quem recusa frete inválido é o backend (400).
 */
export function parsearFrete(texto: string): number | null {
  const limpo = texto.trim()
  return FRETE_DIGITADO.test(limpo) ? Number(limpo.replaceAll('.', '').replace(',', '.')) : null
}

/** Preço de um produto com mais de uma variante: "R$ 89,90 – R$ 99,90"; um valor só se são iguais; "—" sem preço. */
export function formatarFaixaDePreco(minimo: number | null, maximo: number | null): string {
  if (minimo === null || maximo === null) {
    return '—'
  }
  return minimo === maximo ? formatarMoeda(minimo) : `${formatarMoeda(minimo)} – ${formatarMoeda(maximo)}`
}

/** Rodapé da paginação ("11–20 de 37"); página sem itens (vazia ou além do fim) não tem intervalo. */
export function textoDoRodape(pagina: number, naPagina: number, total: number, tamanhoDaPagina: number): string {
  if (naPagina === 0) {
    return `0 de ${total}`
  }
  const inicio = pagina * tamanhoDaPagina + 1
  return `${inicio}–${inicio + naPagina - 1} de ${total}`
}

import type {
  CarrinhoDoCliente,
  MotivoChamado,
  PedidoResumo,
  UltimaMensagem,
} from '../api/tipos'

const MINUTO = 60_000
const MINUTOS_POR_HORA = 60
const HORAS_POR_DIA = 24

const moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })

const TEXTO_DO_MOTIVO: Record<MotivoChamado, string> = {
  PEDIDO_FINALIZADO: 'Pedido finalizado',
  CLIENTE_PEDIU: 'Cliente pediu atendente',
  FALHA_TECNICA: 'Falha técnica do bot',
}

export function tempoRelativo(iso: string, agora: number): string {
  const minutos = Math.floor(Math.max(0, agora - Date.parse(iso)) / MINUTO)
  if (minutos < 1) return 'agora'
  if (minutos < MINUTOS_POR_HORA) return `há ${minutos} min`
  const horas = Math.floor(minutos / MINUTOS_POR_HORA)
  if (horas < HORAS_POR_DIA) return `há ${horas} h`
  return `há ${Math.floor(horas / HORAS_POR_DIA)} d`
}

export function formatarMoeda(valor: number): string {
  return moeda.format(valor).replaceAll('\u00a0', ' ')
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

export function resumoCarrinho(carrinho?: CarrinhoDoCliente): string {
  if (!carrinho || carrinho.quantidadeItens === 0) return 'carrinho vazio'
  const itens = carrinho.quantidadeItens === 1 ? '1 item' : `${carrinho.quantidadeItens} itens`
  return `${itens} · ${formatarMoeda(carrinho.total)}`
}

export function previaDaMensagem(mensagem: UltimaMensagem | null): string {
  if (!mensagem) return ''
  return mensagem.autor === 'BOT' ? `Bot: ${mensagem.texto}` : mensagem.texto
}

export function textoMotivo(motivo: MotivoChamado): string {
  return TEXTO_DO_MOTIVO[motivo]
}

export function seloDoPedido(pedido: PedidoResumo): {
  estado: 'espera' | 'ok' | 'neutro'
  label: string
} {
  const label = `PEDIDO #${pedido.numero} · ${pedido.status}`
  if (pedido.status === 'CONCLUIDO') return { estado: 'ok', label }
  if (pedido.status === 'CANCELADO') return { estado: 'neutro', label }
  return { estado: 'espera', label }
}

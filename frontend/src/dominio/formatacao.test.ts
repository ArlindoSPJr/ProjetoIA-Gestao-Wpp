import { describe, expect, it } from 'vitest'
import type {
  CarrinhoDoCliente,
  MotivoChamado,
  PedidoResumo,
  StatusPedido,
  UltimaMensagem,
} from '../api/tipos'
import {
  formatarMoeda,
  iniciais,
  previaDaMensagem,
  resumoCarrinho,
  seloDoPedido,
  tempoRelativo,
  textoMotivo,
} from './formatacao'

const SEGUNDO = 1000
const MINUTO = 60 * SEGUNDO
const HORA = 60 * MINUTO
const AGORA = Date.parse('2026-12-15T12:00:00.000Z')
const iso = (atrasoMs: number) => new Date(AGORA - atrasoMs).toISOString()

describe('tempoRelativo', () => {
  it.each([
    ['30 s', 30 * SEGUNDO, 'agora'],
    ['1 min', MINUTO, 'há 1 min'],
    ['59 min', 59 * MINUTO, 'há 59 min'],
    ['60 min', 60 * MINUTO, 'há 1 h'],
    ['23 h', 23 * HORA, 'há 23 h'],
    ['24 h', 24 * HORA, 'há 1 d'],
    ['48 h', 48 * HORA, 'há 2 d'],
  ])('deveEscolherAFaixa_quandoTempoNoLimite (%s)', (_nome, atraso, esperado) => {
    expect(tempoRelativo(iso(atraso), AGORA)).toBe(esperado)
  })

  it('deveRetornarAgora_quandoDataNoFuturo', () => {
    expect(tempoRelativo(iso(-10 * MINUTO), AGORA)).toBe('agora')
  })
})

describe('formatarMoeda', () => {
  it('deveFormatarMoedaComEspacoComum_quandoTotalEDecimal', () => {
    expect(formatarMoeda(179.7)).toBe('R$ 179,70')
  })
})

describe('iniciais', () => {
  it.each([
    ['Mariana Souza', 'MS'],
    ['Pedro', 'P'],
    ['Ana Beatriz Costa', 'AB'],
    ['   ', '?'],
    ['  carlos   eduardo ', 'CE'],
  ])('deveGerarIniciais_quandoNomeComUmDoisOuTresNomes (%j)', (nome, esperado) => {
    expect(iniciais(nome)).toBe(esperado)
  })
})

function carrinho(quantidadeItens: number, total: number): CarrinhoDoCliente {
  return { clienteId: 'c1', quantidadeItens, total, itens: [] }
}

describe('resumoCarrinho', () => {
  it.each([
    ['sem carrinho', undefined, 'carrinho vazio'],
    ['zero itens', carrinho(0, 0), 'carrinho vazio'],
    ['um item', carrinho(1, 129.9), '1 item · R$ 129,90'],
    ['três itens', carrinho(3, 179.7), '3 itens · R$ 179,70'],
  ])('deveResumirCarrinho_quandoVazioUmOuVariosItens (%s)', (_nome, entrada, esperado) => {
    expect(resumoCarrinho(entrada)).toBe(esperado)
  })
})

describe('previaDaMensagem', () => {
  const mensagem = (autor: UltimaMensagem['autor']): UltimaMensagem => ({
    texto: 'Temos a Camiseta',
    autor,
    criadoEm: iso(0),
  })

  it('devePrefixarBot_quandoAutorEBot', () => {
    expect(previaDaMensagem(mensagem('BOT'))).toBe('Bot: Temos a Camiseta')
  })

  it('deveManterTexto_quandoAutorECliente', () => {
    expect(previaDaMensagem(mensagem('CLIENTE'))).toBe('Temos a Camiseta')
  })

  it('deveRetornarVazio_quandoNaoHaMensagem', () => {
    expect(previaDaMensagem(null)).toBe('')
  })
})

describe('textoMotivo', () => {
  it('deveTraduzirMotivos_quandoCadaMotivo', () => {
    const motivos: MotivoChamado[] = ['PEDIDO_FINALIZADO', 'CLIENTE_PEDIU', 'FALHA_TECNICA']
    expect(motivos.map(textoMotivo)).toEqual([
      'Pedido finalizado',
      'Cliente pediu atendente',
      'Falha técnica do bot',
    ])
  })
})

describe('seloDoPedido', () => {
  const pedido = (status: StatusPedido): PedidoResumo => ({
    id: 'p1',
    numero: 1042,
    status,
    formaEntrega: 'Retirada',
    formaPagamento: 'Pix',
  })

  it.each([
    ['AGUARDANDO_VALIDACAO', 'espera'],
    ['AGUARDANDO_PAGAMENTO', 'espera'],
    ['CONCLUIDO', 'ok'],
    ['CANCELADO', 'neutro'],
  ] as const)('deveMontarSelo_quandoCadaStatusDoPedido (%s)', (status, estado) => {
    expect(seloDoPedido(pedido(status))).toEqual({
      estado,
      label: `PEDIDO #1042 · ${status}`,
    })
  })
})

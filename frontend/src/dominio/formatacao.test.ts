import { describe, expect, it } from 'vitest'
import type {
  MotivoChamado,
  StatusPedido,
  UltimaMensagem,
} from '../api/tipos'
import {
  dataDoPedido,
  formatarEndereco,
  formatarFaixaDePreco,
  formatarMoeda,
  iniciais,
  parsearFrete,
  previaDaMensagem,
  tempoRelativo,
  textoDoRodape,
  textoMotivo,
  textoStatusPedido,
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

describe('formatarMoeda', () => {
  it('deveFormatarMoedaEmReais_quandoValorNumerico', () => {
    expect(formatarMoeda(59.9)).toMatch(/R\$\s59,90/)
  })
})

describe('textoStatusPedido', () => {
  it.each<[StatusPedido, string]>([
    ['AGUARDANDO_VALIDACAO', 'Aguardando validação'],
    ['AGUARDANDO_PAGAMENTO', 'Aguardando pagamento'],
    ['CONCLUIDO', 'Concluído'],
    ['CANCELADO', 'Cancelado'],
  ])('deveTraduzirStatusDoPedido_quandoStatusConhecido (%s)', (status, esperado) => {
    expect(textoStatusPedido(status)).toBe(esperado)
  })
})

describe('dataDoPedido', () => {
  // datas locais: o texto é no fuso de quem olha o painel
  const agora = new Date(2026, 11, 17, 15, 0).getTime()
  const emLocal = (mes: number, dia: number, hora: number, minuto: number) =>
    new Date(2026, mes, dia, hora, minuto).toISOString()

  it('deveMostrarHojeComHora_quandoCriadoNoMesmoDia', () => {
    expect(dataDoPedido(emLocal(11, 17, 10, 14), agora)).toBe('hoje 10:14')
  })

  it('deveMostrarDiaMesEHora_quandoCriadoEmOutroDia', () => {
    expect(dataDoPedido(emLocal(11, 16, 18, 2), agora)).toBe('16/12 18:02')
  })
})

describe('formatarEndereco', () => {
  const endereco = {
    cep: '30130010',
    logradouro: 'Rua das Flores',
    numero: '120',
    complemento: 'Apto 4',
    bairro: 'Centro',
    cidade: 'Belo Horizonte',
    uf: 'MG',
  }

  it('deveIncluirComplementoECepComHifen_quandoHaComplemento', () => {
    expect(formatarEndereco(endereco)).toBe(
      'Rua das Flores, 120 – Apto 4, Centro, Belo Horizonte/MG, CEP 30130-010',
    )
  })

  it('deveOmitirComplemento_quandoNulo', () => {
    expect(formatarEndereco({ ...endereco, complemento: null })).toBe(
      'Rua das Flores, 120, Centro, Belo Horizonte/MG, CEP 30130-010',
    )
  })
})

describe('parsearFrete', () => {
  it.each([
    ['15', 15],
    ['15,50', 15.5],
    ['15,5', 15.5],
    ['1.500', 1500],
    ['10.000', 10000],
    ['99.999,99', 99999.99],
    ['1.000.000', 1000000],
    [' 0 ', 0],
    ['-1', -1],
  ])('deveConverterONumero_quandoTexto%sEhPrecoPtBr', (texto, esperado) => {
    expect(parsearFrete(texto)).toBe(esperado)
  })

  it.each([[''], ['abc'], ['1e3'], ['15.5'], ['1.50'], ['1.5000'], ['1.500.00'], ['1,5,5']])(
    'deveDevolverNulo_quandoTexto%sNaoEhPrecoPtBr',
    (texto) => {
      expect(parsearFrete(texto)).toBeNull()
    },
  )
})

describe('formatarFaixaDePreco', () => {
  it('deveMostrarTracoEmDash_quandoSemPreco', () => {
    expect(formatarFaixaDePreco(null, null)).toBe('—')
  })

  it('deveMostrarUmValor_quandoMinimoEMaximoIguais', () => {
    expect(formatarFaixaDePreco(49.9, 49.9)).toMatch(/^R\$\s49,90$/)
  })

  it('deveMostrarAFaixa_quandoPrecosDiferentes', () => {
    expect(formatarFaixaDePreco(89.9, 99.9)).toMatch(/^R\$\s89,90 – R\$\s99,90$/)
  })
})

describe('textoDoRodape', () => {
  it('deveMostrarOIntervaloDaPagina_quandoHaItens', () => {
    expect(textoDoRodape(1, 10, 37, 10)).toBe('11–20 de 37')
    expect(textoDoRodape(3, 7, 37, 10)).toBe('31–37 de 37')
  })

  it('deveMostrarZero_quandoPaginaVazia', () => {
    expect(textoDoRodape(0, 0, 0, 10)).toBe('0 de 0')
    expect(textoDoRodape(5, 0, 37, 10)).toBe('0 de 37')
  })
})

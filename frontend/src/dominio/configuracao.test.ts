import { describe, expect, it } from 'vitest'
import { explicarLimite, lerLimite } from './configuracao'

describe('lerLimite', () => {
  it.each([
    ['5', 5],
    ['0', 0],
    [' 7 ', 7],
    ['007', 7],
  ])('deveLerOInteiro_quandoTextoTemSoDigitos(%j)', (texto, esperado) => {
    expect(lerLimite(texto)).toBe(esperado)
  })

  it.each([[''], ['   '], ['abc'], ['-1'], ['3.5'], ['3,5'], ['1e3'], ['9'.repeat(400)]])(
    'deveDevolverNulo_quandoTextoNaoEInteiroSemSinal(%j)',
    (texto) => {
      expect(lerLimite(texto)).toBeNull()
    },
  )
})

describe('explicarLimite', () => {
  it('deveExplicarAFaixa_quandoLimiteMaiorQueUm', () => {
    expect(explicarLimite(3)).toBe(
      'Com 3, um produto entra em “Estoque baixo” quando alguma variante ativa tem de 1 a 3 unidades.',
    )
  })

  it('deveUsarOSingular_quandoLimiteUm', () => {
    expect(explicarLimite(1)).toBe(
      'Com 1, um produto entra em “Estoque baixo” quando alguma variante ativa tem 1 unidade.',
    )
  })

  it('deveDizerQueOAvisoEstaDesligado_quandoLimiteZero', () => {
    expect(explicarLimite(0)).toBe('Com 0, o aviso de “Estoque baixo” fica desligado.')
  })

  it('deveNaoExplicar_quandoLimiteInvalido', () => {
    expect(explicarLimite(null)).toBeNull()
  })
})

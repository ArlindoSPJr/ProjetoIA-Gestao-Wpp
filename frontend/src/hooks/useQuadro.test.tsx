import { act, renderHook, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { conversa, fakeFetch, quadro } from '../../test/fakes'
import type { Rota } from '../../test/fakes'
import { useQuadro } from './useQuadro'

describe('useQuadro', () => {
  it('deveTrazerSoAsConversas_quandoConversaTemPedidoId', async () => {
    const comPedido = conversa({ conversaId: 'c1', clienteId: 'cli-1', pedidoId: 'ped-1' })
    const semPedido = conversa({ conversaId: 'c2', clienteId: 'cli-2', pedidoId: null })
    const corpo = quadro({ aguardandoHumano: [comPedido], humano: [semPedido] })
    const { chamadas } = fakeFetch({ 'GET /api/conversas': { corpo } })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    expect(result.current.quadro).toEqual(corpo)
    expect(result.current.erro).toBe(false)
    // pedido e carrinho só vêm no detalhe (#93): o quadro faz uma chamada só
    expect(chamadas).toEqual(['/api/conversas'])
  })

  it('deveMostrarErroEManterQuadro_quandoRecargaFalha', async () => {
    let falhar = false
    fakeFetch({
      'GET /api/conversas': () =>
        falhar ? { status: 500 } : { corpo: quadro({ humano: [conversa({ estado: 'HUMANO' })] }) },
    })
    const { result } = renderHook(() => useQuadro())
    await waitFor(() => expect(result.current.quadro).not.toBeNull())
    const anterior = result.current.quadro
    falhar = true

    await act(() => result.current.recarregar())

    expect(result.current.erro).toBe(true)
    expect(result.current.quadro).toBe(anterior)
  })

  it('deveLimparErro_quandoRecargaSeguinteDaCerto', async () => {
    let falhar = true
    fakeFetch({
      'GET /api/conversas': () => (falhar ? { status: 500 } : { corpo: quadro() }),
    })
    const { result } = renderHook(() => useQuadro())
    await waitFor(() => expect(result.current.erro).toBe(true))
    falhar = false

    await act(() => result.current.recarregar())

    expect(result.current.erro).toBe(false)
    expect(result.current.quadro).not.toBeNull()
  })

  it('deveMostrarErro_quandoConversasRejeita', async () => {
    fakeFetch({ 'GET /api/conversas': { erro: new Error('rede fora') } })

    const { result } = renderHook(() => useQuadro())

    await waitFor(() => expect(result.current.erro).toBe(true))
    expect(result.current.quadro).toBeNull()
  })

  it('deveFazerSoUmaCargaDepois_quandoVariosPedidosChegamDuranteUmaCarga', async () => {
    let liberar: () => void = () => {}
    const { chamadas } = fakeFetch({
      'GET /api/conversas': () =>
        chamadas.length === 1
          ? new Promise<Rota>((resolver) => {
              liberar = () => resolver({ corpo: quadro() })
            })
          : { corpo: quadro() },
    })
    const { result } = renderHook(() => useQuadro())
    expect(chamadas).toHaveLength(1)

    let ultimo: Promise<void> = Promise.resolve()
    act(() => {
      void result.current.recarregar()
      void result.current.recarregar()
      ultimo = result.current.recarregar()
    })
    expect(chamadas).toHaveLength(1)
    await act(async () => {
      liberar()
      await ultimo
    })

    expect(chamadas).toEqual(['/api/conversas', '/api/conversas'])
  })

  it('deveMostrarOQuadroDaCargaPendente_quandoAPrimeiraCargaTrazDadoAntigo', async () => {
    const antigo = quadro({ bot: [conversa({ conversaId: 'antiga', clienteId: 'a' })] })
    const novo = quadro({ bot: [conversa({ conversaId: 'nova', clienteId: 'n' })] })
    let liberar: () => void = () => {}
    const { chamadas } = fakeFetch({
      'GET /api/conversas': () =>
        chamadas.length === 1
          ? new Promise<Rota>((resolver) => {
              liberar = () => resolver({ corpo: antigo })
            })
          : { corpo: novo },
    })
    const { result } = renderHook(() => useQuadro())
    let pendente: Promise<void> = Promise.resolve()
    act(() => {
      pendente = result.current.recarregar()
    })

    await act(async () => {
      liberar()
      await pendente
    })

    expect(result.current.quadro?.bot[0].conversaId).toBe('nova')
  })

  describe('assumirLocal', () => {
    const c1 = conversa({ conversaId: 'c1', clienteId: 'cli-1' })
    const c2 = conversa({ conversaId: 'c2', clienteId: 'cli-2' })
    const h1 = conversa({ conversaId: 'h1', clienteId: 'cli-h', estado: 'HUMANO' })
    const doServidor = quadro({ aguardandoHumano: [c1, c2], humano: [h1] })

    async function montarComQuadro(respostas: Array<ReturnType<typeof quadro>> = [doServidor]) {
      let chamada = 0
      fakeFetch({
        'GET /api/conversas': () => ({ corpo: respostas[Math.min(chamada++, respostas.length - 1)] }),
      })
      const hook = renderHook(() => useQuadro())
      await waitFor(() => expect(hook.result.current.quadro).not.toBeNull())
      return hook
    }

    it('deveMoverCardParaOTopoDeHumano_quandoAssumirLocal', async () => {
      const { result } = await montarComQuadro()

      act(() => result.current.assumirLocal('c1'))

      expect(result.current.quadro?.aguardandoHumano).toEqual([c2])
      expect(result.current.quadro?.humano).toEqual([{ ...c1, estado: 'HUMANO' }, h1])
      expect(result.current.quadro?.bot).toEqual([])
    })

    it('deveVoltarOCardParaAColunaOriginal_quandoDesfazerAssumir', async () => {
      const { result } = await montarComQuadro()
      act(() => result.current.assumirLocal('c1'))

      act(() => result.current.desfazerAssumir('c1'))

      expect(result.current.quadro).toEqual(doServidor)
    })

    it('deveManterAsDuasConversasEmHumano_quandoSegundaAssumidaAntesDoServidorConfirmarAPrimeira', async () => {
      const { result } = await montarComQuadro()

      act(() => result.current.assumirLocal('c1'))
      act(() => result.current.assumirLocal('c2'))
      expect(result.current.quadro?.aguardandoHumano).toEqual([])
      expect(result.current.quadro?.humano.map((c) => c.conversaId)).toEqual(['c2', 'c1', 'h1'])

      act(() => result.current.desfazerAssumir('c2'))
      expect(result.current.quadro?.aguardandoHumano.map((c) => c.conversaId)).toEqual(['c2'])
      expect(result.current.quadro?.humano.map((c) => c.conversaId)).toEqual(['c1', 'h1'])
    })

    it('deveNaoMudarOQuadro_quandoAssumirLocalDeConversaForaDeAguardando', async () => {
      const { result } = await montarComQuadro()

      act(() => result.current.assumirLocal('h1'))

      expect(result.current.quadro).toEqual(doServidor)
    })

    it('deveManterOCardEmHumano_quandoCargaAntigaAindaTrazAConversaAguardando', async () => {
      const { result } = await montarComQuadro()
      act(() => result.current.assumirLocal('c1'))

      await act(() => result.current.recarregar())

      expect(result.current.quadro?.humano.map((c) => c.conversaId)).toEqual(['c1', 'h1'])
      expect(result.current.quadro?.aguardandoHumano.map((c) => c.conversaId)).toEqual(['c2'])
    })

    it('deveUsarOQuadroDoServidor_quandoCargaJaTrazAConversaEmHumano', async () => {
      const assumido = quadro({ aguardandoHumano: [c2], humano: [{ ...c1, estado: 'HUMANO' }, h1] })
      const { result } = await montarComQuadro([doServidor, assumido, doServidor])
      act(() => result.current.assumirLocal('c1'))

      await act(() => result.current.recarregar())
      expect(result.current.quadro).toEqual(assumido)

      // a mudança local foi solta: se a conversa voltar a aguardar no servidor, o quadro mostra isso
      await act(() => result.current.recarregar())
      expect(result.current.quadro).toEqual(doServidor)
    })
  })
})

import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { carrinhoResposta, detalheDaConversa, pedidoResposta } from '../../test/fakes'
import type { Detalhe } from '../hooks/useDetalhe'
import { PainelLateral } from './PainelLateral'

const AGORA = Date.parse('2026-12-15T12:00:00Z')

function detalhePedido(conversa = detalheDaConversa()): Detalhe {
  return { conversa, complemento: { tipo: 'pedido', pedido: pedidoResposta() } }
}

function detalheCarrinho(
  carrinho = carrinhoResposta(),
  conversa = detalheDaConversa(),
): Detalhe {
  return { conversa, complemento: { tipo: 'carrinho', carrinho } }
}

function painel(
  detalhe: Detalhe | null,
  aviso: string | null = null,
  aoAssumir = () => {},
  { selecionada = detalhe !== null, carregando = false, aoFechar = () => {} } = {},
) {
  return (
    <PainelLateral
      detalhe={detalhe}
      selecionada={selecionada}
      carregando={carregando}
      agora={AGORA}
      aviso={aviso}
      aoAssumir={aoAssumir}
      aoFechar={aoFechar}
    />
  )
}

describe('PainelLateral', () => {
  it('deveMostrarPedidoSemCarrinho_quandoComplementoEPedido', () => {
    render(painel(detalhePedido()))

    expect(screen.getByText('Pedido #42')).toBeInTheDocument()
    expect(screen.getByText('Aguardando validação')).toBeInTheDocument()
    expect(screen.getByText('Entrega: Entrega em casa')).toBeInTheDocument()
    expect(screen.getByText('Pagamento: Pix')).toBeInTheDocument()
    expect(screen.queryByText('Carrinho')).not.toBeInTheDocument()
  })

  it('deveMostrarItensETotal_quandoComplementoECarrinhoComItens', () => {
    render(painel(detalheCarrinho()))

    expect(screen.getByText('Carrinho')).toBeInTheDocument()
    expect(screen.getByText('Camiseta Polo Azul M')).toBeInTheDocument()
    expect(screen.getByText(/2×/)).toBeInTheDocument()
    expect(screen.getByText(/119,80/)).toBeInTheDocument()
    expect(screen.getByText(/159,70/)).toBeInTheDocument()
    expect(screen.queryByText(/Pedido #/)).not.toBeInTheDocument()
    expect(screen.queryByText('Carrinho vazio')).not.toBeInTheDocument()
  })

  it('deveMostrarCarrinhoVazio_quandoCarrinhoSemItens', () => {
    render(painel(detalheCarrinho(carrinhoResposta({ quantidadeItens: 0, total: 0, itens: [] }))))

    expect(screen.getByText('Carrinho vazio')).toBeInTheDocument()
  })

  it('deveMostrarChamadoHaXEMotivosTraduzidos_quandoConversaTemChamado', () => {
    const conversa = detalheDaConversa({
      motivos: ['PEDIDO_FINALIZADO', 'CLIENTE_PEDIU'],
      chamadoCriadoEm: '2026-12-15T11:56:00Z',
    })
    render(painel(detalheCarrinho(carrinhoResposta(), conversa)))

    expect(screen.getByText('Chamado há 4 min')).toBeInTheDocument()
    expect(screen.getByText('Pedido finalizado')).toBeInTheDocument()
    expect(screen.getByText('Cliente pediu atendente')).toBeInTheDocument()
    expect(screen.getByText('Última mensagem do cliente')).toBeInTheDocument()
    expect(screen.getByText('Quero falar com um atendente')).toBeInTheDocument()
  })

  it('deveOmitirChamadoEMensagemDoCliente_quandoConversaBotSemChamado', () => {
    const conversa = detalheDaConversa({
      estado: 'BOT',
      motivos: [],
      chamadoCriadoEm: null,
      ultimaMensagemDoCliente: null,
    })
    render(painel(detalheCarrinho(carrinhoResposta(), conversa)))

    expect(screen.queryByText(/Chamado/)).not.toBeInTheDocument()
    expect(screen.queryByText('Última mensagem do cliente')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Detalhe da conversa')).toBeInTheDocument()
  })

  it('deveMostrarBotaoAssumir_quandoEstadoAguardandoHumano', async () => {
    const aoAssumir = vi.fn()
    render(painel(detalhePedido(), null, aoAssumir))

    await userEvent.click(screen.getByRole('button', { name: 'Assumir atendimento' }))

    expect(aoAssumir).toHaveBeenCalledTimes(1)
  })

  it('deveEsconderBotaoAssumir_quandoEstadoHumano', () => {
    render(painel(detalhePedido(detalheDaConversa({ estado: 'HUMANO' }))))

    expect(screen.queryByRole('button', { name: 'Assumir atendimento' })).not.toBeInTheDocument()
  })

  it('deveMostrarAviso_quandoAvisoInformado', () => {
    render(painel(detalhePedido(), 'Esta conversa não está aguardando atendente'))

    expect(screen.getByRole('alert')).toHaveTextContent('Esta conversa não está aguardando atendente')
  })

  it('deveNaoMostrarAviso_quandoAvisoNulo', () => {
    render(painel(detalhePedido()))

    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('deveMostrarEstadoVazioSemBotoes_quandoSemDetalheENaoCarregando', () => {
    render(painel(null))

    expect(screen.getByLabelText('Detalhe da conversa')).toBeInTheDocument()
    expect(screen.getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })

  it('deveMostrarCarregando_quandoSemDetalheECarregando', () => {
    render(painel(null, null, () => {}, { selecionada: true, carregando: true }))

    expect(screen.getByText('Carregando…')).toBeInTheDocument()
    expect(screen.queryByText('Selecione um atendimento para ver os detalhes')).not.toBeInTheDocument()
  })

  it('deveChamarAoFechar_quandoClicaNoBotaoFechar', async () => {
    const aoFechar = vi.fn()
    render(painel(detalhePedido(), null, () => {}, { aoFechar }))

    await userEvent.click(screen.getByRole('button', { name: 'Fechar' }))

    expect(aoFechar).toHaveBeenCalledTimes(1)
  })

  it('deveManterBotaoFecharEMensagemDeFalha_quandoSelecionadaSemDetalheENaoCarregando', async () => {
    const aoFechar = vi.fn()
    render(painel(null, null, () => {}, { selecionada: true, aoFechar }))

    expect(screen.getByText('Não foi possível carregar os atendimentos.')).toBeInTheDocument()
    expect(screen.queryByText('Selecione um atendimento para ver os detalhes')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Fechar' }))
    expect(aoFechar).toHaveBeenCalledTimes(1)
  })

  it('deveMostrarBotaoFechar_quandoCarregando', () => {
    render(painel(null, null, () => {}, { selecionada: true, carregando: true }))

    expect(screen.getByRole('button', { name: 'Fechar' })).toBeInTheDocument()
  })
})

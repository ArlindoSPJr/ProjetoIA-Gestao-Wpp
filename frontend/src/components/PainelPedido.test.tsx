import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { pedidoResposta } from '../../test/fakes'
import type { PedidoResposta } from '../api/tipos'
import { PainelPedido } from './PainelPedido'

const AGORA = Date.parse('2026-12-15T12:00:00Z')
const NOME = 'Detalhe do pedido'

function renderizar(pedido: PedidoResposta | null, extras: { erro?: boolean; selecionado?: boolean } = {}) {
  const aoFechar = vi.fn()
  render(
    <PainelPedido
      selecionado={extras.selecionado ?? true}
      pedido={{ dados: pedido, erro: extras.erro ?? false }}
      agora={AGORA}
      aoFechar={aoFechar}
    />,
  )
  return { painel: screen.getByRole('complementary', { name: NOME }), aoFechar }
}

describe('PainelPedido', () => {
  it('deveMostrarOConvite_quandoNadaSelecionado', () => {
    const { painel } = renderizar(null, { selecionado: false })

    expect(within(painel).getByText('Selecione um pedido para ver os detalhes')).toBeInTheDocument()
    expect(within(painel).queryByRole('button', { name: 'Fechar' })).not.toBeInTheDocument()
  })

  it('deveMostrarOPedidoCompletoDaEntrega_quandoDetalheCarregado', () => {
    const { painel } = renderizar(
      pedidoResposta({ status: 'AGUARDANDO_VALIDACAO', criadoEm: '2026-12-15T11:55:00Z' }),
    )

    expect(within(painel).getByText('Pedido #42')).toBeInTheDocument()
    expect(within(painel).getByText(/^Mariana Souza · (hoje|\d\d\/\d\d) \d\d:\d\d$/)).toBeInTheDocument()
    expect(within(painel).getByText('Aguardando validação')).toBeInTheDocument()
    expect(within(painel).getByText('finalizado há 5 min')).toBeInTheDocument()
    expect(within(painel).getByText('Entrega em casa')).toBeInTheDocument()
    expect(within(painel).getByText('Pix')).toBeInTheDocument()
    expect(
      within(painel).getByText('Rua das Flores, 120 – Apto 4, Centro, Belo Horizonte/MG, CEP 30130-010'),
    ).toBeInTheDocument()
    expect(within(painel).getByText('Camiseta Polo Azul M')).toBeInTheDocument()
    expect(within(painel).getByText(/2 × R\$\s59,90/)).toBeInTheDocument()
    expect(within(painel).getByText('Boné Preto')).toBeInTheDocument()
    expect(within(painel).getByText('Frete').nextSibling).toHaveTextContent('A definir')
    expect(within(painel).getByText('Total').nextSibling).toHaveTextContent(/R\$\s159,70/)
    expect(within(painel).queryByRole('button', { name: /Cancelar|Validar|Concluir/ })).not.toBeInTheDocument()
  })

  it('deveMostrarFreteGravado_quandoPedidoValidado', () => {
    const { painel } = renderizar(
      pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO', frete: 15, total: 174.7 }),
    )

    expect(within(painel).getByText('Frete').nextSibling).toHaveTextContent(/R\$\s15,00/)
    expect(within(painel).getByText('Total').nextSibling).toHaveTextContent(/R\$\s174,70/)
  })

  it('deveOmitirEnderecoEFrete_quandoRetirada', () => {
    const { painel } = renderizar(
      pedidoResposta({ formaEntrega: 'Retirada na loja', exigeEndereco: false, endereco: null }),
    )

    expect(within(painel).queryByText('Endereço')).not.toBeInTheDocument()
    expect(within(painel).queryByText('Frete')).not.toBeInTheDocument()
    expect(within(painel).getByText('Total')).toBeInTheDocument()
  })

  it('deveMostrarCarregando_quandoDetalheAindaNaoChegou', () => {
    const { painel } = renderizar(null)

    expect(within(painel).getByText('Carregando…')).toBeInTheDocument()
    expect(within(painel).getByRole('button', { name: 'Fechar' })).toBeInTheDocument()
  })

  it('deveMostrarFalhaDeCarga_quandoDetalheFalhou', () => {
    const { painel } = renderizar(null, { erro: true })

    expect(within(painel).getByText('Não foi possível carregar os pedidos.')).toBeInTheDocument()
  })

  it('deveChamarAoFechar_quandoClicarNoX', async () => {
    const { painel, aoFechar } = renderizar(pedidoResposta())

    await userEvent.click(within(painel).getByRole('button', { name: 'Fechar' }))

    expect(aoFechar).toHaveBeenCalledTimes(1)
  })
})

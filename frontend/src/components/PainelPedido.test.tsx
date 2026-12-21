import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { pedidoResposta } from '../../test/fakes'
import type { PedidoResposta } from '../api/tipos'
import { PainelPedido } from './PainelPedido'

const AGORA = Date.parse('2026-12-15T12:00:00Z')
const NOME = 'Detalhe do pedido'

type Extras = {
  erro?: boolean
  selecionado?: boolean
  emAndamento?: boolean
  aviso?: string | null
  erroFrete?: string | null
}

function renderizar(pedido: PedidoResposta | null, extras: Extras = {}) {
  const aoFechar = vi.fn()
  const executar = vi.fn()
  const acao = {
    executar,
    emAndamento: extras.emAndamento ?? false,
    aviso: extras.aviso ?? null,
    erroFrete: extras.erroFrete ?? null,
  }
  render(
    <PainelPedido
      selecionado={extras.selecionado ?? true}
      pedido={{ dados: pedido, erro: extras.erro ?? false }}
      agora={AGORA}
      acao={acao}
      aoFechar={aoFechar}
    />,
  )
  return { painel: screen.getByRole('complementary', { name: NOME }), aoFechar, executar }
}

const botoes = (painel: HTMLElement) =>
  within(painel)
    .queryAllByRole('button')
    .map((b) => b.textContent)
    .filter((texto) => texto !== '×')

describe('PainelPedido', () => {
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
    expect(within(painel).getByText(/^R\$\s119,80$/)).toBeInTheDocument()
    expect(within(painel).getByText(/^R\$\s39,90$/)).toBeInTheDocument()
    expect(within(painel).getByText('Boné Preto')).toBeInTheDocument()
    expect(within(painel).getByText('Frete').nextSibling).toHaveTextContent('A definir')
    expect(within(painel).getByText('Total').nextSibling).toHaveTextContent(/R\$\s159,70/)
  })

  it('deveSelarSoOItemForaDeVenda_quandoPedidoTemItemIndisponivel', () => {
    const [polo, bone] = pedidoResposta().itens
    const { painel } = renderizar(pedidoResposta({ itens: [{ ...polo, disponivel: false }, bone] }))

    const [linhaPolo, linhaBone] = within(painel).getAllByRole('listitem')
    expect(within(linhaPolo).getByText('Indisponível · avise o cliente')).toBeInTheDocument()
    expect(within(linhaBone).queryByText(/Indisponível/)).not.toBeInTheDocument()
  })

  it('deveMostrarFreteGravado_quandoPedidoValidado', () => {
    const { painel } = renderizar(
      pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO', frete: 15, total: 174.7 }),
    )

    expect(within(painel).getByText('Itens').nextSibling).toHaveTextContent(/^R\$\s159,70$/)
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

    expect(within(painel).getByText('Não foi possível carregar o pedido.')).toBeInTheDocument()
  })

  it.each([
    ['AGUARDANDO_VALIDACAO', ['Cancelar pedido', 'Validar']],
    ['AGUARDANDO_PAGAMENTO', ['Concluir pedido']],
    ['CONCLUIDO', []],
    ['CANCELADO', []],
  ] as const)('deveMostrarOsBotoesDoStatus_quando%s', (status, esperados) => {
    const { painel } = renderizar(pedidoResposta({ status }))

    expect(botoes(painel)).toEqual(esperados)
  })

  it('deveMostrarCampoDeFreteETotalAoVivo_quandoEntregaAguardandoValidacao', async () => {
    const { painel } = renderizar(pedidoResposta({ subtotalItens: 100, total: 100 }))
    expect(within(painel).getByText('Total').nextSibling).toHaveTextContent(/R\$\s100,00/)

    await userEvent.type(within(painel).getByLabelText('Valor do frete'), '15')

    expect(within(painel).getByText('Total').nextSibling).toHaveTextContent(/R\$\s115,00/)
    expect(within(painel).getByText('Frete').nextSibling).toHaveTextContent(/R\$\s15,00/)
  })

  it('deveNaoMostrarCampoDeFrete_quandoRetirada', () => {
    const { painel } = renderizar(
      pedidoResposta({ formaEntrega: 'Retirada na loja', exigeEndereco: false, endereco: null }),
    )

    expect(within(painel).queryByLabelText('Valor do frete')).not.toBeInTheDocument()
    expect(within(painel).queryByText('Frete')).not.toBeInTheDocument()
  })

  it('deveNaoMostrarCampoDeFrete_quandoPedidoJaValidado', () => {
    const { painel } = renderizar(pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO', frete: 15, total: 174.7 }))

    expect(within(painel).queryByLabelText('Valor do frete')).not.toBeInTheDocument()
  })

  it('deveEnviarOFreteDigitado_quandoValidarNaEntrega', async () => {
    const { painel, executar } = renderizar(pedidoResposta())

    await userEvent.type(within(painel).getByLabelText('Valor do frete'), '15,5')
    await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

    expect(executar).toHaveBeenCalledWith({ tipo: 'validar', frete: 15.5 })
  })

  it('deveEnviarFreteNulo_quandoValidarNaEntregaSemDigitar', async () => {
    const { painel, executar } = renderizar(pedidoResposta())

    await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

    expect(executar).toHaveBeenCalledWith({ tipo: 'validar', frete: null })
  })

  it('deveEnviarFreteNulo_quandoValidarNaRetirada', async () => {
    const { painel, executar } = renderizar(
      pedidoResposta({ formaEntrega: 'Retirada na loja', exigeEndereco: false, endereco: null }),
    )

    await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

    expect(executar).toHaveBeenCalledWith({ tipo: 'validar', frete: null })
  })

  it('deveEnviarSoNoSegundoClique_quandoCancelarPedirConfirmacao', async () => {
    const { painel, executar } = renderizar(pedidoResposta())

    await userEvent.click(within(painel).getByRole('button', { name: 'Cancelar pedido' }))

    expect(executar).not.toHaveBeenCalled()
    expect(botoes(painel)).toEqual(['Confirmar cancelamento', 'Validar'])
    await userEvent.click(within(painel).getByRole('button', { name: 'Confirmar cancelamento' }))
    expect(executar).toHaveBeenCalledTimes(1)
    expect(executar).toHaveBeenCalledWith({ tipo: 'cancelar' })
  })

  it('deveConcluir_quandoClicarEmConcluirPedido', async () => {
    const { painel, executar } = renderizar(pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO' }))

    await userEvent.click(within(painel).getByRole('button', { name: 'Concluir pedido' }))

    expect(executar).toHaveBeenCalledWith({ tipo: 'concluir' })
  })

  it('deveDesabilitarOsBotoes_quandoAcaoEmAndamento', () => {
    const { painel } = renderizar(pedidoResposta(), { emAndamento: true })

    expect(within(painel).getByRole('button', { name: 'Cancelar pedido' })).toBeDisabled()
    expect(within(painel).getByRole('button', { name: 'Validar' })).toBeDisabled()
  })

  it('deveMostrarOErroAbaixoDoCampoDeFrete_quandoErroFrete', () => {
    const { painel } = renderizar(pedidoResposta(), { erroFrete: 'O frete deve ser de 0,00 a 99.999,99.' })

    const campo = within(painel).getByLabelText('Valor do frete')
    expect(within(painel).getByRole('alert')).toHaveTextContent('O frete deve ser de 0,00 a 99.999,99.')
    expect(campo).toHaveAttribute('aria-invalid', 'true')
    expect(campo).toHaveAccessibleDescription('O frete deve ser de 0,00 a 99.999,99.')
  })

  it('deveDesarmarAConfirmacao_quandoClicarEmValidarDepoisDeCancelar', async () => {
    const { painel } = renderizar(pedidoResposta())

    await userEvent.click(within(painel).getByRole('button', { name: 'Cancelar pedido' }))
    await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

    expect(botoes(painel)).toEqual(['Cancelar pedido', 'Validar'])
  })

  it('deveLimparFreteEConfirmacao_quandoTrocarDePedido', async () => {
    const acao = { executar: vi.fn(), emAndamento: false, aviso: null, erroFrete: null }
    const propsDe = (pedido: PedidoResposta) => (
      <PainelPedido selecionado pedido={{ dados: pedido, erro: false }} agora={AGORA} acao={acao} aoFechar={vi.fn()} />
    )
    const { rerender } = render(propsDe(pedidoResposta({ id: 'A' })))
    const painel = screen.getByRole('complementary', { name: NOME })
    await userEvent.type(within(painel).getByLabelText('Valor do frete'), '15')
    await userEvent.click(within(painel).getByRole('button', { name: 'Cancelar pedido' }))

    rerender(propsDe(pedidoResposta({ id: 'B', numero: 43 })))

    expect(within(painel).getByLabelText('Valor do frete')).toHaveValue('')
    expect(botoes(painel)).toEqual(['Cancelar pedido', 'Validar'])
  })

  it('deveMostrarOAvisoForaDaAreaQueRola_quandoAcaoFalhou', () => {
    const { painel } = renderizar(pedidoResposta({ status: 'AGUARDANDO_PAGAMENTO' }), { aviso: 'Falhou.' })

    const aviso = within(painel).getByRole('alert')
    expect(aviso.closest('.conteudo')).toBeNull()
  })

  it('deveMostrarFreteInvalidoNoCampoSemEnviar_quandoTextoNaoEhNumero', async () => {
    const { painel, executar } = renderizar(pedidoResposta())
    await userEvent.type(within(painel).getByLabelText('Valor do frete'), 'abc')

    await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

    expect(executar).not.toHaveBeenCalled()
    expect(within(painel).getByRole('alert')).toHaveTextContent('Valor de frete inválido')
    expect(within(painel).getByLabelText('Valor do frete')).toHaveAccessibleDescription('Valor de frete inválido')
  })

  it('deveLimparOErroDoFrete_quandoVoltarADigitar', async () => {
    const { painel } = renderizar(pedidoResposta())
    const campo = within(painel).getByLabelText('Valor do frete')
    await userEvent.type(campo, 'abc')
    await userEvent.click(within(painel).getByRole('button', { name: 'Validar' }))

    await userEvent.type(campo, '1')

    expect(within(painel).queryByRole('alert')).not.toBeInTheDocument()
  })
})

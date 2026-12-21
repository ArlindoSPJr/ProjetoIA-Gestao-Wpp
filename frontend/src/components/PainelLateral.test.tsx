import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { carrinhoResposta, conversa, detalheDaConversa, pedidoResposta } from '../../test/fakes'
import type { Conversa, ConversaDetalhe } from '../api/tipos'
import type { Complemento } from '../hooks/useDetalhe'
import type { Secao } from '../hooks/useSecao'
import { PainelLateral } from './PainelLateral'

const AGORA = Date.parse('2026-12-15T12:00:00Z')

const CARREGANDO: Secao<never> = { dados: null, erro: false }
const FALHOU: Secao<never> = { dados: null, erro: true }

function pronta<T>(dados: T): Secao<T> {
  return { dados, erro: false }
}

function pedido(): Secao<Complemento> {
  return pronta({ tipo: 'pedido', pedido: pedidoResposta() })
}

function carrinho(resposta = carrinhoResposta()): Secao<Complemento> {
  return pronta({ tipo: 'carrinho', carrinho: resposta })
}

type Opcoes = {
  cartao?: Conversa | null
  chamado?: Secao<ConversaDetalhe>
  complemento?: Secao<Complemento>
  aviso?: string | null
  aoAssumir?: () => void
  aoFechar?: () => void
}

function painel({
  cartao = conversa(),
  chamado = pronta(detalheDaConversa()),
  complemento = carrinho(),
  aviso = null,
  aoAssumir = () => {},
  aoFechar = () => {},
}: Opcoes = {}) {
  return (
    <PainelLateral
      cartao={cartao}
      chamado={chamado}
      complemento={complemento}
      agora={AGORA}
      aviso={aviso}
      aoAssumir={aoAssumir}
      aoFechar={aoFechar}
    />
  )
}

describe('PainelLateral', () => {
  it('deveMostrarPedidoSemCarrinho_quandoComplementoEPedido', () => {
    render(painel({ complemento: pedido() }))

    expect(screen.getByText('Pedido #42')).toBeInTheDocument()
    expect(screen.getByText('Aguardando validação')).toBeInTheDocument()
    expect(screen.getByText('Entrega: Entrega em casa')).toBeInTheDocument()
    expect(screen.getByText('Pagamento: Pix')).toBeInTheDocument()
    expect(screen.queryByText('Carrinho')).not.toBeInTheDocument()
  })

  it('deveMostrarItensETotal_quandoComplementoECarrinhoComItens', () => {
    render(painel())

    expect(screen.getByText('Carrinho')).toBeInTheDocument()
    expect(screen.getByText('Camiseta Polo Azul M')).toBeInTheDocument()
    expect(screen.getByText(/2 × R\$\s59,90/)).toBeInTheDocument()
    expect(screen.getByText(/119,80/)).toBeInTheDocument()
    expect(screen.getByText(/159,70/)).toBeInTheDocument()
    expect(screen.queryByText(/Pedido #/)).not.toBeInTheDocument()
    expect(screen.queryByText('Carrinho vazio')).not.toBeInTheDocument()
  })

  it('deveSelarSoOItemForaDeVenda_quandoCarrinhoTemItemIndisponivel', () => {
    const [polo, bone] = carrinhoResposta().itens
    render(painel({ complemento: carrinho(carrinhoResposta({ itens: [{ ...polo, disponivel: false }, bone] })) }))

    const [linhaPolo, linhaBone] = within(screen.getByRole('list', { name: 'Itens do carrinho' })).getAllByRole(
      'listitem',
    )
    expect(within(linhaPolo).getByText('Indisponível · avise o cliente')).toBeInTheDocument()
    expect(within(linhaBone).queryByText(/Indisponível/)).not.toBeInTheDocument()
  })

  it('deveMostrarCarrinhoVazio_quandoCarrinhoSemItens', () => {
    render(painel({ complemento: carrinho(carrinhoResposta({ quantidadeItens: 0, total: 0, itens: [] })) }))

    expect(screen.getByText('Carrinho vazio')).toBeInTheDocument()
  })

  it('deveMostrarNomeTelefoneEEstadoDoCard_antesDeQualquerResposta', () => {
    render(painel({ chamado: CARREGANDO, complemento: CARREGANDO }))

    expect(screen.getByText('Mariana Souza')).toBeInTheDocument()
    expect(screen.getByText('+55 31 98842-1907')).toBeInTheDocument()
    expect(screen.getByText('AGUARDANDO_HUMANO')).toBeInTheDocument()
  })

  it('deveMostrarCarregandoEmCadaSecao_quandoNenhumaRespostaChegou', () => {
    render(painel({ chamado: CARREGANDO, complemento: CARREGANDO }))

    expect(screen.getAllByText('Carregando…')).toHaveLength(2)
    expect(screen.getByRole('heading', { name: 'Chamado' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Carrinho' })).toBeInTheDocument()
  })

  it('deveTitularComoPedido_quandoCardTemPedidoIdECarrega', () => {
    render(painel({ cartao: conversa({ pedidoId: 'ped-1' }), complemento: CARREGANDO }))

    expect(screen.getByRole('heading', { name: 'Pedido' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Carrinho' })).not.toBeInTheDocument()
  })

  it('deveMostrarSoOComplemento_quandoChamadoAindaCarrega', () => {
    render(painel({ chamado: CARREGANDO }))

    expect(screen.getByText('Camiseta Polo Azul M')).toBeInTheDocument()
    expect(screen.getAllByText('Carregando…')).toHaveLength(1)
  })

  it('deveMostrarFalhaSoNaSecaoQueFalhou_quandoComplementoFalha', () => {
    render(painel({ complemento: FALHOU }))

    expect(screen.getAllByText('Não foi possível carregar os atendimentos.')).toHaveLength(1)
    expect(screen.getByText('Chamado há 4 min')).toBeInTheDocument()
    expect(screen.getByText('Mariana Souza')).toBeInTheDocument()
  })

  it('deveMostrarFalhaNoChamado_quandoChamadoFalha', () => {
    render(painel({ chamado: FALHOU }))

    expect(screen.getAllByText('Não foi possível carregar os atendimentos.')).toHaveLength(1)
    expect(screen.getByText('Camiseta Polo Azul M')).toBeInTheDocument()
  })

  it('deveMostrarChamadoHaXEMotivosTraduzidos_quandoConversaTemChamado', () => {
    const chamado = detalheDaConversa({
      motivos: ['PEDIDO_FINALIZADO', 'CLIENTE_PEDIU'],
      chamadoCriadoEm: '2026-12-15T11:56:00Z',
    })
    render(painel({ chamado: pronta(chamado) }))

    expect(screen.getByText('Chamado há 4 min')).toBeInTheDocument()
    expect(screen.getByText('Pedido finalizado')).toBeInTheDocument()
    expect(screen.getByText('Cliente pediu atendente')).toBeInTheDocument()
  })

  it('deveNaoMostrarUltimaMensagemDoCliente_quandoPainelCompleto', () => {
    render(painel())

    expect(screen.queryByText('Última mensagem do cliente')).not.toBeInTheDocument()
    expect(screen.queryByText('Quero falar com um atendente')).not.toBeInTheDocument()
  })

  it('deveOmitirChamado_quandoConversaBotSemChamado', () => {
    const semChamado = detalheDaConversa({ estado: 'BOT', motivos: [], chamadoCriadoEm: null })
    render(painel({ cartao: conversa({ estado: 'BOT' }), chamado: pronta(semChamado) }))

    expect(screen.queryByText(/Chamado/)).not.toBeInTheDocument()
    expect(screen.queryByText('Carregando…')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Detalhe da conversa')).toBeInTheDocument()
  })

  it('deveMostrarBotaoAssumirNaHora_quandoCardAguardandoHumanoEDadosAindaCarregam', async () => {
    const aoAssumir = vi.fn()
    render(painel({ chamado: CARREGANDO, complemento: CARREGANDO, aoAssumir }))

    await userEvent.click(screen.getByRole('button', { name: 'Assumir atendimento' }))

    expect(aoAssumir).toHaveBeenCalledTimes(1)
  })

  it('deveEsconderBotaoAssumir_quandoCardHumano', () => {
    render(painel({ cartao: conversa({ estado: 'HUMANO' }) }))

    expect(screen.queryByRole('button', { name: 'Assumir atendimento' })).not.toBeInTheDocument()
  })

  it('deveMostrarAviso_quandoAvisoInformado', () => {
    render(painel({ aviso: 'Esta conversa não está aguardando atendente' }))

    expect(screen.getByRole('alert')).toHaveTextContent('Esta conversa não está aguardando atendente')
  })

  it('deveNaoMostrarAviso_quandoAvisoNulo', () => {
    render(painel())

    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('deveMostrarEstadoVazioSemBotoes_quandoSemCard', () => {
    render(painel({ cartao: null, chamado: CARREGANDO, complemento: CARREGANDO }))

    expect(screen.getByLabelText('Detalhe da conversa')).toBeInTheDocument()
    expect(screen.getByText('Selecione um atendimento para ver os detalhes')).toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
    expect(screen.queryByText('Carregando…')).not.toBeInTheDocument()
  })

  it('deveChamarAoFechar_quandoClicaNoBotaoFechar', async () => {
    const aoFechar = vi.fn()
    render(painel({ aoFechar }))

    await userEvent.click(screen.getByRole('button', { name: 'Fechar' }))

    expect(aoFechar).toHaveBeenCalledTimes(1)
  })

  it('deveMostrarBotaoFechar_quandoDadosAindaCarregam', () => {
    render(painel({ chamado: CARREGANDO, complemento: CARREGANDO }))

    expect(screen.getByRole('button', { name: 'Fechar' })).toBeInTheDocument()
  })
})

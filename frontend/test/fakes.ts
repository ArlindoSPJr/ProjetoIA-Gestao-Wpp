import { vi } from 'vitest'
import type {
  CarrinhoResposta,
  Categoria,
  Conversa,
  ConversaDetalhe,
  PaginaPedidos,
  PaginaProdutos,
  PedidoNaLista,
  PedidoResposta,
  ProdutoDetalhe,
  ProdutoNaLista,
  QuadroResposta,
} from '../src/api/tipos'

export type RespostaFalsa = { status?: number; corpo?: unknown }
export type FalhaDeRede = { erro: Error }
export type Rota = RespostaFalsa | FalhaDeRede
export type Rotas = Record<string, Rota | ((url: string) => Rota | Promise<Rota>)>

/**
 * Instala um `fetch` falso em `globalThis`, roteado por "METODO caminho-sem-query"
 * (ex.: "GET /api/conversas"). Rota desconhecida rejeita, para um teste que esqueceu
 * uma rota falhar alto. Quem chama restaura com `vi.unstubAllGlobals()`.
 */
export function fakeFetch(rotas: Rotas) {
  const chamadas: string[] = []
  const mock = vi.fn(async (entrada: RequestInfo | URL, init?: RequestInit) => {
    const url = String(entrada)
    chamadas.push(url)
    const rota = `${init?.method ?? 'GET'} ${url.split('?')[0]}`
    const tratador = rotas[rota]
    if (tratador === undefined) {
      throw new Error(`fakeFetch: rota sem tratador: ${rota}`)
    }
    const resolvida = typeof tratador === 'function' ? await tratador(url) : tratador
    if ('erro' in resolvida) {
      throw resolvida.erro
    }
    return new Response(
      resolvida.corpo === undefined ? null : JSON.stringify(resolvida.corpo),
      { status: resolvida.status ?? 200 },
    )
  })
  vi.stubGlobal('fetch', mock)
  return { chamadas, mock }
}

export function conversa(sobrescritas: Partial<Conversa> = {}): Conversa {
  return {
    conversaId: 'conv-1',
    estado: 'AGUARDANDO_HUMANO',
    clienteId: 'cli-1',
    nome: 'Mariana Souza',
    telefone: '+55 31 98842-1907',
    ultimaMensagem: {
      texto: 'Quero falar com um atendente',
      autor: 'CLIENTE',
      criadoEm: '2026-12-15T12:00:00Z',
    },
    pedidoId: null,
    ...sobrescritas,
  }
}

export function detalheDaConversa(sobrescritas: Partial<ConversaDetalhe> = {}): ConversaDetalhe {
  return {
    conversaId: 'conv-1',
    estado: 'AGUARDANDO_HUMANO',
    pedidoId: null,
    motivos: ['PEDIDO_FINALIZADO'],
    chamadoCriadoEm: '2026-12-15T11:56:00Z',
    ...sobrescritas,
  }
}

export function pedidoResposta(sobrescritas: Partial<PedidoResposta> = {}): PedidoResposta {
  return {
    id: 'ped-1',
    numero: 42,
    status: 'AGUARDANDO_VALIDACAO',
    formaEntrega: 'Entrega em casa',
    formaPagamento: 'Pix',
    exigeEndereco: true,
    endereco: {
      cep: '30130010',
      logradouro: 'Rua das Flores',
      numero: '120',
      complemento: 'Apto 4',
      bairro: 'Centro',
      cidade: 'Belo Horizonte',
      uf: 'MG',
    },
    cliente: 'Mariana Souza',
    criadoEm: '2026-12-15T11:56:00Z',
    itens: [
      { varianteId: 'var-1', nome: 'Camiseta Polo Azul M', precoUnitario: 59.9, quantidade: 2, subtotal: 119.8, disponivel: true },
      { varianteId: 'var-2', nome: 'Boné Preto', precoUnitario: 39.9, quantidade: 1, subtotal: 39.9, disponivel: true },
    ],
    quantidadeItens: 3,
    subtotalItens: 159.7,
    frete: null,
    total: 159.7,
    ...sobrescritas,
  }
}

export function pedidoNaLista(sobrescritas: Partial<PedidoNaLista> = {}): PedidoNaLista {
  return {
    id: 'ped-1',
    numero: 42,
    cliente: 'Mariana Souza',
    quantidadeItens: 3,
    total: 159.7,
    status: 'AGUARDANDO_VALIDACAO',
    criadoEm: '2026-12-15T11:56:00Z',
    ...sobrescritas,
  }
}

export function paginaDePedidos(sobrescritas: Partial<PaginaPedidos> = {}): PaginaPedidos {
  return { pedidos: [pedidoNaLista()], pagina: 0, totalPedidos: 1, ...sobrescritas }
}

export function carrinhoResposta(sobrescritas: Partial<CarrinhoResposta> = {}): CarrinhoResposta {
  return {
    clienteId: 'cli-1',
    quantidadeItens: 3,
    total: 159.7,
    itens: [
      {
        varianteId: 'var-1',
        nome: 'Camiseta Polo Azul M',
        precoUnitario: 59.9,
        quantidade: 2,
        subtotal: 119.8,
        disponivel: true,
      },
      {
        varianteId: 'var-2',
        nome: 'Boné Preto',
        precoUnitario: 39.9,
        quantidade: 1,
        subtotal: 39.9,
        disponivel: true,
      },
    ],
    ...sobrescritas,
  }
}

export function quadro(colunas: Partial<QuadroResposta> = {}): QuadroResposta {
  return { aguardandoHumano: [], humano: [], bot: [], ...colunas }
}

type Ouvinte = (evento: { data?: string }) => void

/**
 * `EventSource` falso: o teste decide quando a conexão abre, cai ou recebe um evento.
 * Instale com `instalarEventSourceFalso()`; o `unstubGlobals` do vitest restaura o global.
 */
export class FakeEventSource {
  static readonly CONNECTING = 0
  static readonly OPEN = 1
  static readonly CLOSED = 2
  static instancias: FakeEventSource[] = []

  readonly url: string
  fechado = false
  readyState = FakeEventSource.CONNECTING
  private readonly ouvintes = new Map<string, Ouvinte[]>()

  constructor(url: string) {
    this.url = url
    FakeEventSource.instancias.push(this)
  }

  addEventListener(tipo: string, ouvinte: Ouvinte) {
    this.ouvintes.set(tipo, [...(this.ouvintes.get(tipo) ?? []), ouvinte])
  }

  /** `dados` vai no corpo do evento como JSON (o backend manda o `EventoAtendimento`); sem `dados`, o evento chega sem corpo. */
  emitir(tipo: string, dados?: unknown) {
    const evento = { data: dados === undefined ? undefined : JSON.stringify(dados) }
    this.ouvintes.get(tipo)?.forEach((ouvinte) => ouvinte(evento))
  }

  /** Corpo que não é JSON, como um proxy ou um erro do servidor poderiam mandar. */
  emitirTexto(tipo: string, texto: string) {
    this.ouvintes.get(tipo)?.forEach((ouvinte) => ouvinte({ data: texto }))
  }

  abrir() {
    this.readyState = FakeEventSource.OPEN
    this.emitir('open')
  }

  /**
   * Erro de conexão. Por padrão age como o navegador que reconecta sozinho (CONNECTING);
   * `definitiva` é o caso em que o servidor respondeu não-200 e a conexão fica CLOSED.
   */
  falhar(definitiva = false) {
    this.readyState = definitiva ? FakeEventSource.CLOSED : FakeEventSource.CONNECTING
    this.emitir('error')
  }

  close() {
    this.fechado = true
    this.readyState = FakeEventSource.CLOSED
  }
}

export function instalarEventSourceFalso(): typeof FakeEventSource {
  FakeEventSource.instancias = []
  vi.stubGlobal('EventSource', FakeEventSource)
  return FakeEventSource
}

export function categoria(sobrescritas: Partial<Categoria> = {}): Categoria {
  return { id: 'cat-1', nome: 'Camisas', descricao: 'Camisas de algodão', quantidadeProdutos: 3, ...sobrescritas }
}

export function produtoNaLista(sobrescritas: Partial<ProdutoNaLista> = {}): ProdutoNaLista {
  return {
    id: 'prod-1',
    nome: 'Camisa Básica',
    categoria: 'Camisas',
    opcoes: ['Cor', 'Tamanho'],
    variantesAtivas: 9,
    unidades: 41,
    precoMinimo: 59.9,
    precoMaximo: 59.9,
    situacao: 'EM_ESTOQUE',
    ...sobrescritas,
  }
}

export function paginaDeProdutos(sobrescritas: Partial<PaginaProdutos> = {}): PaginaProdutos {
  return { produtos: [produtoNaLista()], pagina: 0, totalProdutos: 1, ...sobrescritas }
}

export function produtoDetalhe(sobrescritas: Partial<ProdutoDetalhe> = {}): ProdutoDetalhe {
  return {
    id: 'prod-1',
    nome: 'Camisa Básica',
    descricao: 'Camisa de algodão, gola redonda',
    categoriaId: 'cat-1',
    categoria: 'Camisas',
    ativo: true,
    versao: 0,
    situacao: 'EM_ESTOQUE',
    unidades: 20,
    precoMinimo: 49.9,
    precoMaximo: 59.9,
    opcoes: [
      { id: 'op-1', nome: 'Cor', valores: [{ id: 'v-1', valor: 'Preta' }] },
      { id: 'op-2', nome: 'Tamanho', valores: [{ id: 'v-2', valor: 'M' }, { id: 'v-3', valor: 'G' }] },
    ],
    variantes: [
      { id: 'var-1', sku: 'CB-PRE-M', nome: 'Preta · M', valorIds: ['v-1', 'v-2'], preco: 49.9, estoque: 12, ativo: true, estoqueBaixo: false },
      { id: 'var-2', sku: null, nome: 'Preta · G', valorIds: ['v-1', 'v-3'], preco: 59.9, estoque: 2, ativo: true, estoqueBaixo: true },
      { id: 'var-3', sku: null, nome: 'Branca · G', valorIds: ['v-1', 'v-3'], preco: 59.9, estoque: 0, ativo: false, estoqueBaixo: false },
    ],
    ...sobrescritas,
  }
}

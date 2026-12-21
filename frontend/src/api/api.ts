import type {
  AjusteEstoque,
  CarrinhoResposta,
  Categoria,
  ConfiguracaoEmpresa,
  ConversaDetalhe,
  DadosCategoria,
  DadosEdicao,
  DadosProduto,
  FiltroProdutos,
  PaginaPedidos,
  PaginaProdutos,
  PedidoResposta,
  ProdutoDetalhe,
  QuadroResposta,
  StatusPedido,
} from './tipos'

export class ErroApi extends Error {
  readonly status: number
  readonly erro: string | null

  constructor(status: number, erro: string | null = null) {
    super(`Resposta ${status} da API`)
    this.name = 'ErroApi'
    this.status = status
    this.erro = erro
  }
}

async function lerMensagemDeErro(resposta: Response): Promise<string | null> {
  try {
    const corpo = (await resposta.json()) as { erro?: unknown } | null
    return typeof corpo?.erro === 'string' ? corpo.erro : null
  } catch {
    return null
  }
}

async function garantirOk(resposta: Response): Promise<void> {
  if (!resposta.ok) {
    throw new ErroApi(resposta.status, await lerMensagemDeErro(resposta))
  }
}

async function obter<T>(url: string): Promise<T> {
  const resposta = await fetch(url)
  await garantirOk(resposta)
  return (await resposta.json()) as T
}

export function buscarConversas(): Promise<QuadroResposta> {
  return obter<QuadroResposta>('/api/conversas')
}

export function buscarConversa(id: string): Promise<ConversaDetalhe> {
  return obter<ConversaDetalhe>(`/api/conversas/${id}`)
}

export function buscarPedido(id: string): Promise<PedidoResposta> {
  return obter<PedidoResposta>(`/api/pedidos/${id}`)
}

export function buscarCarrinho(clienteId: string): Promise<CarrinhoResposta> {
  return obter<CarrinhoResposta>(`/api/carrinhos?clienteId=${clienteId}`)
}

export async function assumir(id: string): Promise<void> {
  const resposta = await fetch(`/api/conversas/${id}/assumir`, { method: 'POST' })
  await garantirOk(resposta)
}

export function buscarPedidos(status: StatusPedido | null, pagina: number): Promise<PaginaPedidos> {
  const filtro = status === null ? '' : `&status=${status}`
  return obter<PaginaPedidos>(`/api/pedidos?pagina=${pagina}${filtro}`)
}

async function postarPedido(url: string, init: RequestInit = {}): Promise<PedidoResposta> {
  const resposta = await fetch(url, { method: 'POST', ...init })
  await garantirOk(resposta)
  return (await resposta.json()) as PedidoResposta
}

// `frete` nulo na retirada; na entrega o backend recusa nulo com 400.
export function validarPedido(id: string, frete: number | null): Promise<PedidoResposta> {
  return postarPedido(`/api/pedidos/${id}/validar`, {
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ frete }),
  })
}

export function cancelarPedido(id: string): Promise<PedidoResposta> {
  return postarPedido(`/api/pedidos/${id}/cancelar`)
}

export function concluirPedido(id: string): Promise<PedidoResposta> {
  return postarPedido(`/api/pedidos/${id}/concluir`)
}

export function buscarCategorias(): Promise<Categoria[]> {
  return obter<Categoria[]>('/api/categorias')
}

async function enviarCategoria(metodo: 'POST' | 'PUT', url: string, dados: DadosCategoria): Promise<Categoria> {
  const resposta = await fetch(url, {
    method: metodo,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(dados),
  })
  await garantirOk(resposta)
  return (await resposta.json()) as Categoria
}

export function criarCategoria(dados: DadosCategoria): Promise<Categoria> {
  return enviarCategoria('POST', '/api/categorias', dados)
}

export function editarCategoria(id: string, dados: DadosCategoria): Promise<Categoria> {
  return enviarCategoria('PUT', `/api/categorias/${id}`, dados)
}

export async function apagarCategoria(id: string): Promise<void> {
  const resposta = await fetch(`/api/categorias/${id}`, { method: 'DELETE' })
  await garantirOk(resposta)
}

export function buscarConfiguracao(): Promise<ConfiguracaoEmpresa> {
  return obter<ConfiguracaoEmpresa>('/api/empresa/configuracao')
}

// `limite` nulo quando o texto digitado não é um inteiro: o backend recusa com 400 e a mensagem dele aparece no campo.
export async function salvarConfiguracao(limite: number | null): Promise<ConfiguracaoEmpresa> {
  const resposta = await fetch('/api/empresa/configuracao', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ limiteEstoqueBaixo: limite }),
  })
  await garantirOk(resposta)
  return (await resposta.json()) as ConfiguracaoEmpresa
}

// Só os filtros preenchidos vão na URL; a busca vai sem os espaços das pontas.
export function buscarProdutos(filtro: FiltroProdutos, pagina: number): Promise<PaginaProdutos> {
  const parametros = new URLSearchParams({ pagina: String(pagina) })
  const busca = filtro.busca.trim()
  if (busca !== '') {
    parametros.set('busca', busca)
  }
  if (filtro.categoria !== 'todas') {
    parametros.set('categoria', filtro.categoria)
  }
  if (filtro.situacao !== null) {
    parametros.set('situacao', filtro.situacao)
  }
  return obter<PaginaProdutos>(`/api/produtos?${parametros}`)
}

export function buscarProduto(id: string): Promise<ProdutoDetalhe> {
  return obter<ProdutoDetalhe>(`/api/produtos/${id}`)
}

// RN03 a RN06: 201 com o detalhe; 400 (dado inválido) e 409 (SKU já usado) trazem o `erro` que o modal mostra.
export async function criarProduto(dados: DadosProduto): Promise<ProdutoDetalhe> {
  const resposta = await fetch('/api/produtos', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(dados),
  })
  await garantirOk(resposta)
  return (await resposta.json()) as ProdutoDetalhe
}

// RN07 a RN10: 200 com o detalhe; 400 (dado inválido) e 409 (versão, SKU, variante já vendida, estoque que mudou) trazem
// o `erro` que o modal mostra; 404, o produto sumiu.
export async function editarProduto(id: string, dados: DadosEdicao): Promise<ProdutoDetalhe> {
  const resposta = await fetch(`/api/produtos/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(dados),
  })
  await garantirOk(resposta)
  return (await resposta.json()) as ProdutoDetalhe
}

// Tudo ou nada (RN11): `estoqueAnterior` é o valor que o painel mostrava; se mudou no banco, o backend responde 409.
export async function ajustarEstoque(produtoId: string, ajustes: AjusteEstoque[]): Promise<ProdutoDetalhe> {
  const resposta = await fetch(`/api/produtos/${produtoId}/estoque`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(ajustes),
  })
  await garantirOk(resposta)
  return (await resposta.json()) as ProdutoDetalhe
}

import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch, paginaDeProdutos, produtoDetalhe, produtoNaLista } from '../../test/fakes'
import type { Rotas } from '../../test/fakes'
import type { Categoria, PaginaProdutos } from '../api/tipos'
import { ProdutosPage } from './ProdutosPage'

const NOME_PAINEL = 'Detalhe do produto'

const CATEGORIAS: Categoria[] = [
  { id: 'cat-1', nome: 'Camisas', descricao: null, quantidadeProdutos: 2 },
  { id: 'cat-2', nome: 'Calças', descricao: null, quantidadeProdutos: 1 },
]

const parametro = (url: string, nome: string) => new URL(url, 'http://x').searchParams.get(nome)

// As chamadas à lista (não ao detalhe) em ordem, com os parâmetros que importam.
const chamadasDaLista = (chamadas: string[]) =>
  chamadas.filter((url) => url.startsWith('/api/produtos?')).map((url) => new URL(url, 'http://x').searchParams)

const ultimaDaLista = (chamadas: string[]) => {
  const lista = chamadasDaLista(chamadas)
  return lista[lista.length - 1]
}

function rotas(pagina: PaginaProdutos, extras: Rotas = {}): Rotas {
  return { 'GET /api/produtos': { corpo: pagina }, 'GET /api/categorias': { corpo: CATEGORIAS }, ...extras }
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('ProdutosPage', () => {
  it('T71 deveMostrarCadaProdutoNaTabelaComSeloDaSituacao_quandoListaCarregada', async () => {
    fakeFetch(
      rotas(
        paginaDeProdutos({
          totalProdutos: 5,
          produtos: [
            produtoNaLista({ id: 'a', nome: 'Bermuda Sarja', categoria: 'Calças', opcoes: ['Cor'], variantesAtivas: 6, unidades: 0, precoMinimo: 89.9, precoMaximo: 99.9, situacao: 'ESGOTADO' }),
            produtoNaLista({ id: 'b', nome: 'Boné Aba Curva', categoria: null, opcoes: [], variantesAtivas: 1, unidades: 22, precoMinimo: 49.9, precoMaximo: 49.9, situacao: 'EM_ESTOQUE' }),
            produtoNaLista({ id: 'c', nome: 'Camisa Básica', situacao: 'ESTOQUE_BAIXO' }),
            produtoNaLista({ id: 'd', nome: 'Meia Cano Alto', categoria: 'Meias', opcoes: ['Tamanho'], precoMinimo: null, precoMaximo: null, variantesAtivas: 0, unidades: 0, situacao: 'INATIVO' }),
          ],
        }),
      ),
    )

    render(<ProdutosPage />)

    const bermuda = (await screen.findByText('Bermuda Sarja')).closest('tr') as HTMLElement
    expect(within(bermuda).getByText('Calças · Cor')).toBeInTheDocument()
    expect(within(bermuda).getByText('6')).toBeInTheDocument()
    expect(within(bermuda).getByText(/R\$\s89,90 – R\$\s99,90/)).toBeInTheDocument()
    expect(within(bermuda).getByText('0 un.')).toBeInTheDocument()
    expect(within(bermuda).getByText('ESGOTADO').closest('[data-estado]')).toHaveAttribute('data-estado', 'neutro')

    const bone = screen.getByText('Boné Aba Curva').closest('tr') as HTMLElement
    expect(within(bone).getByText('Sem categoria')).toBeInTheDocument()
    expect(within(bone).getByText('EM ESTOQUE').closest('[data-estado]')).toHaveAttribute('data-estado', 'ok')

    const camisa = screen.getByText('Camisa Básica').closest('tr') as HTMLElement
    expect(within(camisa).getByText('ESTOQUE BAIXO').closest('[data-estado]')).toHaveAttribute('data-estado', 'espera')

    const meia = screen.getByText('Meia Cano Alto').closest('tr') as HTMLElement
    expect(within(meia).getByText('—')).toBeInTheDocument()
    expect(within(meia).getByText('INATIVO').closest('[data-estado]')).toHaveAttribute('data-estado', 'neutro')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Produtos')
  })

  it('T71 deveManterONovoProdutoDesabilitado_ateOTicketDeCriar', async () => {
    fakeFetch(rotas(paginaDeProdutos()))

    render(<ProdutosPage />)

    await screen.findByText('Camisa Básica')
    expect(screen.getByRole('button', { name: 'Novo produto' })).toBeDisabled()
  })

  it('deveMostrarNenhumProduto_quandoListaVazia', async () => {
    fakeFetch(rotas(paginaDeProdutos({ produtos: [], totalProdutos: 0 })))

    render(<ProdutosPage />)

    expect(await screen.findByText('Nenhum produto')).toBeInTheDocument()
    expect(screen.getByText('0 de 0')).toBeInTheDocument()
  })

  it('deveAvisarDaFalha_quandoACargaDaListaFalha', async () => {
    fakeFetch(rotas(paginaDeProdutos(), { 'GET /api/produtos': { status: 500 } }))

    render(<ProdutosPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível carregar os produtos.')
  })

  it('T71 deveTrocarDeAbaEVoltarParaAPrimeiraPagina_quandoClicaNasAbas', async () => {
    const { chamadas } = fakeFetch(rotas(paginaDeProdutos({ pagina: 0, totalProdutos: 37 })))
    render(<ProdutosPage />)
    await screen.findByText('Camisa Básica')
    await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
    await waitFor(() => expect(ultimaDaLista(chamadas).get('pagina')).toBe('1'))

    await userEvent.click(screen.getByRole('button', { name: 'Estoque baixo' }))
    await waitFor(() => expect(ultimaDaLista(chamadas).get('situacao')).toBe('ESTOQUE_BAIXO'))
    expect(ultimaDaLista(chamadas).get('pagina')).toBe('0')
    expect(screen.getByRole('button', { name: 'Estoque baixo' })).toHaveAttribute('aria-pressed', 'true')

    await userEvent.click(screen.getByRole('button', { name: 'Esgotados' }))
    await waitFor(() => expect(ultimaDaLista(chamadas).get('situacao')).toBe('ESGOTADO'))
    expect(ultimaDaLista(chamadas).get('pagina')).toBe('0')

    await userEvent.click(screen.getByRole('button', { name: 'Todos' }))
    await waitFor(() => expect(ultimaDaLista(chamadas).has('situacao')).toBe(false))
    expect(ultimaDaLista(chamadas).get('pagina')).toBe('0')
  })

  it('T71 deveFiltrarPorCategoria_quandoEscolheUmaCategoriaOuSemCategoria', async () => {
    const { chamadas } = fakeFetch(rotas(paginaDeProdutos({ totalProdutos: 37 })))
    render(<ProdutosPage />)
    await screen.findByText('Camisa Básica')
    const seletor = screen.getByRole('combobox', { name: 'Categoria' })
    await waitFor(() => expect(within(seletor).getByRole('option', { name: 'Camisas' })).toBeInTheDocument())
    expect(within(seletor).getAllByRole('option').map((o) => o.textContent)).toEqual([
      'Todas',
      'Sem categoria',
      'Camisas',
      'Calças',
    ])
    await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
    await waitFor(() => expect(ultimaDaLista(chamadas).get('pagina')).toBe('1'))

    await userEvent.selectOptions(seletor, 'Camisas')
    await waitFor(() => expect(ultimaDaLista(chamadas).get('categoria')).toBe('cat-1'))
    expect(ultimaDaLista(chamadas).get('pagina')).toBe('0')

    await userEvent.selectOptions(seletor, 'Sem categoria')
    await waitFor(() => expect(ultimaDaLista(chamadas).get('categoria')).toBe('sem'))

    await userEvent.selectOptions(seletor, 'Todas')
    await waitFor(() => expect(ultimaDaLista(chamadas).has('categoria')).toBe(false))
  })

  it('T71 deveBuscarPeloTextoDigitadoEVoltarParaAPrimeiraPagina_quandoDigitaNaBusca', async () => {
    const { chamadas } = fakeFetch(rotas(paginaDeProdutos({ totalProdutos: 37 })))
    render(<ProdutosPage />)
    await screen.findByText('Camisa Básica')
    await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
    await waitFor(() => expect(chamadasDaLista(chamadas).some((p) => p.get('pagina') === '1')).toBe(true))

    await userEvent.type(screen.getByRole('searchbox', { name: 'Buscar produto, SKU ou valor' }), 'cb-pre')

    await waitFor(() => expect(chamadasDaLista(chamadas).some((p) => p.get('busca') === 'cb-pre')).toBe(true))
    const busca = chamadasDaLista(chamadas).filter((p) => p.has('busca'))
    expect(busca[busca.length - 1].get('pagina')).toBe('0')
    // enquanto a busca não chega à API, a lista não é pedida de novo (nem na página 0 do texto antigo)
    expect(chamadasDaLista(chamadas).map((p) => p.get('pagina'))).toEqual(['0', '1', '0'])
    // uma busca só para o texto completo: não uma por tecla
    expect(busca.map((p) => p.get('busca'))).toEqual(['cb-pre'])
  })

  it('deveMostrarOIntervaloEHabilitarOsBotoes_quandoPaginaDoMeio', async () => {
    const { chamadas } = fakeFetch({
      ...rotas(paginaDeProdutos()),
      'GET /api/produtos': (url) => {
        const pagina = Number(parametro(url, 'pagina'))
        return { corpo: paginaDeProdutos({ pagina, totalProdutos: 37, produtos: Array.from({ length: Math.min(10, 37 - pagina * 10) }, (_, i) => produtoNaLista({ id: `p-${pagina}-${i}`, nome: `Produto ${pagina}-${i}` })) }) }
      },
    })
    render(<ProdutosPage />)

    await screen.findByText('Produto 0-0')
    expect(screen.getByText('1–10 de 37')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeDisabled()
    await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
    expect(await screen.findByText('11–20 de 37')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
    await userEvent.click(screen.getByRole('button', { name: 'Próxima' }))
    expect(await screen.findByText('31–37 de 37')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Próxima' })).toBeDisabled()
    await userEvent.click(screen.getByRole('button', { name: 'Anterior' }))
    expect(await screen.findByText('21–30 de 37')).toBeInTheDocument()
    expect(chamadasDaLista(chamadas).map((p) => p.get('pagina'))).toEqual(['0', '1', '2', '3', '2'])
  })

  it('deveAbrirOPainelComOsDadosEAsVariantes_quandoSelecionaUmProduto', async () => {
    const { chamadas } = fakeFetch(rotas(paginaDeProdutos(), { 'GET /api/produtos/prod-1': { corpo: produtoDetalhe() } }))
    render(<ProdutosPage />)
    expect(screen.getByRole('complementary', { name: NOME_PAINEL })).toHaveTextContent('Selecione um produto')

    await userEvent.click(await screen.findByText('Camisa Básica'))

    const painel = screen.getByRole('complementary', { name: NOME_PAINEL })
    expect(await within(painel).findByText('Preta · M')).toBeInTheDocument()
    expect(within(painel).getByText('Camisa de algodão, gola redonda')).toBeInTheDocument()
    expect(within(painel).getByText('Branca · G (inativa)')).toBeInTheDocument()
    expect(chamadas).toContain('/api/produtos/prod-1')
    expect(screen.getByText('Camisa Básica', { selector: 'td *' }).closest('tr')).toHaveAttribute('aria-current', 'true')

    await userEvent.click(within(painel).getByRole('button', { name: 'Fechar' }))
    expect(painel).toHaveTextContent('Selecione um produto')
  })

  it('deveManterOPainelAberto_quandoTrocaOFiltroOuAAba', async () => {
    fakeFetch(rotas(paginaDeProdutos(), { 'GET /api/produtos/prod-1': { corpo: produtoDetalhe() } }))
    render(<ProdutosPage />)
    await userEvent.click(await screen.findByText('Camisa Básica'))
    const painel = screen.getByRole('complementary', { name: NOME_PAINEL })
    await within(painel).findByText('Preta · M')

    await userEvent.click(screen.getByRole('button', { name: 'Esgotados' }))

    expect(within(painel).getByText('Preta · M')).toBeInTheDocument()
  })

  it('deveFecharOPainelERecarregarALista_quandoODetalheNaoExisteMais', async () => {
    const { chamadas } = fakeFetch(rotas(paginaDeProdutos(), { 'GET /api/produtos/prod-1': { status: 404, corpo: { erro: 'Produto não encontrado.' } } }))
    render(<ProdutosPage />)
    await screen.findByText('Camisa Básica')

    await userEvent.click(screen.getByText('Camisa Básica'))

    await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
    expect(screen.getByRole('complementary', { name: NOME_PAINEL })).toHaveTextContent('Selecione um produto')
  })
})

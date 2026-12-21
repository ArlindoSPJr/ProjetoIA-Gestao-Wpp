import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch, paginaDeProdutos, produtoDetalhe, produtoNaLista } from '../../test/fakes'
import type { Rota, Rotas } from '../../test/fakes'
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

  it('CA05 deveAbrirOModalFecharERecarregarALista_quandoCriaUmProduto', async () => {
    const { chamadas } = fakeFetch(
      rotas(paginaDeProdutos(), { 'POST /api/produtos': { status: 201, corpo: produtoDetalhe({ id: 'novo-1' }) } }),
    )
    render(<ProdutosPage />)
    await screen.findByText('Camisa Básica')
    const listasAntes = chamadasDaLista(chamadas).length

    await userEvent.click(screen.getByRole('button', { name: 'Novo produto' }))
    const modal = screen.getByRole('dialog', { name: 'Novo produto' })
    await userEvent.type(within(modal).getByRole('textbox', { name: 'Nome' }), 'Regata')
    await userEvent.type(within(modal).getByRole('textbox', { name: 'Preço de Única' }), '49,90')
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar produto' }))

    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Novo produto' })).not.toBeInTheDocument())
    await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(listasAntes + 1))
  })

  it('deveFecharOModalSemCriar_quandoCancela', async () => {
    const { chamadas } = fakeFetch(rotas(paginaDeProdutos()))
    render(<ProdutosPage />)
    await screen.findByText('Camisa Básica')

    await userEvent.click(screen.getByRole('button', { name: 'Novo produto' }))
    await userEvent.click(screen.getByRole('button', { name: 'Cancelar' }))

    expect(screen.queryByRole('dialog', { name: 'Novo produto' })).not.toBeInTheDocument()
    expect(chamadas.some((url) => url === '/api/produtos')).toBe(false)
  })

  it('T67 deveRecarregarAsCategorias_quandoCriaUmaPeloModalDeProduto', async () => {
    const { mock } = fakeFetch(
      rotas(paginaDeProdutos(), {
        'POST /api/categorias': { status: 201, corpo: { id: 'cat-9', nome: 'Regatas', descricao: null, quantidadeProdutos: 0 } },
      }),
    )
    render(<ProdutosPage />)
    await screen.findByText('Camisa Básica')
    await userEvent.click(screen.getByRole('button', { name: 'Novo produto' }))

    await userEvent.click(screen.getByRole('button', { name: '+ Nova categoria' }))
    const categoria = screen.getByRole('dialog', { name: 'Nova categoria' })
    await userEvent.type(within(categoria).getByRole('textbox', { name: 'Nome' }), 'Regatas')
    await userEvent.click(within(categoria).getByRole('button', { name: 'Criar categoria' }))

    const buscasDeCategorias = () =>
      mock.mock.calls.filter(([url, init]) => String(url) === '/api/categorias' && init?.method === undefined)
    await waitFor(() => expect(buscasDeCategorias()).toHaveLength(2))
    expect(screen.getByRole('dialog', { name: 'Novo produto' })).toBeInTheDocument()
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

  describe('ajustar estoque', () => {
    const ROTA_PUT = 'PUT /api/produtos/prod-1/estoque'

    const chamadasDe = (chamadas: string[], url: string) => chamadas.filter((c) => c === url).length

    async function abrirAjuste() {
      const painel = screen.getByRole('complementary', { name: NOME_PAINEL })
      await userEvent.click(await screen.findByText('Camisa Básica'))
      await userEvent.click(await within(painel).findByRole('button', { name: 'Ajustar estoque' }))
      return painel
    }

    const campo = (painel: HTMLElement, nome: string) => within(painel).getByRole('textbox', { name: `Estoque de ${nome}` })

    async function digitar(painel: HTMLElement, nome: string, valor: string) {
      await userEvent.clear(campo(painel, nome))
      await userEvent.type(campo(painel, nome), valor)
    }

    it('T70 deveEnviarSoAsAlteradasESairDaEdicaoRecarregandoSoALista_quandoSalvaComSucesso', async () => {
      const novo = produtoDetalhe({
        unidades: 28,
        variantes: produtoDetalhe().variantes.map((v) => (v.id === 'var-1' ? { ...v, estoque: 20 } : v)),
      })
      const { chamadas, mock } = fakeFetch(
        rotas(paginaDeProdutos(), { 'GET /api/produtos/prod-1': { corpo: produtoDetalhe() }, [ROTA_PUT]: { corpo: novo } }),
      )
      render(<ProdutosPage />)
      const painel = await abrirAjuste()
      await digitar(painel, 'Preta · M', '20')
      await digitar(painel, 'Preta · G', '0')

      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))

      await waitFor(() => expect(within(painel).getByRole('button', { name: 'Ajustar estoque' })).toBeInTheDocument())
      const envio = mock.mock.calls.find(([, init]) => init?.method === 'PUT')
      expect(JSON.parse(String(envio?.[1]?.body))).toEqual([
        { varianteId: 'var-1', estoqueAnterior: 12, estoqueNovo: 20 },
        { varianteId: 'var-2', estoqueAnterior: 2, estoqueNovo: 0 },
      ])
      expect(within(painel).getByText('20 un.', { selector: 'span' })).toBeInTheDocument()
      expect(chamadasDe(chamadas, '/api/produtos/prod-1')).toBe(1)
      await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
    })

    it('T70 deveMostrarOAvisoRecarregarOsValoresEContinuarEmEdicao_quando409', async () => {
      let leituras = 0
      const atual = produtoDetalhe({
        variantes: produtoDetalhe().variantes.map((v) => (v.id === 'var-1' ? { ...v, estoque: 13 } : v)),
      })
      const { chamadas } = fakeFetch(
        rotas(paginaDeProdutos(), {
          'GET /api/produtos/prod-1': () => ({ corpo: ++leituras === 1 ? produtoDetalhe() : atual }),
          [ROTA_PUT]: { status: 409, corpo: { erro: 'O estoque de Preta · M mudou enquanto você editava (agora 13).' } },
        }),
      )
      render(<ProdutosPage />)
      const painel = await abrirAjuste()
      await digitar(painel, 'Preta · M', '20')

      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))

      expect(await within(painel).findByRole('alert')).toHaveTextContent('agora 13')
      await waitFor(() => expect(within(painel).getByText('antes: 13')).toBeInTheDocument())
      expect(campo(painel, 'Preta · M')).toHaveValue('20')
      expect(within(painel).getByRole('button', { name: 'Salvar estoque' })).toBeEnabled()
      expect(within(painel).queryByRole('button', { name: 'Ajustar estoque' })).not.toBeInTheDocument()
      expect(chamadasDe(chamadas, '/api/produtos/prod-1')).toBe(2)
      await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
    })

    it('T70 deveFecharOPainelERecarregarALista_quandoOProdutoSumiuNoPut', async () => {
      const { chamadas } = fakeFetch(
        rotas(paginaDeProdutos(), {
          'GET /api/produtos/prod-1': { corpo: produtoDetalhe() },
          [ROTA_PUT]: { status: 404, corpo: { erro: 'Produto não encontrado.' } },
        }),
      )
      render(<ProdutosPage />)
      const painel = await abrirAjuste()
      await digitar(painel, 'Preta · M', '20')

      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))

      await waitFor(() => expect(painel).toHaveTextContent('Selecione um produto'))
      await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
    })

    it('T70 deveMostrarAMensagemDoBackendEContinuarEmEdicao_quando400', async () => {
      fakeFetch(
        rotas(paginaDeProdutos(), {
          'GET /api/produtos/prod-1': { corpo: produtoDetalhe() },
          [ROTA_PUT]: { status: 400, corpo: { erro: 'O estoque deve ficar entre 0 e 99999.' } },
        }),
      )
      render(<ProdutosPage />)
      const painel = await abrirAjuste()
      await digitar(painel, 'Preta · M', '100000')

      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))

      expect(await within(painel).findByRole('alert')).toHaveTextContent('O estoque deve ficar entre 0 e 99999.')
      expect(campo(painel, 'Preta · M')).toHaveValue('100000')
    })

    it('deveVoltarParaALeitura_quandoSelecionaOutroProdutoEmEdicao', async () => {
      fakeFetch(
        rotas(
          paginaDeProdutos({
            totalProdutos: 2,
            produtos: [produtoNaLista(), produtoNaLista({ id: 'prod-2', nome: 'Calça Jeans' })],
          }),
          {
            'GET /api/produtos/prod-1': { corpo: produtoDetalhe() },
            'GET /api/produtos/prod-2': { corpo: produtoDetalhe({ id: 'prod-2', nome: 'Calça Jeans' }) },
          },
        ),
      )
      render(<ProdutosPage />)
      const painel = await abrirAjuste()

      await userEvent.click(screen.getByText('Calça Jeans'))

      expect(await within(painel).findByRole('button', { name: 'Ajustar estoque' })).toBeInTheDocument()
      expect(within(painel).queryByRole('textbox')).not.toBeInTheDocument()
    })
    it.each([
      { status: 409, corpo: { erro: 'O estoque de Preta · M mudou enquanto você editava (agora 13).' } },
      { status: 404, corpo: { erro: 'Produto não encontrado.' } },
    ])(
      'deveNaoMexerNoPainelDoOutroProduto_quandoOPut$status_voltaDepoisDeAbrirOutroProduto',
      async (resposta) => {
        let liberar: () => void = () => {}
        const { chamadas } = fakeFetch(
          rotas(
            paginaDeProdutos({
              totalProdutos: 2,
              produtos: [produtoNaLista(), produtoNaLista({ id: 'prod-2', nome: 'Calça Jeans' })],
            }),
            {
              'GET /api/produtos/prod-1': { corpo: produtoDetalhe() },
              'GET /api/produtos/prod-2': { corpo: produtoDetalhe({ id: 'prod-2', nome: 'Calça Jeans' }) },
              [ROTA_PUT]: () =>
                new Promise<Rota>((resolver) => {
                  liberar = () => resolver(resposta)
                }),
            },
          ),
        )
        render(<ProdutosPage />)
        const painel = await abrirAjuste()
        await digitar(painel, 'Preta · M', '20')
        await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))
        // com o PUT em andamento o Salvar fica desabilitado, mesmo com a alteração ainda digitada
        expect(within(painel).getByRole('button', { name: 'Salvar estoque' })).toBeDisabled()
        await userEvent.click(screen.getByText('Calça Jeans'))
        await within(painel).findByRole('button', { name: 'Ajustar estoque' })

        await act(async () => liberar())

        await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
        expect(painel).not.toHaveTextContent('Selecione um produto')
        expect(chamadasDe(chamadas, '/api/produtos/prod-2')).toBe(1)
        expect(within(painel).getByText('Calça Jeans')).toBeInTheDocument()
      },
    )
  })

  describe('editar produto', () => {
    const ROTA_PUT = 'PUT /api/produtos/prod-1'
    // as leituras do detalhe: a URL do PUT é a mesma, então só conta o GET
    const leiturasDoDetalhe = (mock: ReturnType<typeof fakeFetch>['mock']) =>
      mock.mock.calls.filter(([url, init]) => String(url) === '/api/produtos/prod-1' && init?.method === undefined).length

    async function abrirEdicao() {
      const painel = screen.getByRole('complementary', { name: NOME_PAINEL })
      await userEvent.click(await screen.findByText('Camisa Básica'))
      await userEvent.click(await within(painel).findByRole('button', { name: 'Editar produto' }))
      return { painel, modal: screen.getByRole('dialog', { name: 'Editar produto' }) }
    }

    it('T69 deveFecharOModalPorOCorpoNoPainelERecarregarSoALista_quandoOPutResponde200', async () => {
      const salvo = produtoDetalhe({ nome: 'Camisa Premium', versao: 1 })
      const { chamadas, mock } = fakeFetch(
        rotas(paginaDeProdutos(), { 'GET /api/produtos/prod-1': { corpo: produtoDetalhe() }, [ROTA_PUT]: { corpo: salvo } }),
      )
      render(<ProdutosPage />)
      const { painel, modal } = await abrirEdicao()
      const nome = within(modal).getByRole('textbox', { name: 'Nome' })
      await userEvent.clear(nome)
      await userEvent.type(nome, 'Camisa Premium')

      await userEvent.click(within(modal).getByRole('button', { name: 'Salvar alterações' }))

      await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Editar produto' })).not.toBeInTheDocument())
      expect(within(painel).getByText('Camisa Premium')).toBeInTheDocument()
      expect(JSON.parse(String(mock.mock.calls.find(([, init]) => init?.method === 'PUT')?.[1]?.body)).versao).toBe(0)
      expect(leiturasDoDetalhe(mock)).toBe(1)
      await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
    })

    it('T69 deveManterOModalComOAvisoERecarregarODetalheEALista_quandoOPutResponde409', async () => {
      const { chamadas, mock } = fakeFetch(
        rotas(paginaDeProdutos(), {
          'GET /api/produtos/prod-1': { corpo: produtoDetalhe() },
          [ROTA_PUT]: { status: 409, corpo: { erro: 'Este produto foi alterado por outra pessoa. Recarregue para ver a versão atual.' } },
        }),
      )
      render(<ProdutosPage />)
      const { modal } = await abrirEdicao()

      await userEvent.click(within(modal).getByRole('button', { name: 'Salvar alterações' }))

      expect(await within(modal).findByRole('alert')).toHaveTextContent('alterado por outra pessoa')
      await waitFor(() => expect(leiturasDoDetalhe(mock)).toBe(2))
      await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
    })

    it('T69 deveFecharOModalEOPainelERecarregarALista_quandoOProdutoSumiuNoPut', async () => {
      const { chamadas } = fakeFetch(
        rotas(paginaDeProdutos(), {
          'GET /api/produtos/prod-1': { corpo: produtoDetalhe() },
          [ROTA_PUT]: { status: 404, corpo: { erro: 'Produto não encontrado.' } },
        }),
      )
      render(<ProdutosPage />)
      const { painel, modal } = await abrirEdicao()

      await userEvent.click(within(modal).getByRole('button', { name: 'Salvar alterações' }))

      await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Editar produto' })).not.toBeInTheDocument())
      expect(painel).toHaveTextContent('Selecione um produto para ver os detalhes')
      await waitFor(() => expect(chamadasDaLista(chamadas)).toHaveLength(2))
    })

    it('deveNaoAbrirOModalDeEdicaoNoProximoProduto_quandoODetalheSomeDepoisDoConflito', async () => {
      let leituras = 0
      fakeFetch(
        rotas(
          paginaDeProdutos({
            totalProdutos: 2,
            produtos: [produtoNaLista(), produtoNaLista({ id: 'prod-2', nome: 'Calça Jeans' })],
          }),
          {
            'GET /api/produtos/prod-1': () => (++leituras === 1 ? { corpo: produtoDetalhe() } : { status: 404, corpo: { erro: 'Produto não encontrado.' } }),
            'GET /api/produtos/prod-2': { corpo: produtoDetalhe({ id: 'prod-2', nome: 'Calça Jeans' }) },
            [ROTA_PUT]: { status: 409, corpo: { erro: 'Este produto foi alterado por outra pessoa. Recarregue para ver a versão atual.' } },
          },
        ),
      )
      render(<ProdutosPage />)
      const { painel, modal } = await abrirEdicao()
      await userEvent.click(within(modal).getByRole('button', { name: 'Salvar alterações' }))
      await waitFor(() => expect(painel).toHaveTextContent('Selecione um produto para ver os detalhes'))

      await userEvent.click(screen.getByText('Calça Jeans'))

      expect(await within(painel).findByRole('button', { name: 'Editar produto' })).toBeInTheDocument()
      expect(screen.queryByRole('dialog', { name: 'Editar produto' })).not.toBeInTheDocument()
    })

    it('deveFecharOModalSemSalvar_quandoDescarta', async () => {
      const { mock } = fakeFetch(rotas(paginaDeProdutos(), { 'GET /api/produtos/prod-1': { corpo: produtoDetalhe() } }))
      render(<ProdutosPage />)
      const { modal } = await abrirEdicao()

      await userEvent.click(within(modal).getByRole('button', { name: 'Descartar' }))

      expect(screen.queryByRole('dialog', { name: 'Editar produto' })).not.toBeInTheDocument()
      expect(mock.mock.calls.some(([, init]) => init?.method === 'PUT')).toBe(false)
    })
  })
})

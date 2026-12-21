import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { categoria, fakeFetch, produtoDetalhe } from '../../test/fakes'
import type { Rotas } from '../../test/fakes'
import type { Categoria } from '../api/tipos'
import { ModalProduto } from './ModalProduto'

const CAMISAS = categoria({ id: 'cat-1', nome: 'Camisas' })
const CRIADO = produtoDetalhe({ id: 'novo-1', nome: 'Regata Dry Fit' })

function abrir(extras: { categorias?: Categoria[]; rotas?: Rotas } = {}) {
  const { mock } = fakeFetch({ 'POST /api/produtos': { status: 201, corpo: CRIADO }, ...extras.rotas })
  const aoFechar = vi.fn()
  const aoCriado = vi.fn()
  const aoCategoriaCriada = vi.fn()
  render(
    <ModalProduto
      categorias={extras.categorias ?? [CAMISAS]}
      aoFechar={aoFechar}
      aoCriado={aoCriado}
      aoCategoriaCriada={aoCategoriaCriada}
    />,
  )
  return { mock, aoFechar, aoCriado, aoCategoriaCriada, dialogo: screen.getByRole('dialog', { name: 'Novo produto' }) }
}

const corpoEnviado = (mock: ReturnType<typeof fakeFetch>['mock']) => {
  const chamada = mock.mock.calls.find(([url, init]) => String(url) === '/api/produtos' && init?.method === 'POST')
  return JSON.parse(String(chamada?.[1]?.body))
}

async function preencherProdutoSimples() {
  await userEvent.type(screen.getByRole('textbox', { name: 'Nome' }), 'Regata Dry Fit')
  await userEvent.type(screen.getByRole('textbox', { name: 'SKU de Única' }), 'RDF-01')
  await userEvent.type(screen.getByRole('textbox', { name: 'Preço de Única' }), '49,90')
  const estoque = screen.getByRole('textbox', { name: 'Estoque de Única' })
  await userEvent.clear(estoque)
  await userEvent.type(estoque, '20')
}

async function adicionarOpcao(nome: string, valores: string[]) {
  await userEvent.click(screen.getByRole('button', { name: 'Adicionar opção' }))
  const grupos = screen.getAllByRole('group', { name: /^Opção \d/ })
  const grupo = grupos[grupos.length - 1]
  await userEvent.type(within(grupo).getByRole('textbox', { name: 'Nome da opção' }), nome)
  for (const valor of valores) {
    await userEvent.type(within(grupo).getByRole('textbox', { name: 'Novo valor' }), `${valor}{Enter}`)
  }
  return grupo
}

describe('ModalProduto', () => {
  it('deveMostrarAsTresSecoesEUmaVarianteUnica_quandoAbre', () => {
    const { dialogo } = abrir()

    expect(within(dialogo).getByRole('region', { name: 'Dados do produto' })).toBeInTheDocument()
    expect(within(dialogo).getByRole('region', { name: 'Opções' })).toBeInTheDocument()
    expect(within(dialogo).getByRole('region', { name: 'Variantes' })).toBeInTheDocument()
    expect(within(dialogo).getByRole('textbox', { name: 'Preço de Única' })).toHaveValue('')
    expect(within(dialogo).getByRole('textbox', { name: 'Estoque de Única' })).toHaveValue('0')
  })

  it('T12 deveEnviarOProdutoSimplesEChamarAoCriado_quandoPostResponde201', async () => {
    const { mock, aoCriado, aoFechar } = abrir()
    await preencherProdutoSimples()
    await userEvent.type(screen.getByRole('textbox', { name: 'Descrição' }), 'Secagem rápida')

    await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))

    await waitFor(() => expect(aoCriado).toHaveBeenCalledWith(CRIADO))
    expect(corpoEnviado(mock)).toEqual({
      nome: 'Regata Dry Fit',
      descricao: 'Secagem rápida',
      categoriaId: null,
      ativo: true,
      opcoes: [],
      variantes: [{ sku: 'RDF-01', preco: 49.9, estoque: 20, ativo: true, valores: [] }],
    })
    expect(aoFechar).not.toHaveBeenCalled()
  })

  it('deveEnviarACategoriaEscolhida_quandoSelecionaUma', async () => {
    const { mock, aoCriado } = abrir()
    await preencherProdutoSimples()

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Categoria (opcional)' }), 'Camisas')
    await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))

    await waitFor(() => expect(aoCriado).toHaveBeenCalled())
    expect(corpoEnviado(mock).categoriaId).toBe('cat-1')
  })

  it('T68 deveGerarAsVariantesDasOpcoes_quandoAdicionaOpcoesEValores', async () => {
    abrir()

    await adicionarOpcao('Cor', ['Preta', 'Branca'])
    await adicionarOpcao('Tamanho', ['M'])

    expect(screen.queryByRole('textbox', { name: 'Preço de Única' })).not.toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Preço de Preta · M' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Preço de Branca · M' })).toBeInTheDocument()
  })

  it('T68 deveAcrescentarAsVariantesNovas_quandoAdicionaValorNumaOpcao', async () => {
    abrir()
    const cor = await adicionarOpcao('Cor', ['Preta'])
    await userEvent.type(within(cor).getByRole('textbox', { name: 'Novo valor' }), 'Branca')
    await userEvent.click(within(cor).getByRole('button', { name: 'Adicionar valor' }))

    expect(screen.getByRole('textbox', { name: 'Preço de Branca' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Preço de Preta' })).toBeInTheDocument()
  })

  it('deveTirarAVariante_quandoClicaNaLixeira', async () => {
    abrir()
    await adicionarOpcao('Cor', ['Preta', 'Branca'])

    await userEvent.click(screen.getByRole('button', { name: 'Remover variante Branca' }))

    expect(screen.queryByRole('textbox', { name: 'Preço de Branca' })).not.toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Preço de Preta' })).toBeInTheDocument()
  })

  it('deveNaoOferecerALixeira_quandoProdutoSemOpcoesTemSoALinhaUnica', () => {
    abrir()

    expect(screen.queryByRole('button', { name: /^Remover variante/ })).not.toBeInTheDocument()
  })

  it('deveTirarOValorEAsVariantesDele_quandoRemoveOChip', async () => {
    abrir()
    await adicionarOpcao('Cor', ['Preta', 'Branca'])

    await userEvent.click(screen.getByRole('button', { name: 'Remover valor Branca' }))

    expect(screen.queryByRole('textbox', { name: 'Preço de Branca' })).not.toBeInTheDocument()
  })

  it('deveVoltarAVarianteUnica_quandoRemoveAUnicaOpcao', async () => {
    abrir()
    const cor = await adicionarOpcao('Cor', ['Preta'])

    await userEvent.click(within(cor).getByRole('button', { name: 'Remover opção' }))

    expect(screen.getByRole('textbox', { name: 'Preço de Única' })).toBeInTheDocument()
  })

  it('deveIgnorarValorEmBranco_quandoAdicionaValor', async () => {
    abrir()
    const cor = await adicionarOpcao('Cor', ['Preta'])

    await userEvent.click(within(cor).getByRole('button', { name: 'Adicionar valor' }))

    expect(within(cor).getAllByRole('button', { name: /^Remover valor/ })).toHaveLength(1)
  })

  it('T68 deveEnviarOpcoesEVariantesComOsValores_quandoCriaProdutoComOpcoes', async () => {
    const { mock, aoCriado } = abrir()
    await userEvent.type(screen.getByRole('textbox', { name: 'Nome' }), 'Camisa')
    await adicionarOpcao('Cor', ['Preta', 'Branca'])
    await userEvent.type(screen.getByRole('textbox', { name: 'Preço de Preta' }), '59,90')
    await userEvent.type(screen.getByRole('textbox', { name: 'Preço de Branca' }), '59,90')
    await userEvent.click(screen.getByRole('switch', { name: 'Variante Branca ativa' }))

    await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))

    await waitFor(() => expect(aoCriado).toHaveBeenCalled())
    const corpo = corpoEnviado(mock)
    expect(corpo.opcoes).toEqual([{ nome: 'Cor', valores: ['Preta', 'Branca'] }])
    expect(corpo.variantes).toEqual([
      { sku: '', preco: 59.9, estoque: 0, ativo: true, valores: ['Preta'] },
      { sku: '', preco: 59.9, estoque: 0, ativo: false, valores: ['Branca'] },
    ])
  })

  it.each([
    [400, 'O preço deve ficar entre R$ 0,01 e R$ 99.999,99, com até 2 casas.'],
    [409, 'O SKU RDF-01 já é usado por Camisa Básica.'],
  ])('T69 deveMostrarOErroNoTopoEManterOModalAberto_quandoPostResponde%i', async (status, erro) => {
    const { aoCriado, aoFechar } = abrir({ rotas: { 'POST /api/produtos': { status, corpo: { erro } } } })
    await preencherProdutoSimples()

    await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(erro)
    expect(aoCriado).not.toHaveBeenCalled()
    expect(aoFechar).not.toHaveBeenCalled()
    expect(screen.getByRole('textbox', { name: 'Nome' })).toHaveValue('Regata Dry Fit')
    expect(screen.getByRole('textbox', { name: 'Preço de Única' })).toHaveValue('49,90')
    expect(screen.getByRole('button', { name: 'Criar produto' })).toBeEnabled()
  })

  it('deveMostrarMensagemGenerica_quandoAFalhaNaoTemMensagemDoBackend', async () => {
    abrir({ rotas: { 'POST /api/produtos': { status: 500 } } })
    await preencherProdutoSimples()

    await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível criar o produto. Tente de novo.')
  })

  it('deveMostrarMensagemGenerica_quandoARedeFalha', async () => {
    abrir({ rotas: { 'POST /api/produtos': { erro: new Error('rede') } } })
    await preencherProdutoSimples()

    await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível criar o produto. Tente de novo.')
  })

  it('deveEnviarUmaVezSo_quandoClicaDuasVezesEnquantoEnvia', async () => {
    let liberar: () => void = () => {}
    const { mock } = abrir({
      rotas: {
        'POST /api/produtos': () => new Promise((resolver) => (liberar = () => resolver({ status: 201, corpo: CRIADO }))),
      },
    })
    await preencherProdutoSimples()

    await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))
    expect(screen.getByRole('button', { name: 'Criar produto' })).toBeDisabled()
    await userEvent.keyboard('{Escape}')
    liberar()

    await waitFor(() => expect(mock.mock.calls.filter(([url, init]) => String(url) === '/api/produtos' && init?.method === 'POST')).toHaveLength(1))
  })

  it('deveFechar_quandoClicaEmCancelarOuApertaEscape', async () => {
    const { aoFechar } = abrir()

    await userEvent.click(screen.getByRole('button', { name: 'Cancelar' }))
    await userEvent.keyboard('{Escape}')

    expect(aoFechar).toHaveBeenCalledTimes(2)
  })

  describe('nova categoria', () => {
    const NOVA = categoria({ id: 'cat-9', nome: 'Regatas', descricao: null, quantidadeProdutos: 0 })

    async function criarCategoria() {
      await userEvent.click(screen.getByRole('button', { name: '+ Nova categoria' }))
      const modal = screen.getByRole('dialog', { name: 'Nova categoria' })
      await userEvent.type(within(modal).getByRole('textbox', { name: 'Nome' }), 'Regatas')
      await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))
    }

    it('T67 deveSelecionarACategoriaCriadaSemFecharOModalDeProduto_quandoCriaPeloLink', async () => {
      const { aoFechar, aoCategoriaCriada } = abrir({
        rotas: { 'POST /api/categorias': { status: 201, corpo: NOVA } },
      })
      await userEvent.type(screen.getByRole('textbox', { name: 'Nome' }), 'Regata Dry Fit')

      await criarCategoria()

      await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Nova categoria' })).not.toBeInTheDocument())
      expect(screen.getByRole('dialog', { name: 'Novo produto' })).toBeInTheDocument()
      expect(screen.getByRole('combobox', { name: 'Categoria (opcional)' })).toHaveValue('cat-9')
      expect(screen.getByRole('textbox', { name: 'Nome' })).toHaveValue('Regata Dry Fit')
      expect(aoCategoriaCriada).toHaveBeenCalledTimes(1)
      expect(aoFechar).not.toHaveBeenCalled()
    })

    it('T67 deveEnviarACategoriaCriada_quandoSalvaOProduto', async () => {
      const { mock, aoCriado } = abrir({ rotas: { 'POST /api/categorias': { status: 201, corpo: NOVA } } })
      await preencherProdutoSimples()
      await criarCategoria()
      await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Nova categoria' })).not.toBeInTheDocument())

      await userEvent.click(screen.getByRole('button', { name: 'Criar produto' }))

      await waitFor(() => expect(aoCriado).toHaveBeenCalled())
      expect(corpoEnviado(mock).categoriaId).toBe('cat-9')
    })

    it('T67 deveFecharSoOModalDeCategoria_quandoApertaEscapeComOsDoisAbertos', async () => {
      const { aoFechar } = abrir()
      await userEvent.click(screen.getByRole('button', { name: '+ Nova categoria' }))

      await userEvent.keyboard('{Escape}')

      expect(screen.queryByRole('dialog', { name: 'Nova categoria' })).not.toBeInTheDocument()
      expect(screen.getByRole('dialog', { name: 'Novo produto' })).toBeInTheDocument()
      expect(aoFechar).not.toHaveBeenCalled()
    })

    it('T67 deveMostrarOErroNoModalDeCategoria_quandoONomeJaExiste', async () => {
      abrir({
        rotas: {
          'POST /api/categorias': { status: 409, corpo: { erro: 'Já existe a categoria “Camisas”.' } },
        },
      })

      await criarCategoria()

      const modal = screen.getByRole('dialog', { name: 'Nova categoria' })
      expect(await within(modal).findByRole('alert')).toHaveTextContent('Já existe a categoria “Camisas”.')
      expect(screen.getByRole('dialog', { name: 'Novo produto' })).toBeInTheDocument()
    })
  })
})

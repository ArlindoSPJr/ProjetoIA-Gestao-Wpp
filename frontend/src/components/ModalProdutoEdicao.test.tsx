import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { categoria, fakeFetch, produtoDetalhe } from '../../test/fakes'
import type { Rotas } from '../../test/fakes'
import type { ProdutoDetalhe } from '../api/tipos'
import { ModalProduto } from './ModalProduto'

const CAMISAS = categoria({ id: 'cat-1', nome: 'Camisas' })

// Cor (Preta, Areia) x Tamanho (M, G); Areia · G não existe.
const CAMISA: ProdutoDetalhe = produtoDetalhe({
  id: 'prod-9',
  nome: 'Camisa Básica',
  descricao: 'Algodão',
  categoriaId: 'cat-1',
  versao: 4,
  opcoes: [
    { id: 'o-cor', nome: 'Cor', valores: [{ id: 'v-pre', valor: 'Preta' }, { id: 'v-are', valor: 'Areia' }] },
    { id: 'o-tam', nome: 'Tamanho', valores: [{ id: 'v-m', valor: 'M' }, { id: 'v-g', valor: 'G' }] },
  ],
  variantes: [
    { id: 'pm', sku: 'CB-PM', nome: 'Preta · M', valorIds: ['v-pre', 'v-m'], preco: 59.9, estoque: 14, ativo: true, estoqueBaixo: false },
    { id: 'pg', sku: null, nome: 'Preta · G', valorIds: ['v-pre', 'v-g'], preco: 59.9, estoque: 2, ativo: true, estoqueBaixo: true },
    { id: 'am', sku: null, nome: 'Areia · M', valorIds: ['v-are', 'v-m'], preco: 64, estoque: 0, ativo: false, estoqueBaixo: false },
  ],
})
const SALVO = produtoDetalhe({ id: 'prod-9', nome: 'Camisa Básica', versao: 5 })

function abrir(rotas: Rotas = {}, produto: ProdutoDetalhe = CAMISA) {
  const { mock } = fakeFetch({ 'PUT /api/produtos/prod-9': { status: 200, corpo: SALVO }, ...rotas })
  const props = {
    aoFechar: vi.fn(),
    aoEditado: vi.fn(),
    aoConflito: vi.fn(),
    aoNaoEncontrado: vi.fn(),
    aoCategoriaCriada: vi.fn(),
  }
  const { rerender } = render(<ModalProduto categorias={[CAMISAS]} produto={produto} {...props} />)
  const reabrirCom = (novo: ProdutoDetalhe) => rerender(<ModalProduto categorias={[CAMISAS]} produto={novo} {...props} />)
  return { mock, reabrirCom, ...props, dialogo: screen.getByRole('dialog', { name: 'Editar produto' }) }
}

const corpoEnviado = (mock: ReturnType<typeof fakeFetch>['mock']) => {
  const chamada = mock.mock.calls.find(([, init]) => init?.method === 'PUT')
  return JSON.parse(String(chamada?.[1]?.body))
}

const salvar = () => userEvent.click(screen.getByRole('button', { name: 'Salvar alterações' }))

describe('ModalProduto no modo editar', () => {
  it('T69 devePreencherOFormularioComOProdutoEMostrarOsBotoesDeEdicao_quandoAbre', () => {
    const { dialogo } = abrir()

    expect(within(dialogo).getByText('Camisa Básica · 3 variantes')).toBeInTheDocument()
    expect(within(dialogo).getByRole('textbox', { name: 'Nome' })).toHaveValue('Camisa Básica')
    expect(within(dialogo).getByRole('textbox', { name: 'Descrição' })).toHaveValue('Algodão')
    expect(within(dialogo).getByRole('combobox', { name: 'Categoria (opcional)' })).toHaveValue('cat-1')
    expect(within(dialogo).getByRole('switch', { name: 'Produto ativo' })).toBeChecked()
    expect(within(dialogo).getByRole('textbox', { name: 'SKU de Preta · M' })).toHaveValue('CB-PM')
    expect(within(dialogo).getByRole('textbox', { name: 'Preço de Preta · M' })).toHaveValue('59,90')
    expect(within(dialogo).getByRole('textbox', { name: 'Estoque de Preta · M' })).toHaveValue('14')
    expect(within(dialogo).getByRole('switch', { name: 'Variante Areia · M ativa' })).not.toBeChecked()
    expect(within(dialogo).queryByText('Areia · G')).not.toBeInTheDocument()
    expect(within(dialogo).getByRole('button', { name: 'Descartar' })).toBeInTheDocument()
    expect(within(dialogo).getByText(/Excluir um valor apaga as variantes dele/)).toBeInTheDocument()
  })

  it('T69 CA09 deveEnviarOMesmoEstoqueDoAnterior_quandoOAtendenteMudaSoOPreco', async () => {
    const { mock, aoEditado, aoFechar } = abrir()
    const preco = screen.getByRole('textbox', { name: 'Preço de Preta · M' })
    await userEvent.clear(preco)
    await userEvent.type(preco, '64,90')

    await salvar()

    await waitFor(() => expect(aoEditado).toHaveBeenCalledWith(SALVO))
    const corpo = corpoEnviado(mock)
    expect(corpo).toMatchObject({ versao: 4, nome: 'Camisa Básica', descricao: 'Algodão', categoriaId: 'cat-1', ativo: true })
    expect(corpo.variantes[0]).toEqual({
      id: 'pm', sku: 'CB-PM', preco: 64.9, estoque: 14, estoqueAnterior: 14, ativo: true, valores: ['Preta', 'M'],
    })
    expect(corpo.variantes).toHaveLength(3)
    expect(aoFechar).not.toHaveBeenCalled()
  })

  it('T68 CA06 deveMostrarLinhasNovasESoEnviarAsNovasSemId_quandoAcrescentaValor', async () => {
    const { mock, dialogo } = abrir()
    const tamanho = within(dialogo).getAllByRole('group', { name: /^Opção \d/ })[1]

    await userEvent.type(within(tamanho).getByRole('textbox', { name: 'Novo valor' }), 'GG{Enter}')

    expect(within(dialogo).getByText('Preta · GG')).toBeInTheDocument()
    expect(within(dialogo).getByText('Areia · GG')).toBeInTheDocument()
    expect(within(dialogo).getAllByText('NOVA')).toHaveLength(2)
    expect(within(dialogo).getByText('Preta · M').closest('li')).not.toHaveTextContent('NOVA')
    await userEvent.type(within(dialogo).getByRole('textbox', { name: 'Preço de Preta · GG' }), '64,90')
    await userEvent.type(within(dialogo).getByRole('textbox', { name: 'Preço de Areia · GG' }), '64,90')

    await salvar()

    await waitFor(() => expect(mock).toHaveBeenCalled())
    const corpo = corpoEnviado(mock)
    expect(corpo.opcoes[1].valores).toEqual([
      { id: 'v-m', valor: 'M' }, { id: 'v-g', valor: 'G' }, { id: null, valor: 'GG' },
    ])
    expect(corpo.variantes.map((v: { id: string | null }) => v.id)).toEqual(['pm', 'pg', null, 'am', null])
    expect(corpo.variantes[2]).toMatchObject({ estoque: 0, estoqueAnterior: null, valores: ['Preta', 'GG'] })
  })

  it('T68 CA07 devePedirOValorDasExistentes_quandoAcrescentaOpcaoNova', async () => {
    const { mock, dialogo } = abrir()
    await userEvent.click(within(dialogo).getByRole('button', { name: 'Adicionar opção' }))
    const grupos = within(dialogo).getAllByRole('group', { name: /^Opção \d/ })
    const nova = grupos[2]
    expect(within(nova).queryByRole('combobox')).not.toBeInTheDocument()
    await userEvent.type(within(nova).getByRole('textbox', { name: 'Nome da opção' }), 'Tecido')
    await userEvent.type(within(nova).getByRole('textbox', { name: 'Novo valor' }), 'Algodão{Enter}')
    await userEvent.type(within(nova).getByRole('textbox', { name: 'Novo valor' }), 'Linho{Enter}')

    await userEvent.selectOptions(within(nova).getByRole('combobox', { name: 'Valor das variantes existentes' }), 'Linho')
    await salvar()

    await waitFor(() => expect(mock).toHaveBeenCalled())
    const existentes = corpoEnviado(mock).variantes.filter((v: { id: string | null }) => v.id !== null)
    expect(existentes.map((v: { valores: string[] }) => v.valores)).toEqual([
      ['Preta', 'M', 'Linho'], ['Preta', 'G', 'Linho'], ['Areia', 'M', 'Linho'],
    ])
    expect(corpoEnviado(mock).opcoes[2]).toEqual({
      id: null, nome: 'Tecido', valores: [{ id: null, valor: 'Algodão' }, { id: null, valor: 'Linho' }],
    })
  })

  it('T68 deveNaoEnviarAVarianteExcluidaNaLixeira', async () => {
    const { mock } = abrir()

    await userEvent.click(screen.getByRole('button', { name: 'Remover variante Preta · G' }))
    await salvar()

    await waitFor(() => expect(mock).toHaveBeenCalled())
    expect(corpoEnviado(mock).variantes.map((v: { id: string }) => v.id)).toEqual(['pm', 'am'])
  })

  it('deveEnviarProdutoInativo_quandoDesligaOToggleDoProduto', async () => {
    const { mock } = abrir()

    await userEvent.click(screen.getByRole('switch', { name: 'Produto ativo' }))
    await salvar()

    await waitFor(() => expect(mock).toHaveBeenCalled())
    expect(corpoEnviado(mock).ativo).toBe(false)
  })

  it('T69 CA11 deveMostrarOAvisoDeVersaoEManterOModalAbertoComOQueFoiDigitado_quandoPutResponde409', async () => {
    const erro = 'Este produto foi alterado por outra pessoa. Recarregue para ver a versão atual.'
    const { aoConflito, aoEditado, aoFechar } = abrir({ 'PUT /api/produtos/prod-9': { status: 409, corpo: { erro } } })
    await userEvent.type(screen.getByRole('textbox', { name: 'Nome' }), ' Nova')

    await salvar()

    expect(await screen.findByRole('alert')).toHaveTextContent(erro)
    expect(aoConflito).toHaveBeenCalledTimes(1)
    expect(aoEditado).not.toHaveBeenCalled()
    expect(aoFechar).not.toHaveBeenCalled()
    expect(screen.getByRole('textbox', { name: 'Nome' })).toHaveValue('Camisa Básica Nova')
    expect(screen.getByRole('button', { name: 'Salvar alterações' })).toBeEnabled()
  })

  it('T69 CA08 CA10 deveMostrarAMensagemDoBackend_quandoPutResponde400', async () => {
    abrir({ 'PUT /api/produtos/prod-9': { status: 400, corpo: { erro: 'O nome do produto é obrigatório.' } } })

    await salvar()

    expect(await screen.findByRole('alert')).toHaveTextContent('O nome do produto é obrigatório.')
  })

  it('T69 deveFecharEAvisarOChamador_quandoPutResponde404', async () => {
    const { aoNaoEncontrado, aoEditado } = abrir({ 'PUT /api/produtos/prod-9': { status: 404, corpo: { erro: 'Produto não encontrado.' } } })

    await salvar()

    await waitFor(() => expect(aoNaoEncontrado).toHaveBeenCalledTimes(1))
    expect(aoEditado).not.toHaveBeenCalled()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('deveMostrarMensagemGenerica_quandoAFalhaNaoEDeNegocio', async () => {
    abrir({ 'PUT /api/produtos/prod-9': { status: 500 } })

    await salvar()

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível salvar o produto. Tente de novo.')
  })

  it('deveFechar_quandoClicaEmDescartar', async () => {
    const { aoFechar } = abrir()

    await userEvent.click(screen.getByRole('button', { name: 'Descartar' }))

    expect(aoFechar).toHaveBeenCalledTimes(1)
  })

  it('T69 CA11 deveReenviarAVersaoQueOModalViu_quandoOChamadorRecarregaOProdutoDepoisDoConflito', async () => {
    const erro = 'Este produto foi alterado por outra pessoa. Recarregue para ver a versão atual.'
    const { mock, reabrirCom } = abrir({ 'PUT /api/produtos/prod-9': { status: 409, corpo: { erro } } })
    await salvar()
    await screen.findByRole('alert')

    reabrirCom({ ...CAMISA, nome: 'Camisa do outro atendente', versao: 5 })
    await salvar()

    await waitFor(() => expect(mock.mock.calls.filter(([, init]) => init?.method === 'PUT')).toHaveLength(2))
    const envios = mock.mock.calls.filter(([, init]) => init?.method === 'PUT').map(([, init]) => JSON.parse(String(init?.body)))
    expect(envios.map((corpo) => corpo.versao)).toEqual([4, 4])
    expect(envios[1].nome).toBe('Camisa Básica')
  })

  it('deveNaoOferecerALixeira_quandoOProdutoNaoTemOpcoesESoTemAVarianteUnica', () => {
    const semOpcoes = produtoDetalhe({
      id: 'prod-9',
      opcoes: [],
      variantes: [{ id: 'u', sku: null, nome: 'Única', valorIds: [], preco: 10, estoque: 3, ativo: true, estoqueBaixo: false }],
    })

    abrir({}, semOpcoes)

    expect(screen.queryByRole('button', { name: /Remover variante/ })).not.toBeInTheDocument()
  })
})

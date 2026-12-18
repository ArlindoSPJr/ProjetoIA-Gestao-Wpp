import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { categoria, fakeFetch } from '../../test/fakes'
import type { Rotas } from '../../test/fakes'
import { CategoriasPage } from './CategoriasPage'

const CAMISAS = categoria({ id: 'cat-1', nome: 'Camisas', descricao: 'Camisas de algodão', quantidadeProdutos: 3 })
const LANCAMENTOS = categoria({ id: 'cat-2', nome: 'Lançamentos', descricao: null, quantidadeProdutos: 0 })

function rotas(extras: Rotas = {}) {
  return fakeFetch({ 'GET /api/categorias': { corpo: [CAMISAS, LANCAMENTOS] }, ...extras })
}

const chamadasDe = (mock: ReturnType<typeof fakeFetch>['mock'], metodo: string) =>
  mock.mock.calls.filter(([, init]) => (init?.method ?? 'GET') === metodo)

const corpoEnviado = (mock: ReturnType<typeof fakeFetch>['mock'], metodo: string) =>
  JSON.parse(String(chamadasDe(mock, metodo)[0][1]?.body))

async function abrirNovaCategoria() {
  await userEvent.click(await screen.findByRole('button', { name: 'Nova categoria' }))
  return screen.getByRole('dialog', { name: 'Nova categoria' })
}

describe('CategoriasPage', () => {
  it('deveMostrarCadaCategoriaNaTabela_quandoListaCarregada', async () => {
    rotas()

    render(<CategoriasPage />)

    const linhaCamisas = (await screen.findByText('Camisas')).closest('tr') as HTMLElement
    expect(within(linhaCamisas).getByText('Camisas de algodão')).toBeInTheDocument()
    expect(within(linhaCamisas).getByText('3')).toBeInTheDocument()
    const linhaLancamentos = screen.getByText('Lançamentos').closest('tr') as HTMLElement
    expect(within(linhaLancamentos).getByText('—')).toBeInTheDocument()
    expect(within(linhaLancamentos).getByText('0')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Categorias')
  })

  it('deveMostrarMensagem_quandoCargaFalha', async () => {
    fakeFetch({ 'GET /api/categorias': { status: 500 } })

    render(<CategoriasPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível carregar as categorias.')
  })

  it('deveMostrarCarregandoEDepoisListaVazia_quandoEmpresaSemCategorias', async () => {
    fakeFetch({ 'GET /api/categorias': { corpo: [] } })

    render(<CategoriasPage />)

    expect(screen.getByText('Carregando…')).toBeInTheDocument()
    expect(await screen.findByText('Nenhuma categoria')).toBeInTheDocument()
  })

  it('T65 deveCriarFecharERecarregar_quandoPostResponde201', async () => {
    const { mock } = rotas({
      'POST /api/categorias': { status: 201, corpo: categoria({ id: 'cat-3', nome: 'Blusas' }) },
    })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()

    await userEvent.type(within(modal).getByLabelText('Nome'), 'Blusas')
    await userEvent.type(within(modal).getByLabelText('Descrição (opcional)'), 'Blusas leves')
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(corpoEnviado(mock, 'POST')).toEqual({ nome: 'Blusas', descricao: 'Blusas leves' })
    await waitFor(() => expect(chamadasDe(mock, 'GET')).toHaveLength(2))
  })

  it('T65 deveMostrarAvisoNoModalSemFechar_quandoPostResponde409', async () => {
    const { mock } = rotas({
      'POST /api/categorias': { status: 409, corpo: { erro: 'Já existe a categoria “Camisas”.' } },
    })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()

    await userEvent.type(within(modal).getByLabelText('Nome'), 'camisas')
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))

    expect(await within(modal).findByRole('alert')).toHaveTextContent('Já existe a categoria “Camisas”.')
    expect(screen.getByRole('dialog', { name: 'Nova categoria' })).toBeInTheDocument()
    expect(within(modal).getByLabelText('Nome')).toHaveValue('camisas')
    expect(chamadasDe(mock, 'GET')).toHaveLength(1)
  })

  it('T65 deveMostrarMensagemDoBackend_quandoPostResponde400', async () => {
    rotas({ 'POST /api/categorias': { status: 400, corpo: { erro: 'Informe o nome da categoria.' } } })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()

    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))

    expect(await within(modal).findByRole('alert')).toHaveTextContent('Informe o nome da categoria.')
  })

  it('T65 deveMostrarMensagemGenerica_quandoPostFalhaSemCorpo', async () => {
    rotas({ 'POST /api/categorias': { status: 500 } })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()

    await userEvent.type(within(modal).getByLabelText('Nome'), 'Blusas')
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))

    expect(await within(modal).findByRole('alert')).toHaveTextContent('Não foi possível salvar a categoria. Tente de novo.')
  })

  it('T65 deveEditarComOsDadosAtuais_quandoPutResponde200', async () => {
    const { mock } = rotas({
      'PUT /api/categorias/cat-1': { corpo: categoria({ nome: 'Camisetas' }) },
    })
    render(<CategoriasPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Editar Camisas' }))
    const modal = screen.getByRole('dialog', { name: 'Editar categoria' })
    expect(within(modal).getByLabelText('Nome')).toHaveValue('Camisas')
    expect(within(modal).getByLabelText('Descrição (opcional)')).toHaveValue('Camisas de algodão')

    await userEvent.clear(within(modal).getByLabelText('Nome'))
    await userEvent.type(within(modal).getByLabelText('Nome'), 'Camisetas')
    await userEvent.click(within(modal).getByRole('button', { name: 'Salvar' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(corpoEnviado(mock, 'PUT')).toEqual({ nome: 'Camisetas', descricao: 'Camisas de algodão' })
    await waitFor(() => expect(chamadasDe(mock, 'GET')).toHaveLength(2))
  })

  it('T65 deveAbrirEditarComDescricaoVazia_quandoCategoriaSemDescricao', async () => {
    rotas()
    render(<CategoriasPage />)

    await userEvent.click(await screen.findByRole('button', { name: 'Editar Lançamentos' }))

    expect(screen.getByLabelText('Descrição (opcional)')).toHaveValue('')
  })

  it('T65 deveFecharERecarregar_quandoPutResponde404', async () => {
    const { mock } = rotas({ 'PUT /api/categorias/cat-1': { status: 404, corpo: { erro: 'Categoria não encontrada.' } } })
    render(<CategoriasPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Editar Camisas' }))

    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    await waitFor(() => expect(chamadasDe(mock, 'GET')).toHaveLength(2))
  })

  it('T65 deveFecharSemEnviar_quandoCancelar', async () => {
    const { mock } = rotas()
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()

    await userEvent.click(within(modal).getByRole('button', { name: 'Cancelar' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(chamadasDe(mock, 'POST')).toHaveLength(0)
  })

  it('T65 deveFecharSemEnviar_quandoClicaNoX', async () => {
    rotas()
    render(<CategoriasPage />)
    await abrirNovaCategoria()

    await userEvent.click(screen.getByRole('button', { name: 'Fechar' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('T65 deveFecharSemEnviar_quandoApertaEscape', async () => {
    rotas()
    render(<CategoriasPage />)
    await abrirNovaCategoria()

    await userEvent.keyboard('{Escape}')

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('T65 deveManterOModalAberto_quandoTentaFecharComPostEmAndamento', async () => {
    let liberar: () => void = () => {}
    rotas({
      'POST /api/categorias': () =>
        new Promise((resolver) => {
          liberar = () => resolver({ status: 201, corpo: categoria({ id: 'cat-3', nome: 'Blusas' }) })
        }),
    })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()
    await userEvent.type(within(modal).getByLabelText('Nome'), 'Blusas')
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))

    await userEvent.keyboard('{Escape}')
    await userEvent.click(screen.getByRole('button', { name: 'Fechar' }))

    expect(screen.getByRole('dialog', { name: 'Nova categoria' })).toBeInTheDocument()
    liberar()
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  })

  it('T65 deveBloquearSegundoEnvio_quandoPostEmAndamento', async () => {
    let liberar: () => void = () => {}
    const { mock } = rotas({
      'POST /api/categorias': () =>
        new Promise((resolver) => {
          liberar = () => resolver({ status: 201, corpo: categoria({ id: 'cat-3', nome: 'Blusas' }) })
        }),
    })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()
    await userEvent.type(within(modal).getByLabelText('Nome'), 'Blusas')

    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))
    expect(within(modal).getByRole('button', { name: 'Criar categoria' })).toBeDisabled()
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))
    liberar()

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(chamadasDe(mock, 'POST')).toHaveLength(1)
  })

  it('T66 deveAvisarQuantidadeDeItens_quandoCategoriaTemProdutos', async () => {
    rotas()
    render(<CategoriasPage />)

    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Camisas' }))

    const modal = screen.getByRole('dialog', { name: 'Apagar categoria?' })
    expect(within(modal).getByText('Tem certeza que deseja apagar essa categoria? Ela possui 3 itens.')).toBeInTheDocument()
    expect(within(modal).getByText('Os produtos não são apagados: eles ficam sem categoria.')).toBeInTheDocument()
  })

  it('T66 deveUsarSingular_quandoCategoriaTemUmProduto', async () => {
    fakeFetch({ 'GET /api/categorias': { corpo: [categoria({ quantidadeProdutos: 1 })] } })
    render(<CategoriasPage />)

    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Camisas' }))

    expect(screen.getByText('Tem certeza que deseja apagar essa categoria? Ela possui 1 item.')).toBeInTheDocument()
  })

  it('T66 deveOmitirAFraseDeItens_quandoCategoriaVazia', async () => {
    rotas()
    render(<CategoriasPage />)

    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Lançamentos' }))

    const modal = screen.getByRole('dialog', { name: 'Apagar categoria?' })
    expect(within(modal).getByText('Tem certeza que deseja apagar essa categoria?')).toBeInTheDocument()
    expect(within(modal).queryByText(/Ela possui/)).not.toBeInTheDocument()
  })

  it('T66 deveApagarEFecharERecarregar_quandoConfirma', async () => {
    const { mock } = rotas({ 'DELETE /api/categorias/cat-1': { status: 204 } })
    render(<CategoriasPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Camisas' }))

    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Apagar categoria' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(chamadasDe(mock, 'DELETE')).toHaveLength(1)
    await waitFor(() => expect(chamadasDe(mock, 'GET')).toHaveLength(2))
  })

  it('T66 deveNaoApagarNada_quandoCancela', async () => {
    const { mock } = rotas()
    render(<CategoriasPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Camisas' }))

    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancelar' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(chamadasDe(mock, 'DELETE')).toHaveLength(0)
  })

  it('T66 deveFecharERecarregar_quandoDeleteResponde404', async () => {
    const { mock } = rotas({ 'DELETE /api/categorias/cat-1': { status: 404, corpo: { erro: 'Categoria não encontrada.' } } })
    render(<CategoriasPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Camisas' }))

    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Apagar categoria' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    await waitFor(() => expect(chamadasDe(mock, 'GET')).toHaveLength(2))
  })

  it('T66 deveMostrarMensagemGenericaSemFechar_quandoDeleteFalha', async () => {
    rotas({ 'DELETE /api/categorias/cat-1': { status: 500 } })
    render(<CategoriasPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Camisas' }))

    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Apagar categoria' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível apagar a categoria. Tente de novo.')
    expect(screen.getByRole('dialog', { name: 'Apagar categoria?' })).toBeInTheDocument()
  })

  it('T66 deveManterOModalAberto_quandoTentaFecharComDeleteEmAndamento', async () => {
    let liberar: () => void = () => {}
    const { mock } = rotas({
      'DELETE /api/categorias/cat-1': () =>
        new Promise((resolver) => {
          liberar = () => resolver({ status: 204 })
        }),
    })
    render(<CategoriasPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Apagar Camisas' }))
    const modal = screen.getByRole('dialog')
    await userEvent.click(within(modal).getByRole('button', { name: 'Apagar categoria' }))

    await userEvent.keyboard('{Escape}')
    await userEvent.click(screen.getByRole('button', { name: 'Fechar' }))

    expect(screen.getByRole('dialog', { name: 'Apagar categoria?' })).toBeInTheDocument()
    expect(within(modal).getByRole('button', { name: 'Cancelar' })).toBeDisabled()
    liberar()
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(chamadasDe(mock, 'DELETE')).toHaveLength(1)
  })

  it('T65 deveMostrarMensagemGenerica_quandoPostResponde409SemCorpo', async () => {
    rotas({ 'POST /api/categorias': { status: 409 } })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()

    await userEvent.type(within(modal).getByLabelText('Nome'), 'Blusas')
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))

    expect(await within(modal).findByRole('alert')).toHaveTextContent('Não foi possível salvar a categoria. Tente de novo.')
  })

  it('T65 deveMostrarMensagemGenericaEReabilitar_quandoRedeFalha', async () => {
    rotas({ 'POST /api/categorias': { erro: new Error('rede fora do ar') } })
    render(<CategoriasPage />)
    const modal = await abrirNovaCategoria()

    await userEvent.type(within(modal).getByLabelText('Nome'), 'Blusas')
    await userEvent.click(within(modal).getByRole('button', { name: 'Criar categoria' }))

    expect(await within(modal).findByRole('alert')).toHaveTextContent('Não foi possível salvar a categoria. Tente de novo.')
    expect(within(modal).getByRole('button', { name: 'Criar categoria' })).toBeEnabled()
  })
})

import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { produtoDetalhe } from '../../test/fakes'
import type { ProdutoDetalhe } from '../api/tipos'
import { PainelProduto } from './PainelProduto'
import type { AcaoEstoque } from './PainelProduto'

const NOME = 'Detalhe do produto'

type Extras = { erro?: boolean; selecionado?: boolean; acao?: Partial<AcaoEstoque> }

function renderizar(produto: ProdutoDetalhe | null, extras: Extras = {}) {
  const aoFechar = vi.fn()
  const aoEditar = vi.fn()
  const acao: AcaoEstoque = {
    executar: vi.fn(async () => true),
    emAndamento: false,
    aviso: null,
    limpar: vi.fn(),
    ...extras.acao,
  }
  render(
    <PainelProduto
      selecionado={extras.selecionado ?? true}
      produto={{ dados: produto, erro: extras.erro ?? false }}
      acao={acao}
      aoFechar={aoFechar}
      aoEditar={aoEditar}
    />,
  )
  return { painel: screen.getByRole('complementary', { name: NOME }), aoFechar, aoEditar, acao }
}

const campo = (painel: HTMLElement, variante: string) =>
  within(painel).getByRole('textbox', { name: `Estoque de ${variante}` })

describe('PainelProduto', () => {
  it('T69 deveChamarAoEditar_quandoClicaEmEditarProduto', async () => {
    const { painel, aoEditar } = renderizar(produtoDetalhe())

    await userEvent.click(within(painel).getByRole('button', { name: 'Editar produto' }))

    expect(aoEditar).toHaveBeenCalledTimes(1)
  })

  it('deveMostrarOConvite_quandoNadaSelecionado', () => {
    const { painel } = renderizar(null, { selecionado: false })

    expect(painel).toHaveTextContent('Selecione um produto para ver os detalhes')
    expect(within(painel).queryByRole('button', { name: 'Fechar' })).not.toBeInTheDocument()
  })

  it('deveMostrarCarregando_quandoSemDadosNemErro', () => {
    const { painel } = renderizar(null)

    expect(painel).toHaveTextContent('Carregando…')
  })

  it('deveMostrarAFalha_quandoACargaFalhaSemDados', () => {
    const { painel } = renderizar(null, { erro: true })

    expect(painel).toHaveTextContent('Não foi possível carregar o produto.')
  })

  it('deveMostrarDadosSituacaoEVariantes_quandoProdutoCarregado', () => {
    const { painel } = renderizar(produtoDetalhe())

    expect(within(painel).getByText('Camisa Básica')).toBeInTheDocument()
    expect(within(painel).getByText('3 variantes · Cor · Tamanho')).toBeInTheDocument()
    expect(within(painel).getByText('EM ESTOQUE').closest('[data-estado]')).toHaveAttribute('data-estado', 'ok')
    expect(within(painel).getByText('Camisas')).toBeInTheDocument()
    expect(within(painel).getByText(/R\$\s49,90 – R\$\s59,90/)).toBeInTheDocument()
    expect(within(painel).getByText('Ativo, o bot oferece')).toBeInTheDocument()
    expect(within(painel).getByText('Camisa de algodão, gola redonda')).toBeInTheDocument()
    expect(within(painel).getByText('20 un.')).toBeInTheDocument()
  })

  it('deveMarcarONivelDeCadaVariante_quandoOkBaixoEInativa', () => {
    const { painel } = renderizar(produtoDetalhe())

    expect(within(painel).getByText('Preta · M').closest('li')).toHaveAttribute('data-nivel', 'ok')
    expect(within(painel).getByText('Preta · G').closest('li')).toHaveAttribute('data-nivel', 'baixo')
    expect(within(painel).getByText('Branca · G (inativa)').closest('li')).toHaveAttribute('data-nivel', 'inativa')
  })

  it('deveMarcarZerado_quandoVarianteAtivaSemEstoque', () => {
    const base = produtoDetalhe()
    const { painel } = renderizar(
      produtoDetalhe({ variantes: [{ ...base.variantes[0], estoque: 0 }] }),
    )

    expect(within(painel).getByText('Preta · M').closest('li')).toHaveAttribute('data-nivel', 'zerado')
  })

  it('deveMostrarInativoSemCategoriaESemDescricao_quandoProdutoInativoSemEssesDados', () => {
    const { painel } = renderizar(
      produtoDetalhe({
        ativo: false,
        situacao: 'INATIVO',
        categoria: null,
        categoriaId: null,
        descricao: null,
        precoMinimo: null,
        precoMaximo: null,
        opcoes: [],
      }),
    )

    expect(within(painel).getByText('Inativo, o bot não oferece')).toBeInTheDocument()
    expect(within(painel).getByText('Sem categoria')).toBeInTheDocument()
    expect(within(painel).getByText('—')).toBeInTheDocument()
    expect(within(painel).getByText('3 variantes')).toBeInTheDocument()
    expect(within(painel).queryByText('Camisa de algodão, gola redonda')).not.toBeInTheDocument()
  })

  it('deveAvisarOFechar_quandoClicaNoBotaoFechar', async () => {
    const { painel, aoFechar } = renderizar(produtoDetalhe())

    await userEvent.click(within(painel).getByRole('button', { name: 'Fechar' }))

    expect(aoFechar).toHaveBeenCalledOnce()
  })

  it('deveEscreverNoSingular_quandoOProdutoTemUmaVarianteSo', () => {
    const base = produtoDetalhe()
    const { painel } = renderizar(produtoDetalhe({ opcoes: [], variantes: [base.variantes[0]] }))

    expect(within(painel).getByText('1 variante')).toBeInTheDocument()
  })

  describe('ajustar estoque', () => {
    async function abrirEdicao(extras: Extras = {}) {
      const resultado = renderizar(produtoDetalhe(), extras)
      await userEvent.click(within(resultado.painel).getByRole('button', { name: 'Ajustar estoque' }))
      return resultado
    }

    it('T70 deveListarTodasAsVariantesComSalvarDesabilitado_quandoEntraNoModoEdicao', async () => {
      const { painel } = await abrirEdicao()

      expect(within(painel).getByText('Ajustar estoque', { selector: 'div' })).toBeInTheDocument()
      expect(campo(painel, 'Preta · M')).toHaveValue('12')
      expect(campo(painel, 'Preta · G')).toHaveValue('2')
      expect(campo(painel, 'Branca · G (inativa)')).toHaveValue('0')
      expect(within(painel).getByRole('button', { name: 'Salvar estoque' })).toBeDisabled()
      expect(within(painel).getByText('Variantes alteradas').nextElementSibling).toHaveTextContent('0')
    })

    it('T70 deveEnviarSoAsAlteradasEContar_quandoMudaDuasVariantes', async () => {
      const { painel, acao } = await abrirEdicao()

      await userEvent.clear(campo(painel, 'Preta · M'))
      await userEvent.type(campo(painel, 'Preta · M'), '20')
      await userEvent.clear(campo(painel, 'Preta · G'))
      await userEvent.type(campo(painel, 'Preta · G'), '0')

      expect(within(painel).getByText('Variantes alteradas').nextElementSibling).toHaveTextContent('2')
      expect(within(painel).getByText('antes: 12')).toBeInTheDocument()
      expect(within(painel).getByText('antes: 2')).toBeInTheDocument()
      // o total do produto (20 un.) segue as ativas: +8 e −2
      expect(within(painel).getByText('26 un.')).toBeInTheDocument()
      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))
      expect(acao.executar).toHaveBeenCalledWith([
        { varianteId: 'var-1', estoqueAnterior: 12, estoqueNovo: 20 },
        { varianteId: 'var-2', estoqueAnterior: 2, estoqueNovo: 0 },
      ])
    })

    it('T70 deveSairDaEdicaoMostrandoOsDados_quandoSalvaComSucesso', async () => {
      const { painel } = await abrirEdicao()
      await userEvent.type(campo(painel, 'Preta · M'), '1')

      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))

      expect(await within(painel).findByRole('button', { name: 'Ajustar estoque' })).toBeInTheDocument()
      expect(within(painel).queryByRole('textbox')).not.toBeInTheDocument()
    })

    it('T70 deveContinuarEmEdicaoComOAviso_quandoSalvarNaoGrava', async () => {
      const executar = vi.fn(async () => false)
      const { painel } = await abrirEdicao({ acao: { executar, aviso: 'O estoque de Preta · M mudou (agora 13).' } })
      await userEvent.type(campo(painel, 'Preta · M'), '1')

      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))

      expect(executar).toHaveBeenCalledOnce()
      expect(within(painel).getByRole('alert')).toHaveTextContent('O estoque de Preta · M mudou (agora 13).')
      expect(campo(painel, 'Preta · M')).toHaveValue('121')
    })

    it('T70 deveVoltarParaALeituraSemEnviar_quandoCancela', async () => {
      const { painel, acao } = await abrirEdicao()
      await userEvent.type(campo(painel, 'Preta · M'), '9')

      await userEvent.click(within(painel).getByRole('button', { name: 'Cancelar' }))

      expect(acao.executar).not.toHaveBeenCalled()
      expect(acao.limpar).toHaveBeenCalledOnce()
      expect(within(painel).getByRole('button', { name: 'Ajustar estoque' })).toBeInTheDocument()
      expect(within(painel).getByText('12 un.')).toBeInTheDocument()
    })

    it('T70 deveManterSalvarDesabilitado_quandoOTextoNaoEInteiroOuVoltaAoValorVisto', async () => {
      const { painel } = await abrirEdicao()
      const salvar = within(painel).getByRole('button', { name: 'Salvar estoque' })

      await userEvent.clear(campo(painel, 'Preta · M'))
      expect(campo(painel, 'Preta · M')).toBeInvalid()
      expect(salvar).toBeDisabled()

      await userEvent.type(campo(painel, 'Preta · M'), '1,5')
      expect(campo(painel, 'Preta · M')).toBeInvalid()
      expect(salvar).toBeDisabled()

      await userEvent.clear(campo(painel, 'Preta · M'))
      await userEvent.type(campo(painel, 'Preta · M'), '99999999999999999999')
      expect(campo(painel, 'Preta · M')).toBeInvalid()
      expect(salvar).toBeDisabled()

      await userEvent.clear(campo(painel, 'Preta · M'))
      await userEvent.type(campo(painel, 'Preta · M'), '12')
      expect(campo(painel, 'Preta · M')).toBeValid()
      expect(salvar).toBeDisabled()
    })

    it('T70 deveEnviarOAjusteDaVarianteInativaSemMexerNoTotal_quandoEditaEla', async () => {
      const { painel, acao } = await abrirEdicao()

      await userEvent.clear(campo(painel, 'Branca · G (inativa)'))
      await userEvent.type(campo(painel, 'Branca · G (inativa)'), '5')

      expect(within(painel).getByText('20 un.')).toBeInTheDocument()
      await userEvent.click(within(painel).getByRole('button', { name: 'Salvar estoque' }))
      expect(acao.executar).toHaveBeenCalledWith([{ varianteId: 'var-3', estoqueAnterior: 0, estoqueNovo: 5 }])
    })

    it('T70 deveBloquearOsControles_quandoSalvando', async () => {
      const { painel } = await abrirEdicao({ acao: { emAndamento: true } })

      expect(campo(painel, 'Preta · M')).toBeDisabled()
      expect(within(painel).getByRole('button', { name: 'Cancelar' })).toBeDisabled()
    })
  })
})

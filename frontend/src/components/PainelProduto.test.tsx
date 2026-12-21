import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { produtoDetalhe } from '../../test/fakes'
import type { ProdutoDetalhe } from '../api/tipos'
import { PainelProduto } from './PainelProduto'

const NOME = 'Detalhe do produto'

function renderizar(produto: ProdutoDetalhe | null, extras: { erro?: boolean; selecionado?: boolean } = {}) {
  const aoFechar = vi.fn()
  render(
    <PainelProduto
      selecionado={extras.selecionado ?? true}
      produto={{ dados: produto, erro: extras.erro ?? false }}
      aoFechar={aoFechar}
    />,
  )
  return { painel: screen.getByRole('complementary', { name: NOME }), aoFechar }
}

describe('PainelProduto', () => {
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
})

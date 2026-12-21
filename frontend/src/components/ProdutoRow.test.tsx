import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { produtoNaLista } from '../../test/fakes'
import { ProdutoRow } from './ProdutoRow'

function renderizar(selecionado = false) {
  const aoSelecionar = vi.fn()
  render(
    <table>
      <tbody>
        <ProdutoRow produto={produtoNaLista()} selecionado={selecionado} aoSelecionar={aoSelecionar} />
      </tbody>
    </table>,
  )
  return { linha: screen.getByRole('row'), aoSelecionar }
}

describe('ProdutoRow', () => {
  it('deveSelecionar_quandoClicaNaLinha', async () => {
    const { linha, aoSelecionar } = renderizar()

    await userEvent.click(linha)

    expect(aoSelecionar).toHaveBeenCalledOnce()
  })

  it.each(['{Enter}', ' '])('deveSelecionar_quandoTeclaFocadaE%s', async (tecla) => {
    const { linha, aoSelecionar } = renderizar()
    linha.focus()

    await userEvent.keyboard(tecla)

    expect(aoSelecionar).toHaveBeenCalledOnce()
  })

  it('deveIgnorarOutrasTeclas_quandoLinhaFocada', async () => {
    const { linha, aoSelecionar } = renderizar()
    linha.focus()

    await userEvent.keyboard('a')

    expect(aoSelecionar).not.toHaveBeenCalled()
  })

  it('deveMarcarComoAtual_quandoSelecionada', () => {
    const { linha } = renderizar(true)

    expect(linha).toHaveAttribute('aria-current', 'true')
  })
})

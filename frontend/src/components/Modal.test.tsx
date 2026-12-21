import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { Modal } from './Modal'

// O modal de baixo já aberto e, ao clicar, o de cima por cima dele (como a nova categoria sobre o produto).
function Empilhados({ aoFecharDeBaixo, aoFecharDeCima }: { aoFecharDeBaixo: () => void; aoFecharDeCima: () => void }) {
  const [contador, setContador] = useState(0)
  const [cima, setCima] = useState(false)
  return (
    <Modal
      titulo="De baixo"
      aoFechar={aoFecharDeBaixo}
      acoes={
        <>
          <button onClick={() => setContador(contador + 1)}>Tocar {contador}</button>
          <button onClick={() => setCima(true)}>Abrir o de cima</button>
        </>
      }
    >
      {cima && (
        <Modal titulo="De cima" aoFechar={aoFecharDeCima} acoes={null}>
          conteúdo
        </Modal>
      )}
    </Modal>
  )
}

async function abrirOsDois(aoFecharDeBaixo: () => void, aoFecharDeCima: () => void) {
  render(<Empilhados aoFecharDeBaixo={aoFecharDeBaixo} aoFecharDeCima={aoFecharDeCima} />)
  await userEvent.click(screen.getByRole('button', { name: 'Abrir o de cima' }))
}

describe('Modal', () => {
  it('T67 deveFecharSoOModalDeCima_quandoApertaEscapeComDoisAbertos', async () => {
    const aoFecharDeBaixo = vi.fn()
    const aoFecharDeCima = vi.fn()
    await abrirOsDois(aoFecharDeBaixo, aoFecharDeCima)

    await userEvent.keyboard('{Escape}')

    expect(aoFecharDeCima).toHaveBeenCalledTimes(1)
    expect(aoFecharDeBaixo).not.toHaveBeenCalled()
  })

  it('T67 deveContinuarFechandoSoOModalDeCima_quandoOModalDeBaixoRenderizaDeNovo', async () => {
    const aoFecharDeBaixo = vi.fn()
    const aoFecharDeCima = vi.fn()
    await abrirOsDois(aoFecharDeBaixo, aoFecharDeCima)
    await userEvent.click(screen.getByRole('button', { name: 'Tocar 0' }))

    await userEvent.keyboard('{Escape}')

    expect(aoFecharDeCima).toHaveBeenCalledTimes(1)
    expect(aoFecharDeBaixo).not.toHaveBeenCalled()
  })

  it('T67 deveFecharOModalDeBaixo_quandoOModalDeCimaJaFechou', async () => {
    const aoFecharDeBaixo = vi.fn()
    const { rerender } = render(
      <Modal titulo="De baixo" aoFechar={aoFecharDeBaixo} acoes={null}>
        <Modal titulo="De cima" aoFechar={vi.fn()} acoes={null}>
          conteúdo
        </Modal>
      </Modal>,
    )
    rerender(
      <Modal titulo="De baixo" aoFechar={aoFecharDeBaixo} acoes={null}>
        sem o de cima
      </Modal>,
    )

    await userEvent.keyboard('{Escape}')

    expect(aoFecharDeBaixo).toHaveBeenCalledTimes(1)
  })
})

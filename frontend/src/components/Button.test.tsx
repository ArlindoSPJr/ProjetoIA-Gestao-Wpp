import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { Button } from './Button'

describe('Button', () => {
  it('deveUsarTomPrimary_quandoNaoInformarTom', () => {
    render(<Button label="Salvar" />)

    expect(screen.getByRole('button', { name: 'Salvar' })).toHaveAttribute('data-tone', 'primary')
  })

  it('deveExporTomInformado_quandoTomForInformado', () => {
    render(<Button tone="ghost" label="Cancelar" />)

    expect(screen.getByRole('button', { name: 'Cancelar' })).toHaveAttribute('data-tone', 'ghost')
  })

  it('deveChamarOnClick_quandoClicar', async () => {
    const aoClicar = vi.fn()
    render(<Button label="Salvar" onClick={aoClicar} />)

    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(aoClicar).toHaveBeenCalledTimes(1)
  })

  it('deveNaoQuebrar_quandoClicarSemOnClick', async () => {
    render(<Button label="Salvar" />)

    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(screen.getByRole('button', { name: 'Salvar' })).toBeInTheDocument()
  })
})

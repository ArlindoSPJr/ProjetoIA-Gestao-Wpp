import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Badge } from './Badge'

describe('Badge', () => {
  it('deveMostrarLabelComEstado_quandoEstadoInformado', () => {
    const { container } = render(<Badge estado="espera" label="AGUARDANDO" />)

    expect(screen.getByText('AGUARDANDO')).toBeInTheDocument()
    expect(container.firstElementChild).toHaveAttribute('data-estado', 'espera')
  })

  it('deveUsarEstadoNeutro_quandoEstadoOmitido', () => {
    const { container } = render(<Badge label="ENCERRADA" />)

    expect(container.firstElementChild).toHaveAttribute('data-estado', 'neutro')
  })
})

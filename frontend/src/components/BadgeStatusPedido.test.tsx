import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { StatusPedido } from '../api/tipos'
import { BadgeStatusPedido } from './BadgeStatusPedido'

describe('BadgeStatusPedido', () => {
  it.each<[StatusPedido, string, string]>([
    ['AGUARDANDO_VALIDACAO', 'Aguardando validação', 'espera'],
    ['AGUARDANDO_PAGAMENTO', 'Aguardando pagamento', 'neutro'],
    ['CONCLUIDO', 'Concluído', 'ok'],
    ['CANCELADO', 'Cancelado', 'neutro'],
  ])('deveUsarOEstadoDoBadge_quandoStatus%s', (status, texto, estado) => {
    render(<BadgeStatusPedido status={status} />)

    expect(screen.getByText(texto).closest('[data-estado]')).toHaveAttribute('data-estado', estado)
  })
})

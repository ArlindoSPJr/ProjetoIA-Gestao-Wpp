import type { SituacaoProduto } from '../api/tipos'
import { Badge } from './Badge'
import type { EstadoBadge } from './Badge'

const SELO: Record<SituacaoProduto, { estado: EstadoBadge; label: string }> = {
  INATIVO: { estado: 'neutro', label: 'INATIVO' },
  ESGOTADO: { estado: 'neutro', label: 'ESGOTADO' },
  ESTOQUE_BAIXO: { estado: 'espera', label: 'ESTOQUE BAIXO' },
  EM_ESTOQUE: { estado: 'ok', label: 'EM ESTOQUE' },
}

export function BadgeSituacao({ situacao }: { situacao: SituacaoProduto }) {
  return <Badge estado={SELO[situacao].estado} label={SELO[situacao].label} />
}

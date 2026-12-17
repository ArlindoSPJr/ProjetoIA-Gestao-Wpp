import type { StatusPedido } from '../api/tipos'
import { textoStatusPedido } from '../dominio/formatacao'
import { Badge } from './Badge'
import type { EstadoBadge } from './Badge'

const BADGE_DO_STATUS: Record<StatusPedido, EstadoBadge> = {
  AGUARDANDO_VALIDACAO: 'espera',
  AGUARDANDO_PAGAMENTO: 'neutro',
  CONCLUIDO: 'ok',
  CANCELADO: 'neutro',
}

export function BadgeStatusPedido({ status }: { status: StatusPedido }) {
  return <Badge estado={BADGE_DO_STATUS[status]} label={textoStatusPedido(status)} />
}

import type { EstadoConversa } from '../api/tipos'
import { iniciais } from '../dominio/formatacao'
import { Avatar } from './Avatar'
import { Badge } from './Badge'
import type { EstadoBadge } from './Badge'
import styles from './PanelHeader.module.css'

type Props = { nome: string; telefone: string; estado: EstadoConversa }

const BADGE_DO_ESTADO: Record<EstadoConversa, EstadoBadge> = {
  AGUARDANDO_HUMANO: 'espera',
  HUMANO: 'humano',
  BOT: 'bot',
}

export function PanelHeader({ nome, telefone, estado }: Props) {
  return (
    <header className={styles.cabecalho}>
      <Avatar tom="acento" iniciais={iniciais(nome)} />
      <div className={styles.quem}>
        <div className={styles.nome}>{nome}</div>
        <div className={styles.telefone}>{telefone}</div>
      </div>
      <Badge estado={BADGE_DO_ESTADO[estado]} label={estado} />
    </header>
  )
}

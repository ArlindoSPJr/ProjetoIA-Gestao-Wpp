import styles from './Badge.module.css'

export type EstadoBadge = 'bot' | 'espera' | 'humano' | 'ok' | 'neutro'

type Props = { estado?: EstadoBadge; label: string }

export function Badge({ estado = 'neutro', label }: Props) {
  return (
    <span className={styles.badge} data-estado={estado}>
      <i className={styles.ponto} />
      <span>{label}</span>
    </span>
  )
}

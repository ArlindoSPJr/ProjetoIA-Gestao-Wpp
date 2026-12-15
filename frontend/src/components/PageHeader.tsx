import type { ReactNode } from 'react'
import styles from './PageHeader.module.css'

type Props = { titulo: string; acoes?: ReactNode }

export function PageHeader({ titulo, acoes }: Props) {
  return (
    <header className={styles.cabecalho}>
      <h1 className={styles.titulo}>{titulo}</h1>
      {acoes !== undefined && <div className={styles.acoes}>{acoes}</div>}
    </header>
  )
}

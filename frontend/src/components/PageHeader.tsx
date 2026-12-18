import type { ReactNode } from 'react'
import styles from './PageHeader.module.css'

// `acoes` é o canto direito do cabeçalho (ex.: o botão "Nova categoria").
export function PageHeader({ titulo, acoes }: { titulo: string; acoes?: ReactNode }) {
  return (
    <header className={styles.cabecalho}>
      <h1 className={styles.titulo}>{titulo}</h1>
      {acoes}
    </header>
  )
}

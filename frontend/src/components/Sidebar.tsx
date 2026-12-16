import type { ReactNode } from 'react'
import styles from './Sidebar.module.css'

export function Sidebar({ children }: { children: ReactNode }) {
  return (
    <nav className={styles.sidebar}>
      <div className={styles.marca}>
        <div className={styles.logo}>GP</div>
        <div className={styles.nome}>Gestão Wpp</div>
      </div>
      <div className={styles.grupo}>MENU PRINCIPAL</div>
      <div className={styles.menu}>{children}</div>
    </nav>
  )
}

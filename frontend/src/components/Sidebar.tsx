import type { ReactNode } from 'react'
import styles from './Sidebar.module.css'

// `loja`: os itens do grupo LOJA (ajustes da empresa), embaixo do menu principal; sem itens, o grupo não aparece.
export function Sidebar({ children, loja }: { children: ReactNode; loja?: ReactNode }) {
  return (
    <nav className={styles.sidebar}>
      <div className={styles.marca}>
        <div className={styles.logo}>GP</div>
        <div className={styles.nome}>Gestão Wpp</div>
      </div>
      <div className={styles.grupo}>MENU PRINCIPAL</div>
      <div className={styles.menu}>{children}</div>
      {loja !== undefined && (
        <>
          <div className={`${styles.grupo} ${styles.grupoLoja}`}>LOJA</div>
          <div className={styles.menu}>{loja}</div>
        </>
      )}
    </nav>
  )
}

import type { ReactNode } from 'react'
import styles from './NavItem.module.css'

type Icone = 'atendimentos' | 'pedidos' | 'categorias'

type Props = { ativo?: boolean; icone: Icone; label: string; aoClicar?: () => void }

// Atendimentos: as três barras do quadro; Pedidos: a sacola do Doop; Categorias: a etiqueta do protótipo.
const DESENHO: Record<Icone, ReactNode> = {
  atendimentos: (
    <>
      <rect x="3" y="3" width="5" height="18" rx="1.5" />
      <rect x="10" y="3" width="5" height="12" rx="1.5" />
      <rect x="17" y="3" width="4" height="8" rx="1.5" />
    </>
  ),
  pedidos: (
    <>
      <path d="M6 7h12l1 13H5z" />
      <path d="M9 7a3 3 0 0 1 6 0" />
    </>
  ),
  categorias: (
    <>
      <path d="M20.6 13.4 13.4 20.6a2 2 0 0 1-2.8 0L3 13V3h10l7.6 7.6a2 2 0 0 1 0 2.8z" />
      <circle cx="7.5" cy="7.5" r="1.5" />
    </>
  ),
}

export function NavItem({ ativo = false, icone, label, aoClicar }: Props) {
  return (
    <a
      className={styles.item}
      href="#"
      data-ativo={ativo ? 'sim' : 'nao'}
      data-icone={icone}
      aria-current={ativo ? 'page' : undefined}
      onClick={(evento) => {
        // troca de tela sem recarregar a página
        evento.preventDefault()
        aoClicar?.()
      }}
    >
      <svg
        className={styles.icone}
        width="18"
        height="18"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        {DESENHO[icone]}
      </svg>
      <span className={styles.label}>{label}</span>
    </a>
  )
}

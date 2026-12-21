import type { ReactNode } from 'react'
import styles from './NavItem.module.css'

type Icone = 'atendimentos' | 'pedidos' | 'produtos' | 'categorias' | 'config'

type Props = { ativo?: boolean; icone: Icone; label: string; aoClicar?: () => void }

// Atendimentos: as três barras do quadro; Pedidos: a sacola do Doop; Produtos: a caixa; Categorias: a etiqueta; Configurações: a engrenagem.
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
  produtos: (
    <>
      <path d="M21 8 12 3 3 8v8l9 5 9-5z" />
      <path d="m3 8 9 5 9-5M12 13v8" />
    </>
  ),
  categorias: (
    <>
      <path d="M20.6 13.4 13.4 20.6a2 2 0 0 1-2.8 0L3 13V3h10l7.6 7.6a2 2 0 0 1 0 2.8z" />
      <circle cx="7.5" cy="7.5" r="1.5" />
    </>
  ),
  config: (
    <>
      <circle cx="12" cy="12" r="3" />
      <path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9 7 7M17 17l2.1 2.1M4.9 19.1 7 17M17 7l2.1-2.1" />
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

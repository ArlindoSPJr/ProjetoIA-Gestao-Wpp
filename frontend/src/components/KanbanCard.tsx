import type { ReactNode } from 'react'
import styles from './KanbanCard.module.css'

type Props = {
  nome: string
  telefone: string
  preview: string
  carrinho: string
  tempo: string
  selecionado?: boolean
  avatar: ReactNode
  badge?: ReactNode
}

export function KanbanCard({
  nome,
  telefone,
  preview,
  carrinho,
  tempo,
  selecionado = false,
  avatar,
  badge,
}: Props) {
  return (
    <div className={styles.cartao} data-selecionado={selecionado ? 'sim' : 'nao'}>
      <div className={styles.topo}>
        {avatar}
        <div className={styles.quem}>
          <div className={styles.nome}>{nome}</div>
          <div className={styles.telefone}>{telefone}</div>
        </div>
      </div>
      {badge && <span className={styles.selo}>{badge}</span>}
      {preview !== '' && <p className={styles.previa}>{preview}</p>}
      <div className={styles.rodape}>
        <span className={styles.carrinho}>
          <svg
            width="14"
            height="14"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.8"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <circle cx="9" cy="20" r="1.4" />
            <circle cx="18" cy="20" r="1.4" />
            <path d="M2 3h3l2.6 12.4a2 2 0 0 0 2 1.6h8.2a2 2 0 0 0 2-1.5L21.5 8H6" />
          </svg>
          <span>{carrinho}</span>
        </span>
        {tempo !== '' && <span className={styles.tempo}>{tempo}</span>}
      </div>
    </div>
  )
}

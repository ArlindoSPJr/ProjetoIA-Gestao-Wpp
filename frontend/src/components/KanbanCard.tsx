import type { ReactNode } from 'react'
import styles from './KanbanCard.module.css'

type Props = {
  nome: string
  telefone: string
  preview: string
  tempo: string
  selecionado?: boolean
  avatar: ReactNode
}

export function KanbanCard({
  nome,
  telefone,
  preview,
  tempo,
  selecionado = false,
  avatar,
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
      {preview !== '' && <p className={styles.previa}>{preview}</p>}
      {tempo !== '' && (
        <div className={styles.rodape}>
          <span className={styles.tempo}>{tempo}</span>
        </div>
      )}
    </div>
  )
}

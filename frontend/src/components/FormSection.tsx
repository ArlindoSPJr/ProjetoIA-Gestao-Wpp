import type { ReactNode } from 'react'
import styles from './FormSection.module.css'

// Bloco de formulário do protótipo: cartão com título e subtítulo no cabeçalho e os campos embaixo.
export function FormSection({ titulo, subtitulo, children }: { titulo: string; subtitulo: string; children: ReactNode }) {
  return (
    <section className={styles.secao} aria-label={titulo}>
      <header className={styles.cabecalho}>
        <h2 className={styles.titulo}>{titulo}</h2>
        <p className={styles.subtitulo}>{subtitulo}</p>
      </header>
      <div className={styles.conteudo}>{children}</div>
    </section>
  )
}

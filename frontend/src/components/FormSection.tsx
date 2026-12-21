import type { ReactNode } from 'react'
import styles from './FormSection.module.css'

type Props = {
  titulo: string
  subtitulo: string
  // Botão no canto direito do cabeçalho (ex.: "Adicionar opção").
  acoes?: ReactNode
  children: ReactNode
}

// Bloco de formulário do protótipo: cartão com título e subtítulo no cabeçalho e os campos embaixo.
export function FormSection({ titulo, subtitulo, acoes, children }: Props) {
  return (
    <section className={styles.secao} aria-label={titulo}>
      <header className={styles.cabecalho}>
        <div>
          <h2 className={styles.titulo}>{titulo}</h2>
          <p className={styles.subtitulo}>{subtitulo}</p>
        </div>
        {acoes}
      </header>
      <div className={styles.conteudo}>{children}</div>
    </section>
  )
}

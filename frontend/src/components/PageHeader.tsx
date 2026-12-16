import styles from './PageHeader.module.css'

export function PageHeader({ titulo }: { titulo: string }) {
  return (
    <header className={styles.cabecalho}>
      <h1 className={styles.titulo}>{titulo}</h1>
    </header>
  )
}

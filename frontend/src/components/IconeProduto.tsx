import styles from './IconeProduto.module.css'

// Caixa estilizada que marca o produto na linha da tabela e no topo do painel.
export function IconeProduto() {
  return (
    <span className={styles.icone} aria-hidden="true">
      <svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinejoin="round">
        <path d="M12 3 4 7.5v9L12 21l8-4.5v-9L12 3Z" />
        <path d="m4 7.5 8 4.5 8-4.5M12 12v9" />
      </svg>
    </span>
  )
}

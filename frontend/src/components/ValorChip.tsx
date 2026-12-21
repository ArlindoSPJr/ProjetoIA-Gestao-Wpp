import styles from './ValorChip.module.css'

// `novo` destaca o valor que ainda não foi salvo (modo editar).
type Props = { texto: string; aoRemover: () => void; disabled?: boolean; novo?: boolean }

// Um valor de uma opção (ex.: Preta), com o × para tirá-lo.
export function ValorChip({ texto, aoRemover, disabled = false, novo = false }: Props) {
  return (
    <span className={styles.chip} data-novo={novo}>
      <span>{texto}</span>
      <button type="button" className={styles.remover} aria-label={`Remover valor ${texto}`} disabled={disabled} onClick={aoRemover}>
        <svg width="10" height="10" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" aria-hidden="true">
          <path d="M18 6 6 18M6 6l12 12" />
        </svg>
      </button>
    </span>
  )
}

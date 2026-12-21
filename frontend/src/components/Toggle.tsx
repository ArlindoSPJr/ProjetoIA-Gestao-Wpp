import styles from './Toggle.module.css'

type Props = { rotulo: string; ligado: boolean; aoMudar: (ligado: boolean) => void; disabled?: boolean }

// Liga e desliga (ex.: variante ativa). O `rotulo` é o nome acessível; a bolinha é só visual.
export function Toggle({ rotulo, ligado, aoMudar, disabled = false }: Props) {
  return (
    <button
      type="button"
      role="switch"
      className={styles.toggle}
      aria-checked={ligado}
      aria-label={rotulo}
      disabled={disabled}
      onClick={() => aoMudar(!ligado)}
    >
      <span className={styles.bola} aria-hidden="true" />
    </button>
  )
}

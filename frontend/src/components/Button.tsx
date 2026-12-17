import styles from './Button.module.css'

export type TomBotao = 'primary' | 'ghost' | 'quiet'

type Props = { tone?: TomBotao; label: string; onClick?: () => void; disabled?: boolean }

export function Button({ tone = 'primary', label, onClick, disabled = false }: Props) {
  return (
    <button type="button" className={styles.botao} data-tone={tone} onClick={onClick} disabled={disabled}>
      <span>{label}</span>
    </button>
  )
}

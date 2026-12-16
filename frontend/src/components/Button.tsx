import styles from './Button.module.css'

export type TomBotao = 'primary' | 'ghost' | 'quiet'

type Props = { tone?: TomBotao; label: string; onClick?: () => void }

export function Button({ tone = 'primary', label, onClick }: Props) {
  return (
    <button type="button" className={styles.botao} data-tone={tone} onClick={onClick}>
      <span>{label}</span>
    </button>
  )
}

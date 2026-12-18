import styles from './Aviso.module.css'

type Props = { tom?: 'erro' | 'info'; texto: string }

// Faixa de mensagem dentro de um painel ou modal: `erro` (algo não foi salvo) é lido como alerta; `info` é só explicação.
export function Aviso({ tom = 'erro', texto }: Props) {
  return (
    <div className={styles.aviso} data-tom={tom} role={tom === 'erro' ? 'alert' : undefined}>
      <svg
        width="16"
        height="16"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        aria-hidden="true"
      >
        <circle cx="12" cy="12" r="9" />
        <path d="M12 8v5M12 16h.01" />
      </svg>
      <span>{texto}</span>
    </div>
  )
}

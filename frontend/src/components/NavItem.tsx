import styles from './NavItem.module.css'

type Props = { ativo?: boolean; icone: 'atendimentos'; label: string }

// Só o ícone da página Atendimentos (as três barras do Doop) existe nesta fatia.
export function NavItem({ ativo = false, icone, label }: Props) {
  return (
    <a
      className={styles.item}
      data-ativo={ativo ? 'sim' : 'nao'}
      data-icone={icone}
      aria-current={ativo ? 'page' : undefined}
    >
      <svg
        className={styles.icone}
        width="18"
        height="18"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <rect x="3" y="3" width="5" height="18" rx="1.5" />
        <rect x="10" y="3" width="5" height="12" rx="1.5" />
        <rect x="17" y="3" width="4" height="8" rx="1.5" />
      </svg>
      <span className={styles.label}>{label}</span>
    </a>
  )
}

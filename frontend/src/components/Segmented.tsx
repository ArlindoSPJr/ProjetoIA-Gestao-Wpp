import styles from './Segmented.module.css'

type Opcao<T extends string> = { valor: T; label: string }

type Props<T extends string> = {
  rotulo: string
  opcoes: Opcao<T>[]
  valor: T
  aoMudar: (valor: T) => void
}

type PropsTab = { label: string; ativa: boolean; aoClicar: () => void }

function Tab({ label, ativa, aoClicar }: PropsTab) {
  return (
    <button type="button" role="tab" className={styles.tab} aria-selected={ativa} onClick={aoClicar}>
      {label}
    </button>
  )
}

export function Segmented<T extends string>({ rotulo, opcoes, valor, aoMudar }: Props<T>) {
  return (
    <div className={styles.segmentado} role="tablist" aria-label={rotulo}>
      {opcoes.map((opcao) => (
        <Tab
          key={opcao.valor}
          label={opcao.label}
          ativa={opcao.valor === valor}
          aoClicar={() => aoMudar(opcao.valor)}
        />
      ))}
    </div>
  )
}

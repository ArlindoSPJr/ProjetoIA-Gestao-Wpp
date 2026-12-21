import styles from './FiltroSelect.module.css'

type Opcao = { valor: string; label: string }

type Props = { rotulo: string; valor: string; opcoes: Opcao[]; aoMudar: (valor: string) => void }

// Select compacto de filtro no cabeçalho: o rótulo em cinza e o valor escolhido.
export function FiltroSelect({ rotulo, valor, opcoes, aoMudar }: Props) {
  return (
    <label className={styles.filtro}>
      <span className={styles.rotulo} aria-hidden="true">
        {rotulo}
      </span>
      <select className={styles.select} aria-label={rotulo} value={valor} onChange={(evento) => aoMudar(evento.target.value)}>
        {opcoes.map((opcao) => (
          <option key={opcao.valor} value={opcao.valor}>
            {opcao.label}
          </option>
        ))}
      </select>
    </label>
  )
}

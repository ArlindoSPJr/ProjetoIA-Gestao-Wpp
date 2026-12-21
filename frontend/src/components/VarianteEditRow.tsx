import type { DadosLinha, LinhaVariante } from '../dominio/produtoForm'
import styles from './VarianteEditRow.module.css'
import { Toggle } from './Toggle'

type Props = {
  linha: LinhaVariante
  dados: DadosLinha
  disabled?: boolean
  aoMudar: (parcial: Partial<DadosLinha>) => void
  // Ausente na linha única de um produto sem opções: sem ela o produto ficaria sem variante.
  aoRemover?: () => void
  // Variante que ainda não existe (modo editar): leva o selo NOVA.
  nova?: boolean
}

// Os títulos das colunas, na mesma grade das linhas.
export function VarianteEditCabecalho() {
  return (
    <div className={styles.cabecalho} aria-hidden="true">
      <span>Ativa</span>
      <span>Variante</span>
      <span>SKU</span>
      <span>Preço</span>
      <span>Estoque</span>
      <span />
    </div>
  )
}

// Uma variante no modal de produto: ativa, nome (a combinação), SKU, preço, estoque e a lixeira.
export function VarianteEditRow({ linha, dados, disabled = false, aoMudar, aoRemover, nova = false }: Props) {
  return (
    <li className={styles.linha} data-inativa={!dados.ativa}>
      <Toggle rotulo={`Variante ${linha.nome} ativa`} ligado={dados.ativa} disabled={disabled} aoMudar={(ativa) => aoMudar({ ativa })} />
      <span className={styles.nome}>
        {linha.nome}
        {nova && <span className={styles.nova}>NOVA</span>}
      </span>
      <input
        className={styles.campo}
        type="text"
        aria-label={`SKU de ${linha.nome}`}
        value={dados.sku}
        disabled={disabled}
        onChange={(evento) => aoMudar({ sku: evento.target.value })}
      />
      <span className={styles.preco}>
        <span className={styles.prefixo} aria-hidden="true">
          R$
        </span>
        <input
          className={styles.campoPreco}
          type="text"
          inputMode="decimal"
          placeholder="0,00"
          aria-label={`Preço de ${linha.nome}`}
          value={dados.preco}
          disabled={disabled}
          onChange={(evento) => aoMudar({ preco: evento.target.value })}
        />
      </span>
      <input
        className={`${styles.campo} ${styles.numero}`}
        type="text"
        inputMode="numeric"
        aria-label={`Estoque de ${linha.nome}`}
        value={dados.estoque}
        disabled={disabled}
        onChange={(evento) => aoMudar({ estoque: evento.target.value })}
      />
      {aoRemover === undefined ? (
        <span />
      ) : (
        <button type="button" className={styles.lixeira} aria-label={`Remover variante ${linha.nome}`} disabled={disabled} onClick={aoRemover}>
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M4 7h16M10 11v6M14 11v6M6 7l1 12h10l1-12M9 7V4h6v3" />
          </svg>
        </button>
      )}
    </li>
  )
}

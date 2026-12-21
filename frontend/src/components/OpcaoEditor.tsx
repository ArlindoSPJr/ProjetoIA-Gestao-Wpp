import { useState } from 'react'
import type { OpcaoEstado } from '../dominio/produtoForm'
import { Button } from './Button'
import styles from './OpcaoEditor.module.css'
import { ValorChip } from './ValorChip'

type Props = {
  // Posição da opção no produto, a partir de 1 (dá o nome do grupo).
  posicao: number
  opcao: OpcaoEstado
  disabled?: boolean
  aoMudarNome: (nome: string) => void
  aoAdicionarValor: (texto: string) => void
  aoRemoverValor: (chaveDoValor: string) => void
  aoRemover: () => void
}

// Uma opção do produto (ex.: Cor): o nome, os valores como chips e o campo para acrescentar mais um.
export function OpcaoEditor({ posicao, opcao, disabled = false, aoMudarNome, aoAdicionarValor, aoRemoverValor, aoRemover }: Props) {
  const [novo, setNovo] = useState('')

  const adicionar = () => {
    if (novo.trim() !== '') {
      aoAdicionarValor(novo.trim())
    }
    setNovo('')
  }

  return (
    <div className={styles.opcao} role="group" aria-label={`Opção ${posicao}`}>
      <div className={styles.topo}>
        <input
          className={styles.campo}
          type="text"
          aria-label="Nome da opção"
          placeholder="Ex.: Cor"
          value={opcao.nome}
          disabled={disabled}
          onChange={(evento) => aoMudarNome(evento.target.value)}
        />
        <Button tone="quiet" label="Remover opção" disabled={disabled} onClick={aoRemover} />
      </div>
      <div className={styles.valores}>
        {opcao.valores.map((valor) => (
          <ValorChip key={valor.chave} texto={valor.texto} disabled={disabled} aoRemover={() => aoRemoverValor(valor.chave)} />
        ))}
      </div>
      <div className={styles.novo}>
        <input
          className={styles.campo}
          type="text"
          aria-label="Novo valor"
          placeholder="Ex.: Preta"
          value={novo}
          disabled={disabled}
          onChange={(evento) => setNovo(evento.target.value)}
          onKeyDown={(evento) => {
            if (evento.key === 'Enter') {
              evento.preventDefault()
              adicionar()
            }
          }}
        />
        <Button tone="ghost" label="Adicionar valor" disabled={disabled} onClick={adicionar} />
      </div>
    </div>
  )
}

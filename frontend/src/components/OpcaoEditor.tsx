import { useState } from 'react'
import type { OpcaoEstado } from '../dominio/produtoForm'
import { Button } from './Button'
import { CampoSelect } from './CampoSelect'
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
  // Modo editar: destaca os valores que ainda não foram salvos.
  destacarNovos?: boolean
  // Opção nova num produto com variantes: o valor que as variantes existentes recebem (RN07).
  valorDasExistentes?: { valor: string; aoMudar: (chaveDoValor: string) => void }
}

// Uma opção do produto (ex.: Cor): o nome, os valores como chips e o campo para acrescentar mais um.
export function OpcaoEditor({
  posicao,
  opcao,
  disabled = false,
  aoMudarNome,
  aoAdicionarValor,
  aoRemoverValor,
  aoRemover,
  destacarNovos = false,
  valorDasExistentes,
}: Props) {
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
          <ValorChip
            key={valor.chave}
            texto={valor.texto}
            disabled={disabled}
            novo={destacarNovos && valor.id === undefined}
            aoRemover={() => aoRemoverValor(valor.chave)}
          />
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
      {valorDasExistentes !== undefined && (
        <CampoSelect
          rotulo="Valor das variantes existentes"
          valor={valorDasExistentes.valor}
          disabled={disabled}
          aoMudar={valorDasExistentes.aoMudar}
          opcoes={opcao.valores.filter((valor) => valor.texto.trim() !== '').map((valor) => ({ valor: valor.chave, label: valor.texto }))}
        />
      )}
    </div>
  )
}

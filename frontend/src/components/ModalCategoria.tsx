import { useState } from 'react'
import { ErroApi, criarCategoria, editarCategoria } from '../api/api'
import type { Categoria } from '../api/tipos'
import { MENSAGEM_FALHA_SALVAR_CATEGORIA } from '../dominio/mensagens'
import { Aviso } from './Aviso'
import { Button } from './Button'
import { CampoTexto } from './CampoTexto'
import { Modal } from './Modal'

type Props = {
  // Nulo cria; com categoria, edita.
  categoria: Categoria | null
  aoFechar: () => void
  aoSalvar: (categoria: Categoria) => void
  // 404: a categoria sumiu enquanto o modal estava aberto.
  aoNaoEncontrado: () => void
}

// 400 e 409 trazem a mensagem que o atendente deve ler; qualquer outra falha é genérica.
function textoDaFalha(falha: unknown): string {
  const recusado = falha instanceof ErroApi && (falha.status === 400 || falha.status === 409)
  return recusado && falha.erro !== null ? falha.erro : MENSAGEM_FALHA_SALVAR_CATEGORIA
}

// Criar e editar categoria: o mesmo modal e o mesmo fluxo (também usado por cima do modal de produto).
export function ModalCategoria({ categoria, aoFechar, aoSalvar, aoNaoEncontrado }: Props) {
  const [nome, setNome] = useState(categoria?.nome ?? '')
  const [descricao, setDescricao] = useState(categoria?.descricao ?? '')
  const [aviso, setAviso] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  const salvar = async () => {
    setEnviando(true)
    setAviso(null)
    try {
      const dados = { nome, descricao }
      aoSalvar(categoria === null ? await criarCategoria(dados) : await editarCategoria(categoria.id, dados))
    } catch (falha) {
      if (falha instanceof ErroApi && falha.status === 404) {
        aoNaoEncontrado()
        return
      }
      setAviso(textoDaFalha(falha))
      setEnviando(false)
    }
  }

  // com o envio em andamento o modal não fecha: a resposta fecharia outro modal aberto depois
  const fechar = () => {
    if (!enviando) {
      aoFechar()
    }
  }

  return (
    <Modal
      titulo={categoria === null ? 'Nova categoria' : 'Editar categoria'}
      subtitulo="Fica disponível para todos os produtos da loja."
      aoFechar={fechar}
      acoes={
        <>
          <Button tone="ghost" label="Cancelar" disabled={enviando} onClick={fechar} />
          <Button
            label={categoria === null ? 'Criar categoria' : 'Salvar'}
            disabled={enviando}
            onClick={() => void salvar()}
          />
        </>
      }
    >
      <CampoTexto rotulo="Nome" valor={nome} aoMudar={setNome} disabled={enviando} />
      {aviso !== null && <Aviso texto={aviso} />}
      <CampoTexto rotulo="Descrição (opcional)" valor={descricao} aoMudar={setDescricao} multilinha disabled={enviando} />
    </Modal>
  )
}

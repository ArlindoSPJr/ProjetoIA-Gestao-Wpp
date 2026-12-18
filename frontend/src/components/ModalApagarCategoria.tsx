import { useState } from 'react'
import { ErroApi, apagarCategoria } from '../api/api'
import type { Categoria } from '../api/tipos'
import { MENSAGEM_FALHA_APAGAR_CATEGORIA } from '../dominio/mensagens'
import { Aviso } from './Aviso'
import { Button } from './Button'
import { Modal } from './Modal'

type Props = {
  categoria: Categoria
  aoFechar: () => void
  aoApagada: () => void
  // 404: a categoria já tinha sumido; o efeito para a tela é o mesmo de apagada.
  aoNaoEncontrado: () => void
}

// "Ela possui 3 itens." (RN02): a frase só aparece com produtos na categoria.
function fraseDeItens(quantidade: number): string {
  if (quantidade === 0) {
    return ''
  }
  return ` Ela possui ${quantidade} ${quantidade === 1 ? 'item' : 'itens'}.`
}

export function ModalApagarCategoria({ categoria, aoFechar, aoApagada, aoNaoEncontrado }: Props) {
  const [aviso, setAviso] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  const apagar = async () => {
    setEnviando(true)
    setAviso(null)
    try {
      await apagarCategoria(categoria.id)
      aoApagada()
    } catch (falha) {
      if (falha instanceof ErroApi && falha.status === 404) {
        aoNaoEncontrado()
        return
      }
      setAviso(MENSAGEM_FALHA_APAGAR_CATEGORIA)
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
      titulo="Apagar categoria?"
      subtitulo={categoria.nome}
      aoFechar={fechar}
      acoes={
        <>
          <Button tone="ghost" label="Cancelar" disabled={enviando} onClick={fechar} />
          <Button label="Apagar categoria" disabled={enviando} onClick={() => void apagar()} />
        </>
      }
    >
      <p>{`Tem certeza que deseja apagar essa categoria?${fraseDeItens(categoria.quantidadeProdutos)}`}</p>
      <Aviso tom="info" texto="Os produtos não são apagados: eles ficam sem categoria." />
      {aviso !== null && <Aviso texto={aviso} />}
    </Modal>
  )
}

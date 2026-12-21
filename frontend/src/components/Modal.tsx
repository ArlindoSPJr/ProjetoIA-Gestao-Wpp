import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'
import styles from './Modal.module.css'

type Props = {
  titulo: string
  subtitulo?: string
  tamanho?: 'pequeno' | 'grande'
  aoFechar: () => void
  // Rodapé: os botões (só um primary).
  acoes: ReactNode
  children: ReactNode
}

// Os modais abertos, do mais antigo ao mais novo: o Escape fecha só o de cima (a nova categoria sobre o produto).
const abertos: symbol[] = []

// Janela sobre a tela, com o fundo escurecido. Fecha pelo botão ×, pelo Escape ou por um botão do rodapé.
export function Modal({ titulo, subtitulo, tamanho = 'pequeno', aoFechar, acoes, children }: Props) {
  const idTitulo = useId()

  // a vez na pilha é de quando o modal abriu; não muda quando o pai renderiza de novo
  const vez = useRef(Symbol('modal'))
  const aoFecharAtual = useRef(aoFechar)

  useEffect(() => {
    aoFecharAtual.current = aoFechar
  })

  useEffect(() => {
    const minha = vez.current
    abertos.push(minha)
    const aoApertar = (evento: KeyboardEvent) => {
      if (evento.key === 'Escape' && abertos[abertos.length - 1] === minha) {
        aoFecharAtual.current()
      }
    }
    document.addEventListener('keydown', aoApertar)
    return () => {
      document.removeEventListener('keydown', aoApertar)
      abertos.splice(abertos.indexOf(minha), 1)
    }
  }, [])

  return (
    <div className={styles.fundo}>
      <div className={styles.modal} role="dialog" aria-modal="true" aria-labelledby={idTitulo} data-tamanho={tamanho}>
        <div className={styles.cabecalho}>
          <div>
            <h2 id={idTitulo} className={styles.titulo}>
              {titulo}
            </h2>
            {subtitulo !== undefined && <p className={styles.subtitulo}>{subtitulo}</p>}
          </div>
          <button type="button" className={styles.fechar} aria-label="Fechar" onClick={aoFechar}>
            <svg
              width="16"
              height="16"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              aria-hidden="true"
            >
              <path d="M18 6 6 18M6 6l12 12" />
            </svg>
          </button>
        </div>
        <div className={styles.corpo}>{children}</div>
        <div className={styles.rodape}>{acoes}</div>
      </div>
    </div>
  )
}

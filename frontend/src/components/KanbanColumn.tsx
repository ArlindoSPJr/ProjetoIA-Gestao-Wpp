import type { Conversa } from '../api/tipos'
import { iniciais, previaDaMensagem, tempoRelativo } from '../dominio/formatacao'
import { Avatar } from './Avatar'
import { KanbanCard } from './KanbanCard'
import styles from './KanbanColumn.module.css'

type Props = {
  tom: 'espera' | 'humano' | 'bot'
  titulo: 'AGUARDANDO_HUMANO' | 'HUMANO' | 'BOT'
  textoVazio: string
  agora: number
  cartoes: Conversa[]
  selecionadaId?: string | null
  aoSelecionar?: (conversaId: string) => void
}

type PropsCartao = {
  cartao: Conversa
  agora: number
  selecionado: boolean
  aoSelecionar?: (conversaId: string) => void
}

function Cartao({ cartao, agora, selecionado, aoSelecionar }: PropsCartao) {
  return (
    <KanbanCard
      nome={cartao.nome}
      telefone={cartao.telefone}
      preview={previaDaMensagem(cartao.ultimaMensagem)}
      tempo={cartao.ultimaMensagem ? tempoRelativo(cartao.ultimaMensagem.criadoEm, agora) : ''}
      avatar={<Avatar tom="acento" iniciais={iniciais(cartao.nome)} />}
      selecionado={selecionado}
      aoSelecionar={aoSelecionar && (() => aoSelecionar(cartao.conversaId))}
    />
  )
}

export function KanbanColumn({
  tom,
  titulo,
  textoVazio,
  agora,
  cartoes,
  selecionadaId = null,
  aoSelecionar,
}: Props) {
  return (
    <section className={styles.coluna} data-tom={tom} aria-label={titulo}>
      <div className={styles.cabecalho}>
        <span className={styles.ponto} />
        <span className={styles.codigo}>{titulo}</span>
        <span className={styles.contador}>{cartoes.length}</span>
      </div>
      <div className={styles.lista}>
        {cartoes.length === 0 ? (
          textoVazio !== '' && <p className={styles.vazio}>{textoVazio}</p>
        ) : (
          cartoes.map((cartao) => (
            <Cartao
              key={cartao.conversaId}
              cartao={cartao}
              agora={agora}
              selecionado={cartao.conversaId === selecionadaId}
              aoSelecionar={aoSelecionar}
            />
          ))
        )}
      </div>
    </section>
  )
}

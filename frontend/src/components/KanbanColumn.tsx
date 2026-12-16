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
}

function Cartao({ cartao, agora }: { cartao: Conversa; agora: number }) {
  return (
    <KanbanCard
      nome={cartao.nome}
      telefone={cartao.telefone}
      preview={previaDaMensagem(cartao.ultimaMensagem)}
      tempo={cartao.ultimaMensagem ? tempoRelativo(cartao.ultimaMensagem.criadoEm, agora) : ''}
      avatar={<Avatar tom="acento" iniciais={iniciais(cartao.nome)} />}
    />
  )
}

export function KanbanColumn({ tom, titulo, textoVazio, agora, cartoes }: Props) {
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
          cartoes.map((cartao) => <Cartao key={cartao.conversaId} cartao={cartao} agora={agora} />)
        )}
      </div>
    </section>
  )
}

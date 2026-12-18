import { useState } from 'react'
import type { PedidoResposta } from '../api/tipos'
import { MENSAGEM_FALHA_CARGA_PEDIDO, MENSAGEM_FRETE_INVALIDO } from '../dominio/mensagens'
import { dataDoPedido, formatarEndereco, iniciais, parsearFrete, tempoRelativo } from '../dominio/formatacao'
import type { AcaoPedido } from '../hooks/useAcaoPedido'
import type { Secao } from '../hooks/useSecao'
import { Avatar } from './Avatar'
import { BadgeStatusPedido } from './BadgeStatusPedido'
import { Button } from './Button'
import { CartItem } from './CartItem'
import { InfoRow } from './InfoRow'
import { ResumoTotal } from './ResumoTotal'
import { TextField } from './TextField'
import styles from './PainelPedido.module.css'

/** O que o painel precisa da ação em curso (o retorno do `useAcaoPedido`). */
export type AcaoDoPainel = {
  executar: (acao: AcaoPedido) => void
  emAndamento: boolean
  aviso: string | null
  erroFrete: string | null
}

type Props = {
  selecionado: boolean
  pedido: Secao<PedidoResposta>
  agora: number
  acao: AcaoDoPainel
  aoFechar: () => void
}

type PropsDetalhe = {
  pedido: PedidoResposta
  agora: number
  acao: AcaoDoPainel
  frete: string
  erroFrete: string | null
  aoMudarFrete: (frete: string) => void
}

// O frete só se digita antes da validação, na entrega que exige endereço (RN15).
const digitaFrete = (pedido: PedidoResposta) => pedido.status === 'AGUARDANDO_VALIDACAO' && pedido.exigeEndereco

function Detalhe({ pedido, agora, acao, frete, erroFrete, aoMudarFrete }: PropsDetalhe) {
  const digitando = digitaFrete(pedido)
  const freteDigitado = parsearFrete(frete)
  return (
    <>
      <header className={styles.cabecalho}>
        <Avatar tom="acento" iniciais={iniciais(pedido.cliente)} />
        <div className={styles.quem}>
          <div className={styles.titulo}>{`Pedido #${pedido.numero}`}</div>
          <div className={styles.subtitulo}>{`${pedido.cliente} · ${dataDoPedido(pedido.criadoEm, agora)}`}</div>
        </div>
      </header>
      <div className={styles.status}>
        <BadgeStatusPedido status={pedido.status} />
        <span className={styles.finalizado}>{`finalizado ${tempoRelativo(pedido.criadoEm, agora)}`}</span>
      </div>
      <dl className={styles.infos}>
        <InfoRow rotulo="Entrega" valor={pedido.formaEntrega} />
        <InfoRow rotulo="Pagamento" valor={pedido.formaPagamento} />
        {pedido.endereco !== null && <InfoRow rotulo="Endereço" valor={formatarEndereco(pedido.endereco)} />}
      </dl>
      <ul className={styles.itens}>
        {pedido.itens.map((item) => (
          <CartItem key={item.varianteId} item={item} />
        ))}
      </ul>
      {digitando && (
        <TextField
          rotulo="Valor do frete"
          valor={frete}
          aoMudar={aoMudarFrete}
          erro={erroFrete}
          disabled={acao.emAndamento}
        />
      )}
      <ResumoTotal
        subtotalItens={pedido.subtotalItens}
        exigeFrete={pedido.exigeEndereco}
        frete={digitando ? freteDigitado : pedido.frete}
        total={digitando ? pedido.subtotalItens + (freteDigitado ?? 0) : pedido.total}
      />
    </>
  )
}

type PropsRodape = { pedido: PedidoResposta; acao: AcaoDoPainel; aoValidar: () => void }

// O primeiro clique em "Cancelar pedido" só pede a confirmação; o segundo envia (D11).
// O pai usa `key={pedido.id}`, então a confirmação não passa de um pedido para outro.
function Rodape({ pedido, acao, aoValidar }: PropsRodape) {
  const [confirmando, definirConfirmando] = useState(false)
  if (pedido.status === 'AGUARDANDO_PAGAMENTO') {
    return (
      <footer className={styles.rodape}>
        <Button label="Concluir pedido" disabled={acao.emAndamento} onClick={() => acao.executar({ tipo: 'concluir' })} />
      </footer>
    )
  }
  if (pedido.status !== 'AGUARDANDO_VALIDACAO') {
    return null
  }
  const cancelar = () => (confirmando ? acao.executar({ tipo: 'cancelar' }) : definirConfirmando(true))
  const validar = () => {
    definirConfirmando(false)
    aoValidar()
  }
  return (
    <footer className={styles.rodape}>
      <Button
        tone="ghost"
        label={confirmando ? 'Confirmar cancelamento' : 'Cancelar pedido'}
        disabled={acao.emAndamento}
        onClick={cancelar}
      />
      <Button label="Validar" disabled={acao.emAndamento} onClick={validar} />
    </footer>
  )
}

// Estado do frete digitado: o pai usa `key={pedido.id}`, então trocar de pedido o limpa.
// Texto preenchido que não é preço não vai ao backend: o erro aparece no campo, sem POST.
function PedidoAberto({ pedido, agora, acao }: Omit<PropsDetalhe, 'frete' | 'erroFrete' | 'aoMudarFrete'>) {
  const [frete, definirFrete] = useState('')
  const [erroLocal, definirErroLocal] = useState<string | null>(null)
  const mudarFrete = (novo: string) => {
    definirErroLocal(null)
    definirFrete(novo)
  }
  const validar = () => {
    const valor = pedido.exigeEndereco ? parsearFrete(frete) : null
    if (pedido.exigeEndereco && frete.trim() !== '' && valor === null) {
      definirErroLocal(MENSAGEM_FRETE_INVALIDO)
      return
    }
    acao.executar({ tipo: 'validar', frete: valor })
  }
  return (
    <>
      <div className={styles.conteudo}>
        <Detalhe
          pedido={pedido}
          agora={agora}
          acao={acao}
          frete={frete}
          erroFrete={erroLocal ?? acao.erroFrete}
          aoMudarFrete={mudarFrete}
        />
      </div>
      {/* fora da área que rola: o aviso da ação fica à vista junto dos botões */}
      {acao.aviso !== null && (
        <p className={styles.aviso} role="alert">
          {acao.aviso}
        </p>
      )}
      <Rodape pedido={pedido} acao={acao} aoValidar={validar} />
    </>
  )
}

// Sempre montado, como o `PainelLateral`: a tabela não muda de largura com a seleção.
export function PainelPedido({ selecionado, pedido, agora, acao, aoFechar }: Props) {
  if (!selecionado) {
    return (
      <aside className={styles.painel} aria-label="Detalhe do pedido">
        <p className={styles.vazio}>Selecione um pedido para ver os detalhes</p>
      </aside>
    )
  }
  return (
    <aside className={styles.painel} aria-label="Detalhe do pedido">
      <div className={styles.barra}>
        <button type="button" className={styles.fechar} aria-label="Fechar" onClick={aoFechar}>
          ×
        </button>
      </div>
      {pedido.dados !== null ? (
        <PedidoAberto key={pedido.dados.id} pedido={pedido.dados} agora={agora} acao={acao} />
      ) : (
        <div className={styles.conteudo}>
          <p className={styles.texto}>{pedido.erro ? MENSAGEM_FALHA_CARGA_PEDIDO : 'Carregando…'}</p>
        </div>
      )}
    </aside>
  )
}

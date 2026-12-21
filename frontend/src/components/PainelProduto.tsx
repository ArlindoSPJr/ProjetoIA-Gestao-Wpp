import { useState } from 'react'
import type { AjusteEstoque, ProdutoDetalhe } from '../api/tipos'
import { lerEstoque } from '../dominio/estoque'
import { formatarFaixaDePreco } from '../dominio/formatacao'
import { MENSAGEM_FALHA_CARGA_PRODUTO } from '../dominio/mensagens'
import type { Secao } from '../hooks/useSecao'
import { Aviso } from './Aviso'
import { BadgeSituacao } from './BadgeSituacao'
import { Button } from './Button'
import { EstoqueEditRow } from './EstoqueEditRow'
import { IconeProduto } from './IconeProduto'
import { InfoRow } from './InfoRow'
import { VarianteRow } from './VarianteRow'
import styles from './PainelProduto.module.css'

/** O que o painel precisa do ajuste em curso (o retorno do `useAjusteEstoque`). */
export type AcaoEstoque = {
  executar: (ajustes: AjusteEstoque[]) => Promise<boolean>
  emAndamento: boolean
  aviso: string | null
  limpar: () => void
}

type Props = {
  selecionado: boolean
  produto: Secao<ProdutoDetalhe>
  acao: AcaoEstoque
  aoFechar: () => void
  // Abre o modal de edição do produto (CA06 a CA11).
  aoEditar: () => void
}

const textoDeVariantes = (quantidade: number) => `${quantidade} ${quantidade === 1 ? 'variante' : 'variantes'}`

function Leitura({ produto, aoAjustar, aoEditar }: { produto: ProdutoDetalhe; aoAjustar: () => void; aoEditar: () => void }) {
  const opcoes = produto.opcoes.map((opcao) => opcao.nome)
  return (
    <>
      <div className={styles.conteudo}>
        <header className={styles.cabecalho}>
          <IconeProduto />
          <div className={styles.quem}>
            <div className={styles.titulo}>{produto.nome}</div>
            <div className={styles.subtitulo}>{[textoDeVariantes(produto.variantes.length), ...opcoes].join(' · ')}</div>
          </div>
        </header>
        <div>
          <BadgeSituacao situacao={produto.situacao} />
        </div>
        <dl className={styles.infos}>
          <InfoRow rotulo="Categoria" valor={produto.categoria ?? 'Sem categoria'} />
          <InfoRow rotulo="Preço" valor={formatarFaixaDePreco(produto.precoMinimo, produto.precoMaximo)} />
          <InfoRow rotulo="Situação" valor={produto.ativo ? 'Ativo, o bot oferece' : 'Inativo, o bot não oferece'} />
        </dl>
        {produto.descricao !== null && <p className={styles.descricao}>{produto.descricao}</p>}
        <div className={styles.secao}>
          <h2 className={styles.secaoTitulo}>Variantes</h2>
          <span className={styles.secaoDica}>preço · estoque</span>
        </div>
        <ul className={styles.variantes}>
          {produto.variantes.map((variante) => (
            <VarianteRow key={variante.id} variante={variante} />
          ))}
        </ul>
      </div>
      <footer className={styles.rodape}>
        <div className={styles.somatorio}>
          <span>Estoque total</span>
          <span className={styles.total}>{`${produto.unidades} un.`}</span>
        </div>
        <div className={styles.acoes}>
          <Button tone="ghost" label="Ajustar estoque" onClick={aoAjustar} />
          <Button tone="ghost" label="Editar produto" onClick={aoEditar} />
        </div>
      </footer>
    </>
  )
}

type PropsEdicao = { produto: ProdutoDetalhe; acao: AcaoEstoque; aoSair: () => void }

// Só guarda o que o atendente digitou: o resto vem do detalhe, então depois de um 409 o "antes" já é o valor atual.
// O texto que não é inteiro fica marcado e trava o Salvar; a faixa quem confere é o backend (400 no aviso).
function EdicaoEstoque({ produto, acao, aoSair }: PropsEdicao) {
  const [digitado, definirDigitado] = useState<Record<string, string>>({})
  const linhas = produto.variantes.map((variante) => {
    const texto = digitado[variante.id] ?? String(variante.estoque)
    const lido = lerEstoque(texto)
    return { variante, texto, lido, alterada: lido !== variante.estoque }
  })
  const alteradas = linhas.filter((linha) => linha.alterada)
  const salvar = async () => {
    const ajustes = alteradas.map(({ variante, lido }) => ({
      varianteId: variante.id,
      estoqueAnterior: variante.estoque,
      estoqueNovo: lido as number,
    }))
    if (await acao.executar(ajustes)) {
      aoSair()
    }
  }
  const cancelar = () => {
    acao.limpar()
    aoSair()
  }
  // como a linha do catálogo, o total só conta as variantes ativas
  const total = linhas.reduce(
    (soma, { variante, lido }) => (variante.ativo && lido !== null ? soma + lido - variante.estoque : soma),
    produto.unidades,
  )
  return (
    <>
      <div className={styles.conteudo}>
        <header className={styles.cabecalho}>
          <IconeProduto />
          <div className={styles.quem}>
            <div className={styles.titulo}>Ajustar estoque</div>
            <div className={styles.subtitulo}>{`${produto.nome} · ${textoDeVariantes(produto.variantes.length)}`}</div>
          </div>
        </header>
        {acao.aviso !== null && <Aviso texto={acao.aviso} />}
        <p className={styles.texto}>Digite quantas unidades cada variante tem disponíveis para venda agora.</p>
        <ul className={styles.variantes}>
          {linhas.map(({ variante, texto, lido, alterada }) => (
            <EstoqueEditRow
              key={variante.id}
              variante={variante}
              valor={texto}
              alterado={alterada}
              invalido={lido === null}
              disabled={acao.emAndamento}
              aoMudar={(novo) => definirDigitado({ ...digitado, [variante.id]: novo })}
            />
          ))}
        </ul>
      </div>
      <footer className={styles.rodapeEdicao}>
        <dl className={styles.resumo}>
          <div className={styles.linhaResumo}>
            <dt>Variantes alteradas</dt>
            <dd>{alteradas.length}</dd>
          </div>
          <div className={styles.linhaResumo}>
            <dt>Estoque total</dt>
            <dd className={styles.total}>{`${total} un.`}</dd>
          </div>
        </dl>
        <div className={styles.acoes}>
          <Button tone="ghost" label="Cancelar" disabled={acao.emAndamento} onClick={cancelar} />
          <Button
            label="Salvar estoque"
            disabled={acao.emAndamento || alteradas.length === 0 || linhas.some((linha) => linha.lido === null)}
            onClick={() => void salvar()}
          />
        </div>
      </footer>
    </>
  )
}

// O modo edição é do produto aberto: o pai usa `key={produto.id}`, então trocar de produto volta à leitura.
function Detalhe({ produto, acao, aoEditar }: { produto: ProdutoDetalhe; acao: AcaoEstoque; aoEditar: () => void }) {
  const [editando, definirEditando] = useState(false)
  return editando ? (
    <EdicaoEstoque produto={produto} acao={acao} aoSair={() => definirEditando(false)} />
  ) : (
    <Leitura produto={produto} aoAjustar={() => definirEditando(true)} aoEditar={aoEditar} />
  )
}

// Leitura, Ajustar estoque e o botão que abre a edição do produto. Sempre montado, como o `PainelPedido`: a tabela não muda de largura com a seleção.
export function PainelProduto({ selecionado, produto, acao, aoFechar, aoEditar }: Props) {
  if (!selecionado) {
    return (
      <aside className={styles.painel} aria-label="Detalhe do produto">
        <p className={styles.vazio}>Selecione um produto para ver os detalhes</p>
      </aside>
    )
  }
  return (
    <aside className={styles.painel} aria-label="Detalhe do produto">
      <div className={styles.barra}>
        <button type="button" className={styles.fechar} aria-label="Fechar" onClick={aoFechar}>
          ×
        </button>
      </div>
      {produto.dados !== null ? (
        <Detalhe key={produto.dados.id} produto={produto.dados} acao={acao} aoEditar={aoEditar} />
      ) : (
        <div className={styles.conteudo}>
          <p className={styles.texto}>{produto.erro ? MENSAGEM_FALHA_CARGA_PRODUTO : 'Carregando…'}</p>
        </div>
      )}
    </aside>
  )
}

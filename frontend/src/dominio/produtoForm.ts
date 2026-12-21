import type { DadosProduto } from '../api/tipos'
import { lerEstoque } from './estoque'
import { parsearFrete } from './formatacao'

// O que o modal de produto guarda das opções. `chave` identifica o valor na tela (o texto muda enquanto se digita) e
// compõe a chave de cada combinação.
export type ValorEstado = { chave: string; texto: string }
export type OpcaoEstado = { chave: string; nome: string; valores: ValorEstado[] }

// O que o atendente digitou numa linha de variante; texto como digitado, convertido só ao enviar.
export type DadosLinha = { sku: string; preco: string; estoque: string; ativa: boolean }

// Uma combinação possível de valores. Produto sem opções tem a linha única, de chave vazia.
export type LinhaVariante = { chave: string; nome: string; valores: string[] }

const NOME_DA_LINHA_UNICA = 'Única'
const PADRAO_DA_LINHA: DadosLinha = { sku: '', preco: '', estoque: '0', ativa: true }

// A linha ainda intocada (sem preço) é enviada e o backend recusa com a mensagem do preço.
export function dadosDeLinha(linhas: Record<string, DadosLinha>, chave: string): DadosLinha {
  return linhas[chave] ?? PADRAO_DA_LINHA
}

const textosPreenchidos = (opcao: OpcaoEstado) => opcao.valores.filter((valor) => valor.texto.trim() !== '')

/**
 * As variantes que nascem das opções (D15: cada combinação de um valor por opção, menos as `removidas`). Opção sem
 * nenhum valor preenchido e valor em branco não geram linha; o backend recusa o que sobrar de errado.
 */
export function gerarLinhas(opcoes: OpcaoEstado[], removidas: ReadonlySet<string>): LinhaVariante[] {
  const comValores = opcoes.map(textosPreenchidos).filter((valores) => valores.length > 0)
  if (comValores.length === 0) {
    return [{ chave: '', nome: NOME_DA_LINHA_UNICA, valores: [] }]
  }
  const combinacoes = comValores.reduce<ValorEstado[][]>(
    (ate, valores) => ate.flatMap((parcial) => valores.map((valor) => [...parcial, valor])),
    [[]],
  )
  return combinacoes
    .map((valores) => ({
      chave: valores.map((valor) => valor.chave).join('|'),
      nome: valores.map((valor) => valor.texto).join(' · '),
      valores: valores.map((valor) => valor.texto),
    }))
    .filter((linha) => !removidas.has(linha.chave))
}

type Estado = {
  nome: string
  descricao: string
  categoriaId: string
  opcoes: OpcaoEstado[]
  linhas: Record<string, DadosLinha>
  removidas: ReadonlySet<string>
}

// Preço em pt-BR e estoque inteiro; o que não é número vai como nulo e o backend recusa com a mensagem do campo.
export function montarDados({ nome, descricao, categoriaId, opcoes, linhas, removidas }: Estado): DadosProduto {
  return {
    nome,
    descricao,
    categoriaId: categoriaId === '' ? null : categoriaId,
    ativo: true,
    opcoes: opcoes.map((opcao) => ({ nome: opcao.nome, valores: textosPreenchidos(opcao).map((valor) => valor.texto) })),
    variantes: gerarLinhas(opcoes, removidas).map((linha) => {
      const dados = dadosDeLinha(linhas, linha.chave)
      return {
        sku: dados.sku,
        preco: parsearFrete(dados.preco),
        estoque: lerEstoque(dados.estoque),
        ativo: dados.ativa,
        valores: linha.valores,
      }
    }),
  }
}

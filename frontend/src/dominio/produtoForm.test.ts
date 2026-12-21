import { describe, expect, it } from 'vitest'
import { dadosDeLinha, gerarLinhas, montarDados } from './produtoForm'
import type { OpcaoEstado } from './produtoForm'

const cor: OpcaoEstado = {
  chave: 'o1',
  nome: 'Cor',
  valores: [
    { chave: 'v1', texto: 'Preta' },
    { chave: 'v2', texto: 'Branca' },
  ],
}
const tamanho: OpcaoEstado = {
  chave: 'o2',
  nome: 'Tamanho',
  valores: [
    { chave: 'v3', texto: 'M' },
    { chave: 'v4', texto: 'G' },
  ],
}

describe('gerarLinhas', () => {
  it('T68 deveGerarUmaLinhaUnica_quandoSemOpcoes', () => {
    expect(gerarLinhas([], new Set())).toEqual([{ chave: '', nome: 'Única', valores: [] }])
  })

  it('T68 deveGerarCadaCombinacao_quandoDuasOpcoes', () => {
    const linhas = gerarLinhas([cor, tamanho], new Set())

    expect(linhas.map((l) => l.nome)).toEqual(['Preta · M', 'Preta · G', 'Branca · M', 'Branca · G'])
    expect(linhas[1]).toEqual({ chave: 'v1|v4', nome: 'Preta · G', valores: ['Preta', 'G'] })
  })

  it('T68 deveGerarSoAsCombinacoesNovas_quandoAcrescentaValor', () => {
    const comGG = { ...tamanho, valores: [...tamanho.valores, { chave: 'v5', texto: 'GG' }] }

    const chaves = gerarLinhas([cor, comGG], new Set()).map((l) => l.chave)

    expect(chaves).toHaveLength(6)
    expect(chaves).toContain('v1|v5')
    expect(chaves).toContain('v2|v5')
  })

  it('deveOmitirAsCombinacoesRemovidas', () => {
    const chaves = gerarLinhas([cor, tamanho], new Set(['v1|v4'])).map((l) => l.chave)

    expect(chaves).toEqual(['v1|v3', 'v2|v3', 'v2|v4'])
  })

  it('deveIgnorarOpcaoSemValorEValorEmBranco', () => {
    const vazia: OpcaoEstado = { chave: 'o3', nome: 'Estampa', valores: [{ chave: 'v9', texto: '  ' }] }
    const comBranco = { ...tamanho, valores: [...tamanho.valores, { chave: 'v8', texto: '' }] }

    const linhas = gerarLinhas([vazia, comBranco], new Set())

    expect(linhas.map((l) => l.nome)).toEqual(['M', 'G'])
  })
})

describe('montarDados', () => {
  const base = { nome: 'Regata', descricao: 'Poliéster', categoriaId: 'cat-1', opcoes: [], removidas: new Set<string>() }

  it('T68 deveMontarOPayloadDoProdutoSimples_quandoPrecoEEstoqueValidos', () => {
    const dados = montarDados({
      ...base,
      linhas: { '': { sku: ' RDF-01 ', preco: '49,90', estoque: '20', ativa: true } },
    })

    expect(dados).toEqual({
      nome: 'Regata',
      descricao: 'Poliéster',
      categoriaId: 'cat-1',
      ativo: true,
      opcoes: [],
      variantes: [{ sku: ' RDF-01 ', preco: 49.9, estoque: 20, ativo: true, valores: [] }],
    })
  })

  it('T68 deveMandarOsValoresDeCadaVarianteNaOrdemDasOpcoes_quandoProdutoComOpcoes', () => {
    const dados = montarDados({
      ...base,
      categoriaId: '',
      opcoes: [cor, tamanho],
      removidas: new Set(['v1|v4', 'v2|v3', 'v2|v4']),
      linhas: { 'v1|v3': { sku: '', preco: '59,90', estoque: '5', ativa: false } },
    })

    expect(dados.categoriaId).toBeNull()
    expect(dados.opcoes).toEqual([
      { nome: 'Cor', valores: ['Preta', 'Branca'] },
      { nome: 'Tamanho', valores: ['M', 'G'] },
    ])
    expect(dados.variantes).toEqual([{ sku: '', preco: 59.9, estoque: 5, ativo: false, valores: ['Preta', 'M'] }])
  })

  it('deveMandarNulo_quandoPrecoOuEstoqueNaoSaoNumeros', () => {
    const dados = montarDados({
      ...base,
      linhas: { '': { sku: '', preco: 'abc', estoque: '2,5', ativa: true } },
    })

    expect(dados.variantes[0].preco).toBeNull()
    expect(dados.variantes[0].estoque).toBeNull()
  })

  it('deveUsarOPadraoDaLinha_quandoOAtendenteNaoMexeuNela', () => {
    const dados = montarDados({ ...base, linhas: {} })

    expect(dados.variantes).toEqual([{ sku: '', preco: null, estoque: 0, ativo: true, valores: [] }])
    expect(dadosDeLinha({}, 'x')).toEqual({ sku: '', preco: '', estoque: '0', ativa: true })
  })

  it('deveMandarOpcoesComValoresEmBrancoSemEles', () => {
    const dados = montarDados({
      ...base,
      opcoes: [{ chave: 'o3', nome: 'Cor', valores: [{ chave: 'v1', texto: ' ' }] }],
      linhas: {},
    })

    expect(dados.opcoes).toEqual([{ nome: 'Cor', valores: [] }])
  })
})

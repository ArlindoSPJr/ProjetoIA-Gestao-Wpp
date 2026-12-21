import { describe, expect, it } from 'vitest'
import { produtoDetalhe } from '../../test/fakes'
import { dadosDeLinha, estadoDoDetalhe, gerarLinhas, montarDados, montarEdicao } from './produtoForm'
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

// Camisa: Cor (Preta, Areia) x Tamanho (M, G) com três variantes; Areia · G foi excluída antes.
const camisa = produtoDetalhe({
  id: 'p1',
  versao: 4,
  descricao: null,
  categoriaId: null,
  opcoes: [
    { id: 'o-cor', nome: 'Cor', valores: [{ id: 'v-pre', valor: 'Preta' }, { id: 'v-are', valor: 'Areia' }] },
    { id: 'o-tam', nome: 'Tamanho', valores: [{ id: 'v-m', valor: 'M' }, { id: 'v-g', valor: 'G' }] },
  ],
  variantes: [
    { id: 'pm', sku: 'CB-PM', nome: 'Preta · M', valorIds: ['v-pre', 'v-m'], preco: 59.9, estoque: 14, ativo: true, estoqueBaixo: false },
    { id: 'pg', sku: null, nome: 'Preta · G', valorIds: ['v-pre', 'v-g'], preco: 59.9, estoque: 2, ativo: false, estoqueBaixo: false },
    { id: 'am', sku: null, nome: 'Areia · M', valorIds: ['v-are', 'v-m'], preco: 64, estoque: 0, ativo: true, estoqueBaixo: false },
  ],
})

describe('estadoDoDetalhe', () => {
  it('T68 deveTrazerOsDadosDoDetalheComOsIdsComoChaves', () => {
    const estado = estadoDoDetalhe(camisa)

    expect(estado.opcoes[0]).toEqual({
      chave: 'o-cor',
      id: 'o-cor',
      nome: 'Cor',
      valores: [{ chave: 'v-pre', id: 'v-pre', texto: 'Preta' }, { chave: 'v-are', id: 'v-are', texto: 'Areia' }],
    })
    expect(estado.linhas.pm).toEqual({ sku: 'CB-PM', preco: '59,90', estoque: '14', ativa: true })
    expect(estado.linhas.pg).toEqual({ sku: '', preco: '59,90', estoque: '2', ativa: false })
    expect(estado.linhas.am.preco).toBe('64,00')
  })

  it('T68 deveMarcarComoRemovidaACombinacaoQueNaoExiste_paraNaoVirarVarianteNova', () => {
    const { opcoes, existentes, removidas } = estadoDoDetalhe(camisa)

    expect([...removidas]).toEqual(['v-are|v-g'])
    expect(gerarLinhas(opcoes, removidas, existentes).map((l) => l.nome)).toEqual(['Preta · M', 'Preta · G', 'Areia · M'])
  })
})

describe('gerarLinhas com variantes existentes', () => {
  const { opcoes, existentes, removidas } = estadoDoDetalhe(camisa)
  const comGG = (lista: OpcaoEstado[]) =>
    lista.map((o) => (o.nome === 'Tamanho' ? { ...o, valores: [...o.valores, { chave: 'k1', texto: 'GG' }] } : o))

  it('T68 CA06 deveCriarLinhasNovasSoParaOValorNovo_eManterAsExistentesPeloId', () => {
    const linhas = gerarLinhas(comGG(opcoes), removidas, existentes)

    expect(linhas.map((l) => [l.chave, l.nome, l.existente?.id])).toEqual([
      ['pm', 'Preta · M', 'pm'],
      ['pg', 'Preta · G', 'pg'],
      ['v-pre|k1', 'Preta · GG', undefined],
      ['am', 'Areia · M', 'am'],
      ['v-are|k1', 'Areia · GG', undefined],
    ])
  })

  it('T68 CA07 deveDarAsExistentesOValorEscolhidoDaOpcaoNova_eOPrimeiroPorPadrao', () => {
    const tecido: OpcaoEstado = {
      chave: 'k2',
      nome: 'Tecido',
      valores: [{ chave: 'k3', texto: 'Algodão' }, { chave: 'k4', texto: 'Linho' }],
    }

    const padrao = gerarLinhas([...opcoes, tecido], removidas, existentes)
    const escolhido = gerarLinhas([...opcoes, { ...tecido, padraoExistentes: 'k4' }], removidas, existentes)

    expect(padrao.filter((l) => l.existente).map((l) => l.nome)).toEqual([
      'Preta · M · Algodão',
      'Preta · G · Algodão',
      'Areia · M · Algodão',
    ])
    expect(escolhido.filter((l) => l.existente).map((l) => l.nome)).toEqual([
      'Preta · M · Linho',
      'Preta · G · Linho',
      'Areia · M · Linho',
    ])
    // a combinação que o produto não tem (Areia · G) não volta com a opção nova
    expect(padrao).toHaveLength(6)
    expect(padrao.map((l) => l.nome).some((nome) => nome.startsWith('Areia · G'))).toBe(false)
  })

  it('T68 deveManterAExistenteDeUmProdutoSemOpcoes_ePerderAoRemoverOValor', () => {
    const simples = estadoDoDetalhe(
      produtoDetalhe({
        opcoes: [],
        variantes: [{ id: 'u', sku: null, nome: 'Boné', valorIds: [], preco: 10, estoque: 1, ativo: true, estoqueBaixo: false }],
      }),
    )

    const linhas = gerarLinhas(simples.opcoes, simples.removidas, simples.existentes)
    const semValor = gerarLinhas(
      [{ chave: 'k', nome: 'Cor', valores: [{ chave: 'k5', texto: 'Preta' }] }],
      simples.removidas,
      simples.existentes,
    )

    expect(linhas).toHaveLength(1)
    expect(linhas[0]).toMatchObject({ chave: 'u', nome: 'Única', existente: { id: 'u' } })
    expect(semValor[0]).toMatchObject({ chave: 'u', nome: 'Preta', existente: { id: 'u' } })
  })
})

describe('montarEdicao', () => {
  const estado = estadoDoDetalhe(camisa)
  const montar = (mudancas: Partial<Parameters<typeof montarEdicao>[0]> = {}) =>
    montarEdicao({
      versao: camisa.versao,
      nome: 'Camisa',
      descricao: '',
      categoriaId: '',
      ativo: true,
      opcoes: estado.opcoes,
      linhas: estado.linhas,
      removidas: estado.removidas,
      existentes: estado.existentes,
      ...mudancas,
    })

  it('T68 deveMandarVersaoIdsEOEstoqueQueOModalViu', () => {
    const dados = montar()

    expect(dados.versao).toBe(4)
    expect(dados.categoriaId).toBeNull()
    expect(dados.opcoes[1]).toEqual({
      id: 'o-tam',
      nome: 'Tamanho',
      valores: [{ id: 'v-m', valor: 'M' }, { id: 'v-g', valor: 'G' }],
    })
    expect(dados.variantes[0]).toEqual({
      id: 'pm',
      sku: 'CB-PM',
      preco: 59.9,
      estoque: 14,
      estoqueAnterior: 14,
      ativo: true,
      valores: ['Preta', 'M'],
    })
    expect(dados.variantes.map((v) => v.id)).toEqual(['pm', 'pg', 'am'])
  })

  it('T68 deveMandarEstoqueAnteriorDiferente_quandoOAtendenteMudouOEstoque', () => {
    const dados = montar({ linhas: { ...estado.linhas, pm: { ...estado.linhas.pm, estoque: '20' } } })

    expect(dados.variantes[0]).toMatchObject({ estoque: 20, estoqueAnterior: 14 })
  })

  it('T68 deveOmitirAVarianteExcluidaPelaLixeira_eMandarIdNuloNaNova', () => {
    const comGG = estado.opcoes.map((o) =>
      o.nome === 'Tamanho' ? { ...o, valores: [...o.valores, { chave: 'k1', texto: 'GG' }] } : o,
    )

    const dados = montar({
      opcoes: comGG,
      removidas: new Set([...estado.removidas, 'pg', 'v-are|k1']),
      linhas: { ...estado.linhas, 'v-pre|k1': { sku: '', preco: '64,90', estoque: '0', ativa: true } },
    })

    expect(dados.variantes.map((v) => v.id)).toEqual(['pm', null, 'am'])
    expect(dados.variantes[1]).toEqual({
      id: null,
      sku: '',
      preco: 64.9,
      estoque: 0,
      estoqueAnterior: null,
      ativo: true,
      valores: ['Preta', 'GG'],
    })
    expect(dados.opcoes[1].valores[2]).toEqual({ id: null, valor: 'GG' })
  })

  it('T68 deveMandarOsDadosDoProdutoEACategoria', () => {
    const dados = montar({ descricao: 'Nova', categoriaId: 'cat-9', ativo: false })

    expect(dados).toMatchObject({ descricao: 'Nova', categoriaId: 'cat-9', ativo: false })
  })
})

import { useState } from 'react'
import type { Categoria } from '../api/tipos'
import { Button } from '../components/Button'
import { CategoriaRow } from '../components/CategoriaRow'
import { ModalApagarCategoria } from '../components/ModalApagarCategoria'
import { ModalCategoria } from '../components/ModalCategoria'
import { PageHeader } from '../components/PageHeader'
import { MENSAGEM_FALHA_CARGA_CATEGORIAS } from '../dominio/mensagens'
import { useCategorias } from '../hooks/useCategorias'
import styles from './CategoriasPage.module.css'

const COLUNAS = ['Nome', 'Descrição', 'Produtos', '']

type Aberto = { tipo: 'criar' } | { tipo: 'editar'; categoria: Categoria } | { tipo: 'apagar'; categoria: Categoria }

export function CategoriasPage() {
  const { lista, recarregar } = useCategorias()
  const [aberto, setAberto] = useState<Aberto | null>(null)
  const categorias = lista.dados ?? []

  const fechar = () => setAberto(null)
  // gravou (ou a categoria já não existe): fecha o modal e a lista mostra o que existe agora
  const fecharERecarregar = () => {
    fechar()
    void recarregar()
  }

  return (
    <main className={styles.principal}>
      <PageHeader titulo="Categorias" acoes={<Button tone="ghost" label="Nova categoria" onClick={() => setAberto({ tipo: 'criar' })} />} />
      {lista.erro && (
        <p className={styles.erro} role="alert">
          {MENSAGEM_FALHA_CARGA_CATEGORIAS}
        </p>
      )}
      <section className={styles.secao} aria-label="Lista de categorias">
        <div>
          <h2 className={styles.titulo}>Suas categorias</h2>
          <p className={styles.subtitulo}>Agrupam os produtos no catálogo. Um produto pode ficar sem categoria.</p>
        </div>
        <div className={styles.tabela}>
          <table>
            <thead>
              <tr>
                {COLUNAS.map((coluna, indice) => (
                  <th key={indice} scope="col">
                    {coluna}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {categorias.map((categoria) => (
                <CategoriaRow
                  key={categoria.id}
                  categoria={categoria}
                  aoEditar={() => setAberto({ tipo: 'editar', categoria })}
                  aoApagar={() => setAberto({ tipo: 'apagar', categoria })}
                />
              ))}
            </tbody>
          </table>
          {lista.dados !== null && categorias.length === 0 && <p className={styles.vazio}>Nenhuma categoria</p>}
          {lista.dados === null && !lista.erro && <p className={styles.vazio}>Carregando…</p>}
        </div>
      </section>
      {aberto !== null && aberto.tipo !== 'apagar' && (
        <ModalCategoria
          categoria={aberto.tipo === 'editar' ? aberto.categoria : null}
          aoFechar={fechar}
          aoSalvar={fecharERecarregar}
          aoNaoEncontrado={fecharERecarregar}
        />
      )}
      {aberto?.tipo === 'apagar' && (
        <ModalApagarCategoria
          categoria={aberto.categoria}
          aoFechar={fechar}
          aoApagada={fecharERecarregar}
          aoNaoEncontrado={fecharERecarregar}
        />
      )}
    </main>
  )
}

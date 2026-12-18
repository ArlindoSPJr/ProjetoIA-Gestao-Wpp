import { buscarCategorias } from '../api/api'
import { useSecao } from './useSecao'

const NADA = () => {}

/** A lista de categorias da empresa. Falha mantém a última lista; `recarregar` refaz a busca. */
export function useCategorias() {
  const { secao: lista, recarregar } = useSecao('categorias', buscarCategorias, NADA)
  return { lista, recarregar }
}

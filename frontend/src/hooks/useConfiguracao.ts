import { buscarConfiguracao } from '../api/api'
import type { ConfiguracaoEmpresa } from '../api/tipos'
import { useSecao } from './useSecao'

const NADA = () => {}
const CHAVE = 'configuracao'

/** A configuração da empresa; `substituir` põe o corpo de um PUT no lugar dela, sem nova busca. */
export function useConfiguracao() {
  const { secao: configuracao, substituir } = useSecao(CHAVE, buscarConfiguracao, NADA)
  return { configuracao, substituir: (dados: ConfiguracaoEmpresa) => substituir(CHAVE, dados) }
}

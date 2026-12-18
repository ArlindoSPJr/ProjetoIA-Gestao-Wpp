package app.gestaoIAWpp.empresa;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** API pública do domínio empresa: lê e atualiza a configuração da empresa (RN18). */
@Service
@Transactional(readOnly = true)
public class ConfiguracaoEmpresaService {

	static final int LIMITE_PADRAO = 3;
	static final int LIMITE_MAXIMO = 9999;

	private final EmpresaConfiguracaoRepository configuracoes;

	ConfiguracaoEmpresaService(EmpresaConfiguracaoRepository configuracoes) {
		this.configuracoes = configuracoes;
	}

	/** A configuração da empresa; empresa criada depois da migration, sem linha ainda, tem o padrão (limite 3). */
	public ConfiguracaoEmpresa ver(UUID empresaId) {
		return configuracoes.findByEmpresaId(empresaId)
				.map(c -> new ConfiguracaoEmpresa(c.getLimiteEstoqueBaixo()))
				.orElseGet(() -> new ConfiguracaoEmpresa(LIMITE_PADRAO));
	}

	/** @throws LimiteEstoqueInvalidoException se o limite é nulo ou está fora de 0 a 9.999 */
	@Transactional
	public ConfiguracaoEmpresa atualizar(UUID empresaId, Integer limiteEstoqueBaixo) {
		if (limiteEstoqueBaixo == null || limiteEstoqueBaixo < 0 || limiteEstoqueBaixo > LIMITE_MAXIMO) {
			throw new LimiteEstoqueInvalidoException();
		}
		configuracoes.gravar(empresaId, limiteEstoqueBaixo);
		return new ConfiguracaoEmpresa(limiteEstoqueBaixo);
	}

}

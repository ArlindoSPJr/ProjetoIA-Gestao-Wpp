package app.gestaoIAWpp.empresa;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Estende {@link Repository} (sem {@code findById}): toda leitura e escrita filtra por {@code empresaId}. A escrita
 * limpa o contexto de persistência ({@code clearAutomatically}): leia de novo o que precisar depois dela.
 */
interface EmpresaConfiguracaoRepository extends Repository<EmpresaConfiguracao, UUID> {

	Optional<EmpresaConfiguracao> findByEmpresaId(UUID empresaId);

	/** Cria a linha da empresa que ainda não tem (criada depois da migration) ou atualiza a que existe. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			INSERT INTO empresa_configuracao (empresa_id, limite_estoque_baixo)
			VALUES (:empresaId, :limite)
			ON CONFLICT (empresa_id) DO UPDATE
			SET limite_estoque_baixo = EXCLUDED.limite_estoque_baixo, atualizado_em = now()
			""")
	void gravar(@Param("empresaId") UUID empresaId, @Param("limite") int limite);

}

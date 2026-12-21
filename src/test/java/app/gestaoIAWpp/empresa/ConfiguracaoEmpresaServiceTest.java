package app.gestaoIAWpp.empresa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfiguracaoEmpresaServiceTest {

	private final EmpresaConfiguracaoRepository configuracoes = mock(EmpresaConfiguracaoRepository.class);
	private final ConfiguracaoEmpresaService service = new ConfiguracaoEmpresaService(configuracoes);
	private final UUID empresa = UUID.randomUUID();

	@Test
	@DisplayName("RN18 devolve o limite gravado da empresa")
	void deveDevolverOLimiteGravado_quandoEmpresaTemConfiguracao() {
		when(configuracoes.findByEmpresaId(empresa)).thenReturn(Optional.of(new EmpresaConfiguracao(empresa, 7)));

		assertThat(service.ver(empresa)).isEqualTo(new ConfiguracaoEmpresa(7));
	}

	@Test
	@DisplayName("RN18 devolve o padrão 3 quando a empresa ainda não tem linha")
	void deveDevolverOPadrao_quandoEmpresaSemConfiguracao() {
		when(configuracoes.findByEmpresaId(empresa)).thenReturn(Optional.empty());

		assertThat(service.ver(empresa)).isEqualTo(new ConfiguracaoEmpresa(3));
	}

	@ParameterizedTest(name = "limite {0}")
	@ValueSource(ints = { 0, 9999 })
	@DisplayName("T56 grava os limites da faixa (0 desliga o aviso, 9.999 é o máximo)")
	void deveGravar_quandoLimiteNosExtremosDaFaixa(int limite) {
		assertThat(service.atualizar(empresa, limite)).isEqualTo(new ConfiguracaoEmpresa(limite));

		verify(configuracoes).gravar(empresa, limite);
	}

	@ParameterizedTest(name = "limite {0}")
	@ValueSource(ints = { -1, 10000 })
	@DisplayName("T56 recusa o limite logo fora da faixa e não grava")
	void deveRecusar_quandoLimiteForaDaFaixa(int limite) {
		assertThatThrownBy(() -> service.atualizar(empresa, limite)).isInstanceOf(LimiteEstoqueInvalidoException.class)
				.hasMessage("O limite de estoque baixo deve ser um número inteiro de 0 a 9.999.");

		verify(configuracoes, never()).gravar(any(), anyInt());
	}

	@Test
	@DisplayName("T56 recusa o limite ausente e não grava")
	void deveRecusar_quandoLimiteAusente() {
		assertThatThrownBy(() -> service.atualizar(empresa, null)).isInstanceOf(LimiteEstoqueInvalidoException.class);

		verify(configuracoes, never()).gravar(any(), anyInt());
	}
}

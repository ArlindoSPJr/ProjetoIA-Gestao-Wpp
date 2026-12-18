package app.gestaoIAWpp.empresa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "empresa_configuracao")
class EmpresaConfiguracao {

	@Id
	@Column(name = "empresa_id")
	private UUID empresaId;

	@Column(name = "limite_estoque_baixo", nullable = false)
	private int limiteEstoqueBaixo;

	protected EmpresaConfiguracao() {
	}

	EmpresaConfiguracao(UUID empresaId, int limiteEstoqueBaixo) {
		this.empresaId = empresaId;
		this.limiteEstoqueBaixo = limiteEstoqueBaixo;
	}

	UUID getEmpresaId() {
		return empresaId;
	}

	int getLimiteEstoqueBaixo() {
		return limiteEstoqueBaixo;
	}

}

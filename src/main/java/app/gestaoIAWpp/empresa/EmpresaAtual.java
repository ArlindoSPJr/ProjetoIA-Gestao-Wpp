package app.gestaoIAWpp.empresa;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A empresa que a aplicação atende hoje: a dona do número configurado em {@code simulador.phone-number-id}.
 * Os endpoints do painel não recebem empresa do cliente HTTP; leem daqui.
 */
@Component
public class EmpresaAtual {

	private final String phoneNumberId;
	private final NumeroWhatsappService numeros;

	public EmpresaAtual(@Value("${simulador.phone-number-id}") String phoneNumberId, NumeroWhatsappService numeros) {
		this.phoneNumberId = phoneNumberId;
		this.numeros = numeros;
	}

	/** @throws NumeroNaoCadastradoException se o número configurado não existe ou está inativo */
	public UUID id() {
		return numeros.empresaDoNumero(phoneNumberId);
	}
}

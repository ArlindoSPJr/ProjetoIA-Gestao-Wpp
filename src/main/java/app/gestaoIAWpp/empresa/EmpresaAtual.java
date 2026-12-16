package app.gestaoIAWpp.empresa;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * A empresa que a aplicação atende hoje: a dona do número configurado em {@code simulador.phone-number-id}.
 * Os endpoints do painel não recebem empresa do cliente HTTP; leem daqui. O banco só é consultado até a primeira
 * resposta válida (RN06): depois o id fica guardado até a aplicação reiniciar (aceito na demo; o login substitui).
 */
@Component
public class EmpresaAtual {

	private final String phoneNumberId;
	private final NumeroWhatsappService numeros;
	private volatile UUID empresaId;

	public EmpresaAtual(@Value("${simulador.phone-number-id}") String phoneNumberId, NumeroWhatsappService numeros) {
		this.phoneNumberId = phoneNumberId;
		this.numeros = numeros;
	}

	/**
	 * @throws NumeroNaoCadastradoException se o número configurado não existe ou está inativo; a falha não é guardada,
	 *         então a próxima chamada consulta de novo
	 */
	public UUID id() {
		UUID guardado = empresaId;
		if (guardado == null) {
			guardado = numeros.empresaDoNumero(phoneNumberId);
			empresaId = guardado;
		}
		return guardado;
	}
}

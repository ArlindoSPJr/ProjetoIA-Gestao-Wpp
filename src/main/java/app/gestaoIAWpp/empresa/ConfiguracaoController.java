package app.gestaoIAWpp.empresa;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * Configuração da empresa do painel (RN18). A empresa vem de {@link EmpresaAtual}, nunca do cliente HTTP (RN19). O corpo
 * chega como {@link JsonNode} para só aceitar número inteiro de verdade: o Jackson converteria 3.5 em 3 e "3" em 3.
 */
@RestController
@RequestMapping("/api/empresa/configuracao")
class ConfiguracaoController {

	private final ConfiguracaoEmpresaService configuracoes;
	private final EmpresaAtual empresaAtual;

	ConfiguracaoController(ConfiguracaoEmpresaService configuracoes, EmpresaAtual empresaAtual) {
		this.configuracoes = configuracoes;
		this.empresaAtual = empresaAtual;
	}

	@GetMapping
	ConfiguracaoEmpresa ver() {
		return configuracoes.ver(empresaAtual.id());
	}

	@PutMapping
	ConfiguracaoEmpresa atualizar(@RequestBody ConfiguracaoRequest corpo) {
		return configuracoes.atualizar(empresaAtual.id(), comoInteiro(corpo.limiteEstoqueBaixo()));
	}

	/** O inteiro do JSON, ou nulo se o campo falta, não é número inteiro ou não cabe num {@code int}. */
	private static Integer comoInteiro(JsonNode campo) {
		boolean inteiro = campo != null && campo.isIntegralNumber() && campo.canConvertToInt();
		return inteiro ? campo.intValue() : null;
	}

	@ExceptionHandler(LimiteEstoqueInvalidoException.class)
	ResponseEntity<Map<String, String>> limiteInvalido(LimiteEstoqueInvalidoException e) {
		return erro(e.getMessage());
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<Map<String, String>> corpoInvalido() {
		return erro("Corpo inválido.");
	}

	private static ResponseEntity<Map<String, String>> erro(String mensagem) {
		return ResponseEntity.badRequest().body(Map.of("erro", mensagem));
	}

	record ConfiguracaoRequest(JsonNode limiteEstoqueBaixo) {
	}

}

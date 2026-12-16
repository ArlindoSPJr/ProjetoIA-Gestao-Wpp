package app.gestaoIAWpp.cliente;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClienteService {

	private final ClienteRepository repository;

	ClienteService(ClienteRepository repository) {
		this.repository = repository;
	}

	/** Insere o cliente se ainda não existe (atômico, sem corrida) e devolve o registro. */
	@Transactional
	public ClienteResumo identificar(UUID empresaId, String userId, String telefone) {
		repository.inserirSeNaoExiste(empresaId, userId, telefone);
		return repository.findByEmpresaIdAndUserId(empresaId, userId).map(ClienteService::resumir).orElseThrow();
	}

	@Transactional(readOnly = true)
	public Optional<ClienteResumo> buscar(UUID empresaId, String userId) {
		return repository.findByEmpresaIdAndUserId(empresaId, userId).map(ClienteService::resumir);
	}

	/** Resumos em lote: só clientes da empresa; ids de outra empresa ou inexistentes ficam fora do mapa. */
	@Transactional(readOnly = true)
	public Map<UUID, ClienteResumo> resumos(UUID empresaId, Collection<UUID> ids) {
		return repository.findByEmpresaIdAndIdIn(empresaId, ids).stream()
				.map(ClienteService::resumir)
				.collect(Collectors.toMap(ClienteResumo::id, Function.identity()));
	}

	private static ClienteResumo resumir(Cliente cliente) {
		return new ClienteResumo(cliente.getId(), cliente.getUserId(), cliente.getTelefone(), cliente.getNome(),
				cliente.getNomePerfil());
	}

}

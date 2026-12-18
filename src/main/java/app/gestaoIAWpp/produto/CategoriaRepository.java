package app.gestaoIAWpp.produto;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Estende {@link Repository} (sem {@code findById}): toda leitura filtra por {@code empresaId} (RN19). */
interface CategoriaRepository extends Repository<Categoria, UUID> {

    List<Categoria> findByEmpresaId(UUID empresaId);
}

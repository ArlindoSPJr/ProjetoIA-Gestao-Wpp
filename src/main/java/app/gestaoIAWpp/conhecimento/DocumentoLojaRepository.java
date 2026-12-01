package app.gestaoIAWpp.conhecimento;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DocumentoLojaRepository extends JpaRepository<DocumentoLoja, UUID> {

    List<DocumentoLoja> findByEmpresaIdOrderByCriadoEmDesc(UUID empresaId);

    Optional<DocumentoLoja> findByIdAndEmpresaId(UUID id, UUID empresaId);
}

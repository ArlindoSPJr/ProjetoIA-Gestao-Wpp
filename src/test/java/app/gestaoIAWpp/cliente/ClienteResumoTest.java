package app.gestaoIAWpp.cliente;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ClienteResumoTest {

    private static ClienteResumo cliente(String nome, String nomePerfil) {
        return new ClienteResumo(UUID.randomUUID(), "BR.5511999990000", "5511999990000", nome, nomePerfil);
    }

    @Test
    @DisplayName("T30 usa o nome quando ele existe")
    void deveUsarONome_quandoClienteTemNome() {
        assertThat(cliente("Ana Souza", "ana_s").nomeExibido()).isEqualTo("Ana Souza");
    }

    @Test
    @DisplayName("T30 usa o nome do perfil quando o nome está em branco")
    void deveUsarONomeDoPerfil_quandoNomeEmBranco() {
        assertThat(cliente("  ", "ana_s").nomeExibido()).isEqualTo("ana_s");
    }

    @Test
    @DisplayName("T30 usa o nome do perfil quando o nome é nulo")
    void deveUsarONomeDoPerfil_quandoNomeNulo() {
        assertThat(cliente(null, "ana_s").nomeExibido()).isEqualTo("ana_s");
    }

    @Test
    @DisplayName("T30 usa o telefone quando nome e nome do perfil faltam")
    void deveUsarOTelefone_quandoNomeENomeDoPerfilFaltam() {
        assertThat(cliente(null, "").nomeExibido()).isEqualTo("5511999990000");
    }
}

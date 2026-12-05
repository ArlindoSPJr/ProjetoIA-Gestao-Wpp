package app.gestaoIAWpp.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;

class PromptSistemaTest {

    private static String lerPrompt() throws IOException {
        try (InputStream entrada = new ClassPathResource("prompts/sistema-atendimento.txt").getInputStream()) {
            return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @ParameterizedTest(name = "deveConterARegra{0}")
    @CsvSource(delimiter = '|', value = {
            "Escopo|dúvidas sobre a loja (trocas, medidas, prazos, horários e outras regras)",
            "ConsultarAntes|consultar_base_conhecimento antes de responder",
            "ConsultarAntesSoORetornado|use somente o que ela devolver",
            "SemResposta|não tem essa informação",
            "SemRespostaOferecerAtendente|um atendente pode ajudar",
            "PrecoEEstoque|Preço e estoque vêm somente de consultar_produto e consultar_estoque, mesmo que um documento da loja cite valores"
    })
    void deveConterARegra_quandoPromptCarregado(String regra, String trechoChave) throws IOException {
        assertThat(lerPrompt()).as(regra).contains(trechoChave);
    }

    @Test
    void deveManterOEscopoDeProdutoECarrinho_quandoPromptCarregado() throws IOException {
        assertThat(lerPrompt()).contains("produtos, estoque, preços e carrinho");
    }
}

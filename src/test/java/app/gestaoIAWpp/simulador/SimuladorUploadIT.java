package app.gestaoIAWpp.simulador;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.ai.AgenteAtendimento;
import app.gestaoIAWpp.atendimento.AtendimentoService;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.conhecimento.ArquivoEnviado;
import app.gestaoIAWpp.conhecimento.ConhecimentoService;
import app.gestaoIAWpp.conhecimento.TextoPreparado;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.empresa.NumeroWhatsappService;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.produto.ProdutoService;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.servlet.autoconfigure.MultipartAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Prova os limites de upload do {@code application.yaml} com um Tomcat de verdade, sem banco e sem Docker. O MockMvc
 * não os reproduz: o estouro do multipart acontece no DispatcherServlet, antes de existir um handler.
 */
@SpringBootTest(classes = SimuladorUploadIT.App.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class SimuladorUploadIT {

    private static final int DEZ_MB = 10 * 1024 * 1024;
    private static final String BOUNDARY = "----limite-de-upload";

    @Configuration
    @ImportAutoConfiguration({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class, MultipartAutoConfiguration.class,
            HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class})
    @Import(SimuladorController.class)
    static class App {
    }

    @LocalServerPort int porta;

    @MockitoBean ConhecimentoService conhecimento;
    @MockitoBean ConversaService conversas;
    @MockitoBean AtendimentoService atendimento;
    @MockitoBean NumeroWhatsappService numeros;
    @MockitoBean ClienteService clientes;
    @MockitoBean AgenteAtendimento agente;
    @MockitoBean CarrinhoService carrinho;
    @MockitoBean PedidoService pedidos;
    @MockitoBean ProdutoService produtos;
    @MockitoBean CanalAtendimento canal;

    @Test
    void deveEntregarAoServico_quandoArquivoTemExatamente10MB() throws Exception {
        when(conhecimento.prepararArquivo(any())).thenReturn(new TextoPreparado("# Texto", null));

        HttpResponse<String> resposta = enviarPdf(new byte[DEZ_MB]);

        assertEquals(200, resposta.statusCode());
        ArgumentCaptor<ArquivoEnviado> recebido = ArgumentCaptor.forClass(ArquivoEnviado.class);
        verify(conhecimento).prepararArquivo(recebido.capture());
        assertEquals(DEZ_MB, recebido.getValue().conteudo().length);
    }

    @Test
    void deveRetornar413ComCorpoDeErro_quandoArquivoPassaDe10MB() throws Exception {
        HttpResponse<String> resposta = enviarPdf(new byte[DEZ_MB + 1]);

        assertEquals(413, resposta.statusCode());
        assertEquals("{\"erro\":\"O arquivo passa de 10 MB.\"}", resposta.body());
        verifyNoInteractions(conhecimento);
    }

    private HttpResponse<String> enviarPdf(byte[] conteudo) throws Exception {
        ByteArrayOutputStream corpo = new ByteArrayOutputStream(conteudo.length + 512);
        corpo.write(("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"arquivo\"; filename=\"a.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        corpo.write(conteudo);
        corpo.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest requisicao = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + porta + "/api/simulador/conhecimento/extracoes"))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(BodyPublishers.ofByteArray(corpo.toByteArray()))
                .build();
        try (HttpClient cliente = HttpClient.newHttpClient()) {
            return cliente.send(requisicao, BodyHandlers.ofString());
        }
    }
}

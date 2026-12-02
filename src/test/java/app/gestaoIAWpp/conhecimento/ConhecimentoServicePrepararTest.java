package app.gestaoIAWpp.conhecimento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.comum.ErroDeNegocio;
import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.vectorstore.VectorStore;

/** Preparação de arquivo (RN01 a RN03): o ChatModel é mockado; o extrator e a detecção de tipo são reais. */
@ExtendWith(MockitoExtension.class)
class ConhecimentoServicePrepararTest {

	private static final int DEZ_MB = 10 * 1024 * 1024;
	private static final String MARKDOWN = "# Trocas\nTroca em até 7 dias.";

	@Mock
	private DocumentoLojaRepository repository;

	@Mock
	private VectorStore vectorStore;

	@Mock
	private ChatModel chatModel;

	private ConhecimentoService service;

	@BeforeEach
	void criarServico() {
		// um ChatModel de verdade sempre tem opções padrão; o ChatClient parte delas para montar a requisição
		lenient().when(chatModel.getOptions()).thenReturn(AnthropicChatOptions.builder().build());
		service = servico(ConhecimentoTeste.propriedades());
	}

	private ConhecimentoService servico(ConhecimentoProperties propriedades) {
		return new ConhecimentoService(repository, vectorStore, new DivisorDeTrechos(), propriedades,
				new ExtratorDeTexto(chatModel, propriedades));
	}

	private static byte[] pdf() {
		return "%PDF-1.7 conteudo".getBytes(StandardCharsets.US_ASCII);
	}

	private static byte[] comAssinatura(byte[] assinatura, int tamanho) {
		byte[] bytes = new byte[tamanho];
		System.arraycopy(assinatura, 0, bytes, 0, assinatura.length);
		return bytes;
	}

	private static ChatResponse resposta(String texto) {
		return new ChatResponse(List.of(new Generation(new AssistantMessage(texto))));
	}

	private static ChatResponse respostaTruncada() {
		ChatGenerationMetadata metadados = ChatGenerationMetadata.builder()
				.finishReason("max_tokens")
				.finishReasonCategory(FinishReasonCategory.TRUNCATED)
				.build();
		return new ChatResponse(List.of(new Generation(new AssistantMessage(MARKDOWN), metadados)));
	}

	private Prompt promptEnviado() {
		ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
		verify(chatModel).call(captor.capture());
		return captor.getValue();
	}

	private static List<Media> midiasDoUsuario(Prompt prompt) {
		return prompt.getUserMessages().stream().flatMap(mensagem -> mensagem.getMedia().stream()).toList();
	}

	private void verificarNadaGravado() {
		verifyNoInteractions(repository, vectorStore);
	}

	@Test
	void deveDevolverMarkdownSemAviso_quandoArquivoEPdf() {
		when(chatModel.call(any(Prompt.class))).thenReturn(resposta(MARKDOWN));

		TextoPreparado preparado = service.prepararArquivo(new ArquivoEnviado(pdf()));

		assertThat(preparado.texto()).isEqualTo(MARKDOWN);
		assertThat(preparado.aviso()).isNull();
		List<Media> midias = midiasDoUsuario(promptEnviado());
		assertThat(midias).hasSize(1);
		assertThat(midias.get(0).getMimeType().toString()).isEqualTo("application/pdf");
		verificarNadaGravado();
	}

	@Test
	void deveEnviarMidiaPng_quandoArquivoTemAssinaturaPng() {
		byte[] png = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
		when(chatModel.call(any(Prompt.class))).thenReturn(resposta(MARKDOWN));

		service.prepararArquivo(new ArquivoEnviado(png));

		List<Media> midias = midiasDoUsuario(promptEnviado());
		assertThat(midias).hasSize(1);
		assertThat(midias.get(0).getMimeType().toString()).isEqualTo("image/png");
	}

	@Test
	void deveEnviarMidiaJpeg_quandoArquivoTemAssinaturaJpeg() {
		byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2};
		when(chatModel.call(any(Prompt.class))).thenReturn(resposta(MARKDOWN));

		service.prepararArquivo(new ArquivoEnviado(jpeg));

		List<Media> midias = midiasDoUsuario(promptEnviado());
		assertThat(midias).hasSize(1);
		assertThat(midias.get(0).getMimeType().toString()).isEqualTo("image/jpeg");
	}

	@Test
	void deveLancarTipoNaoSuportado_quandoArquivoEGif() {
		byte[] gif = "GIF89a....".getBytes(StandardCharsets.US_ASCII);

		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(gif)))
				.isInstanceOf(TipoArquivoNaoSuportadoException.class)
				.isInstanceOf(ErroDeNegocio.class)
				.hasMessage("Envie um PDF, PNG ou JPEG.");

		verifyNoInteractions(chatModel);
		verificarNadaGravado();
	}

	@Test
	void deveLancarDocumentoInvalido_quandoArquivoVazio() {
		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(new byte[0])))
				.isInstanceOf(DocumentoInvalidoException.class)
				.hasMessage("O arquivo está vazio.");

		verifyNoInteractions(chatModel);
	}

	@Test
	void deveAceitarArquivo_quandoTemExatamente10Mb() {
		when(chatModel.call(any(Prompt.class))).thenReturn(resposta(MARKDOWN));
		byte[] arquivo = comAssinatura(pdf(), DEZ_MB);

		TextoPreparado preparado = service.prepararArquivo(new ArquivoEnviado(arquivo));

		assertThat(preparado.texto()).isEqualTo(MARKDOWN);
	}

	@Test
	void deveLancarArquivoGrandeDemais_quandoPassaDe10MbPorUmByte() {
		byte[] arquivo = comAssinatura(pdf(), DEZ_MB + 1);

		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(arquivo)))
				.isInstanceOf(ArquivoGrandeDemaisException.class)
				.isInstanceOf(ErroDeNegocio.class)
				.hasMessage("O arquivo passa de 10 MB.");

		verifyNoInteractions(chatModel);
	}

	@Test
	void deveLancarDocumentoNaoLido_quandoExtracaoParaPorLimiteDeTokens() {
		when(chatModel.call(any(Prompt.class))).thenReturn(respostaTruncada());

		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(pdf())))
				.isInstanceOf(DocumentoNaoLidoException.class)
				.isInstanceOf(ErroDeNegocio.class)
				.hasMessage("Não foi possível ler o documento inteiro. Ele pode ser grande demais ou estar protegido; "
						+ "divida em partes ou envie outro arquivo.");
	}

	@Test
	void deveLancarDocumentoNaoLido_quandoApiRecusaOArquivoComRequisicaoInvalida() {
		BadRequestException recusa = BadRequestException.builder()
				.headers(Headers.builder().build())
				.body(JsonValue.from(Map.of()))
				.build();
		when(chatModel.call(any(Prompt.class))).thenThrow(recusa);

		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(pdf())))
				.isInstanceOf(DocumentoNaoLidoException.class);
	}

	@Test
	void deveLancarServicoIndisponivel_quandoModeloFalhaPorOutroMotivo() {
		RuntimeException falha = new IllegalStateException("rede caiu");
		when(chatModel.call(any(Prompt.class))).thenThrow(falha);

		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(pdf())))
				.isInstanceOf(ServicoExternoIndisponivelException.class)
				.isNotInstanceOf(ErroDeNegocio.class)
				.hasCause(falha);
	}

	@Test
	void deveLancarDocumentoNaoLido_quandoRespostaNaoTemResultado() {
		when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of()));

		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(pdf())))
				.isInstanceOf(DocumentoNaoLidoException.class);
	}

	@Test
	void deveLancarDocumentoNaoLido_quandoTextoDaRespostaEstaEmBranco() {
		when(chatModel.call(any(Prompt.class))).thenReturn(resposta("   "));

		assertThatThrownBy(() -> service.prepararArquivo(new ArquivoEnviado(pdf())))
				.isInstanceOf(DocumentoNaoLidoException.class);
	}

	@Test
	void deveUsarModeloEMaxTokensDasPropriedades_quandoExtrai() {
		ConhecimentoProperties padrao = ConhecimentoTeste.propriedades();
		ConhecimentoProperties propriedades = new ConhecimentoProperties(
				new ConhecimentoProperties.Extracao("modelo-de-teste", 1234),
				padrao.trecho(), padrao.busca(), padrao.embedding());
		when(chatModel.call(any(Prompt.class))).thenReturn(resposta(MARKDOWN));

		servico(propriedades).prepararArquivo(new ArquivoEnviado(pdf()));

		AnthropicChatOptions opcoes = (AnthropicChatOptions) promptEnviado().getOptions();
		assertThat(opcoes.getModel()).isEqualTo("modelo-de-teste");
		assertThat(opcoes.getMaxTokens()).isEqualTo(1234);
	}

	@Test
	void deveEnviarPromptDeTranscricaoComoSistema_quandoExtrai() {
		when(chatModel.call(any(Prompt.class))).thenReturn(resposta(MARKDOWN));

		service.prepararArquivo(new ArquivoEnviado(pdf()));

		Prompt prompt = promptEnviado();
		assertThat(prompt.getSystemMessage().getText()).contains("Markdown");
		assertThat(prompt.getInstructions()).anyMatch(UserMessage.class::isInstance);
	}
}

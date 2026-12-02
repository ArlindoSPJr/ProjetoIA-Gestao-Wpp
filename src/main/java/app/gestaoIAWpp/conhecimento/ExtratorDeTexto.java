package app.gestaoIAWpp.conhecimento;

import com.anthropic.errors.BadRequestException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;

/**
 * Fala com o modelo de extração: transcreve um PDF ou imagem para Markdown (RN03) e insere títulos num texto sem eles
 * (RN05). Traduz o desfecho da chamada: resposta cortada por limite de tokens ou arquivo recusado pela API vira {@link
 * DocumentoNaoLidoException}; qualquer outra falha, {@link ServicoExternoIndisponivelException}.
 */
@Component
class ExtratorDeTexto {

    private static final String CAMINHO_PROMPT_TRANSCRICAO = "prompts/transcricao-documento.txt";
    private static final String CAMINHO_PROMPT_ESTRUTURACAO = "prompts/estruturacao-texto.txt";

    private final ChatClient chatClient;
    private final String promptTranscricao = lerPrompt(CAMINHO_PROMPT_TRANSCRICAO);
    private final String promptEstruturacao = lerPrompt(CAMINHO_PROMPT_ESTRUTURACAO);

    ExtratorDeTexto(ChatModel chatModel, ConhecimentoProperties propriedades) {
        this.chatClient = ChatClient.builder(chatModel)
                .defaultOptions(AnthropicChatOptions.builder()
                        .model(propriedades.extracao().modelo())
                        .maxTokens(propriedades.extracao().maxTokens()))
                .build();
    }

    /** Devolve o Markdown do arquivo, vazio se o modelo não achou texto; nunca devolve texto cortado. */
    String transcrever(byte[] bytes, TipoArquivo tipo) {
        Media midia = new Media(MimeType.valueOf(tipo.tipoMime()), new ByteArrayResource(bytes));
        ChatResponse resposta;
        try {
            resposta = chamar(promptTranscricao, usuario -> usuario.text("Transcreva este documento.").media(midia));
        } catch (BadRequestException e) {
            throw new DocumentoNaoLidoException();
        } catch (RuntimeException e) {
            throw new ServicoExternoIndisponivelException(e);
        }
        if (cortadaPorLimiteDeTokens(resposta)) {
            throw new DocumentoNaoLidoException();
        }
        return textoOuVazio(resposta);
    }

    /**
     * Devolve o texto com linhas de título inseridas (RN05). Quem chama confere se o modelo só inseriu títulos; sem
     * resposta ou sem texto devolve vazio, que essa conferência recusa. Qualquer falha da chamada é técnica.
     */
    String estruturar(String texto) {
        ChatResponse resposta;
        try {
            resposta = chamar(promptEstruturacao, usuario -> usuario.text(texto));
        } catch (RuntimeException e) {
            throw new ServicoExternoIndisponivelException(e);
        }
        return textoOuVazio(resposta);
    }

    private ChatResponse chamar(String sistema, Consumer<ChatClient.PromptUserSpec> usuario) {
        return chatClient.prompt().system(sistema).user(usuario).call().chatResponse();
    }

    /** O texto da resposta, ou vazio se ela não trouxe nenhum (a API devolve esses campos como anuláveis). */
    private static String textoOuVazio(ChatResponse resposta) {
        return Optional.ofNullable(resposta)
                .map(ChatResponse::getResult)
                .map(Generation::getOutput)
                .map(AssistantMessage::getText)
                .orElse("");
    }

    private static boolean cortadaPorLimiteDeTokens(ChatResponse resposta) {
        return Optional.ofNullable(resposta)
                .map(ChatResponse::getResult)
                .map(geracao -> geracao.getMetadata().getFinishReasonCategory())
                .filter(categoria -> categoria == FinishReasonCategory.TRUNCATED)
                .isPresent();
    }

    private static String lerPrompt(String caminho) {
        try {
            return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler " + caminho, e);
        }
    }
}

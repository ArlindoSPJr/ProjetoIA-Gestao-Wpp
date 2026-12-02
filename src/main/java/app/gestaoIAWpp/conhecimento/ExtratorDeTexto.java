package app.gestaoIAWpp.conhecimento;

import com.anthropic.errors.BadRequestException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeType;

/**
 * Fala com o modelo de extração: transcreve um PDF ou imagem para Markdown (RN03) e insere títulos num texto sem eles
 * (RN05). Traduz o desfecho da chamada: o que o modelo não conseguiu ler vira {@link DocumentoNaoLidoException}; qualquer
 * outra falha, {@link ServicoExternoIndisponivelException}.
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

    /** Devolve o Markdown do arquivo; nunca devolve texto cortado. */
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
        return textoCompleto(resposta);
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

    private static String textoOuVazio(ChatResponse resposta) {
        if (resposta == null || resposta.getResult() == null) {
            return "";
        }
        String texto = resposta.getResult().getOutput().getText();
        return texto == null ? "" : texto;
    }

    /** A resposta é aceita só se não foi cortada por limite de tokens e traz texto. */
    private static String textoCompleto(ChatResponse resposta) {
        if (resposta == null || resposta.getResult() == null) {
            throw new DocumentoNaoLidoException();
        }
        String texto = resposta.getResult().getOutput().getText();
        boolean cortada = resposta.getResult().getMetadata().getFinishReasonCategory() == FinishReasonCategory.TRUNCATED;
        if (cortada || texto == null || texto.isBlank()) {
            throw new DocumentoNaoLidoException();
        }
        return texto;
    }

    private static String lerPrompt(String caminho) {
        try {
            return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler " + caminho, e);
        }
    }
}

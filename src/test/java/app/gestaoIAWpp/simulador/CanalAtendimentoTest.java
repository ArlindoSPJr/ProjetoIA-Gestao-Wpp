package app.gestaoIAWpp.simulador;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import app.gestaoIAWpp.conversa.EventoAtendimento;
import app.gestaoIAWpp.conversa.TipoEventoAtendimento;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

class CanalAtendimentoTest {

    private final UUID empresaA = UUID.randomUUID();
    private final UUID empresaB = UUID.randomUUID();

    @Test
    void deveEntregarSoAosInscritosDaEmpresaDoEvento_quandoHaDuasEmpresas() {
        var primeiroDeA = new EmitterGravador();
        var segundoDeA = new EmitterGravador();
        var deB = new EmitterGravador();
        var canal = canalCom(primeiroDeA, segundoDeA, deB);
        canal.inscrever(empresaA);
        canal.inscrever(empresaA);
        canal.inscrever(empresaB);
        var evento = evento(empresaA);

        canal.aoEventoAtendimento(evento);

        assertThat(primeiroDeA.dadosRecebidos()).containsExactly(evento);
        assertThat(segundoDeA.dadosRecebidos()).containsExactly(evento);
        assertThat(primeiroDeA.nomesRecebidos()).containsExactly(TipoEventoAtendimento.CHAMADO_ABERTO.name());
        assertThat(deB.dadosRecebidos()).isEmpty();
    }

    @Test
    void deveRemoverOInscritoEContinuar_quandoEnvioLancaIOException() {
        var quebrado = new EmitterQueFalha(new IOException("conexão fechada"));
        var saudavel = new EmitterGravador();
        var canal = canalCom(quebrado, saudavel);
        canal.inscrever(empresaA);
        canal.inscrever(empresaA);
        var evento = evento(empresaA);

        assertThatCode(() -> canal.aoEventoAtendimento(evento)).doesNotThrowAnyException();
        canal.aoEventoAtendimento(evento);

        assertThat(saudavel.dadosRecebidos()).containsExactly(evento, evento);
        assertThat(quebrado.tentativas).isEqualTo(1);
    }

    @Test
    void deveRemoverOInscrito_quandoEmitterLancaIllegalState() {
        var completado = new EmitterQueFalha(new IllegalStateException("já completado"));
        var canal = canalCom(completado);
        canal.inscrever(empresaA);
        var evento = evento(empresaA);

        assertThatCode(() -> canal.aoEventoAtendimento(evento)).doesNotThrowAnyException();
        canal.aoEventoAtendimento(evento);

        assertThat(completado.tentativas).isEqualTo(1);
    }

    @Test
    void deveRemoverOInscritoEContinuar_quandoEnvioLancaRuntimeException() {
        var quebrado = new EmitterQueFalha(new UnsupportedOperationException("falha ao serializar"));
        var saudavel = new EmitterGravador();
        var canal = canalCom(quebrado, saudavel);
        canal.inscrever(empresaA);
        canal.inscrever(empresaA);
        var evento = evento(empresaA);

        assertThatCode(() -> canal.aoEventoAtendimento(evento)).doesNotThrowAnyException();
        canal.aoEventoAtendimento(evento);

        assertThat(saudavel.dadosRecebidos()).containsExactly(evento, evento);
        assertThat(quebrado.tentativas).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Callback.class)
    void deveRemoverDaLista_quandoCompletaExpiraOuDaErro(Callback callback) {
        var emitter = new EmitterGravador();
        var canal = canalCom(emitter);
        canal.inscrever(empresaA);

        callback.disparar(emitter);
        canal.aoEventoAtendimento(evento(empresaA));

        assertThat(emitter.dadosRecebidos()).isEmpty();
    }

    @Test
    void deveIgnorarEvento_quandoEmpresaNaoTemInscritos() {
        var deB = new EmitterGravador();
        var canal = canalCom(deB);
        canal.inscrever(empresaB);

        assertThatCode(() -> canal.aoEventoAtendimento(evento(empresaA))).doesNotThrowAnyException();

        assertThat(deB.dadosRecebidos()).isEmpty();
    }

    @Test
    void deveEnviarComentarioInicial_quandoInscreve() {
        var emitter = new EmitterGravador();
        var canal = canalCom(emitter);

        canal.inscrever(empresaA);

        assertThat(emitter.comentariosRecebidos()).hasSize(1).first().asString().contains("conectado");
        assertThat(emitter.dadosRecebidos()).isEmpty();
        assertThat(emitter.nomesRecebidos()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("falhasDoComentarioInicial")
    void deveRemoverOInscrito_quandoComentarioInicialFalha(Exception falha) {
        var quebrado = new EmitterQueFalhaNoComentario(falha);
        var canal = canalCom(quebrado);

        assertThatCode(() -> canal.inscrever(empresaA)).doesNotThrowAnyException();
        canal.aoEventoAtendimento(evento(empresaA));

        assertThat(quebrado.dadosRecebidos()).isEmpty();
    }

    static Stream<Exception> falhasDoComentarioInicial() {
        return Stream.of(new IOException("conexão fechada"), new IllegalStateException("já completado"));
    }

    @Test
    void deveCriarEmitterComTimeoutDe30Minutos() {
        var emitter = new CanalAtendimento().inscrever(empresaA);

        assertThat(emitter.getTimeout()).isEqualTo(1_800_000L);
    }

    @Test
    void deveCompletarTodosOsInscritos_quandoContextoFecha() {
        var daEmpresaA = new EmitterGravador();
        var daEmpresaB = new EmitterGravador();
        var canal = canalCom(daEmpresaA, daEmpresaB);
        canal.inscrever(empresaA);
        canal.inscrever(empresaB);

        canal.encerrar();

        assertThat(daEmpresaA.completados).isEqualTo(1);
        assertThat(daEmpresaB.completados).isEqualTo(1);
    }

    private CanalAtendimento canalCom(SseEmitter... emitters) {
        var fila = new ArrayList<>(List.of(emitters));
        return new CanalAtendimento(() -> fila.remove(0));
    }

    private static EventoAtendimento evento(UUID empresaId) {
        return new EventoAtendimento(TipoEventoAtendimento.CHAMADO_ABERTO, empresaId, UUID.randomUUID(), UUID.randomUUID());
    }

    enum Callback {
        COMPLETION(e -> e.completion.run()),
        TIMEOUT(e -> e.timeout.run()),
        ERROR(e -> e.erro.accept(new RuntimeException("falha")));

        private final Consumer<EmitterGravador> acao;

        Callback(Consumer<EmitterGravador> acao) {
            this.acao = acao;
        }

        void disparar(EmitterGravador emitter) {
            acao.accept(emitter);
        }
    }

    /** Emitter de teste: grava o que foi enviado e guarda os callbacks para o teste disparar. */
    static class EmitterGravador extends SseEmitter {
        Runnable completion;
        Runnable timeout;
        Consumer<Throwable> erro;
        int completados;
        private final List<Object> dados = new ArrayList<>();
        private final List<String> nomes = new ArrayList<>();
        private final List<String> comentarios = new ArrayList<>();

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            var partes = builder.build();
            for (var parte : partes) {
                if (parte.getData() instanceof String texto && texto.startsWith(":")) {
                    comentarios.add(texto);
                } else if (parte.getData() instanceof EventoAtendimento) {
                    dados.add(parte.getData());
                } else if (parte.getData() instanceof String texto && texto.startsWith("event:")) {
                    nomes.add(texto.lines().findFirst().orElseThrow().substring("event:".length()));
                }
            }
        }

        @Override
        public synchronized void complete() {
            completados++;
        }

        @Override
        public synchronized void onCompletion(Runnable callback) {
            this.completion = callback;
        }

        @Override
        public synchronized void onTimeout(Runnable callback) {
            this.timeout = callback;
        }

        @Override
        public synchronized void onError(Consumer<Throwable> callback) {
            this.erro = callback;
        }

        List<Object> dadosRecebidos() {
            return dados;
        }

        List<String> nomesRecebidos() {
            return nomes;
        }

        List<String> comentariosRecebidos() {
            return comentarios;
        }
    }

    /** Emitter de teste cujo envio do comentário inicial (o único sem dados) falha com a exceção dada. */
    static class EmitterQueFalhaNoComentario extends EmitterGravador {
        private final Exception falha;

        EmitterQueFalhaNoComentario(Exception falha) {
            this.falha = falha;
        }

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            if (builder.build().stream().noneMatch(parte -> parte.getData() instanceof EventoAtendimento)) {
                if (falha instanceof IOException io) {
                    throw io;
                }
                throw (RuntimeException) falha;
            }
            super.send(builder);
        }
    }

    /** Emitter de teste cujo envio de eventos falha com a exceção dada (o comentário inicial passa). */
    static class EmitterQueFalha extends SseEmitter {
        private final Exception falha;
        int tentativas;

        EmitterQueFalha(Exception falha) {
            this.falha = falha;
        }

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            if (builder.build().stream().noneMatch(parte -> parte.getData() instanceof EventoAtendimento)) {
                return;
            }
            tentativas++;
            if (falha instanceof IOException io) {
                throw io;
            }
            throw (RuntimeException) falha;
        }
    }
}

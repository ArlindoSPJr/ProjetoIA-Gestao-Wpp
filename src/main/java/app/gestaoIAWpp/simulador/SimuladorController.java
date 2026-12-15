package app.gestaoIAWpp.simulador;

import app.gestaoIAWpp.ai.AgenteAtendimento;
import app.gestaoIAWpp.ai.AgenteResponse;
import app.gestaoIAWpp.atendimento.AtendimentoService;
import app.gestaoIAWpp.carrinho.CarrinhoResumo;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.cliente.ClienteService;
import app.gestaoIAWpp.conhecimento.ArquivoEnviado;
import app.gestaoIAWpp.conhecimento.ArquivoGrandeDemaisException;
import app.gestaoIAWpp.conhecimento.ConhecimentoService;
import app.gestaoIAWpp.conhecimento.DocumentoInvalidoException;
import app.gestaoIAWpp.conhecimento.DocumentoNaoEncontradoException;
import app.gestaoIAWpp.conhecimento.DocumentoNaoLidoException;
import app.gestaoIAWpp.conhecimento.DocumentoResumo;
import app.gestaoIAWpp.conhecimento.FalhaEmbeddingException;
import app.gestaoIAWpp.conhecimento.NovoDocumento;
import app.gestaoIAWpp.conhecimento.ServicoExternoIndisponivelException;
import app.gestaoIAWpp.conhecimento.TextoPreparado;
import app.gestaoIAWpp.conhecimento.TipoArquivoNaoSuportadoException;
import app.gestaoIAWpp.conversa.ChamadoResumo;
import app.gestaoIAWpp.conversa.ConversaService;
import app.gestaoIAWpp.empresa.NumeroWhatsappService;
import app.gestaoIAWpp.pedido.PedidoService;
import app.gestaoIAWpp.produto.ProdutoService;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** API que a página do simulador consome. Não tem regra de negócio: só traduz HTTP para os serviços. */
@RestController
@RequestMapping("/api/simulador")
public class SimuladorController {

    private static final Logger log = LoggerFactory.getLogger(SimuladorController.class);

    private static final String PREFIXO_USER_ID = "BR.SIM";
    private static final String MENSAGEM_SERVICO_INDISPONIVEL = "Serviço indisponível no momento. Tente de novo.";

    private final String phoneNumberId;
    private final AtendimentoService atendimento;
    private final NumeroWhatsappService numeros;
    private final ClienteService clientes;
    private final AgenteAtendimento agente;
    private final CarrinhoService carrinho;
    private final ProdutoService produtos;
    private final ConhecimentoService conhecimento;
    private final PedidoService pedidos;
    private final ConversaService conversas;
    private final CanalAtendimento canal;

    public SimuladorController(@Value("${simulador.phone-number-id}") String phoneNumberId,
            AtendimentoService atendimento, NumeroWhatsappService numeros, ClienteService clientes,
            AgenteAtendimento agente, CarrinhoService carrinho, ProdutoService produtos,
            ConhecimentoService conhecimento, PedidoService pedidos, ConversaService conversas,
            CanalAtendimento canal) {
        this.phoneNumberId = phoneNumberId;
        this.numeros = numeros;
        this.clientes = clientes;
        this.atendimento = atendimento;
        this.agente = agente;
        this.carrinho = carrinho;
        this.produtos = produtos;
        this.conhecimento = conhecimento;
        this.pedidos = pedidos;
        this.conversas = conversas;
        this.canal = canal;
    }

    @PostMapping("/mensagens")
    public AgenteResponse mensagem(@RequestBody MensagemRequest request) {
        String userId = userIdDoSimulador(request.telefone());
        String telefone = userId == null ? null : userId.substring(PREFIXO_USER_ID.length());
        return atendimento.processarMensagem(phoneNumberId, userId, telefone, request.texto());
    }

    @GetMapping("/estado")
    public EstadoSimulador estado(@RequestParam String telefone) {
        String userId = userIdDoSimulador(telefone);
        if (userId == null) {
            throw new IllegalArgumentException("Telefone é obrigatório.");
        }
        UUID empresaId = numeros.empresaDoNumero(phoneNumberId);
        List<ItemEstoqueView> itens = produtos.listarVariantes(empresaId).stream()
                .map(v -> new ItemEstoqueView(v.varianteId(), v.nome(), v.preco(), v.quantidadeDisponivel()))
                .toList();
        CarrinhoResumo resumo = clientes.buscar(empresaId, userId)
                .map(c -> carrinho.ver(empresaId, c.id()))
                .orElseGet(() -> new CarrinhoResumo(List.of(), new BigDecimal("0.00")));
        return new EstadoSimulador(resumo, itens);
    }

    /** Só dígitos, de 10 a 15; nulo se em branco. O user_id do simulador leva o prefixo BR.SIM. */
    static String userIdDoSimulador(String telefone) {
        if (telefone == null || telefone.isBlank()) {
            return null;
        }
        String digitos = telefone.replaceAll("\\D", "");
        if (digitos.length() < 10 || digitos.length() > 15) {
            throw new IllegalArgumentException("Telefone inválido: use só números com DDI, ex.: 5511999990000.");
        }
        return PREFIXO_USER_ID + digitos;
    }

    @PostMapping("/reset")
    public ResponseEntity<Void> reset() {
        agente.reiniciarConversas();
        UUID empresaId = numeros.empresaDoNumero(phoneNumberId);
        conversas.reiniciarDemo(empresaId);
        pedidos.reiniciarDemo(empresaId);
        carrinho.reiniciarDemo(empresaId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/conhecimento/extracoes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TextoPreparado prepararArquivo(@RequestParam("arquivo") MultipartFile arquivo) throws IOException {
        return conhecimento.prepararArquivo(new ArquivoEnviado(arquivo.getBytes()));
    }

    @PostMapping(path = "/conhecimento/extracoes", consumes = MediaType.APPLICATION_JSON_VALUE)
    public TextoPreparado prepararTexto(@RequestBody PrepararTextoRequest request) {
        return conhecimento.prepararTexto(request.texto());
    }

    @PostMapping("/conhecimento/documentos")
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentoResumo cadastrar(@RequestBody NovoDocumento novo) {
        return conhecimento.cadastrar(numeros.empresaDoNumero(phoneNumberId), novo);
    }

    @GetMapping("/conhecimento/documentos")
    public List<DocumentoResumo> listar() {
        return conhecimento.listar(numeros.empresaDoNumero(phoneNumberId));
    }

    @DeleteMapping("/conhecimento/documentos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void apagar(@PathVariable UUID id) {
        conhecimento.apagar(numeros.empresaDoNumero(phoneNumberId), id);
    }

    @GetMapping(path = "/atendimento/eventos", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter eventos() {
        return canal.inscrever(numeros.empresaDoNumero(phoneNumberId));
    }

    @GetMapping("/atendimento/chamados")
    public List<ChamadoResumo> chamados() {
        return conversas.chamadosAbertos(numeros.empresaDoNumero(phoneNumberId));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> argumentoInvalido(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", e.getMessage()));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MissingServletRequestPartException.class,
            HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> requisicaoInvalida() {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("erro", "Requisição inválida."));
    }

    @ExceptionHandler(DocumentoInvalidoException.class)
    public ResponseEntity<Map<String, String>> documentoInvalido(DocumentoInvalidoException e) {
        return erro(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(DocumentoNaoEncontradoException.class)
    public ResponseEntity<Map<String, String>> documentoNaoEncontrado(DocumentoNaoEncontradoException e) {
        return erro(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** O {@link MaxUploadSizeExceededException} só chega aqui com {@code spring.servlet.multipart.resolve-lazily}. */
    @ExceptionHandler({ArquivoGrandeDemaisException.class, MaxUploadSizeExceededException.class})
    public ResponseEntity<Map<String, String>> arquivoGrandeDemais() {
        return erro(HttpStatus.CONTENT_TOO_LARGE, new ArquivoGrandeDemaisException().getMessage());
    }

    @ExceptionHandler(TipoArquivoNaoSuportadoException.class)
    public ResponseEntity<Map<String, String>> tipoNaoSuportado(TipoArquivoNaoSuportadoException e) {
        return erro(HttpStatus.UNSUPPORTED_MEDIA_TYPE, e.getMessage());
    }

    @ExceptionHandler(DocumentoNaoLidoException.class)
    public ResponseEntity<Map<String, String>> documentoNaoLido(DocumentoNaoLidoException e) {
        return erro(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }

    @ExceptionHandler({ServicoExternoIndisponivelException.class, FalhaEmbeddingException.class})
    public ResponseEntity<Map<String, String>> servicoIndisponivel(RuntimeException e) {
        log.warn("Serviço externo da base de conhecimento indisponível", e);
        return erro(HttpStatus.SERVICE_UNAVAILABLE, MENSAGEM_SERVICO_INDISPONIVEL);
    }

    private static ResponseEntity<Map<String, String>> erro(HttpStatus status, String mensagem) {
        return ResponseEntity.status(status).body(Map.of("erro", mensagem));
    }
}

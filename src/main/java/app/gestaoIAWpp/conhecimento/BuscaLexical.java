package app.gestaoIAWpp.conhecimento;

import java.util.List;
import java.util.UUID;
import org.springframework.ai.document.Document;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Busca por palavras nos trechos da base de conhecimento (a metade lexical da busca híbrida), sobre a coluna
 * {@code busca_texto} (V5). A pergunta nunca é colada como {@code tsquery}: ela passa pelo parser de texto do
 * Postgres, que tira pontuação, operadores, acento e stopwords e reduz cada palavra ao radical; os termos que sobram
 * viram um OR. Pergunta só com stopwords vira uma consulta vazia, que não casa com nada e não dá erro.
 */
@Component
class BuscaLexical {

    private static final String SQL = """
            WITH q AS (
                SELECT CAST(replace(strip(to_tsvector('public.portugues_sem_acento', ?))::text, ' ', ' | ') AS tsquery)
                    AS consulta
            )
            SELECT t.id::text, t.content, coalesce(t.metadata ->> 'titulo', ''), coalesce(t.metadata ->> 'secao', '')
            FROM trecho_documento t, q
            WHERE t.metadata ->> 'empresaId' = ? AND t.busca_texto @@ q.consulta
            ORDER BY ts_rank_cd(t.busca_texto, q.consulta) DESC, t.id
            LIMIT ?
            """;

    private final JdbcTemplate jdbc;

    BuscaLexical(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Até {@code limite} trechos da empresa que têm algum termo da pergunta, os de maior pontuação primeiro. */
    List<Document> buscar(UUID empresaId, String pergunta, int limite) {
        return jdbc.query(SQL,
                (resultado, linha) -> Document.builder()
                        .id(resultado.getString(1))
                        .text(resultado.getString(2))
                        .metadata("titulo", resultado.getString(3))
                        .metadata("secao", resultado.getString(4))
                        .build(),
                pergunta, empresaId.toString(), limite);
    }
}

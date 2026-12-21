package app.gestaoIAWpp.produto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Lê um inteiro só de um número inteiro do JSON: {@code 20.5} e {@code "20"} dão 400 (corpo ilegível) em vez de o Jackson
 * os converter em 20, que gravaria um estoque diferente do digitado. Nulo continua nulo e o serviço o recusa.
 */
final class InteiroSemCoercao extends ValueDeserializer<Integer> {

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext contexto) {
        if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) {
            return (Integer) contexto.handleUnexpectedToken(Integer.class, parser);
        }
        return parser.getIntValue();
    }
}

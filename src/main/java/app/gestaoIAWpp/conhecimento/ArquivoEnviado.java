package app.gestaoIAWpp.conhecimento;

import java.util.Arrays;

/** O arquivo recebido para preparação; quem o recebe (ex.: o endpoint) o entrega ao serviço como bytes. */
public record ArquivoEnviado(byte[] conteudo) {

    @Override
    public boolean equals(Object outro) {
        return outro instanceof ArquivoEnviado that && Arrays.equals(conteudo, that.conteudo);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(conteudo);
    }

    /** Só o tamanho: o conteúdo pode ter 10 MB e não deve ir para log. */
    @Override
    public String toString() {
        return "ArquivoEnviado[" + conteudo.length + " bytes]";
    }
}

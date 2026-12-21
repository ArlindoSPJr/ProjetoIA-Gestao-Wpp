package app.gestaoIAWpp.ai.tools.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** {@code disponivel} falso: o item saiu de venda, está fora do total e o cliente precisa ser avisado (RN15, RN16). */
public record ItemCarrinhoResponse(UUID varianteId, String nome, BigDecimal precoUnitario, int quantidade,
        BigDecimal subtotal, boolean disponivel) {
}

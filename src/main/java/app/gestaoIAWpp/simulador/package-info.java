/** Módulo simulador: endpoints REST e página da demo do atendimento. */
@ApplicationModule(allowedDependencies = {"empresa", "cliente", "produto", "carrinho", "pedido", "conversa", "conhecimento",
        "ai", "atendimento"})
package app.gestaoIAWpp.simulador;

import org.springframework.modulith.ApplicationModule;

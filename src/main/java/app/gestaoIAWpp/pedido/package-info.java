/** Módulo pedido: pedido completo e formas de entrega e de pagamento por empresa. Depende de carrinho e comum. */
@ApplicationModule(allowedDependencies = {"carrinho", "comum"})
package app.gestaoIAWpp.pedido;

import org.springframework.modulith.ApplicationModule;

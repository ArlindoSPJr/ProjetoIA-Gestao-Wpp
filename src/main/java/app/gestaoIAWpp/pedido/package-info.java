/** Módulo pedido: pedido completo e formas de entrega e de pagamento por empresa. Depende de carrinho, cliente, empresa e comum. */
@ApplicationModule(allowedDependencies = {"carrinho", "cliente", "empresa", "comum"})
package app.gestaoIAWpp.pedido;

import org.springframework.modulith.ApplicationModule;

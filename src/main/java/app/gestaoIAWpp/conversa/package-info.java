/** Módulo conversa: conversa por cliente, mensagens e chamado ao atendente. Depende de pedido e comum. */
@ApplicationModule(allowedDependencies = {"pedido", "comum"})
package app.gestaoIAWpp.conversa;

import org.springframework.modulith.ApplicationModule;

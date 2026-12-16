/** Módulo conversa: conversa por cliente, mensagens e chamado ao atendente. Depende de pedido, cliente, empresa e comum. */
@ApplicationModule(allowedDependencies = {"pedido", "cliente", "empresa", "comum"})
package app.gestaoIAWpp.conversa;

import org.springframework.modulith.ApplicationModule;

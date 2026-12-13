/** Módulo ai: o agente de IA atrás da porta AgenteAtendimento, com suas tools. Depende de produto, carrinho, conhecimento, pedido, conversa e comum. */
@ApplicationModule(allowedDependencies = {"produto", "carrinho", "conhecimento", "pedido", "conversa", "comum"})
package app.gestaoIAWpp.ai;

import org.springframework.modulith.ApplicationModule;

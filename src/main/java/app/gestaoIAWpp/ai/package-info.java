/** Módulo ai: o agente de IA atrás da porta AgenteAtendimento, com suas tools. Depende de produto, carrinho e comum. */
@ApplicationModule(allowedDependencies = {"produto", "carrinho", "comum"})
package app.gestaoIAWpp.ai;

import org.springframework.modulith.ApplicationModule;

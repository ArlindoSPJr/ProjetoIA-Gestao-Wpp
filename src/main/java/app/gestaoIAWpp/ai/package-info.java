/** Módulo ai: o agente de IA atrás da porta AgenteAtendimento, com suas tools. Depende de produto, carrinho, conhecimento e comum. */
@ApplicationModule(allowedDependencies = {"produto", "carrinho", "conhecimento", "comum"})
package app.gestaoIAWpp.ai;

import org.springframework.modulith.ApplicationModule;

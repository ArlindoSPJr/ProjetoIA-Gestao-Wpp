/** Módulo carrinho: carrinho persistido do cliente. Depende de produto, empresa (a empresa atual do painel) e comum. */
@ApplicationModule(allowedDependencies = {"produto", "empresa", "comum"})
package app.gestaoIAWpp.carrinho;

import org.springframework.modulith.ApplicationModule;

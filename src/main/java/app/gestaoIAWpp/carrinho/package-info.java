/** Módulo carrinho: carrinho persistido do cliente. Depende de produto e comum. */
@ApplicationModule(allowedDependencies = {"produto", "comum"})
package app.gestaoIAWpp.carrinho;

import org.springframework.modulith.ApplicationModule;

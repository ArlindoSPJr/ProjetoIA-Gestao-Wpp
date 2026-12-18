/** Módulo produto: catálogo, variantes, estoque e categorias. Depende de comum e de empresa (a empresa atual dos endpoints). */
@ApplicationModule(allowedDependencies = { "comum", "empresa" })
package app.gestaoIAWpp.produto;

import org.springframework.modulith.ApplicationModule;

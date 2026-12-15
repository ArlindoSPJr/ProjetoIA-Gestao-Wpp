# Painel do atendente em React, no mesmo repositório

O painel do atendente é a primeira tela de gestão e vai crescer (pedidos, clientes, produtos). Decidimos fazê-lo em React + TypeScript com Vite, na pasta `frontend/` deste repositório, consumindo a API REST e o SSE do Spring. O backend Java continua sendo o foco do projeto: o front não tem regra de negócio, só mostra o que a API devolve e chama as ações dela.

## Considered Options

- **Página estática servida pelo Spring (HTML + JS puro, como o simulador)**: sem build nem dependência nova, mas não escala para várias telas com componentes compartilhados.
- **Thymeleaf**: renderização no servidor, sem SPA; rejeitado porque o painel depende de atualização em tempo real (SSE) e de componentes reaproveitados entre telas.
- **Repositório separado para o front**: rejeitado para que a spec, os tickets, o PR e o CI de uma feature que mexe na API e na tela fiquem juntos.

## Consequences

- O padrão visual vem dos tokens e componentes do protótipo no Doop: os tokens viram um `tokens.css` de variáveis CSS e cada componente do protótipo vira um componente React com o mesmo nome e as mesmas props, estilizado com CSS Modules. Sem biblioteca de UI e sem Tailwind.
- Dependências npm passam pela mesma validação anti-slopsquatting das do Maven (registro, publisher, versão fixa com `package-lock.json`, `npm audit` limpo), e o CI ganha um job do front (lint, testes com Vitest + Testing Library, cobertura ≥ 80% no código novo, build).
- Em desenvolvimento o Vite faz proxy de `/api` para o Spring; empacotar o build no jar fica para a feature de deploy.

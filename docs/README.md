# Documentação do Praxis Metadata Starter

Este diretório reúne a documentação oficial do `praxis-metadata-starter` para desenvolvedores, arquitetos e assistentes de IA (LLMs).

## Estrutura das Pastas

- [`overview/`](overview/VISAO-GERAL.md) — visão geral funcional e executiva para quem está conhecendo o projeto
- [`guides/`](guides/README.md) — trilha principal passo a passo (do primeiro serviço Spring Boot ao consumo Angular e governança para IA)
- [`concepts/`](concepts/index.md) — conceitos fundamentais em 17 artigos cobrindo os 7 planos da plataforma (`@UISchema`, modelo semântico de recursos, governança/authz Zero-Blueprint, ontologia AI-native, Bulk, inteligência epistêmica)
- [`examples/`](examples/README.md) — exemplos práticos de filtros, integração Spring Boot e estatísticas
- [`spec/`](spec/CONFORMANCE.md) — especificações normativas, JSON Schemas de `x-ui`, campos customizados, determinações reativas e protocolo de operações em lote (Bulk)
- [`technical/`](technical/README.md) — arquitetura interna de auto-configuração, RFCs, checklists de piloto e histórico técnico

## Ponto de Entrada por Objetivo

- **Apresentação Técnica (Arquitetos & Engenheiros):** [Documento-Mestre (26 Slides)](overview/APRESENTACAO-PLATAFORMA-PRAXIS.md) · [Slides HTML Interativos](overview/apresentacao-plataforma-praxis-slides.html)
- **Ecossistema Completo & Inteligência Estatística (7 Planos):** [overview/PRAXIS-PLATFORM-ECOSYSTEM.md](overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- **Índice Estruturado para Crawlers e LLMs (`llms.txt`):** [llms.txt](llms.txt)
- **Blueprint Completo de um Recurso Praxis (20 Pilares e 3 Fases):** [guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md](guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- **Visão geral rápida:** [overview/VISAO-GERAL.md](overview/VISAO-GERAL.md)
- **Arquitetura e fluxo de enriquecimento:** [architecture-overview.md](architecture-overview.md)
- **Responsabilidade de cada pacote Java:** [packages-overview.md](packages-overview.md)
- **Trilha principal de implementação (Pessoas e LLMs):** [guides/README.md](guides/README.md)
- **Conceito de anotações Java para metadata de UI (`@UISchema`):** [concepts/ui-schema.md](concepts/ui-schema.md)
- **Ontologia e determinações no catálogo de domínio:** [guides/DOMAIN-CATALOG-ONTOLOGY.md](guides/DOMAIN-CATALOG-ONTOLOGY.md)
- **Quick View 360° e curadoria executiva:** [guides/QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md](guides/QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- **Core Resource Service e comandos versionados:** [guides/CORE-RESOURCE-SERVICE.md](guides/CORE-RESOURCE-SERVICE.md)
- **Contrato de exportação de coleções:** [guides/COLLECTION-EXPORT.md](guides/COLLECTION-EXPORT.md)
- **Receitas analíticas verificadas e inteligência estatística:** [guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md](guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- **Disponibilidade contextual corporativa:** [guides/ENTERPRISE-AVAILABILITY-ADOPTION.md](guides/ENTERPRISE-AVAILABILITY-ADOPTION.md)
- **Motor declarativo de operações em lote e ponte de regras:** [guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md](guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md) · [guides/GOVERNED-RULE-BRIDGE.md](guides/GOVERNED-RULE-BRIDGE.md)
- **Campos customizados por tenant e fatos de domínio:** [spec/custom-fields-and-resource-facts.md](spec/custom-fields-and-resource-facts.md)
- **Especificação do SDK Bulk e Lifecycle Governado:** [technical/BULK-AND-RELEASE-CANDIDATES-STATUS.md](technical/BULK-AND-RELEASE-CANDIDATES-STATUS.md), [armazenamento](spec/BULK-PROPOSAL-STORAGE.md), [lifecycle](spec/BULK-OPERATION-LIFECYCLE.md) e [execução durável](spec/BULK-DURABLE-EXECUTION.md)
- **Prova operacional dos guias:** [guides/ai-proof/README.md](guides/ai-proof/README.md)
- **Exemplos complementares:** [examples/README.md](examples/README.md)
- **Referência técnica pública complementar:** [GitHub Pages / Javadoc](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/)

## Hierarquia Canônica da Documentação

1. [`README.md` (raiz)](../README.md) e [`architecture-overview.md`](architecture-overview.md) apresentam a proposta de valor e as fronteiras da plataforma.
2. [`guides/`](guides/README.md) define a trilha principal de implementação passo a passo.
3. [`spec/CONFORMANCE.md`](spec/CONFORMANCE.md) valida a conformidade técnica dos contratos gerados.
4. [`technical/`](technical/README.md) e `apidocs/` oferecem suporte de engenharia aprofundado.

## Critério de Qualidade

Esta documentação permanece estritamente aderente ao:
- código canônico do `praxis-metadata-starter`
- contrato consumido pelo runtime Angular oficial (`@praxisui/*`) e pelo Praxis Cockpit
- protocolo de prova publicado em [`docs/guides/ai-proof/`](guides/ai-proof/README.md)

# Guias de Implementação

Esta pasta reúne os guias operacionais do `praxis-metadata-starter` para uso por pessoas e por LLMs.

## Trilha principal para LLM

Use os guias nesta ordem:

0. [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares e 3 Fases)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
1. [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
2. [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
3. [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
4. [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
5. [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
6. [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
7. [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
8. [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
9. [Guia 03 — Frontend: Runtime Angular de Recursos Completo](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)
10. [Checklist de Validação](CHECKLIST-VALIDACAO-IA.md)

Essa trilha foi organizada para que o desenvolvedor ou a LLM consiga percorrer todos os passos de forma autocontida.

Para prova operacional repetível em H2 ou Angular, consulte [Prova Operacional dos Guias](ai-proof/README.md).

## Quando usar cada guia

### Guia 00

Consulte o blueprint de referência dos 20 pilares canônicos divididos em três fases verticais de profundidade.

### Guia 01

Use para criar uma nova aplicação Spring Boot mínima e correta sobre o starter.

### Guia 02

Use para implementar um recurso metadata-driven no baseline canônico atual, com modelo *resource-oriented*, DTOs separados e semântica completa de contrato.

### Guia 04

Use para decidir quando a modelagem permanece em `resource`, quando deve receber `@UiSurface`, quando vira `@WorkflowAction` e quando o cliente consome `capabilities`.

### Guia 05

Mostra visualmente como `@ResourceIntent`, `@UiSurface`, `@WorkflowAction` e `capabilities` ampliam o contrato de um recurso sobre endpoints reais.

### Guia 06

Use quando a tarefa for preencher ou revisar textos públicos de annotations, como `@Operation`, `@ResourceIntent`, `@UiSurface`, `@WorkflowAction`, `@Schema`, `@UISchema`, `@UiAnalytics`, tags e descrições consumidas por OpenAPI, `/schemas/catalog`, `/schemas/domain`, capabilities, RAG e assistentes.

### Guia 07

Use ao evoluir um controller do bootstrap minimalista para produção: define quais endpoints herdados sobrescrever (matriz em 3 níveis), traz templates compiláveis com `@Operation`, `@UiSurface`, `@UiAnalytics`, `@BulkResourceOperation` e `legalPurpose`/`legalBasisRef`, e previne armadilhas de Spring MVC e Springdoc.

### Guia 08

Use quando o formulário precisar preencher campos automaticamente a partir de entradas do usuário (como consulta de CEP, fórmulas salariais, prévias somente leitura ou derivações encadeadas em DAG) usando `@ReactiveDetermination` ou `ReactiveDeterminationDefinitionProvider` com execução automática no Angular.

### Enterprise Availability Adoption

Use quando um recurso precisar de disponibilidade contextual corporativa em operações canônicas, actions ou surfaces, conectando `ResourceOperationAvailabilityProvider`, `ActionAvailabilityRule`, `SurfaceAvailabilityRule` e `ResourceStateSnapshotProvider`.

### Guia 03

Use após o backend publicar o contrato metadata-driven para gerar e integrar o host Angular canônico (`@praxisui/*`).

### Checklist

Use após a implementação para validar build, endpoints, schemas, exportação e consumo ponta a ponta.

## Guias complementares

- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Options e Option-Sources](OPTIONS-ENDPOINT.md)
- [Implementando OptionSourceProvider externo](OPTION-SOURCE-PROVIDER-SPI.md)
- [Exportação de Coleções](COLLECTION-EXPORT.md)
- [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Views / Somente Leitura](READ-ONLY-VIEWS.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Erros e Respostas](ERROS-E-RESPOSTAS.md)
- [Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- [Semantic Metadata Authoring](SEMANTIC-METADATA-AUTHORING.md)
- [Annotations Tipadas de Metadados `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Quick View 360° e Curadoria Executiva Inteligente](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [Core Resource Service](CORE-RESOURCE-SERVICE.md)
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md)
- [Admissão de Mutações de Recurso](RESOURCE-MUTATION-ADMISSION.md)
- [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Ponte de Regras Governadas (`decisionKind = BUSINESS`)](GOVERNED-RULE-BRIDGE.md)
- [Ontologia e Catálogo Semântico de Domínio](DOMAIN-CATALOG-ONTOLOGY.md)
- [Guia 03 — Adoção do Consumidor Piloto](GUIA-03-ADOCAO-CONSUMIDOR-PILOTO.md)
- [Prova Operacional dos Guias de IA](ai-proof/README.md)

## Papel desta pasta

- [Conceitos Fundamentais da Plataforma Praxis](../concepts/index.md) reúne os 17 artigos conceituais que fundamentam o modelo semântico da plataforma.
- [Ecossistema Praxis Platform e Inteligência Estatística](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md) apresenta os sete planos da plataforma e a extensão poliglota `praxis.intelligence/v1`.
- [`docs/README.md`](../README.md) é o hub geral da documentação.

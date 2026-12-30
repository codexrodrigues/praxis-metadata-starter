# Guides

Esta é a trilha principal de leitura para uma pessoa ou uma LLM que queira implementar e operar recursos na **Praxis Platform** — uma **plataforma semanticamente orientada para aplicações corporativas AI-native**, em que recursos, regras, ações, dados e políticas são descritos uma vez e podem ser operados por **interfaces tradicionais, interfaces generativas, agentes de IA e integrações** (construindo aplicações legíveis e operáveis por IA por definição).

## Ordem recomendada

```mermaid
flowchart LR
    G0["Guia 00: Blueprint (20 Pilares)"] --> G1["Guia 01: App Nova"]
    G1 --> G2["Guia 02: Recurso Semântico + ETag"]
    G2 --> G4["Guia 04–05: Surfaces, Actions e Capabilities"]
    G4 --> G6["Guia 06–07: Textos IA e Sobrescritas"]
    G6 --> G8["Guia 08: Determinações Reativas"]
    G8 --> AV["Enterprise Availability"]
    AV --> G3["Guia 03: Frontend Angular"]
    G3 --> CHK["Checklist de Validação IA"]
```

0. [Guia 00 - Blueprint Completo de um Recurso Praxis (20 Pilares e 3 Fases)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
1. [Guia 01 - Backend - Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
2. [Guia 02 - Backend - Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
3. [Guia 04 - Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
4. [Guia 05 - Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
5. [Guia 06 - Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
6. [Guia 07 - Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
7. [Guia 08 - Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
8. [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
9. [Guia 03 - Frontend - Runtime Angular de Recursos Completo](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)
10. [Checklist de Validação](CHECKLIST-VALIDACAO-IA.md)

## Guias de adequação específica

- [Guia 03 - Adoção do Consumidor Piloto](GUIA-03-ADOCAO-CONSUMIDOR-PILOTO.md)

## Nota de leitura

O nome do arquivo `GUIA-02-AI-BACKEND-CRUD-METADATA` permanece estável para links publicados, mas o guia já descreve o baseline canônico atual, *resource-oriented*, com DTOs separados e discovery semântico.

## Apoio por tema

### Fundamentos e Arquitetura

- [Conceitos Fundamentais da Plataforma Praxis](../concepts/index.md)
- [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)

### Contratos, Metadados `x-ui`, Erros e Governança

- [Erros e Respostas](ERROS-E-RESPOSTAS.md)
- [Annotations Tipadas de Metadados `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Semantic Metadata Authoring](SEMANTIC-METADATA-AUTHORING.md)
- [Ontologia e Catálogo Semântico de Domínio](DOMAIN-CATALOG-ONTOLOGY.md)
- [Ponte de Regras Governadas (`decisionKind = BUSINESS`)](GOVERNED-RULE-BRIDGE.md)
- [Admissão de Mutações de Recurso](RESOURCE-MUTATION-ADMISSION.md)

### Consultas, Filtros, Lookups e Analytics

- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md)
- [Options e Option-Sources](OPTIONS-ENDPOINT.md)
- [Implementando OptionSourceProvider externo](OPTION-SOURCE-PROVIDER-SPI.md)
- [Views Somente Leitura](READ-ONLY-VIEWS.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)

### Experiências, Serviços e Operações Avançadas

- [Core Resource Service](CORE-RESOURCE-SERVICE.md)
- [Quick View 360° e Curadoria Executiva Inteligente](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Exportação de Coleções](COLLECTION-EXPORT.md)

## Registros de validação

- [Prova operacional dos guias](ai-proof/index.md)

## Padrões abertos adotados nos guias

- **Contratos e Schemas:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 6901 — JSON Pointer](https://datatracker.ietf.org/doc/html/rfc6901)
- **HTTP, Erros, Caching e Concorrência:** [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching](https://datatracker.ietf.org/doc/html/rfc9111) · [RFC 9457 — Problem Details for HTTP APIs](https://datatracker.ietf.org/doc/html/rfc9457) · [RFC 6585 — `428 Precondition Required`](https://datatracker.ietf.org/doc/html/rfc6585#section-3) · [RFC 5789 — `PATCH`](https://datatracker.ietf.org/doc/html/rfc5789) · [IETF Draft — `Idempotency-Key`](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)
- **Java, Regras, Segurança e IA:** [Jakarta Persistence](https://jakarta.ee/specifications/persistence/) · [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/) · [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html) · [JSON Logic](https://jsonlogic.com/) · [W3C SHACL](https://www.w3.org/TR/shacl/) · [W3C Trace Context](https://www.w3.org/TR/trace-context/) · [Model Context Protocol (MCP)](https://modelcontextprotocol.io/) · [OWASP API Security Top 10](https://owasp.org/API-Security/)

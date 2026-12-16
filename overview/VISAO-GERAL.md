# Visão Geral — Praxis Metadata Starter

A **Praxis** é uma **plataforma semanticamente orientada para aplicações corporativas *AI-native***, em que **recursos, regras, ações, dados e políticas são descritos uma única vez** e podem ser operados por **interfaces tradicionais, interfaces generativas, agentes e integrações** — construindo aplicações que, por definição, já nascem legíveis e operáveis por IA em vez de acoplar IA ao lado de código opaco.

Dentro dessa arquitetura, o `praxis-metadata-starter` publica o contrato canônico de recursos, esquemas, superfícies, ações, capacidades e governança de domínio do backend Praxis para aplicações Spring Boot (Java 21, Spring Boot 3.5 e Springdoc OpenAPI 3.0).

O contrato combina cinco pilares (**`resource` + `surface` + `action` + `capability` + `HATEOAS`**) e entrega:

- **OpenAPI enriquecido com `x-ui` e `x-domain-governance`** resolvido por grupo e path (incluindo família de annotations tipadas `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `DateRangeShortcutProvider`, `DateGranularity` e `NumericFormat.YEAR`/`FRACTION`)
- **`/schemas/filtered`** como contrato estrutural canônico consumido pelo runtime de UI (incluindo `@FormLayout`, `@CalculationMemory`, `@ReactiveDetermination`, `@CustomFields`, `FilteredSchemaAuthorizationEnricher` e validação contra `x-ui-field.schema.json` via `XUiFieldSchemaRegistry`)
- **`/schemas/catalog`** como superfície documental, de exemplos e discovery
- **`/schemas/domain`** como catálogo semântico *AI-operable* (`praxis.domain-catalog/v0.2` com ontologia de conceitos, `@ResourceFact`, determinações, regras, governança e `optionSources`)
- **`/schemas/surfaces` e `/schemas/actions`** como discovery semântico de experiências (`@UiSurface`) e comandos explícitos de negócio (`@WorkflowAction`)
- **`GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`** como snapshot contextual agregado (incluindo `operations`, `surfaces`, `actions`, `stats.fields` e `export`)
- **`POST /{resource}/stats/*` e `GET /{resource}/stats/recipes`** para agregações analíticas, receitas verificadas (`@VerifiedAnalyticalRecipe`) e inteligência estatística opt-in *fail-closed*
- **Operações em lote governadas (Bulk SDK)** nos modos `UNIFORM_UPDATE`, `PER_ITEM_UPDATE` e `DOMAIN_COMMAND` (com `BulkAuthorizationGuard` e preview governado não persistente)
- **`POST /{resource}/export`** como operação canônica de exportação de coleções (CSV, JSON, XLSX e modo assíncrono)
- **`GET /praxis/cockpit`** como cockpit visual automático empacotado pelo próprio starter
- **`RestApiResponse`** com suporte efetivo a Spring HATEOAS (`_links`), projeção top-level **`_fieldAccess`**, ordenação *fail-closed* (`ResourceSortRegistry`) e validadores estáticos de build (`SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics`, `FilterableIndexAdvisor`)

## Problema que resolvemos

- Duplicação constante de regras, tipos, máscaras, validações e filtros entre backend e frontend
- Contratos rígidos que exigem retrabalho manual na UI a cada evolução do modelo
- Descoberta pobre do que o recurso suporta estruturalmente vs. o que está permitido *agora* para o usuário ou registro
- Dificuldade para agentes de IA compreenderem o domínio e operarem APIs corporativas com segurança sem ler código-fonte

## Abordagem

- **Self-describing APIs**: o backend publica o contrato estrutural com extensões `x-ui` e validações sincronizadas
- **Resource-oriented backend**: o recurso define payload e schema canônicos com DTOs separados (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`)
- **Semantic discovery**: `surfaces`, `actions`, `domain` e `capabilities` ficam explícitos e auditáveis
- **Schema-driven UI & AI grounding**: o runtime Angular (`@praxisui/*`), o Praxis Cockpit e agentes de IA consomem os contratos publicados sem DSL paralelo

## Como funciona na prática

1. O backend modela DTOs separados com `@Schema`, `@UISchema`, `@Filterable`, `@DomainGovernance` e Bean Validation.
2. O controller expõe o recurso canônico com `@ApiResource(value = ..., resourceKey = ...)` e `@ApiGroup`.
3. O starter enriquece o OpenAPI e publica `/schemas/filtered`, `/schemas/catalog` e `/schemas/domain`.
4. O runtime Angular consome `/schemas/filtered` (com `ETag` e `X-Schema-Hash`) e `/{resource}/capabilities` para renderizar tabelas, filtros, formulários, gráficos e ações.
5. Desenvolvedores e agentes inspecionam tudo visualmente em `/praxis/cockpit`.

## Passos rápidos

0. Consulte o [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares e 3 Fases)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md).
1. Siga o [Guia 01 — Aplicação Nova](../guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.md).
2. Modele o primeiro recurso seguindo o [Guia 02 — Recurso Semântico Metadata-Driven](../guides/GUIA-02-AI-BACKEND-CRUD-METADATA.md).
3. Valide `/schemas/filtered`, `/schemas/catalog`, `/schemas/domain`, `/schemas/surfaces`, `/schemas/actions`, `/{resource}/capabilities` e `/praxis/cockpit`.
4. Integre o frontend Angular oficial seguindo o [Guia 03 — Runtime Angular de Recursos Completo](../guides/GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md).

## Leitura recomendada

- [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Hub de Conceitos Fundamentais da Plataforma (17 Artigos)](../concepts/index.md)
- [Guia Prático de Annotations Tipadas `x-ui`](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Visão Arquitetural](../architecture-overview.md)
- [Mapa de Pacotes Java](../packages-overview.md)
- [Hub dos Guias](../guides/README.md)
- [Ontologia e Catálogo Semântico de Domínio](../guides/DOMAIN-CATALOG-ONTOLOGY.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](../guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](../guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](../guides/GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)

# Checklist de Validação — Código Gerado por IA

Use este checklist após um agente de IA (ou desenvolvedor) gerar uma aplicação nova ([Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)), um recurso metadata-driven no baseline atual ([Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md)) ou um host Angular ([Guia 03](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)).

## Como usar este checklist

| Camada validada | Seção |
| --- | --- |
| Compilação e boot local (backend e frontend) | [1. Build e execução](#1-build-e-execução) |
| OpenAPI, grupos e Swagger UI | [2. OpenAPI e grupos](#2-openapi-e-grupos) |
| Endpoints de recurso, discovery e capabilities | [3. Operações de recurso e discovery](#3-operações-de-recurso-e-discovery) |
| `@OptionLabel`, `option-sources` e relacionamentos | [4. Options, option-sources e relacionamentos](#4-options-option-sources-e-relacionamentos) |
| Filtros `@Filterable`, ordenação *fail-closed* e paginação | [5. Filtros, ordenação e paginação](#5-filtros-ordenação-e-paginação) |
| Endpoints analíticos `/stats/*` | [6. Estatísticas analíticas (`/stats/*`)](#6-estatísticas-analíticas-stats) |
| `/schemas/filtered`, `x-ui`, governança e gates JUnit | [7. Schemas, `x-ui` e governança semântica](#7-schemas-x-ui-e-governança-semântica) |
| DTOs separados, `ResourceMapper` e concorrência otimista | [8. DTOs, mapeamentos e service](#8-dtos-mapeamentos-e-service) |
| `ApiPaths`, SpringDoc e organização de pacotes | [9. Infraestrutura e organização](#9-infraestrutura-e-organização) |
| Integração com `@praxisui/*` | [10. Frontend Angular](#10-frontend-angular) |
| Exportação governada (`POST /{resource}/export`) | [11. Exportação de coleções](#11-exportação-de-coleções) |

---

## 1. Build e execução

- [ ] `mvn clean package` executa sem erros no backend (e a suíte focal de contrato/governance passa).
- [ ] A aplicação Spring Boot sobe na porta esperada sem falhas de auto-configuração.
- [ ] `npm run build` executa sem erros no frontend, quando aplicável.
- [ ] O host Angular sobe sem erros de bootstrap ou console inesperado, quando aplicável.

## 2. OpenAPI e grupos

- [ ] `GET /v3/api-docs` responde `200 OK` com a especificação válida.
- [ ] Os grupos OpenAPI esperados existem (`@ApiGroup`).
- [ ] O Swagger UI (e `/praxis/cockpit`, quando habilitado) responde normalmente.

## 3. Operações de recurso e discovery

- [ ] Leitura e pesquisa: `GET /{resource}/{id}`, `GET /{resource}/all`, `GET /{resource}/by-ids`, `POST /{resource}/filter`, `POST /{resource}/filter/cursor` e `POST /{resource}/locate`.
- [ ] Escrita: `POST /{resource}`, `PUT /{resource}/{id}`, `DELETE /{resource}/{id}` e `DELETE /{resource}/batch` — ou rotas de escrita ausentes/rejeitadas (`404`/`405`) quando o controller herda de `AbstractReadOnlyResourceController` (ou das bases parciais `AbstractCreateUpdateResourceController`, `AbstractCreateResourceController` e `AbstractUnitDeleteResourceController`).
- [ ] `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` respondem com snapshot agregado coerente com o estado do recurso e do usuário.
- [ ] `GET /schemas/catalog`, `GET /schemas/domain` (usando `?strict=true` para resolução *fail-closed* de grupo e schema canônico; consumidores que exigem governança explícita filtram por `source` ou usam `SemanticMetadataReviewer.reviewStrictGovernance(...)`), `GET /schemas/surfaces` e `GET /schemas/actions` incluem o recurso (publicando `legalPurpose` e `legalBasisRef` quando aplicável).

## 4. Options, option-sources e relacionamentos

- [ ] A entidade declara `@OptionLabel` e `@DefaultSortColumn` (quando aplicável).
- [ ] `POST /{resource}/options/filter` retorna `Page<OptionDTO>` e `GET /{resource}/options/by-ids` reidrata rótulos preservando a ordem solicitada.
- [ ] Fontes derivadas e *entity lookups* corporativos estão registrados no `OptionSourceRegistry` (`OptionSourceDescriptor`), publicando `x-ui.optionSource` (`filterEndpoint`, `byIdsEndpoint`, `selectedReloadPolicy`, `invalidSortPolicy`) e respondendo em `/{resource}/option-sources/{sourceKey}/options/filter` e `.../by-ids` (campos legados com `endpoint=".../options/filter"` mantêm `valueField="id"` e `displayField="label"` apenas por compatibilidade).
- [ ] No `ResponseDTO`, relacionamentos expõem o par `...Id` (`@ResourceReference` + `tableHidden = true`) e `...Nome` (visível na tabela).

## 5. Filtros, ordenação e paginação

- [ ] `FilterDTO` implementa `GenericFilterDTO` e declara `@Filterable` com matriz rica de operadores (`LIKE`, `EQUAL`, `IN`, `BETWEEN`, `IN_LAST_DAYS`, etc., conforme o domínio).
- [ ] Campos com sufixo ou relacionamento declaram `relation = "..."` explícito (ex.: `statusIn` → `relation = "status"`, `departamentoId` → `relation = "departamento.id"`).
- [ ] `/filter` e `/filter/cursor` respeitam `ResourceSortRegistry` (*fail-closed*, incluindo ordenação via `LEFT JOIN` e rejeição `400 INVALID_SORT_FIELD` para propriedades não ordenáveis) e limites de paginação.
- [ ] `/locate` responde de forma coerente com a ordenação ativa.

## 6. Estatísticas analíticas (`/stats/*`)

- [ ] O serviço declara `StatsFieldRegistry` e sobrescreve `getStatsSupportConfig()` retornando `StatsSupportConfig.builder().groupBy(StatsSupportMode.AUTO).timeSeries(StatsSupportMode.AUTO).distribution(StatsSupportMode.AUTO).comparison(StatsSupportMode.AUTO).build()` (ou `StatsSupportConfig.builder().build()`, pois os 4 eixos descritivos já iniciam em `AUTO`, enquanto inteligência estatística inicia em `DISABLED`).
- [ ] `POST /{resource}/stats/group-by`, `/stats/timeseries`, `/stats/distribution` e `/stats/comparison` respondem `200 OK` com `RestApiResponse`.
- [ ] `GET /{resource}/capabilities` e `GET /{resource}/stats/capabilities` anunciam suporte coerente a `stats`.

## 7. Schemas, `x-ui` e governança semântica

- [ ] `GET /schemas/filtered?path=...` (ou `?resourcePath=...`) responde com `x-ui` completo para request e response.
- [ ] Headers `ETag`, `X-Schema-Hash` e `X-Praxis-Schema-Publication` estão presentes (`If-None-Match` retorna `304 Not Modified` quando o schema não mudou).
- [ ] `x-ui.resource.idField` está resolvido corretamente (`@ResourceIdentity` no `ResponseDTO` — e idêntico no `@ApiResource` quando repetido — com 2 a 3 `metadataFields`, e `@QuickFilter` no controller usando `criteria = @FilterCriterion(...)` sem `filter` legado).
- [ ] Em schemas de request com campos relacionais `...Id`, o `idField` do recurso não é sequestrado pelo identificador de uma FK.
- [ ] Todos os campos dos DTOs possuem a tríade completa: `@Schema(description = ...)` de negócio em PT-BR; `@UISchema` (`label` ≤ 36 caracteres sem ponto final, `UISchemaPreset`, `FieldControlType`, `group`, `order`, `icon` em `snake_case` minúsculo, `NumericFormat`, `optionItems = {@UiOption(...)}` ou `optionEnum` em opções fechadas); annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`); e `@DomainGovernance` (`preset = DomainGovernancePreset.*`, `exportable`, `@AiUsagePolicy`, enforcement runtime em `_fieldAccess` via `ResourceGovernanceInterceptor`) + `@DomainLineage` (quando projetado da entidade, sem enfraquecer a governança da origem — validado pelas regras `lineage-governance-weakened` e `restricted-field-in-analytics-or-option-source` do `SemanticMetadataReviewer`).
- [ ] `@ResourceFact` declara contrato explícito de autoridade (`authority`, `evaluationPhase`, `missingValuePolicy`, `scope`, omitindo `resourceKey` redundante em controllers `@ApiResource` e no seu `<R>` `ResponseDTO`), validado por `SemanticMetadataReviewer.reviewResourceFacts(...)`, e `@DeterminationOutput("campo")` é usado quando `response` e `field` coincidem.
- [ ] Os gates JUnit do host passam sem violações: `SemanticMetadataReviewer` (`review`, `reviewResourceController`, `reviewSortContract`, `reviewOptionSourceRegistry`, `reviewStrictGovernance`, `reviewResourceFacts`), `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry.findUnknownTopLevelKeys(...)`, `OptionSourcePublicationDiagnostics` e `FilterableIndexAdvisor`.

## 8. DTOs, mapeamentos e service

- [ ] 4 DTOs separados por recurso mutável (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`); recursos *read-only* omitem `CreateDTO` e `UpdateDTO`.
- [ ] `CorporateMapperConfig` (`componentModel = "spring"`, `unmappedTargetPolicy = ReportingPolicy.ERROR`) é aplicado nos mappers MapStruct que implementam `ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`.
- [ ] `applyUpdate(E entity, UpdateDTO dto)` recebe `entity` (com `@MappingTarget` no MapStruct) no 1º parâmetro e `dto` no 2º, sem nunca sobrescrever `id` nem chaves técnicas da rota.
- [ ] Recursos com `@Version` implementam `VersionedCreateUpdateResourceService` + `getEntityResourceVersion(entity)`, herdando `update(id, dto, precondition)` de `AbstractBaseResourceService` (em vez de reescrever manualmente) e exigindo `If-Match` no `PUT /{id}`.

## 9. Infraestrutura e organização

- [ ] `ApiPaths` centraliza os caminhos e chaves de fonte reutilizados do host.
- [ ] As propriedades do SpringDoc estão ativas e alinhadas aos grupos OpenAPI.
- [ ] `app.openapi.internal-base-url` está configurado quando o ambiente exigir resolução interna de OpenAPI fora de `RequestContextHolder`.
- [ ] Os pacotes seguem a organização por módulo de domínio (`dto`, `dto/filter`, `mapper`, `repository`, `service`, `controller`).

## 10. Frontend Angular

- [ ] Existe uma rota com `praxis-crud` para gerenciamento completo do recurso (sem serviços HTTP manuais nem colunas hardcoded).
- [ ] `resource.path` está alinhado ao `API_URL` configurado (sem duplicar o prefixo `/api`) e `idField` corresponde ao identificador do recurso.
- [ ] `praxis-dynamic-form` usa `layoutPolicy.source = 'schema'` (com preset `groupedCommand` ou `compactPresentation` conforme o modo) sem `FormConfig.sections` manuais redundantes.
- [ ] O recurso remoto carrega schema filtrado e renderiza tabela/filtros/formulário sem ajuste local de contrato.
- [ ] `POST /api/.../filter?page=0&size=10` responde `200 OK` no mesmo origin configurado pelo host.

## 11. Exportação de coleções

- [ ] `GET /{resource}/capabilities` anuncia `export` somente quando o serviço suporta exportação.
- [ ] Metadados de `export` publicam formatos, escopos, limites e suporte assíncrono coerentes com o recurso.
- [ ] `POST /{resource}/export` respeita filtros, seleção, página atual e allowlist de campos exportáveis.
- [ ] O limite efetivo do servidor é aplicado mesmo quando o cliente solicita `maxRows` maior.
- [ ] Resultado truncado publica os headers `X-Export-Truncated`, `X-Export-Max-Rows`, `X-Export-Candidate-Row-Count` e `X-Export-Warnings`.
- [ ] Solicitar qualquer campo não suportado/não exportável retorna `400 Bad Request` (*fail-closed*).
- [ ] Exportações CSV e Excel protegem valores contra *formula injection*.

## Referências públicas

- Guias principais: [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md), [Guia 01 — Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md), [Guia 02 — Recurso Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md), [Guia 03 — Frontend Angular](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md), [Guia 04 — Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md).
- Conceitos fundamentais: [Hub de Conceitos Fundamentais](../concepts/index.md).
- Options e fontes derivadas: [Options e Option-Sources](OPTIONS-ENDPOINT.md).
- Views / somente leitura: [Recursos Somente Leitura](READ-ONLY-VIEWS.md).
- Exportação de coleções: [Exportação de Coleções](COLLECTION-EXPORT.md).
- Repositório Git do runtime Angular: https://github.com/codexrodrigues/praxis-ui-angular
- Pacotes npm relevantes: `@praxisui/core`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/crud`, `@praxisui/list`.

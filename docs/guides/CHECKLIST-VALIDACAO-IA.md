# Checklist de Validação — Código Gerado por IA

Use este checklist após um agente de IA (ou desenvolvedor) gerar uma aplicação nova ([Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)), um recurso metadata-driven no baseline atual ([Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md)), evoluir o contrato semântico ([Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)) ou integrar um host Angular ([Guia 03](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)).

**Por que compilar e passar `mvn test` não basta?** Em arquiteturas *metadata-driven* baseadas em **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)** e **[JSON Schema](https://json-schema.org/)**, um recurso pode compilar perfeitamente e ainda assim degradar a UI, o Cockpit ou agentes de IA por omissões silenciosas em `x-ui`, ausência de `If-Match`, ordenação não *fail-closed* ou governança enfraquecida (veja [Verificação de Contrato Semântico](../concepts/semantic-contract-verification.md)). Este checklist fecha a validação ponta a ponta em quatro estágios:

```mermaid
flowchart LR
    E1["Estágio 1: Build e Boot (Seções 1–2)"] --> E2["Estágio 2: Discovery, Options, Filtros e Stats (Seções 3–6)"]
    E2 --> E3["Estágio 3: Schemas x-ui, Gates JUnit, Concorrência e Export (Seções 7–9, 11)"]
    E3 --> E4["Estágio 4: Runtime Angular @praxisui/* (Seção 10)"]
```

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
- [ ] Headers `ETag`, `X-Schema-Hash`, `X-Praxis-Schema-Publication`, `Access-Control-Expose-Headers: ETag,X-Schema-Hash,X-Praxis-Schema-Publication` e `Cache-Control: max-age=0, must-revalidate` (`public` ou `private` com `Vary` quando houver enrichers dinâmicos por tenant/principal/data — [RFC 9111](https://datatracker.ietf.org/doc/html/rfc9111)) estão presentes (`If-None-Match` retorna `304 Not Modified` conforme [RFC 9110 §15.4.5](https://datatracker.ietf.org/doc/html/rfc9110#section-15.4.5)).
- [ ] `x-ui.resource.idField` está resolvido corretamente (`@ResourceIdentity` no `ResponseDTO` — e idêntico no `@ApiResource` quando repetido — com 2 a 3 `metadataFields`, e `@QuickFilter` no controller usando `criteria = @FilterCriterion(...)` sem `filter` legado).
- [ ] Em schemas de request com campos relacionais `...Id`, o `idField` do recurso não é sequestrado pelo identificador de uma FK.
- [ ] Todos os campos dos DTOs possuem a tríade completa: `@Schema(description = ...)` de negócio em PT-BR; `@UISchema` (`label` ≤ 36 caracteres sem ponto final, `UISchemaPreset`, `FieldControlType`, `group`, `order`, `icon` em `snake_case` minúsculo, `NumericFormat`, `optionItems = {@UiOption(...)}` ou `optionEnum` em opções fechadas); annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`); e `@DomainGovernance` (`preset = DomainGovernancePreset.*`, `exportable`, `@AiUsagePolicy`, enforcement runtime em `_fieldAccess` via `ResourceGovernanceInterceptor`) + `@DomainLineage` (quando projetado da entidade, sem enfraquecer a governança da origem — validado pelas regras `lineage-governance-weakened` e `restricted-field-in-analytics-or-option-source` do `SemanticMetadataReviewer`).
- [ ] `@ResourceFact` declara contrato explícito de autoridade (`authority`, `evaluationPhase`, `missingValuePolicy`, `scope`, omitindo `resourceKey` redundante em controllers `@ApiResource` e no seu `<R>` `ResponseDTO`), validado por `SemanticMetadataReviewer.reviewResourceFacts(...)`.
- [ ] Quando houver determinações reativas ([Guia 08](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)): `x-ui.reactiveDeterminations` é publicado em `/schemas/filtered?...&schemaType=request` com JSON Pointers ([RFC 6901](https://datatracker.ietf.org/doc/html/rfc6901)) válidos, `@DeterminationOutput("campo")` é usado quando `response` e `field` coincidem, o serviço avaliador executa com `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`, e outputs persistidos `@NotNull` **não** combinam `@UISchema(readOnly = true)`.
- [ ] Os gates JUnit do host passam sem violações: `SemanticMetadataReviewer` (`review`, `reviewResourceController`, `reviewSortContract`, `reviewOptionSourceRegistry`, `reviewStrictGovernance`, `reviewResourceFacts`), `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry.findUnknownTopLevelKeys(...)`, `OptionSourcePublicationDiagnostics` e `FilterableIndexAdvisor`.

## 8. DTOs, mapeamentos e service

- [ ] 4 DTOs separados por recurso mutável (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`); recursos *read-only* omitem `CreateDTO` e `UpdateDTO`.
- [ ] `CorporateMapperConfig` (`componentModel = "spring"`, `unmappedTargetPolicy = ReportingPolicy.ERROR`) é aplicado nos mappers MapStruct que implementam `ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`.
- [ ] `applyUpdate(E entity, UpdateDTO dto)` recebe `entity` (com `@MappingTarget` no MapStruct) no 1º parâmetro e `dto` no 2º, sem nunca sobrescrever `id` nem chaves técnicas da rota.
- [ ] Recursos com `@Version` ([Jakarta Persistence](https://jakarta.ee/specifications/persistence/)) implementam `VersionedCreateUpdateResourceService` + `getEntityResourceVersion(entity)`, herdando `update(id, dto, precondition)` de `AbstractBaseResourceService` (em vez de reescrever manualmente): `PUT /{id}` sem `If-Match` retorna `428 Precondition Required` ([RFC 6585 §3](https://datatracker.ietf.org/doc/html/rfc6585#section-3)), `If-Match` obsoleto retorna `412 Precondition Failed` ([RFC 9110 §15.5.13](https://datatracker.ietf.org/doc/html/rfc9110#section-15.5.13)) e `200 OK` devolve novo `ETag` forte com `Cache-Control: no-transform` ([RFC 9111 §5.2.2.6](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6)).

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
- [ ] Solicitar `maxRows` menor que `1` ou acima do teto `maxExportRows(format)` do servidor é rejeitado *fail-closed* com `400 Bad Request` (sem *clamping* silencioso); quando `maxRows` é omitido ou válido e há mais linhas candidatas do que o limite efetivo (em `CURRENT_PAGE`, apenas quando `pagination.pageSize > windowSize`), o resultado é truncado com segurança.
- [ ] Em respostas `200 OK` inline truncadas do fluxo padrão com os 3 engines nativos, o controller publica `X-Export-Row-Count`, `X-Export-Truncated`, `X-Export-Max-Rows` e `X-Export-Warnings` (em engines customizados ou overrides, `X-Export-Row-Count`, `X-Export-Truncated` e `X-Export-Max-Rows` dependem de `rowCount` e `metadata` retornados no resultado; `X-Export-Candidate-Row-Count` é publicado apenas quando `candidateRows` está em `metadata`); em respostas JSON (`200 OK` link pronto ou `202 Accepted` *deferred*), esses dados vão no corpo JSON.
- [ ] Solicitar qualquer campo não suportado/não exportável retorna `400 Bad Request` (*fail-closed*).
- [ ] Exportações CSV e Excel protegem valores contra *formula injection*.

## Referências públicas

### Documentação Interna da Praxis Platform

- Guias principais: [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md), [Guia 01 — Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md), [Guia 02 — Recurso Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md), [Guia 03 — Frontend Angular](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md), [Guia 03 — Adoção do Consumidor Piloto](GUIA-03-ADOCAO-CONSUMIDOR-PILOTO.md), [Guia 04 — Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md), [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md), [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md), [Guia 07 — Sobrescrita de Endpoints Herdados](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md) e [Guia 08 — Determinações Reativas e Fórmulas](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md).
- Conceitos fundamentais: [Hub de Conceitos Fundamentais](../concepts/index.md) · [Verificação de Contrato Semântico](../concepts/semantic-contract-verification.md) · [Self-describing APIs](../concepts/self-describing-apis.md).
- Guias técnicos relacionados: [Options e Option-Sources](OPTIONS-ENDPOINT.md) · [Recursos Somente Leitura](READ-ONLY-VIEWS.md) · [Exportação de Coleções](COLLECTION-EXPORT.md).
- Repositório Git do runtime Angular: https://github.com/codexrodrigues/praxis-ui-angular
- Pacotes npm relevantes: `@praxisui/core`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/crud`, `@praxisui/list`.

### Padrões Abertos e Referências de Mercado Verificados neste Checklist

- **Contratos, Schemas e Endereçamento:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 6901 — JSON Pointer](https://datatracker.ietf.org/doc/html/rfc6901)
- **HTTP, Caching, Concorrência e PATCH:** [RFC 9110 — HTTP Semantics (`ETag`, `If-Match`, `If-None-Match`, `304`, `412`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching (`Cache-Control: no-transform`)](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6) · [RFC 6585 — `428 Precondition Required`](https://datatracker.ietf.org/doc/html/rfc6585#section-3) · [RFC 5789 — HTTP `PATCH`](https://datatracker.ietf.org/doc/html/rfc5789) · [IETF Draft — `Idempotency-Key` HTTP Header](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)
- **Java, Arquitetura e Segurança:** [Jakarta Persistence (`@Version`)](https://jakarta.ee/specifications/persistence/) · [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/) · [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html) · [DTO — PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html) · [OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)

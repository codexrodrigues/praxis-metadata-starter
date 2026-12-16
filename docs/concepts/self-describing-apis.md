# Self-describing APIs (APIs Autodescritivas)

## Definição

Uma **Self-describing API** (API autodescritiva) publica não apenas dados de negócio, mas também a estrutura, o significado semântico, as regras de validação, as políticas de governança, as experiências disponíveis, as ações permitidas e os vínculos relacionais de cada recurso em tempo de execução. Na **Praxis Platform**, ela concretiza a tese central de **não construir IA ao lado da aplicação, mas construir uma aplicação que, por definição, já nasça legível e operável por IA**, interfaces tradicionais, interfaces generativas e integrações.

---

## Os 5 Pilares e as 6 Superfícies de Introspecção

No `praxis-metadata-starter`, cada recurso corporativo (`@ApiResource`) é organizado sobre **cinco pilares canônicos** (**`resource` + `surface` + `action` + `capability` + `HATEOAS`**) e publica **seis superfícies complementares** sem duplicar schemas inline:

```mermaid
flowchart LR
    ctrl["Controller (@ApiResource) + Service + DTOs"] --> openapi["1. /v3/api-docs/{group}\nOpenAPI 3.0 + x-ui + x-domain-governance"]
    openapi --> filtered["2. /schemas/filtered\nContrato estrutural único (request/response)"]
    openapi --> catalog["3. /schemas/catalog\nCatálogo documental, visual e RAG"]
    openapi --> domain["4. /schemas/domain\nOntologia p/ IA, @ResourceFact e regras"]
    ctrl --> surfAct["5. /schemas/surfaces & /schemas/actions\n@UiSurface, @ResourceIntent, @WorkflowAction, Bulk"]
    surfAct --> caps["6. /{resource}/capabilities & /{id}/capabilities\nSnapshot agregado + disponibilidade contextual"]
    filtered --> runtime["@praxisui/* · A2UI v1.0 · /praxis/cockpit · Agentes"]
    caps --> runtime
    domain --> runtime
```

| Superfície HTTP | O Que Publica | Papel Arquitetural |
| --- | --- | --- |
| **`/v3/api-docs/{group}`** | Documento OpenAPI 3.0 enriquecido com `x-ui` e `x-domain-governance`, isolado por grupo `@ApiGroup` | Fonte base de compilação dos contratos por grupo sem vazamento entre domínios. |
| **`/schemas/filtered`** | Schema exato da operação (`request`/`response`), `properties.*.x-ui`, `x-ui.resource`, `@FormLayout`, `@CalculationMemory`, `@CustomFields`, `@ReactiveDetermination`, `ETag` e `X-Schema-Hash` | **Única fonte estrutural da verdade** para renderização de UI e validação de payloads. |
| **`/schemas/catalog`** | Resumo de operações, `resourceKey`, `resourcePath`, `groupVisual`/`resourceVisual`, exemplos e `schemaLinks` | Descoberta documental humana, seletores de recursos e ingestão RAG. |
| **`/schemas/domain`** | Grafo semântico `praxis.domain-catalog/v0.2`: conceitos, `@DomainGovernance`, `@DomainLineage`, `@ResourceFact`, regras, determinações e `optionSources` (`?strict=true` *fail-closed*) | Grounding determinístico de agentes de IA e governança no `praxis-config-starter`. |
| **`/schemas/surfaces` & `/schemas/actions`** | Descoberta de projeções 360°, formulários parciais (`@ResourceIntent`), gráficos (`CHART`), sub-coleções `relatedResource` e comandos `@WorkflowAction` (incluindo `execution.bulk`) | Navegação semântica e invocação guiada de fluxos sem acoplar clientes a URLs rígidas. |
| **`/{resource}/capabilities` & `/{resource}/{id}/capabilities`** | Consolidação de `canonicalOperations`, `operations`, `surfaces`, `actions`, `stats.fields` e `export` para a coleção ou para um registro específico | Decisão imediata do que o recurso suporta e do que está permitido **neste contexto**. |

---

## Fundamentos Críticos da Autodescrição Praxis

### 1. `resourceKey` vs `resourcePath`
- **`resourcePath` (`path`)** identifica **onde** o endpoint responde no transporte HTTP (ex.: `/api/workforce/employees`).
- **`resourceKey`** identifica **o que** o recurso é na ontologia da plataforma (ex.: `workforce.employees`).
Rotas HTTP podem evoluir ou passar por proxies; `resourceKey` permanece estável para conectar `/schemas/domain`, `/schemas/surfaces`, `/schemas/actions`, `/capabilities` e referências 360° (`@ResourceReference`).

### 2. Suporte Estrutural (`canonicalOperations`) vs Disponibilidade Contextual (`capabilities.operations`)
- **`canonicalOperations` (`ResourceStructuralCapabilities`)** declara o que existe estruturalmente no contrato HTTP (nunca autoriza execução por si só).
- **`capabilities.operations` (`DefaultCapabilityService` + `DefaultResourceAvailabilityService`)** combina suporte estrutural com disponibilidade contextual por usuário, authorities e estado atual da entidade (`ResourceStateSnapshotProvider`), carregando **um único snapshot por requisição** para evitar consultas N+1.
- **`_links` HATEOAS + ETag de revisão (`X-Data-Version`)**: envelopes `RestApiResponse` sincronizam `_links` com a disponibilidade efetiva das operações e propagam o `ETag` da revisão persistida para concorrência otimista (`If-Match`).

### 3. Visão 360°, Intenções Parciais, Duplicação e Lote
- **Identidade rica e navegação 360°:** `@ResourceIdentity` (`keyField`, `titleField`, `subtitleField`, `metadataFields`) e `@ResourceReference` conectam células de tabela e lookups às superfícies de detalhe (`READ_PROJECTION`/`VIEW`) e sub-coleções `relatedResource`.
- **Intenção parcial vs workflow vs rascunho:** `@ResourceIntent` qualifica `PATCH` parciais com DTO próprio (`PartialUpdateInput`); `@WorkflowAction` governa transições e comandos com `If-Match` e `Idempotency-Key`; `duplicate-draft` (`@DraftCleared`) prepara rascunhos não persistentes; e `BulkCapabilityContractProvider` projeta operações coletivas em `execution.bulk`.

### 4. Autodescrição Analítica e de Acesso em Campo (`_fieldAccess`)
- **`/stats/capabilities` e `/stats/recipes`:** publicam os campos elegíveis para agregação (`StatsFieldRegistry` + `StatsSupportConfig`), receitas analíticas certificadas (`@VerifiedAnalyticalRecipe`) e motores estatísticos *opt-in* (`praxis.intelligence/v1`).
- **Acesso granular em schema e leitura:** `x-ui.fieldAccess` declara restrições visuais no schema, enquanto `FilteredSchemaAuthorizationEnricher` e a projeção **`_fieldAccess`** em `RestApiResponse` e `ContextualSurfaceRead` mantêm `Vary` consistente entre respostas `200` e `304`, orientando o cliente sem vazar regras internas.

---

## Prova Viva e Validação Estrita

- **`/praxis/cockpit`:** todo host Spring Boot que inclui o starter ganha uma interface visual embarcada que consome exatamente os mesmos endpoints JSON autodescritivos para renderizar filtros, tabelas, formulários, gráficos e ações em tempo real.
- **Fail-closed para consumidores automatizados:** `GET /schemas/domain?strict=true` valida a integridade semântica do catálogo antes de servir agentes de IA ou pipelines de ingestão.

---

## Referências Cruzadas

- [Modelo Semântico de Recursos (`Resource`, `Intent`, `Surface`, `Action`, `Capability`)](semantic-resource-model.md)
- [Ontologia de Domínio e Arquitetura AI-Native](ai-native-domain-ontology-and-grounding.md)
- [Visão Arquitetural](../architecture-overview.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](../guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](../guides/GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Referências públicas: OpenAPI Specification](https://spec.openapis.org/oas/latest.html) · [JSON Schema](https://json-schema.org/specification)

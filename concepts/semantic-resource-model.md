# Modelo Semântico de Recursos (`Resource`, `Intent`, `Surface`, `Action`, `Capability` & `HATEOAS`)

## Definição

Na **Praxis Platform**, um recurso corporativo não é um controlador REST genérico nem um simples CRUD de tabela. Ele é modelado como um **contrato semântico completo** articulado em cinco pilares — **`resource` + `surface` + `action` + `capability` + `HATEOAS`** — capaz de expressar ciclo de vida, identidade visual 360°, manutenções parciais, comandos de workflow, concorrência otimista, duplicação assistida e navegação relacional sem código repetitivo no cliente.

---

## 1. Matriz de Decisão: `Resource`, `Intent`, `Surface`, `Action` e `Capability`

```mermaid
flowchart LR
    res["@ApiResource\nCiclo canônico + filtros + cursor + export + stats"] --> intent["@ResourceIntent (PATCH)\nManutenção parcial especializada\n(PartialUpdateInput)"]
    res --> surf["@UiSurface\nProjeções 360°, VIEW, CHART,\nPARTIAL_FORM e relatedResource"]
    res --> act["@WorkflowAction\nComandos explícitos de domínio\n(If-Match + Idempotency-Key)"]
    intent --> caps["/{resource}/capabilities\ne /{resource}/{id}/capabilities"]
    surf --> caps
    act --> caps
    res --> caps
    caps --> links["RestApiResponse (_links HATEOAS)\nSincronizados com disponibilidade real"]
```

| Conceito | Quando Usar | Exemplo Neutro Canônico |
| --- | --- | --- |
| **`@ApiResource`** | Operações estruturais do ciclo principal do recurso (consulta, listagem, `/filter`, `/filter/cursor`, `/locate`, criação, atualização, exclusão, exportação, stats). | `POST /api/workforce/employees/filter` |
| **`@ResourceIntent`** | Um `PATCH` de manutenção parcial de subdomínio sobre o mesmo recurso, com DTO específico e suporte a `PartialUpdateInput` (distinguindo campo omitido de `null` explícito), ligado a uma `@UiSurface` do tipo `PARTIAL_FORM`. | `PATCH /api/workforce/employees/{id}/bank-and-contact` |
| **`@UiSurface`** | Experiências semânticas descobertas por UI, Cockpit e agentes: fichas 360° (`READ_PROJECTION` / `VIEW`), formulários parciais (`PARTIAL_FORM`), gráficos (`CHART`) e sub-coleções master-detail (`relatedResource`). | `GET /api/workforce/employees/{id}/institutional-summary` |
| **`@WorkflowAction`** | Comandos explícitos de transição de estado, aprovação, homologação ou atos destrutivos/coletivos com regras, nível de risco e pré-condições próprias. | `POST /api/workforce/employees/{id}/actions/approve` |
| **`Capabilities`** | Snapshot agregado que responde em uma chamada o que o recurso suporta estruturalmente (`canonicalOperations`) e o que está permitido *agora* (`operations`, `surfaces`, `actions`, `stats`) para a coleção ou item. | `GET /api/workforce/employees/{id}/capabilities` |

---

## 2. `resourceKey` vs `resourcePath` e Hierarquia de Controllers

- **`resourcePath` (`path`)**: endereço de transporte HTTP (ex.: `/api/workforce/employees`).
- **`resourceKey`**: identidade semântica estável na plataforma (ex.: `workforce.employees`), usada para indexar `/schemas/domain`, `/schemas/surfaces`, `/schemas/actions`, `/capabilities` e `@ResourceReference`.

Conforme a semântica real do recurso, o controller e o service escolhem a classe base adequada:
- **Mutável completo:** `AbstractResourceController` + `AbstractBaseResourceService` (ou `BaseResourceService` para adaptadores não-JPA).
- **Somente leitura (projeções, visões consolidadas e radares):** `AbstractReadOnlyResourceController` + `AbstractReadOnlyResourceService` (`x-ui.resource.readOnly = true`).
- **Escrita restrita:** `AbstractCreateResourceController`, `AbstractCreateUpdateResourceController`, `AbstractUnitDeleteResourceController` (`DELETE /{id}` sem `DELETE /batch`).
- **Duplicação assistida (`duplicate-draft`):** `AbstractDuplicateDraftResourceController` + `DuplicateDraftResourceService`.
- **Operações em lote e comandos de coleção:** `AbstractBulkGovernedResourceController` e `AbstractCollectionCommandResourceController`.
- **Chaves compostas determinísticas:** identidades multi-campo implementam `CompositeResourceId` (`CompositeIdConverter`, `CompositeIdJacksonModule`).

---

## 3. Identidade Rica (`@ResourceIdentity`) e Visão 360° (`@ResourceReference`)

Para que tabelas, lookups e gavetas gerem cartões executivos **Quick View 360°** sem código manual no frontend:
- **`@ResourceIdentity`** (declarada no `ResponseDTO` e, se presente no `@ApiResource`, idêntica) define `keyField`, `titleField`, `subtitleField` e `metadataFields` (2 a 3 atributos executivos de enquadramento imediato, sem repetir título/chave nem usar IDs brutos).
- **`@ResourceReference`** anota o título do recurso e os campos de exibição de chaves estrangeiras (`departmentName`, `positionTitle`, `managerName`), apontando `resourceKey`, `valueField`, `surfaceId` / `previewSurfaceId` e `detailPresentation = "drawer"`.
- **Curadoria executiva (`quickViewVisible` / `quickViewOrder`):** destaca de 4 a 8 campos prioritários no corpo do Quick View.
- **Coleções filhas master-detail:** `relatedChildResourceKey`, `relatedChildResourcePath` e `relatedChildParentField` em `@UiSurface` conectam o pai às coleções filhas usando `filterRelatedChildResource(...)` e `ResourceRepresentationMaterializer` (preservando `_links`, `actions` e `capabilities` dos itens filhos).

---

## 4. Concorrência Otimista, Idempotência e `duplicate-draft` vs Deep Clone

- **Concorrência em recursos versionados (`VersionedCreateUpdateResourceService` + `ResourceRepresentationResult`):** `GET` e `PUT` emitem o `ETag` forte da revisão persistida (distinto do `ETag` estrutural de `/schemas/filtered`). Atualizações e comandos exigem `If-Match`, respondendo `428 Precondition Required` quando ausente e `412 Precondition Failed` quando divergente.
- **Idempotência de comandos (`GovernedResourceCommandExecutor` + `JdbcResourceCommandReceiptStore`):** ações críticas exigem `Idempotency-Key` e podem gravar recibo na mesma transação do efeito de domínio.
- **Estado e disponibilidade contextual (`@ResourceState` + `ResourceStateSnapshotProvider`):** avalia elegibilidade de operações, surfaces e ações por estado e autoridade em um único snapshot por chamada, falhando fechado quando o snapshot é inválido e sincronizando `_links` HATEOAS.
- **Duplicação assistida vs clonagem profunda:** `POST /{resource}/{id}/duplicate-draft` devolve um `DuplicateDraftDTO` não persistente (zerando atributos marcados com `@DraftCleared` e protegendo campos únicos/estado) para que o usuário revise antes do `POST` final; clonagem profunda transacional (`1:N`) permanece uma `@WorkflowAction` explícita.

---

## 5. Paginação Keyset (`/filter/cursor`) e Localização (`/locate`)

Além da paginação por offset em `POST /filter`, o starter oferece `POST /{resource}/filter/cursor` (keyset pagination determinística vinculada ao `@DefaultSortColumn` e à ordenação efetiva) e `POST /{resource}/locate` para posicionar exatamente um registro em grandes listagens, sempre sob a proteção de `ResourceFilterAccessScope`.

---

## Referências Cruzadas

- [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](../guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Quick View 360° e Curadoria Executiva Inteligente](../guides/QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [Adoção de Preparo de Rascunho (`duplicate-draft`)](../guides/DUPLICATE-DRAFT-ADOPTION.md)
- [Disponibilidade Contextual Corporativa](../guides/ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Core Resource Service, Exportação e Comandos Versionados](../guides/CORE-RESOURCE-SERVICE.md)

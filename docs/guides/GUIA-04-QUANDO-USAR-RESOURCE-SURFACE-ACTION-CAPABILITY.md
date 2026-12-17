# Guia 04 — Quando usar Resource, Surface, Action e Capability

Este guia resolve a dúvida mais comum ao modelar um recurso no
`praxis-metadata-starter`: saber exatamente o que fica no contrato de
**`resource`**, o que recebe **`@ResourceIntent`**, o que vira
**`@UiSurface`**, o que precisa ser **`@WorkflowAction`** e quando o cliente
deve consultar **`capabilities`**.

O objetivo é manter o contrato limpo e único para os quatro canais da
**Praxis Platform** — interfaces tradicionais (`@praxisui/*`), interfaces
generativas, agentes de IA e integrações — sem duplicar schemas nem disfarçar
cadastros como workflows (ou workflows como `PATCH`).

Para aprofundar os passos anteriores e seguintes da trilha, consulte:

- [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Conceito: Modelo Semântico de Recursos](../concepts/semantic-resource-model.md)

Como ler este guia:

| Se você quer | Vá para |
| --- | --- |
| Entender a diferença entre as cinco camadas em um exemplo real | [1. O problema](#1-o-problema-cinco-operações-quatro-papéis-diferentes) |
| Decidir rápido onde encaixar uma operação nova | [2. Árvore prática de decisão](#2-árvore-prática-de-decisão) |
| Modelar contrato principal, identidade visual, rascunho ou lote | [3. Resource](#3-resource-a-fonte-estrutural-da-verdade) |
| Expor uma escrita parcial (`PATCH`) sem virar workflow | [4. `@ResourceIntent`](#4-resourceintent-escrita-parcial-orientada-a-recurso) |
| Publicar telas, projeções 360° ou coleções relacionadas | [5. `@UiSurface`](#5-uisurface-descoberta-semântica-de-experiências-de-ui) |
| Modelar comandos de negócio, pré-condições e `If-Match` | [6. `@WorkflowAction`](#6-workflowaction-comandos-explícitos-de-negócio) |
| Entender o snapshot agregado e disponibilidade contextual | [7. `Capability`](#7-capability-o-retrato-agregado-do-que-está-permitido-agora) e [8. Disponibilidade contextual](#8-descoberta-vs-disponibilidade-contextual) |
| Revisar a modelagem antes de abrir PR | [9. Lista de verificação](#9-lista-de-verificação) |

Os termos em inglês usados aqui estão no [Glossário](#glossário).

## 1. O problema: cinco operações, quatro papéis diferentes

Imagine um recurso de **Funcionários** (`human-resources.funcionarios`) que
precisa atender cinco necessidades reais no mesmo controller:

1. Cadastrar, editar, filtrar e excluir funcionários.
2. Permitir que o RH atualize apenas e-mail, telefone e foto em um formulário
   enxuto (`PATCH /{id}/perfil`).
3. Abrir a ficha 360° do funcionário e listar suas certificações vinculadas.
4. Inativar o funcionário com motivo obrigatório, controle de versão
   (`If-Match`) e confirmação explícita (`POST /{id}/actions/inativar`).
5. Descobrir, ao abrir a tela, quais botões e experiências estão permitidos
   agora para o usuário logado e para o estado daquele registro.

Sem fronteiras claras, acontecem quatro erros clássicos:

- Colocar um `@WorkflowAction` no `PATCH /{id}/perfil` — transformando uma
  manutenção cadastral simples em comando de workflow.
- Tratar `/schemas/surfaces` ou `/schemas/actions` como se carregassem um
  segundo schema de campos, duplicando o que já vive em `/schemas/filtered`.
- Inventar uma `@WorkflowAction` ad-hoc para clonar registros ou exportar CSV,
  quando o starter já oferece operações canônicas (`duplicate-draft` e `export`).
- Misturar `@UiSurface` e `@WorkflowAction` no mesmo método sem respeitar o
  conflito entre descoberta de experiência e comando de negócio.

### Mapa rápido das cinco camadas

| Camada | Papel principal | Define payload/schema? | Superfície de descoberta |
| --- | --- | --- | --- |
| **`Resource`** | Contrato HTTP real, persistência, filtros, exportação, stats, `duplicate-draft` e bulk estrutural | **Sim** (fonte da verdade em `/schemas/filtered`) | `/schemas/filtered`, `/schemas/catalog`, `/schemas/catalog/resources` |
| **`@ResourceIntent`** | Qualifica uma escrita parcial (`PATCH`) ainda orientada ao mesmo recurso | Não (usa o DTO do próprio `PATCH`) | Reflexão no `praxis-config-starter` (combine com `@UiSurface` para descoberta em UI) |
| **`@UiSurface`** | Descoberta semântica de experiências de UI (formulário, detalhe, projeção, coleção relacionada) | Não (aponta para operação + `/schemas/filtered`) | `/schemas/surfaces`, `GET /{resource}/{id}/surfaces` |
| **`@WorkflowAction`** | Comandos explícitos de negócio com transição, risco, confirmação, idempotência e versão | Não (aponta para operação + `/schemas/filtered` + `execution`) | `/schemas/actions`, `GET /{resource}/actions`, `GET /{resource}/{id}/actions` |
| **`Capability`** | Retrato agregado do que existe e está permitido agora para coleção ou item | Não (agrega referências e disponibilidade) | `GET /{resource}/capabilities`, `GET /{resource}/{id}/capabilities` |

A invariante central deste guia é:

> **O recurso define o contrato estrutural; `surface`, `action` e `capability`
> apenas descobrem, qualificam e agregam disponibilidade sobre operações HTTP
> reais.**

## 2. Árvore prática de decisão

Antes de anotar um endpoint novo, responda às quatro perguntas na ordem:

```mermaid
flowchart TD
    q1["1. Altera ou lê o recurso como parte do contrato principal?"]
    q2["2. É manutenção parcial (PATCH) ou visão/projeção com UX própria?"]
    q3["3. É um comando de negócio explícito (transição, aprovação, bloqueio)?"]
    q4["4. O cliente quer descobrir um eixo específico ou tudo que pode fazer agora?"]

    q1 -->|Sim, operação padrão| r["Resource (classe-base canônica)"]
    q1 -->|Não / especializado| q2
    q2 -->|Sim, PATCH parcial| ri["Resource + @ResourceIntent (+ @UiSurface PARTIAL_FORM se descoberta em UI)"]
    q2 -->|Sim, leitura/projeção/coleção filha| s["@UiSurface (VIEW, READ_PROJECTION, HIERARCHY_TREE)"]
    q2 -->|Não| q3
    q3 -->|Sim| a["@WorkflowAction (ITEM ou COLLECTION)"]
    q3 -->|Não| q4
    q4 -->|Eixo específico| cat["/schemas/surfaces ou /schemas/actions (e /{id}/surfaces, /{id}/actions)"]
    q4 -->|Visão agregada atual| cap["GET /{resource}/capabilities ou GET /{resource}/{id}/capabilities"]
```

### Tabela de cenários comuns

| Necessidade | Modelagem canônica |
| --- | --- |
| Listar, filtrar, paginar por cursor, buscar por ID, criar, editar, excluir | **Resource** (herdado de `AbstractResourceController` ou `AbstractReadOnlyResourceController`) |
| Editar apenas um subconjunto de campos cadastrais (ex.: `PATCH /{id}/perfil`) | **Resource** + `@ResourceIntent` (+ `@UiSurface(kind = PARTIAL_FORM)` para descoberta em UI) |
| Ficha 360° ou projeção de leitura consolidada (ex.: `GET /{id}/resumo-funcional`) | **`@UiSurface`** (`VIEW` ou `READ_PROJECTION`, `scope = ITEM`) |
| Coleção filha exibida no contexto do pai (ex.: `GET /{id}/certificacoes`) | **`@UiSurface`** (`scope = ITEM`, `responseCardinality = COLLECTION`, `relatedResource`) |
| Gerar rascunho não persistente compatível com criação (`POST /{id}/duplicate-draft`) | **Resource opt-in** via `AbstractDuplicateDraftResourceController` (ver [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md)) |
| Exportar coleção em CSV/XLSX/JSON (`POST /export`) | **Resource** via `CollectionExport` (ver [Exportação de Coleções](COLLECTION-EXPORT.md)) |
| Edição em lote de campos do próprio recurso (`POST /bulk/update/*`) | **Resource opt-in** via `AbstractBulkGovernedResourceController` (ver [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)) |
| Comando de negócio unitário ou em lote (aprovar, rejeitar, reenviar, inativar) | **`@WorkflowAction`** (`scope = ITEM` ou `COLLECTION`; combinado com `@BulkOperation` quando for lote governado) |
| Saber o que está habilitado agora na tela (botões, ações, exportação, stats) | **`Capability`** (`GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`) |

## 3. Resource: a fonte estrutural da verdade

Use a modelagem **resource-oriented** sempre que a operação faz parte do
contrato principal do recurso. Entram aqui as operações canônicas herdadas das
classes-base (`GET /{id}`, `GET /all`, `POST /`, `PUT /{id}`, `DELETE /{id}`,
`POST /filter`, `POST /filter/cursor`, `POST /locate`, `POST /options/filter`,
`POST /options/by-ids`, `POST /export`, `/stats/*`), além de:

- **`PATCH /{id}/<recorte>`** quando ainda for manutenção do próprio recurso;
- **`POST /{id}/duplicate-draft`** quando o recurso habilitar duplicação
  assistida não persistente via `AbstractDuplicateDraftResourceController` ou
  `AbstractBulkGovernedDuplicateDraftResourceController` (não modele isso como
  `@WorkflowAction` ad-hoc nem confunda com cópia profunda `1:N`);
- **`POST /bulk/update/*`** e **`POST /bulk/update-items/*`** quando o recurso
  habilitar edição estrutural em lote via `AbstractBulkGovernedResourceController`.

Regras:

- `resource` define o contrato HTTP real e é a única fonte de verdade de
  payload e schema.
- `/schemas/filtered` é a superfície estrutural canônica desse contrato.
- Nunca crie um catálogo semântico para substituir ou corrigir um DTO mal
  modelado.

### Identidade visual de grupo e de recurso

`@ApiGroup` e `@ApiResource` publicam identidade semântica em níveis
distintos — não competem entre si:

- **`@ApiGroup`** define a identidade do contexto de negócio (grupo), publicada
  como `groupVisual` em `/schemas/catalog` e `/schemas/catalog/resources`. Se
  `@ApiGroup` não informar atributos visuais, o starter deriva um tom a partir
  do prefixo de `resourceKey` (`source = "resource-key"`). Hoje `groupVisual` é
  renderizado no Cockpit do starter e seus textos (`title`, `description`)
  alimentam a busca lexical do `praxis-config-starter` por reflexão.
- **`@ApiResource`** define a identidade do recurso específico, publicada como
  `resourceVisual` em cada endpoint de `/schemas/catalog` e
  `/schemas/catalog/resources` (`source = "api-resource"`). O runtime Angular
  consome `resourceVisual` (`title`, `description`, `icon`) nos seletores de
  recurso e o agente operacional lê esses campos por reflexão.

Esses valores são tokens semânticos de descoberta, e não CSS, classes de
frontend nem instruções de layout (o campo `visualTone` é publicado nos
catálogos, mas cores exatas e estilos continuam sob responsabilidade do runtime).

## 4. `@ResourceIntent`: escrita parcial orientada a recurso

Use `@ResourceIntent` quando um `PATCH` continua mantendo dados do próprio
recurso, mas com DTO próprio e finalidade específica — por exemplo,
`PATCH /api/rh/funcionarios/{id}/perfil`.

Regras:

- Continua sendo `resource`: o payload e a validação vivem no DTO do `PATCH`.
- O `id` nomeia a intenção de escrita parcial sem transformar manutenção
  cadastral em workflow.
- **Comportamento atual na plataforma:** no `praxis-metadata-starter`,
  `@ResourceIntent` não é publicada em `/schemas/surfaces` nem em
  `/schemas/actions`. O `praxis-config-starter` a lê por reflexão para
  resolver, autorizar e executar a mutação parcial por ID. Quando a operação
  também precisar ser descoberta em telas ou listagens, combine
  `@ResourceIntent` com `@UiSurface(kind = SurfaceKind.PARTIAL_FORM)` no mesmo
  método.

## 5. `@UiSurface`: descoberta semântica de experiências de UI

Use `@UiSurface` quando o cliente (UI tradicional, UI generativa ou assistente)
precisa descobrir semanticamente uma experiência ligada a uma operação HTTP
real.

Entram aqui:

- formulários parciais (`PARTIAL_FORM`) e formulários completos (`FORM`);
- leituras padrão (`VIEW`) e projeções de leitura declaradas pelo host
  (`READ_PROJECTION`), como fichas 360° ou históricos;
- árvores hierárquicas (`HIERARCHY_TREE`);
- visualizações analíticas (`CHART`).

> **Nota sobre `SurfaceKind.CHART`:** o backend publica `CHART` em
> `/schemas/surfaces` (combinado com `@UiAnalytics` para projeção, dimensões e
> métricas), mas o runtime Angular ainda não inclui `CHART` entre os tipos de
> surface abertos pelas telas padrão (`ResourceSurfaceKind`). Considere isso
> antes de depender de abertura automática de uma surface `CHART`.

Regras fundamentais:

- Uma `surface` **nunca** define payload próprio: ela aponta para a operação
  HTTP real e para o schema canônico em `/schemas/filtered`.
- Não combine `@UiSurface` e `@WorkflowAction` no mesmo método. O starter
  trata a sobreposição como conflito: por padrão registra aviso (`WARN`), e com
  `praxis.metadata.validation.surface-workflow-conflict=FAIL` bloqueia a
  inicialização.
- `ITEM` em `/schemas/surfaces` é **somente descoberta** (sem `resourceId`). A
  disponibilidade real de um registro específico vem de
  `GET /{resource}/{id}/surfaces` (ou de `GET /{resource}/{id}/capabilities`).

### `responseCardinality` e coleções relacionadas (`relatedResource`)

Uma surface de `scope = ITEM` nem sempre devolve um único objeto. Para que o
runtime não precise adivinhar se renderiza um formulário de leitura, uma tabela
ou uma lista a partir apenas de `kind` e `scope`, o starter publica
`responseCardinality` (`OBJECT`, `COLLECTION`, `PAGE`, `VOID` ou `UNKNOWN`):

- `GET /api/rh/funcionarios/{id}/resumo-funcional` → surface `ITEM` com
  `responseCardinality = OBJECT`.
- `GET /api/rh/funcionarios/{id}/historico-folha` → surface `ITEM` com
  `responseCardinality = COLLECTION`, projetando uma coleção relacionada ao
  funcionário.

Quando a surface projeta uma coleção de um **recurso filho**, declare
`surface.relatedResource`:

- Os três campos de vínculo são **obrigatórios juntos**:
  `childResourceKey`, `childResourcePath` e `childParentField` (além de
  `selectable` e `childOperations`, quando aplicável). Declarar apenas parte
  deles falha na inicialização (`RelatedResourceSurface`).
- `childOperations` deve listar apenas operações realmente publicadas por HTTP no
  recurso filho (ex.: `LIST`; inclua `CREATE`, `UPDATE`, `DELETE` ou
  `DUPLICATE_DRAFT` somente se o filho realmente expuser esses endpoints).
- Ao publicar `/schemas/surfaces`, o `SurfaceCatalogService` filtra
  `childOperations` contra as capabilities canônicas do `childResourcePath`:
  operações declaradas sem endpoint real são descartadas com aviso em log e não
  viram affordance para o runtime.

### Materialização de coleções filhas mutáveis

Quando uma surface do recurso pai devolve uma lista de itens de um recurso
filho mutável, use:

```java
ResourceRepresentationMaterializer.materializeAll(relatedChildResourceKey, dtos)
```

Isso mantém `_links.self`, actions e descoberta contextual pertencendo ao
recurso filho. O endpoint pai não deve sintetizar links manualmente, copiar
regras de availability nem injetar o controller filho. O `resourceKey`
explícito é a única chave válida de resolução — nomes, labels e paths
aproximados não funcionam como fallback.

### Conexão ao Quick View 360°

Para conectar células de tabela, títulos e lookups ao Quick View / Visão 360°
de uma `@UiSurface` de item (`VIEW` ou `READ_PROJECTION` com
`relatedChildResourceKey` vazio — exigida pelo `SemanticMetadataReviewer` via
`item-detail-surface-missing`):

1. Declare `@ResourceIdentity(keyField, titleField, subtitleField, metadataFields)`
   no `@ApiResource` (ou na classe).
2. Marque campos executivos inéditos no DTO de resposta com
   `@UISchema(quickViewVisible = true, quickViewOrder = ...)`, sem repetir
   `titleField`, `subtitleField` nem `metadataFields`. O
   `SemanticMetadataReviewer` (`quick-view-field-count-out-of-range`) exige
   entre `min(4, camposElegíveis)` e `8` campos marcados.
3. Aponte referências e lookups para a surface publicada usando
   `@ResourceReference(resourceKey, valueField, surfaceId, previewSurfaceId)` e
   `LookupDetailDescriptor.forSurface(resourceKey, surfaceId, previewSurfaceId)`.

Veja o detalhamento completo em
[Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md).

## 6. `@WorkflowAction`: comandos explícitos de negócio

Use `@WorkflowAction` quando a operação representa um comando explícito de
negócio — com transição de estado, aprovação, rejeição, reenvio, inativação ou
processamento em lote governado (`aprovar`, `rejeitar`, `reenviar`,
`inativar`, `aprovar-em-lote`).

Regras:

- `action` não é persistência básica de cadastro (`POST /`, `PUT /{id}`,
  `DELETE /{id}`) nem `PATCH` de manutenção cadastral.
- A execução acontece sempre por endpoint HTTP tipado real (retornando
  `ResponseEntity<RestApiResponse<...>>`).
- `/schemas/actions` faz descoberta semântica; não duplica o contrato de
  payload de `/schemas/filtered`.
- Quando `@WorkflowAction.allowedStates` é declarado, `/schemas/actions`
  publica esses estados como restrição estática para runtimes e Cockpit.
- `ITEM` em `/schemas/actions` é somente descoberta (sem `resourceId`). A
  disponibilidade contextual real vem de `GET /{resource}/{id}/actions` (para
  ações de item) e `GET /{resource}/actions` (para ações de coleção).

### Contrato de execução (`execution`)

Além das referências de request/response em `/schemas/filtered`, toda action
publica o bloco `execution` (`ActionExecutionContract`) com seis seções:

- **`interaction`**: modo (`DIRECT`, `CONFIRM` ou `FORM`), nível de risco,
  confirmação obrigatória e reversibilidade.
- **`preconditions`**: exigências de `Idempotency-Key`, `X-Correlation-ID` e
  versão persistida do recurso.
- **`selection`**: campos do request que recebem ids e versões de uma seleção
  de coleção.
- **`outcome`**: resultado único ou por item (`PER_ITEM`) e atomicidade.
- **`refresh`**: projeções/item/coleção que ficam obsoletos após o sucesso.
- **`bulk`** *(opcional)*: contrato `BulkExecutionContract` quando a action de
  coleção também usa o motor declarativo de operações em lote (`@BulkOperation`).

### Controle otimista de versão (`If-Match` e `@Version`)

Quando uma action de `ITEM` exige versão (`resourceVersion = REQUIRED`,
`resourceVersionTransport = IF_MATCH`), o host deve validar o `ETag` antes da
reserva idempotente e novamente dentro da transação que carrega e altera o
agregado:

- O `@Version` na entidade fecha a corrida entre duas escritas simultâneas. No
  executor governado (`GovernedResourceCommandExecutor`), a colisão otimista
  gera o resultado `PRECONDITION_FAILED`; quando a exceção
  `ObjectOptimisticLockingFailureException` chega ao `GlobalExceptionHandler`,
  ele responde HTTP `412` com código `STALE_RESOURCE_VERSION`, sem expor o tipo
  da entidade persistida.
- Se a revalidação lançar `ResourceVersionPreconditionException`, o executor
  preserva a decisão tipada para o `GlobalExceptionHandler`. O host não deve
  engolir essa exceção como erro genérico: os três códigos precisam continuar
  distinguíveis no transporte HTTP:
  - `RESOURCE_VERSION_REQUIRED` → HTTP `428` (`Precondition Required`)
  - `INVALID_RESOURCE_VERSION` → HTTP `400` (`Bad Request`)
  - `STALE_RESOURCE_VERSION` → HTTP `412` (`Precondition Failed`)
- Antes de devolver um replay idempotente, o host deve chamar
  `ResourceVersionPreconditions.requireStrongEtag(ifMatch)` para exigir um
  único `If-Match` forte — sem comparar o token com a versão corrente, porque o
  `ETag` original ficou naturalmente obsoleto após o primeiro sucesso.

Exemplo de comando de item protegido por versão:

```java
@WorkflowAction(
        id = "inativar",
        title = "Inativar funcionário",
        description = "Encerra a atividade operacional do funcionário após registro de motivo, exigindo confirmação e versão atual.",
        scope = ActionScope.ITEM,
        allowedStates = {"ATIVO"},
        disallowedStateReason = "Somente funcionários ativos podem ser inativados.",
        interactionMode = ActionInteractionMode.FORM,
        riskLevel = ActionRiskLevel.HIGH,
        confirmationRequired = true,
        idempotencyKey = ActionRequirement.REQUIRED,
        correlationId = ActionRequirement.OPTIONAL,
        resourceVersion = ActionRequirement.REQUIRED,
        resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH,
        refreshItem = true
)
```

Declarar o requisito na annotation não substitui o enforcement no código. O
endpoint continua responsável por rejeitar header ausente, versão obsoleta,
replay conflitante e autoridade/estado inválidos. O runtime consome esses
metadados para montar o protocolo correto — sem adivinhar por path, label ou
verbo HTTP.

### Pré-condição de versão em ações de coleção

Em ações de `scope = COLLECTION`, há dois padrões válidos para controle de
versão:

1. **Versão por item selecionado:** use
   `resourceVersionTransport = ActionResourceVersionTransport.SELECTION_MAP`
   junto com o campo de mapa de versões em `selection` (ex.: `versionsField`).
2. **Versão de outro recurso (cross-resource com `IF_MATCH`):** quando a ação
   de coleção protege a versão de um agregado pai ou coordenador, declare os
   dois campos de alvo juntos (`resourceVersionTargetResourceKey` e
   `resourceVersionTargetIdField`):

```java
@WorkflowAction(
        id = "fechar-lote-competencia",
        title = "Fechar lote da competência",
        description = "Consolida os eventos selecionados vinculando a operação à versão atual da competência informada.",
        scope = ActionScope.COLLECTION,
        resourceVersion = ActionRequirement.REQUIRED,
        resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH,
        resourceVersionTargetResourceKey = "human-resources.competencias",
        resourceVersionTargetIdField = "competenciaId"
)
```

Os dois campos são atômicos (`ActionPreconditionPolicy` e
`ActionExecutionContract`): uma action de `COLLECTION` com `IF_MATCH` sem alvo
cross-resource falha na inicialização — o runtime não pode inferir o dono da
versão pelo path nem pelo nome do comando.

## 7. `Capability`: o retrato agregado do que está permitido agora

Use `GET /{resource}/capabilities` (coleção) ou
`GET /{resource}/{id}/capabilities` (item) quando o cliente precisa de um
retrato único e atual do que pode fazer naquele contexto.

O snapshot (`CapabilitySnapshot`) agrega:

- `canonicalOperations`: mapa booleano de suporte estrutural das operações
  publicadas pelo recurso (ex.: `create`, `edit`, `delete`, `filter`, `export`,
  `statsGroupBy`, etc.);
- `operations`: detalhes operacionais por ID (`supported`, `scope`,
  `preferredMethod`, `preferredRel`, `availability`), carregando também os
  metadados governados de **`export`** (`formats`, `scopes`, `maxRows`,
  `async`) em `operations.export` e de **`bulk`** (`BulkExecutionContract`) nas
  operações estruturais de lote quando suportadas;
- `surfaces`: lista de surfaces disponíveis no escopo consultado;
- `actions`: lista de workflow actions disponíveis no escopo consultado;
- `stats`: capacidades estatísticas (`StatsCapability`) do recurso.

Regras:

- `capability` não substitui `/schemas/filtered` nem define schema inline.
- `capability` não substitui os catálogos dedicados quando você quer apenas
  discovery estático (`/schemas/surfaces`, `/schemas/actions`).
- **Diferença importante quando não há workflow:** nos catálogos dedicados,
  `/schemas/actions?resource=...`, `GET /{resource}/actions` e
  `GET /{resource}/{id}/actions` retornam HTTP **`404`**
  (`ActionCatalogNotFoundException`) quando o recurso não declara nenhuma
  `@WorkflowAction` (ou nenhuma no escopo pedido). Já em `/capabilities`, o
  `DefaultCapabilityService` captura essa ausência e devolve `actions: []` —
  mantendo o snapshot sempre utilizável pela UI.
- `operations.export` anuncia formatos, escopos, limites e suporte assíncrono,
  mas a execução, segurança, filtros e allowlist de campos continuam sob
  responsabilidade do service do recurso.

## 8. Descoberta vs. disponibilidade contextual

O baseline separa explicitamente **descoberta** (*o que existe no contrato*) de
**disponibilidade** (*o que está permitido agora para este usuário e este
registro*).

| O que você quer controlar | SPI / mecanismo canônico |
| --- | --- |
| Restrições estáticas por estado ou autoridade em surface/action | `allowedStates` e `requiredAuthorities` em `@UiSurface` / `@WorkflowAction` |
| Disponibilidade dinâmica de operações canônicas (`create`, `edit`, `delete`, `duplicate-draft`, `all`, `filter`, `cursor`, `options`, `optionSources`, `stats*`, `export`) | `ResourceOperationAvailabilityProvider` (ou regras compostas via `ResourceOperationAvailabilityRule`) |
| Disponibilidade dinâmica de comandos de negócio (`@WorkflowAction`) | `ActionAvailabilityRule` |
| Disponibilidade dinâmica de experiências (`@UiSurface`) | `SurfaceAvailabilityRule` |
| Compartilhar o estado do registro entre operation, surface e action sem consultas N+1 | `ResourceStateSnapshotProvider` |

Distinções essenciais:

- `canonicalOperations` informa **suporte estrutural** (o endpoint existe e
  está habilitado no recurso). A **disponibilidade atual** (autorização,
  estado, janela operacional) pertence a `operations.{operationId}.availability`,
  e o enforcement executável continua no backend.
- A UI obtém disponibilidade contextual via:
  - `GET /{resource}/capabilities` e `GET /{resource}/actions` (coleção);
  - `GET /{resource}/{id}/capabilities`, `GET /{resource}/{id}/actions` e
    `GET /{resource}/{id}/surfaces` (item).
- Capabilities de coleção **não** substituem capabilities de item quando a
  decisão depende de `resourceId` ou do estado persistido do registro.

Para adoção corporativa completa, metadados públicos seguros e critérios de
aceite, siga [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md).

## 9. Lista de verificação

Antes de concluir a modelagem de um recurso ou operação, confira:

1. Toda operação de cadastro, leitura padrão, exportação, `duplicate-draft` ou
   edição estrutural em lote permanece na camada de `resource` (sem virar
   `@WorkflowAction` artificial)?
2. Escritas parciais (`PATCH`) usam `@ResourceIntent` — e recebem
   `@UiSurface(kind = PARTIAL_FORM)` quando precisam de descoberta de UI?
3. Nenhum método mistura `@UiSurface` e `@WorkflowAction`?
4. Toda `@UiSurface` e `@WorkflowAction` aponta para operação HTTP real e
   preserva `/schemas/filtered` como fonte única de schema?
5. Toda surface de coleção relacionada declara o trio obrigatório
   (`childResourceKey`, `childResourcePath`, `childParentField`), lista apenas
   `childOperations` reais e usa `ResourceRepresentationMaterializer.materializeAll`
   quando devolve filhos mutáveis?
6. O controller declara ao menos uma `@UiSurface` do próprio item (`VIEW` ou
   `READ_PROJECTION`, `relatedChildResourceKey` vazio) e atende o contrato de
   Quick View 360° quando aplicável?
7. Comandos protegidos por versão validam `If-Match` dentro da transação,
   preservam `ResourceVersionPreconditionException` (`428`/`400`/`412`), usam
   `requireStrongEtag` no replay e declaram alvo cross-resource (ou
   `SELECTION_MAP`) quando em `scope = COLLECTION`?
8. A UI consulta endpoints contextuais (`/{id}/capabilities`, `/{id}/actions`,
   `/{id}/surfaces`) para decidir disponibilidade real, e o backend continua
   fazendo o enforcement executável?

## Glossário

| Termo | Significado neste guia |
| --- | --- |
| Action | Comando explícito de negócio declarado com `@WorkflowAction` |
| Affordance | Ação ou experiência navegável apresentada ao cliente/UI com base no contrato publicado |
| Availability (disponibilidade) | Decisão contextual sobre o que é permitido agora para usuário, escopo e estado do registro |
| Capability | Retrato agregado de operações canônicas, surfaces, actions, exportação, bulk e stats de um recurso ou item |
| Discovery (descoberta) | Capacidade de clientes e assistentes encontrarem operações, surfaces e actions sem conhecê-los de antemão |
| Enforcement | Validação efetiva executada no servidor ao receber a requisição HTTP (nunca substituída por metadados) |
| Resource | Recurso REST canônico que define payloads, schemas (`/schemas/filtered`) e operações principais |
| Surface | Experiência de UI descoberta semanticamente sobre uma operação real, declarada com `@UiSurface` |

## Relação com os demais guias

- Use o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) para implementar o
  recurso metadata-driven no baseline canônico.
- Use este **Guia 04** para decidir a camada correta (`resource`,
  `@ResourceIntent`, `@UiSurface`, `@WorkflowAction` ou `capability`).
- Use o [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) para ver o contrato
  semântico completo aplicado ponta a ponta.
- Use o [Guia 06](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) para
  redigir os textos semânticos (`summary`, `description`, `title`, `label`) de
  cada annotation.
- Use [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
  para plugar provedores e regras corporativas de disponibilidade sem vazar
  lógica privada.
- Consulte também [Exportação de Coleções](COLLECTION-EXPORT.md),
  [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md) e
  [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md).

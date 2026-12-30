# Core Resource Service, Exportação e Comandos Versionados

Este guia detalha o funcionamento interno, os hooks de domínio e as garantias transacionais das classes-base de serviço do `praxis-metadata-starter`: `AbstractBaseQueryResourceService` (base comum de consultas, cursor, autorização, enriquecimento, stats e exportação), `AbstractReadOnlyResourceService` (recursos somente leitura) e `AbstractBaseResourceService` (ciclo transacional completo de escrita, versionamento otimista/pessimista e comandos idempotentes).

Ele trabalha em conjunto com os seguintes guias complementares:

- [Guia 01 — Backend para Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) — criação passo a passo do primeiro recurso completo;
- [Guia 02 — Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md) — hierarquia de controllers, DTOs e operações herdadas;
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — contrato HTTP de `/filter`, `/filter/cursor`, `/locate` e `@Filterable`;
- [Exportação de Coleções](COLLECTION-EXPORT.md) — contrato completo de `POST /export`, formatos e headers HTTP;
- [Ponte de Regras Governadas e Campos Dinâmicos](GOVERNED-RULE-BRIDGE.md) — `CustomFieldValidator`, raízes JSON Logic e envelope de erros `400`/`409`/`422`;
- [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md) — `assertItemAccessible(id)`, `ContextualSurfaceSummaryProjector` e performance da gaveta 360°;
- [Adoção de Disponibilidade Corporativa](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `ResourceStateSnapshot` e regras contextuais de disponibilidade.

### Como ler este guia

| Perfil / Objetivo | Por onde começar |
|---|---|
| **Entendendo a arquitetura de serviços do starter** | Leia as [Seções 1 a 3](#1-o-problema-real-por-que-serviços-crud-artesanais-quebram-sob-concorrência-e-governança) para enxergar a hierarquia, o modelo mental e o exemplo compilável. |
| **Implementando paginação por cursor, `locate` ou isolamento multi-tenant** | Consulte as [Seções 4 e 5](#4-identidade-paginação-por-cursor-e-locate). |
| **Configurando exportação governada ou rascunho de validação de `@CustomFields`** | Consulte a [Seção 6](#6-exportação-governada-e-rascunho-de-validação-customfields). |
| **Implementando `PUT` versionado, `PATCH` parcial (`@ResourceIntent`) ou `@WorkflowAction` com `Idempotency-Key`** | Vá direto à [Seção 7](#7-atualizações-intents-parciais-e-comandos-versionados). |
| **Integrando snapshots de estado, stats, lookups ou coleções filhas** | Consulte as [Seções 8 a 10](#8-snapshots-de-estado-stats-builders-e-coleções-filhas) e o checklist de PR. |

Se encontrar termos como *keyset cursor*, *advisory lock*, *fingerprint de comando* ou *presença explícita em `PATCH`*, consulte o [Glossário](#11-glossário) ao final.

---

## 1. O problema real: por que serviços CRUD artesanais quebram sob concorrência e governança

Em aplicações corporativas, o serviço de um recurso quase nunca falha no primeiro *happy path* — ele falha meses depois, sob carga real e auditoria:

- **Vazamento silencioso entre tenants ou unidades:** um desenvolvedor aplica o filtro de escopo no `GET /filter`, mas esquece de aplicá-lo no `GET /{id}`, no `/export`, no `/options/filter` ou no `/stats/group-by`.
- **Perda de atualização (*lost update*):** dois operadores editam o mesmo registro ao mesmo tempo; sem `@Version`, `If-Match` e lock transacional, o segundo `PUT` sobrescreve silenciosamente a aprovação do primeiro.
- **Duplicidade em retries de rede:** o cliente sofre *timeout* ao disparar `POST /{id}/actions/approve` e reenvia a requisição; sem recibo transacional idempotente no mesmo banco da mutação, a ação executa duas vezes ou rejeita o retry com falso conflito.
- **Ambiguidade em `PATCH` parcial:** um DTO comum não distingue *"o cliente não enviou o campo `observacao`"* de *"o cliente enviou explicitamente `observacao: null` para limpar o valor"*.
- **Paginação cara ou instável:** `OFFSET` alto degrada no banco e pula registros em listas concorrentes, enquanto paginação manual em memória explode o heap em exportações grandes.

O `praxis-metadata-starter` concentra essa infraestrutura inteira nas classes-base de serviço, deixando para o host apenas o que pertence ao domínio: escopo autenticado, regras de negócio e mapeamento.

```mermaid
flowchart TB
    Q["AbstractBaseQueryResourceService\nConsultas, Cursor Keyset, locate\nresolveResourceFilterAccessScope\nassertEntityAccessAllowed / assertEntitiesAccessAllowed\nenrichResponses, Stats (4 AUTO + 6 opt-in), Export\ntoResourceStateSnapshot, assertItemAccessible"]

    Q --> RO["AbstractReadOnlyResourceService\nRecursos somente leitura\n(views, catálogos, projeções)"]
    Q --> RW["AbstractBaseResourceService\nCiclo transacional de escrita\nprepareCreateValidationDraft / prepareUpdateValidationDraft\nexecuteVersionedMutation, deleteAllById"]
    RW -. "opt-in concorrência" .-> V["VersionedCreateUpdateResourceService\nupdate(id, dto, precondition)\nIf-Match + @Version + PESSIMISTIC_WRITE"]
    V -. "opt-in idempotência" .-> R["ResourceCommandIdempotencyStore\nJdbcResourceCommandReceiptStore\nPostgreSQL advisory lock + READ COMMITTED"]
```

> [!IMPORTANT]
> **Regra central:** o host fornece **regras de domínio**, **escopo autenticado** e **mapeamento**; jamais reimplemente na mão paginação por cursor, governança de exportação, verificação de `If-Match` ou tabela ad hoc de idempotência fora dos hooks canônicos do `AbstractBaseQueryResourceService` e `AbstractBaseResourceService`.

---

## 2. As 4 regras essenciais do modelo mental

1. **Uma base de consulta, uma camada de escrita:** toda leitura (item, filtro, cursor, `locate`, opções, stats, exportação e leitura contextual) nasce em `AbstractBaseQueryResourceService`; `AbstractBaseResourceService` acrescenta exclusivamente o ciclo transacional de criação, edição, exclusão e mutações versionadas.
2. **Autorização em duas fronteiras complementares:** `resolveResourceFilterAccessScope()` isola linhas no SQL em todas as consultas de coleção; `assertEntityAccessAllowed(E)` (e o hook em lote `assertEntitiesAccessAllowed(Collection<E>)`) protege leituras por chave, `by-ids`, atualizações e exclusões.
3. **Mutações versionadas são *fail-closed*:** recursos que implementam `VersionedCreateUpdateResourceService` exigem revisão persistida (`@Version` numérico), validam que a precondição `If-Match` pertence ao mesmo `ID` e revertem toda a transação se a revisão estiver ausente ou obsoleta (`428` / `400` / `412`).
4. **Idempotência de comando vive na mesma transação do domínio:** quando o cliente envia `Idempotency-Key`, o `JdbcResourceCommandReceiptStore` exige o **mesmo `DataSource` e o mesmo `PlatformTransactionManager`** da mutação em `READ COMMITTED`, garantindo que recibo e efeito de negócio sejam gravados ou revertidos atomicamente.

---

## 3. Antes vs. Depois: serviço CRUD manual vs. Core Resource Service versionado

### Antes (anti-pattern)

```java
// ANTI-PATTERN: PATCH confunde omissão com null, sem If-Match/@Version, sem idempotência transacional
@Transactional
public WorkOrderDTO patchOrder(Long id, Map<String, Object> rawPatch) {
    WorkOrder entity = repository.findById(id).orElseThrow();
    // 1. Não verifica escopo/tenant (assertEntityAccessAllowed ausente)
    // 2. Não verifica If-Match / @Version (sobrescreve edição concorrente)
    // 3. Map livre ignora @JsonProperty, aliases e validação tipada
    if (rawPatch.containsKey("description")) {
        entity.setDescription((String) rawPatch.get("description"));
    }
    return mapper.toDto(repository.save(entity));
}
```

### Depois (exemplo canônico compilável Java 21)

O exemplo abaixo compila com Java 21 e demonstra na prática três pilares do Core Resource Service:
1. **`PartialUpdateInput` + `ResourceStateCopySupport.copySuppliedPatchProperties(...)`** preservando a diferença entre campo omitido e `null` explícito, respeitando `@JsonProperty`;
2. **`CursorEncoder.BASE64_URL`** para codificação transport-safe sem padding;
3. **`ResourceCommandIdempotencyStore.Identity`** e **`JdbcResourceCommandReceiptStore`** vinculados ao mesmo `DataSource`/`PlatformTransactionManager` da mutação.

```java
package com.example.workforce.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.praxisplatform.uischema.command.JdbcResourceCommandReceiptStore;
import org.praxisplatform.uischema.command.ResourceCommandIdempotencyStore;
import org.praxisplatform.uischema.dto.PartialUpdateInput;
import org.praxisplatform.uischema.service.base.ResourceStateCopySupport;
import org.praxisplatform.uischema.util.CursorEncoder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

public final class CoreResourceServiceExample {

    private CoreResourceServiceExample() {
    }

    public static final class WorkOrderPatchInput extends PartialUpdateInput {
        private String description;
        private Integer priority;

        @JsonProperty("work_description")
        public String getDescription() {
            return description;
        }

        @JsonProperty("work_description")
        public void setDescription(String description) {
            this.description = description;
            supplied("work_description");
        }

        public Integer getPriority() {
            return priority;
        }

        public void setPriority(Integer priority) {
            this.priority = priority;
            supplied("priority");
        }
    }

    public static final class WorkOrderUpdateTarget {
        private String description;
        private Integer priority;

        @JsonProperty("work_description")
        public String getDescription() {
            return description;
        }

        @JsonProperty("work_description")
        public void setDescription(String description) {
            this.description = description;
        }

        public Integer getPriority() {
            return priority;
        }

        public void setPriority(Integer priority) {
            this.priority = priority;
        }
    }

    public static WorkOrderUpdateTarget applyTypedPatch(
            WorkOrderPatchInput patch,
            WorkOrderUpdateTarget currentDto,
            ObjectMapper objectMapper
    ) {
        // Copia apenas as propriedades efetivamente enviadas no JSON (preservando omissão vs. null/false/0)
        ResourceStateCopySupport.copySuppliedPatchProperties(patch, currentDto, objectMapper);
        return currentDto;
    }

    public static String encodeCursorTuple(String rawTuple) {
        return CursorEncoder.BASE64_URL.encode(rawTuple);
    }

    public static ResourceCommandIdempotencyStore createReceiptStore(
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper
    ) {
        // Exige o mesmo DataSource do transactionManager JDBC/JPA e tabela instalada via db/praxis-command-receipts.sql
        return new JdbcResourceCommandReceiptStore(jdbcTemplate, transactionManager, objectMapper);
    }

    public static ResourceCommandIdempotencyStore.Identity buildReceiptIdentity(
            String tenantScope,
            String actor,
            String itemId,
            String commandId,
            String idempotencyKey
    ) {
        return new ResourceCommandIdempotencyStore.Identity(
                tenantScope,
                actor,
                "workforce.work-orders",
                itemId,
                commandId,
                idempotencyKey
        );
    }
}
```

| Aspecto | Antes (serviço manual) | Depois (Core Resource Service) |
|---|---|---|
| **Isolamento de linhas** | Depende de lembrar o `WHERE` em cada método | `resolveResourceFilterAccessScope()` + `assertEntityAccessAllowed` / `assertEntitiesAccessAllowed` em todas as rotas |
| **`PATCH` parcial** | Confunde campo omitido com `null` ou usa `Map` sem tipo | `PartialUpdateInput` + `ResourceStateCopySupport.copySuppliedPatchProperties` com nomes JSON públicos |
| **Concorrência (`If-Match`)** | Sobrescritas silenciosas | `VersionedCreateUpdateResourceService` + `PESSIMISTIC_WRITE` + `428`/`400`/`412` + `ETag` forte |
| **Retries de comando** | Execução dupla ou erro falso em retry | `JdbcResourceCommandReceiptStore` na mesma transação `READ COMMITTED` + advisory lock PostgreSQL |
| **Paginação e posição** | `OFFSET` lento ou carga em memória | Cursor keyset (`after`/`before`, `size + 1`) + `locate` zero-based em SQL |

---

## 4. Identidade, paginação por cursor e `locate`

- **Opt-in e componentes de identidade:** o opt-in continua sendo `supportsCursorPagination()`. `getIdentityPaths()` detecta automaticamente `@Id`, `@EmbeddedId` e identidades com múltiplos componentes, podendo ser sobrescrito para mapeamentos explícitos. O sort público `id` expande para esses componentes, e o cursor acrescenta os componentes da identidade como desempate determinístico às demais ordenações.
- **Formato e segurança do token:** os tokens usam `CursorEncoder.BASE64_URL` sem padding, prefixados por uma assinatura da ordenação (`sortSignature`) e com valores separados por `:`; os caracteres literais `%`, `:` e `~` são escapados (`%25`, `%3A`, `%7E`), `""` (string vazia) é codificada como `%00` e `~` representa `null`.
  - Na ordenação apenas pela identidade, o token contém exatamente seus componentes;
  - Nas demais ordenações, contém a tupla completa de ordenação (incluindo o desempate), permitindo continuar navegando mesmo se a linha que originou o token for excluída;
  - Mantenha o mesmo filtro e sort durante a navegação e reinicie os tokens quando qualquer um mudar;
  - Os tokens são **opacos** para consumidores e **não concedem acesso**: o servidor reaplica o escopo de autorização em cada consulta.
- **Semântica de consistência e restrições de sort:**
  - A ordenação determinística não cria um snapshot MVCC entre requisições: inserções e alterações concorrentes nos campos de sort podem alterar o conjunto observado. Relatórios de auditoria que exijam um instante contábil congelado precisam de uma projeção ou snapshot governado pelo domínio.
  - Ordenação por coleção `1:N` é rejeitada; publique uma projeção com valor escalar agregado.
- **Navegação `after`/`before`, nulos e `EntityManager`:**
  - `after` e `before` são mutuamente exclusivos. A consulta usa predicado lexicográfico, janela de `size + 1` e ordenação invertida para navegação anterior — sem posição em memória nem deslocamento `OFFSET` SQL.
  - Nulos são ordenados explicitamente: ao final por padrão, ou conforme `Sort.NullHandling` explícito.
  - No fallback com repositório JPA e sem `EntityManager` no serviço, a consulta aplica a mesma ordenação Criteria explícita do boundary (incluindo precedência de nulos e navegação reversa); o `Sort` nativo do banco não decide a ordem. Consultas `distinct` nesse fallback exigem composição com `EntityManager` para projetar as expressões de ordenação junto da entidade (obrigatório em filtros relacionais que deduplicam resultados).
- **`locate`:** consulta o item dentro do filtro/escopo atual e conta em SQL os registros anteriores. O índice retornado é baseado em zero e não materializa a coleção inteira.

Para o contrato HTTP completo de filtros e paginação, consulte [Filtros e Paginação](FILTROS-E-PAGINACAO.md).

---

## 5. Autorização por escopo, guardas em lote e enriquecimento (`enrichResponses`)

- **`resolveResourceFilterAccessScope()`:** obrigatório para hosts que isolam linhas (tenant, órgão, unidade ou titular). Governa coleções, `includeIds` no filtro, cursor, `locate`, option sources, stats e exportação.
- **`assertEntityAccessAllowed(E)`:** executa após o lookup por chave em leituras de item, `by-ids`, atualizações e exclusões. O host lança sua exceção de acesso negado (`403`); linha inexistente resulta em `404`.
  - Leituras `by-ids` e exclusões exigem existência de **todos** os IDs informados;
  - `includeIds` do filtro é diferente: chaves fora do escopo são simplesmente ignoradas;
  - `deleteAllById(Collection<ID>)` valida todos os alvos antes de executar hooks, adquire locks em ordem estável (evitando deadlocks) e preserva a ordem solicitada ao executar `beforeDelete`/`afterDelete` por item na mesma transação.
- **`assertEntitiesAccessAllowed(Collection<E>)`:** guardas de coleção podem sobrescrever este método para carregar fatos compartilhados de autorização em lote (o default delega para `assertEntityAccessAllowed(E)` por entidade). Página, cursor, `includeIds` e exportação passam por essa fronteira, mantendo obrigatórios o escopo SQL de `ResourceFilterAccessScope` e a guarda de lookup individual. **Nunca** mantenha grants em cache global entre requisições ou órgãos.
- **`enrichResponses(List<ResponseDTO>)`:** recebe o lote de projeções para enriquecimento em batch (evitando N+1). É chamado uma única vez por resultado de item, coleção, filtro, cursor e exportação, além de integrar as respostas de `create`/`update`. Não substitui autorização nem pode alterar a revisão persistida.

---

## 6. Exportação governada e rascunho de validação (`CustomFields`)

### Exportação governada no serviço

O executor de exportação é fornecido pela auto-configuração do starter (CSV, JSON e Excel). O serviço anuncia suporte quando existe executor registrado e pelo menos um campo permitido. O limite padrão síncrono é de **10.000 linhas por formato** — sobrescreva `maxExportRows(CollectionExportFormat)` para um teto específico do recurso (`maxRows` solicitado deve ser positivo e nunca ultrapassar o limite publicado em capabilities).

| Escopo | Conjunto consultado |
|---|---|
| `AUTO` | `SELECTED` se houver seleção explícita; caso contrário `FILTERED` |
| `SELECTED` | Chaves explícitas dentro do escopo obrigatório; seleção de todos os correspondentes reaplica o filtro e subtrai `excludedKeys` |
| `FILTERED` | Filtro funcional combinado ao escopo obrigatório |
| `CURRENT_PAGE` | Filtro e escopo com `pageIndex` baseado em zero (ou `pageNumber` baseado em um) e `pageSize` positivo |
| `ALL` | Todo o escopo obrigatório, independentemente do filtro funcional |

- Chaves simples e compostas são convertidas pelo contrato canônico, e a resposta publica `metadata.effectiveScope`, `metadata.maxRows` e `metadata.truncated` (sem carregar a coleção inteira em memória para cortar depois).
- `resolveExportSort` aceita `Sort`, strings `campo,asc|desc`, listas dessas strings e objetos `{property, direction}`; caminhos inválidos falham na execução JPA.
- **`defaultExportFields()` vs. `exportFields()` vs. `governedExportFields()`:**
  - `defaultExportFields()` seleciona propriedades anotadas com `@UISchema(tableHidden = false)` por `order` (quando `includeTableHiddenExportFieldsByDefault` é `true`, o serviço parte de `allExportableFields()` em vez de `defaultExportFields()`), inferindo data (`dd/MM/yyyy`), data/hora (`dd/MM/yyyy HH:mm`), moeda (`CURRENCY_INPUT`, sem inferir moeda de negócio) e rótulos de booleanos; `BigDecimal` isolado **não** é classificado automaticamente como moeda.
  - `exportFields()` é o hook de curadoria explícita (onde o host deve declarar moeda, locale e fuso quando houver significado de negócio; sem moeda explícita, usa-se a moeda do locale efetivo).
  - `governedExportFields()` reaplica as restrições de governança **mesmo sobre listas sobrescritas**: `@DomainGovernance(exportable = false)` e a tag `NON_EXPORTABLE` bloqueiam a exportação. O executor reconcilia os campos solicitados pelo cliente com essa allowlist, preservando o *value path* e a apresentação canônicos (`tableHidden` controla apenas a seleção padrão, nunca autorização).
- **Travessia profunda e tipos opacos:** a governança percorre tipos genéricos em listas, mapas, arrays, `Optional` e objetos de valor (inclusive getters e subtipos concretos). Exportar um objeto pai inteiro é bloqueado se qualquer filho for restrito, mas um caminho explícito para um filho permitido continua válido. Tipos opacos (`Object`, mapas sem tipo, `JsonNode`, `@JsonAnyGetter`/`@JsonValue`) exigem projeção tipada de exportação, e serializadores customizados do host devem respeitar a mesma governança.
- **Avisos de truncamento e CORS:** quando há corte por limite, `warnings` / `X-Export-Warnings` e `X-Export-Truncated` informam o truncamento ao consumidor. Em hosts com CORS, exponha esses headers na configuração CORS existente — o starter não redefine o CORS do host. Veja o contrato HTTP completo em [Exportação de Coleções](COLLECTION-EXPORT.md).

### Rascunho efetivo para validação de campos dinâmicos (`@CustomFields`)

- O request é capturado e suas guardas primitivas são verificadas antes dos hooks de negócio.
- Quando uma expressão JSON Logic observa `draft`:
  - **`prepareCreateValidationDraft(CreateDTO dto, E candidate)`** pode hidratar o candidato novo e devolver uma projeção DTO autorizada;
  - **`prepareUpdateValidationDraft(ID id, E candidate, UpdateDTO dto)`** recebe uma cópia destacada (após verificação de acesso e `If-Match`), conservando o estado persistido em `entity`.
- Por padrão, `prepareCreateValidationDraft` retorna o próprio `dto`, enquanto `prepareUpdateValidationDraft` aplica o update na cópia destacada e retorna `toResponse(candidate)` (fazendo fallback para `dto` se `null`); as regras são avaliadas **antes** dos hooks de negócio e do `save`. Os preparos **não podem** persistir, alterar entidades gerenciadas nem disparar efeitos colaterais.
- Escritas especializadas reaproveitam `validatePreparedCustomFieldsForUpdate(prepared, id, existing, dto)` e preservam os valores *read-only* retornados; a avaliação em lote usa a mesma preparação. Para raízes JSON Logic, omissão opcional e `CustomFieldValidationRules.validate`, consulte [Ponte de Regras Governadas e Campos Dinâmicos](GOVERNED-RULE-BRIDGE.md).

---

## 7. Atualizações, intents parciais e comandos versionados

```mermaid
sequenceDiagram
    participant C as Cliente<br/>HTTP
    participant Ctrl as Query<br/>Controller
    participant Store as ReceiptStore<br/>(JDBC)
    participant Svc as Resource<br/>Service
    participant DB as Banco<br/>Operacional

    C->>Ctrl: POST /{id}/actions/approve<br/>If-Match + Idempotency-Key
    Ctrl->>Ctrl: Valida precondição e ID<br/>(428 ausente / 400 inválida<br/>ou Idempotency-Key em branco)
    alt Idempotency-Key sem store
        Ctrl-->>C: 503 Service Unavailable
    else Store configurado
        Ctrl->>Store: execute(identity, fingerprint,<br/>authorize, mutation)
        Store->>DB: Contexto JPA limpo + READ COMMITTED<br/>+ pg_advisory_xact_lock(scopeHash)
        Store->>Svc: authorize() → findById(id)
        alt Recibo com mesmo fingerprint
            Store-->>Ctrl: Replay histórico<br/>(sem reexecutar mutação)
            Ctrl-->>C: 200 OK (ETag histórico +<br/>Cache-Control: no-transform)
        else Fingerprint diferente
            Store-->>C: 409 Conflict
        else Cache miss autorizado
            Store->>Ctrl: GovernedResourceCommandExecutor<br/>(availability)
            Ctrl->>Svc: executeVersionedMutation(<br/>id, precondition, mutator)
            Svc->>DB: PESSIMISTIC_WRITE + acesso<br/>+ @Version (412 se obsoleta)
            Svc->>DB: Mutação + @CustomFields<br/>+ save / flush / refresh
            Store->>DB: Grava recibo<br/>(mesma tx READ COMMITTED)
            Ctrl-->>C: 200 OK (novo ETag forte +<br/>Cache-Control: no-transform)
        end
    end
```

### Ciclo versionado no serviço (`VersionedCreateUpdateResourceService`)

- Serviços que optam por concorrência explícita implementam `VersionedCreateUpdateResourceService`; a base fornece o método concreto `update(ID id, UpdateDTO dto, ResourceVersionUpdatePrecondition<ID> precondition)`.
- `getEntityResourceVersion(E)` detecta `@Version` numérico em field ou getter (inclusive herdado) com cache de introspecção por classe. Um recurso versionado sem revisão persistida falha e reverte a mutação.
- **Ciclo transacional:** exige transação de escrita e contexto de persistência limpo antes das primeiras leituras, adquire `PESSIMISTIC_WRITE`, verifica acesso e compara a revisão sob o lock. Em seguida executa hooks e mapper, preserva campos dinâmicos *read-only*, salva, faz flush/refresh e captura corpo + revisão após o último hook modificador.
  - Sobrescreva `usePessimisticLockOnVersionedWrite()` retornando `false` para optar por controle puramente otimista (mantendo a comparação e o flush antes de reportar sucesso).
  - Sem `EntityManager`, a porta de repositório continua utilizável, mas o adaptador do host deve fornecer sua própria garantia transacional.
- **Comandos e intents (`executeVersionedMutation`):**
  - Implemente um método público `@Transactional` no serviço e delegue para `executeVersionedMutation(id, precondition, Consumer<E>)` ou `executeVersionedMutation(id, precondition, BiConsumer<E, E>)` (que entrega uma cópia anterior independente e a entidade atual).
  - A cópia padrão (`snapshotBeforeMutation`) separa coleções, mapas, arrays aninhados, nós JSON, datas e `@Embeddable`, preservando ciclos. Em campos anotados com associações JPA (`@ManyToOne`, `@OneToOne`, `@OneToMany`, `@ManyToMany` e `@ElementCollection`), proxies *lazy* não inicializados são copiados como `null` e associações inicializadas recebem cópia rasa; proxies Hibernate não inicializados fora dessas anotações, tipos mutáveis não suportados e grafos acima de `10.000` objetos falham antes do mutator — nesses casos, sobrescreva `snapshotBeforeMutation(E)` com uma cópia anterior independente e limitada ao domínio (sem inicializar grafos indiscriminadamente).
  - O helper **não** inventa um `UpdateDTO` nem dispara hooks de edição ordinária em nome de um comando de negócio.
  - Quando `@CustomFields` e o validador nativo estão configurados, o helper captura o estado anterior e valida a projeção DTO resultante antes do save final (`entity` = estado anterior autorizado; `draft` = projeção atual). Efeitos do callback devem participar da mesma transação para que uma rejeição reverta eventuais flushes intermediários.
- **Intents parciais tipados (`PartialUpdateInput`):**
  - `ResourceStateCopySupport.copySuppliedPatchProperties(patch, dto, objectMapper)` copia apenas as propriedades efetivamente fornecidas, distinguindo omissão de `null`, `false` e `0`.
  - A presença usa o nome público JSON (incluindo `@JsonProperty`, aliases admitidos e a estratégia de nomes do `ObjectMapper` HTTP); os setters de `PartialUpdateInput` registram o nome público canônico mesmo quando o JSON chega por alias. A sobrecarga de dois argumentos usa a configuração Jackson padrão. Autorização dos campos e nulabilidade permanecem sob responsabilidade do contrato e do serviço de domínio.

### Helpers de comando no Controller

- Use no Controller:
  - `executeVersionedItemCommand(actionId, id, ifMatch, idempotencyKey, payload, mutation)` — retorna `RestApiResponse<ResponseDTO>` com `_links`, `ETag` forte e `Cache-Control: no-transform`;
  - `executeVersionedItemCommandDirect(...)` — variante sem envelope (`ResponseEntity<B>` / `ResponseEntity<ResponseDTO>`), preservando `ETag` e mapeando rejeições para `ResponseStatusException`;
  - `executeVersionedItemPatch(intentId, id, ifMatch, mutation)` e `executeVersionedItemPatchDirect(...)` — atalhos para `@ResourceIntent` parcial.
- O executor governado (`GovernedResourceCommandExecutor`) aplica *availability*; a mutação continua responsável pela autorização transacional.
- O envelope preserva o `ETag` forte da revisão capturada e `Cache-Control: no-transform` (emitindo por padrão `no-cache, no-store, max-age=0, must-revalidate, no-transform` via `withResourceVersion`), sem releitura adicional para buscar uma revisão mais nova.
- **Códigos HTTP de precondição:** ausente → `428 Precondition Required`; malformada/inválida → `400 Bad Request`; obsoleta → `412 Precondition Failed`. A base verifica que a precondição está vinculada ao **mesmo ID** passado ao método — uma precondição de outro item nunca autoriza a escrita.

### Recibos idempotentes opcionais (`JdbcResourceCommandReceiptStore`)

- Registre um bean `ResourceCommandIdempotencyStore`. A implementação PostgreSQL `JdbcResourceCommandReceiptStore` recebe `(JdbcTemplate, PlatformTransactionManager, ObjectMapper)` — ou um 4º argumento com o nome validado da tabela (inclusive qualificado por schema, no padrão `[a-z_][a-z0-9_]*(\.[a-z_][a-z0-9_]*)?`; default `praxis_resource_command_receipts`).
- Instale explicitamente `classpath:db/praxis-command-receipts.sql` via migração do host (Flyway/Liquibase); o starter nunca cria tabelas nem aplica migrações automaticamente.
- **Isolamento e atomicidade:**
  - A chave de recibo (`ResourceCommandIdempotencyStore.Identity`, com `Idempotency-Key` de até 256 caracteres e não em branco; um header não-nulo composto apenas por espaços lança `IllegalArgumentException` → `400 Bad Request` no controller em vez de ser ignorado ou retornar `503`) isola escopo confiável, ator autenticado, `resourceKey`, `resourceId`, `commandId` e `Idempotency-Key`. O fingerprint inclui `payload` e `If-Match`.
  - O construtor exige que o `JdbcTemplate` e o `PlatformTransactionManager` (JDBC ou JPA) apontem para o **mesmo objeto `DataSource`** e o mesmo banco; em execução, verifica que a conexão efetivamente vinculada é transacional, *writable* e está em `READ COMMITTED`.
  - Transações externas *read-only* ou com outro nível de isolamento são rejeitadas. Com JPA, um contexto de persistência sujo é rejeitado **antes** da consulta de autorização para impedir *autoflush* anterior à governança.
  - Um *advisory lock* transacional PostgreSQL serializa retries concorrentes antes do lock de domínio; mutação e gravação do recibo ocorrem na mesma transação `READ COMMITTED`.
- **Comportamento de replay e erros:**
  - Replay devolve corpo e revisão históricos antes das guardas de uma nova transição e **não** renova o `ETag`, mas ainda executa `authorize` (verificando o acesso atual ao item) dentro da transação do recibo. Implementações customizadas da SPI devem sempre executar `authorize` antes de ler/devolver recibos e invocar `mutation` apenas em cache miss autorizado.
  - Mesma `Idempotency-Key` com `payload` ou `If-Match` diferente → `409 Conflict`.
  - `Idempotency-Key` enviada sem bean `ResourceCommandIdempotencyStore` configurado → `503 Service Unavailable` (sem executar a mutação).
- **Identidade do ator e retenção:** `resourceCommandActor()` lê o `Principal` do Servlet (com fallback `"anonymous"` apenas para escopo público); hosts com autenticação própria devem sobrescrever esse hook com a identidade confiável e nunca aceitar ator/tenant livremente no payload. A retenção/expurgo dos recibos e a coordenação de efeitos externos pertencem ao host (nunca remova um recibo enquanto retries ainda forem válidos).

---

## 8. Snapshots de estado, stats, builders e coleções filhas

- **Snapshots de estado (`toResourceStateSnapshot(E)`):**
  - Sobrescreva `toResourceStateSnapshot(E)` no serviço para expor o estado de domínio usado por regras de disponibilidade (`@UiSurface` / `@WorkflowAction`).
  - O provider padrão `ResourceServiceDelegatingStateSnapshotProvider` localiza o serviço pelo `getResourceKey()` (derivado de `resolveResourceKey()`), converte o ID e delega ao método transacional que valida existência e acesso. Declare a mesma chave semântica do Controller no serviço/entidade ou no hook de resolução — chaves ambíguas falham explicitamente. O provider pode ser substituído por bean do host, e `ResourceStateSnapshotScope` deduplica consultas por requisição e recurso.
- **Descoberta leve de item (`assertItemAccessible(id)`):**
  - Discovery de item (`/{id}/surfaces`, `/{id}/actions`, `/{id}/capabilities`) e consultas de coleções filhas validam o item pai via `assertItemAccessible(id)`.
  - Enquanto o default da interface delega a `findById(id)`, `AbstractBaseQueryResourceService` evita a montagem e o `enrichResponses` do DTO quando o serviço não sobrescreve `findById(ID)` (validando existência e acesso via `findEntityById` e semeando o snapshot no `ResourceStateSnapshotScope` corrente). Overrides do host (inclusive por proxies de interface) preservam suas verificações. Não há cache de autorização entre requisições nem compartilhamento entre itens.
- **Modos de stats (`StatsSupportMode`):**
  - Os **4 modos descritivos** (`groupBy`, `timeSeries`, `distribution`, `comparison`) retornam `StatsSupportMode.AUTO` automaticamente quando o `StatsFieldRegistry` do recurso não está vazio (elegibilidade de campos, infraestrutura e limites continuam definindo as capabilities executáveis).
  - Os **6 modos analíticos avançados** (`inference`, `anomaly`, `simulation`, `counterfactual`, `hierarchy`, `flow`) retornam `StatsSupportMode.DISABLED` por padrão e exigem opt-in explícito no serviço.
- **Builders de authoring:**
  - `EntityLookupDescriptor.directoryBuilder(entityKey, codePath, descriptionPaths...)` (ou `directoryBuilderFromDto(...)`) configura política de seleção, capabilities de leitura, drawer de detalhe, display directory e filtros. Informe status, política de seleção, dependências e surfaces reais (a surface default `detail` precisa existir no recurso referenciado). `LookupCapabilities.standardDirectory()` não anuncia create/edit, favoritos nem histórico privado.
  - `ReactiveDeterminationDefinition.forResource(id, createOperationId, updateOperationId, determinationOperationId)` inicia o builder com os dois modos de formulário e IDs explícitos; os bindings usam JSON Pointer e as rotas/schemas são resolvidos pelo compilador canônico sem heurística de nomes.
- **Coleções filhas (`filterRelatedChildResource`):**
  - Valida acesso ao item pai (`assertItemAccessible(parentId)`), exige `page >= 0` e `size` entre `1` e `200`, valida que `childPath` é um caminho local absoluto (iniciando com `/`, sem `//`, `?` ou `#`), vincula o `FilterDTO` filho via `parentBinder` e retorna a página com link `collection`.
  - O serviço filho mantém seu próprio `resolveResourceFilterAccessScope()`, e o header `X-Data-Version` publicado na resposta vem do **serviço filho**, nunca do pai.

---

## 9. Quando usar cada hook do Core Resource Service

| Necessidade do recurso | Hook / contrato canônico | Evite fazer |
|---|---|---|
| **Isolamento multi-tenant ou por unidade** | Sobrescrever `resolveResourceFilterAccessScope()` + `assertEntityAccessAllowed(E)` (e `assertEntitiesAccessAllowed` para batch) | Filtrar manualmente apenas em um endpoint ou cachear grants globalmente |
| **Carregar contagens ou rótulos derivados sem N+1** | Sobrescrever `enrichResponses(List<ResponseDTO>)` | Fazer queries por item dentro do mapper ou sobrescrever `findById(ID)` sem necessidade |
| **Edição parcial governada (`@ResourceIntent`)** | `PartialUpdateInput` + `ResourceStateCopySupport.copySuppliedPatchProperties(...)` + `executeVersionedItemPatch` | Receber `Map<String, Object>` livre ou reutilizar `UpdateDTO` completo para patch |
| **Transição de negócio com `If-Match` e `Idempotency-Key`** | `executeVersionedMutation(...)` + `executeVersionedItemCommand(...)` + `JdbcResourceCommandReceiptStore` | Salvar entidade sem `@Version`, sem lock ou usando cache em memória para idempotência |
| **Listas grandes com paginação estável** | `supportsCursorPagination()` = `true` + `getIdentityPaths()` | Depender de `OFFSET` alto ou paginar lista completa em memória |
| **Exportação customizada de campos e limites** | `exportFields()` + `maxExportRows(format)` | Ignorar `@DomainGovernance(exportable = false)` ou exportar `JsonNode`/`Object` sem projeção |

---

## 10. Checklist de revisão de PR e fronteira de responsabilidades

### Checklist objetivo para revisão de PR

- [ ] Serviços multi-tenant sobrescrevem **tanto** `resolveResourceFilterAccessScope()` quanto `assertEntityAccessAllowed(E)` (sem cache global de grants)?
- [ ] `enrichResponses(List<ResponseDTO>)` é usado para enriquecimento em lote sem alterar a revisão persistida nem substituir autorização?
- [ ] Recursos mutáveis com concorrência implementam `VersionedCreateUpdateResourceService`, possuem `@Version` numérico na entidade e usam `executeVersionedMutation` + `executeVersionedItemCommand`/`Patch`?
- [ ] Quando `Idempotency-Key` é suportada, `classpath:db/praxis-command-receipts.sql` está nas migrações do host, `JdbcResourceCommandReceiptStore` usa o mesmo `DataSource`/`PlatformTransactionManager` e `resourceCommandActor()` retorna o principal autenticado real?
- [ ] Intents parciais usam `PartialUpdateInput` chamando `supplied("<wireName>")` em cada setter e `ResourceStateCopySupport.copySuppliedPatchProperties`?
- [ ] Campos restritos têm `@DomainGovernance(exportable = false)` e não vazam por objetos pai ou tipos opacos (`Object`/`JsonNode`) na exportação?
- [ ] Consultas com `distinct` + cursor possuem `EntityManager` disponível no serviço e evitam sort por coleções `1:N`?

### O que o starter garante automaticamente vs. o que depende do host

| Responsabilidade | Starter (`praxis-metadata-starter`) | Host (aplicação corporativa) |
|---|---|---|
| **Cursor keyset (`after`/`before`, `size + 1`, tie-breaker, escape `~`/`:`/`%`) e `locate` SQL** | Garante automaticamente em `AbstractBaseQueryResourceService`. | Optar via `supportsCursorPagination()` e manter `EntityManager` para `distinct`. |
| **Reaplicação de `@DomainGovernance(exportable = false)` e bloqueio de tipos opacos** | Garante em `governedExportFields()` mesmo sobre `exportFields()` sobrescrito. | Declarar `@DomainGovernance`, curar moeda/locale/fuso em `exportFields()` e expor headers CORS. |
| **Validação de `If-Match` (`428`/`400`/`412`), vínculo ao ID, `PESSIMISTIC_WRITE` e `ETag` forte** | Garante em `VersionedCreateUpdateResourceService` + `AbstractResourceQueryController`. | Declarar `@Version` numérico na entidade e usar `executeVersionedMutation` em `@Transactional`. |
| **Serialização de retries (advisory lock), `READ COMMITTED`, check de contexto JPA sujo e `409`/`503`** | Garante em `JdbcResourceCommandReceiptStore` e `AbstractResourceQueryController`. | Instalar `db/praxis-command-receipts.sql`, registrar o bean com o mesmo `DataSource`/`TransactionManager`, sobrescrever `resourceCommandActor()` se necessário e gerir retenção. |
| **Escopo de acesso por linha/tenant e políticas de domínio** | Invoca `resolveResourceFilterAccessScope()` e `assertEntityAccessAllowed` em todas as rotas. | **Obrigatório no host:** implementar corretamente as regras de isolamento e nunca cachear grants globalmente. |

---

## 11. Glossário

| Termo | Definição prática |
|---|---|
| **Keyset cursor** | Estratégia de paginação baseada em predicados lexicográficos sobre a tupla de ordenação + chave primária (`size + 1`), evitando `OFFSET` SQL e saltos em listas grandes. |
| **Presença explícita (`PartialUpdateInput`)** | Rastreamento dos nomes públicos JSON efetivamente enviados pelo cliente em um `PATCH`, diferenciando campo omitido de `null`, `false` ou `0`. |
| **Precondição vinculada ao ID** | Garantia de que o `ETag` enviado em `If-Match` pertence ao mesmo `ID` alvo da mutação; um `ETag` válido de outro registro nunca autoriza escrita. |
| **Fingerprint de comando** | Hash determinístico sobre `payload` e `If-Match` usado pelo `ResourceCommandIdempotencyStore` para distinguir um retry legítimo (replay) de reuso indevido da mesma `Idempotency-Key` (`409 Conflict`). |
| **Advisory lock transacional** | Lock leve de escopo de transação no PostgreSQL adquirido pelo `JdbcResourceCommandReceiptStore` sobre o hash da identidade do recibo para serializar retries concorrentes antes do lock de domínio. |
| **Tipo opaco na exportação** | Propriedade sem estrutura tipada inspecionável (`Object`, `Map` sem tipo, `JsonNode`, `@JsonAnyGetter`/`@JsonValue`) bloqueada pela governança até receber projeção tipada. |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Guia 01 — Backend para Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) — criação de um recurso completo do zero;
- [Guia 02 — Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md) — endpoints herdados e contratos de controller;
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — `/filter`, `/filter/cursor`, `/locate` e `@Filterable`;
- [Exportação de Coleções](COLLECTION-EXPORT.md) — contrato HTTP de `POST /export`, formatos e headers;
- [Ponte de Regras Governadas e Campos Dinâmicos](GOVERNED-RULE-BRIDGE.md) — validação de `@CustomFields` e erros `400`/`409`/`422`;
- [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md) — `assertItemAccessible(id)` e leitura contextual compacta;
- [Adoção de Disponibilidade Corporativa](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `ResourceStateSnapshot` e rules de availability;
- [Especificação de Conformidade](../spec/CONFORMANCE.md) · [Hub de Conceitos Fundamentais](../concepts/index.md).

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **HTTP, Concorrência e Idempotência:** [RFC 9110 — HTTP Semantics (`ETag`, `If-Match`, `409`, `412`, `Cache-Control: no-transform`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 6585 (`428 Precondition Required`)](https://datatracker.ietf.org/doc/html/rfc6585) · [IETF Draft — `Idempotency-Key` HTTP Header](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/) · [RFC 4648 §5 — Base64url](https://datatracker.ietf.org/doc/html/rfc4648)
- **Patch, Persistência e Arquitetura:** [RFC 7396 — JSON Merge Patch](https://datatracker.ietf.org/doc/html/rfc7396) (contraste com presença explícita em `PartialUpdateInput`) · [Jakarta Persistence (`@Version`, `PESSIMISTIC_WRITE`)](https://jakarta.ee/specifications/persistence/) · [Patterns of Enterprise Application Architecture (Optimistic/Pessimistic Offline Lock, Unit of Work)](https://martinfowler.com/eaaCatalog/)

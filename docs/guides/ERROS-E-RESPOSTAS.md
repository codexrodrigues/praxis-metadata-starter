# Erros e Envelope de Respostas

Este guia ensina como funcionam o **envelope HTTP canônico de sucesso** (`RestApiResponse<T>`), o **envelope estruturado de falhas** (`CustomProblemDetail` / RFC 7807), as **falhas governadas de recurso** (`ResourceOperationFailure`) e o mapeamento central do **`GlobalExceptionHandler`** no `praxis-metadata-starter`.

O foco aqui é **como a aplicação comunica sucesso, restrição de campo e falha de forma previsível, segura e legível por máquinas e humanos**. Para assuntos vizinhos, use os guias irmãos:

- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) — diferença entre escrita cadastral, surface, comando de negócio e disponibilidade;
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — erros de payload de filtro (`FILTER_PAYLOAD_INVALID`) e ordenação (`INVALID_SORT_FIELD`);
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md) — protocolo e exceções específicas de operações em lote;
- [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md) — como publicar bloqueios antecipados em `/capabilities` antes mesmo de o usuário acionar um comando.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender o problema que o envelope único e o `GlobalExceptionHandler` resolvem | [1. O problema: quando cada erro fala um idioma diferente (ou vaza SQL)](#1-o-problema-quando-cada-erro-fala-um-idioma-diferente-ou-vaza-sql) |
| Guardar os princípios antes de escrever código | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste imediato entre `catch` artesanal e falha governada | [3. Antes e depois: exceção crua vs. falha governada](#3-antes-e-depois-exceção-crua-vs-falha-governada) |
| Entender `RestApiResponse`, `CustomProblemDetail`, `ResourceOperationFailure`, comandos e `traceId` | [4. Guia prático dos envelopes e falhas governadas](#4-guia-prático-dos-envelopes-e-falhas-governadas) |
| Consultar a tabela completa de todas as exceções mapeadas pelo starter | [5. Referência completa do `GlobalExceptionHandler`](#5-referência-completa-do-globalexceptionhandler) |
| Escolher qual exceção lançar em cada cenário | [6. Quando usar vs. quando não usar](#6-quando-usar-vs-quando-não-usar) |
| Revisar um PR e saber o que o starter já protege sozinho | [7. Lista de verificação para revisão](#7-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#8-glossário).

---

## 1. O problema: quando cada erro fala um idioma diferente (ou vaza SQL)

Imagine duas cenas cotidianas em um sistema de RH:

1. Uma analista preenche o formulário de cadastro de colaborador e digita uma **matrícula que já existe** no banco.
2. Na aba ao lado, outro colega tenta aprovar um registro cujo valor acabou de ser alterado por um terceiro usuário segundos antes (conflito de versão).

Quando uma API Spring Boot não tem um contrato único de respostas e erros, três dores aparecem imediatamente:

- **Vazamento técnico para o cliente:** uma `DataIntegrityViolationException` sem tratamento devolve ao navegador detalhes internos como `ERROR: duplicate key value violates unique constraint "uk_emp_registration" on table "tb_employees"` — expondo nomes de tabelas/constraints e exibindo uma mensagem incompreensível para o usuário.
- ***Parsing* frágil no frontend:** um controller devolve `Map.of("erro", "...")`, outro devolve texto puro e outro retorna o JSON padrão do Spring Boot. O frontend acaba cheio de `if (err.message.includes("matrícula"))` para tentar adivinhar qual campo destacar em vermelho.
- **Perda de contexto para IA, Cockpit e suporte:** um conflito de concorrência (`412`) vira `500` genérico, ou uma validação de negócio volta sem código estável (`code`), sem campo alvo (`target`) e sem identificador de correlação (`traceId`) para achar o erro nos logs.

### O que muda com o contrato unificado do `praxis-metadata-starter`

No `praxis-metadata-starter`, **toda resposta da superfície canônica segue um único envelope previsível** (`RestApiResponse<T>`), e toda falha é traduzida pelo **`GlobalExceptionHandler`** para **`CustomProblemDetail`** — implementação tipada do padrão aberto **[RFC 7807](https://datatracker.ietf.org/doc/html/rfc7807)** / **[RFC 9457 — Problem Details for HTTP APIs](https://datatracker.ietf.org/doc/html/rfc9457)** (o mesmo padrão nativo adotado pelo `ProblemDetail` do Spring Framework 6+):

- No **sucesso**, o consumidor sabe exatamente onde ler os dados (`data`), quais campos têm restrição de visualização/mascaramento (`_fieldAccess`) e quais ações de navegação **HATEOAS** ([Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html)) existem (`_links`).
- Na **falha**, o runtime Angular (`@praxisui/dynamic-form`), o Cockpit e os agentes de IA leem status HTTP canônico ([RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110) e [RFC 6585 — `428`](https://datatracker.ietf.org/doc/html/rfc6585#section-3)), `errors[].category`, `errors[].code` e `errors[].target` (incluindo violações do [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/)) para destacar o campo exato, diferenciar validação de concorrência/permissão e evitar vazamento de SQL/stack traces ([OWASP API Security Top 10](https://owasp.org/API-Security/)) — enquanto o suporte correlaciona o incidente nos logs pelo `traceId` (alinhado ao [W3C Trace Context](https://www.w3.org/TR/trace-context/) e `X-Correlation-ID`).

### De onde a resposta sai e para onde vai

```mermaid
flowchart LR
    SRC["Controller / Service / JPA / Rules / Bulk"] --> OK["Sucesso: RestApiResponse.success"]
    OK --> OKP["data + _fieldAccess + _links (HATEOAS)"]
    SRC --> ERR["Falha: Exceção (ResourceOperationFailure, Bean Validation, JPA, Rules...)"]
    ERR --> GEH["GlobalExceptionHandler (@RestControllerAdvice)"]
    GEH --> SAN["Deriva HTTP + ErrorCategory + code + target + Sanitiza SQL + Injeta traceId"]
    SAN --> FAIL["RestApiResponse.failure (CustomProblemDetail / RFC 9457)"]
    FAIL --> CONS["@praxisui/dynamic-form (marca target), Cockpit, IA e Logs"]
```

Por isso a regra central deste guia é:

> **Erro público é contrato de produto — nunca despeje SQL, stack trace ou mensagem interna no cliente.**

---

## 2. As quatro regras essenciais

Se você quiser guardar os princípios práticos antes de consultar as tabelas de referência, guarde estes quatro:

### Regra 1: lance `ResourceOperationFailureException` para falhas funcionais conhecidas

Não monte `ResponseEntity` de erro manualmente em controllers nem retorne `Map.of("error", ...)`. Para regras de domínio conhecidas (duplicidade, dependência ativa, entidade inválida, ausência, pré-condição), lance `ResourceOperationFailureException` (ou `BusinessException`, que é um atalho para `BUSINESS_RULE_VIOLATION`). O `GlobalExceptionHandler` garante status HTTP, `ErrorCategory`, estrutura RFC 7807 e `traceId` uniformes.

### Regra 2: informe em `target` apenas o caminho público do campo no DTO

O campo `errors[].target` existe para que o formulário destaque exatamente o campo que o usuário pode corrigir (por exemplo, `"registration"` ou `"fullName"`). Nunca coloque em `target` rótulos de UI, nomes de coluna SQL, nomes de constraint, triggers ou localizadores internos.

### Regra 3: não mascare erro técnico desconhecido como `400`

Falhas inesperadas de infraestrutura ou programação devem cair no `500 Internal Server Error` sanitizado do `GlobalExceptionHandler`, correlacionado por `traceId`. Por segurança, a própria `ResourceOperationFailureException` **proíbe** o uso de `ResourceOperationFailureKind.UNEXPECTED_SANITIZED` — evitando que erros internos desconhecidos sejam disfarçados de exceções funcionais.

### Regra 4: não engula exceções de concorrência nem de segurança

Nunca faça `catch (Exception e)` genérico no service/controller convertendo tudo para `400` ou `BusinessException`. Deixe `ResourceVersionPreconditionException` (`428`/`400`/`412`), `ObjectOptimisticLockingFailureException` (`412`) e exceções de autorização (`401`/`403`) chegarem ao `GlobalExceptionHandler` para preservar os contratos que o frontend e os testes esperam.

---

## 3. Antes e depois: exceção crua vs. falha governada

Compare o tratamento artesanal de um erro de matrícula duplicada com o contrato governado do starter.

### Antes (anti-padrão — vaza banco, quebra o envelope e impede destacar o campo)

```java
// Anti-padrão ilustrativo — não faça isso em services ou controllers Praxis
try {
    return repository.saveAndFlush(entity);
} catch (DataIntegrityViolationException ex) {
    // 1) Formato fora de RestApiResponse; 2) Vaza mensagem SQL/constraint; 3) Sem target nem traceId
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMostSpecificCause().getMessage());
}
```

### Depois (falha governada — segura, tipada e pronta para a UI)

```java
// Forma canônica — delega para tradutor tipado com ResourceOperationFailureException
try {
    return repository.saveAndFlush(entity);
} catch (DataIntegrityViolationException ex) {
    throw failureTranslator.duplicateRegistration(entity.getRegistration(), ex);
}
```

### O que muda na prática

| Aspecto | Antes (`ResponseStatusException` com mensagem SQL) | Depois (`ResourceOperationFailureException`) |
|---|---|---|
| **Status HTTP** | `400 Bad Request` (inadequado para conflito) | `409 Conflict` derivado de `CONFLICT_DUPLICATE` |
| **Mensagem ao cliente** | Nome de tabela e constraint SQL expostos | `"Já existe um colaborador cadastrado com a matrícula informada."` |
| **Campo alvo (`target`)** | Ausente — o usuário precisa caçar o campo no formulário | `"registration"` — o `@praxisui/dynamic-form` destaca o campo exato |
| **Causa privada (`ex`)** | Vazada na resposta HTTP | Mantida apenas internamente; o log registra os tokens públicos seguros |
| **Rastreabilidade** | Sem correlação padrão | `traceId` injetado automaticamente no item de `errors[]` |

**Resposta HTTP real gerada pelo `GlobalExceptionHandler` para o "Depois" (`409 Conflict`):**

```json
{
  "status": "failure",
  "message": "Já existe um colaborador cadastrado com a matrícula informada.",
  "errors": [
    {
      "type": "https://example.com/probs/conflict",
      "title": "Conflict",
      "status": 409,
      "detail": null,
      "instance": "/api/human-resources/employees",
      "message": "Já existe um colaborador cadastrado com a matrícula informada.",
      "category": "BUSINESS_LOGIC",
      "code": "EMPLOYEE_REGISTRATION_ALREADY_EXISTS",
      "target": "registration",
      "traceId": "req-9f2a4c"
    }
  ],
  "timestamp": "2026-01-15T10:30:00"
}
```

---

## 4. Guia prático dos envelopes e falhas governadas

### 4.1 Envelope de sucesso (`RestApiResponse`, `RestApiResource` e `FieldAccessProjection`)

Os controllers base (`AbstractResourceQueryController` / `AbstractResourceController`) utilizam os helpers `RestApiResponse.success(data, links)` e `RestApiResponse.success(data, links, fieldAccess)`:

```json
{
  "status": "success",
  "message": "Request processed successfully.",
  "data": {
    "id": 42,
    "fullName": "Ana Silva",
    "status": "ACTIVE"
  },
  "_fieldAccess": {
    "salary": {
      "visible": false,
      "writable": false,
      "masked": false,
      "reason": "restricted"
    }
  },
  "_links": {
    "self": { "href": "https://api.example.com/api/human-resources/employees/42" }
  },
  "timestamp": "2026-01-15T10:30:00"
}
```

Entenda o papel de cada bloco do envelope de sucesso:

- **`data`:** transporta o payload principal (item, lista, página, estatística ou resultado de comando). Em coleções (`/all`, `/filter`, `/filter/cursor`) com HATEOAS habilitado, cada item é serializado por **`RestApiResource<T>`** (`@JsonUnwrapped` + `_links` no topo do próprio objeto), preservando os campos do DTO sem wrapper extra.
- **`_fieldAccess` (opcional):** transporta projeções condicionais ou *row-level* por campo modeladas com **`FieldAccessProjection`** (`hidden(reason)`, `readOnly(reason)`, `masked(maskStrategy, revealable, reason)` ou `builder()` com `visible`, `writable`, `creatable`, `updatable`, `masked`, `maskStrategy`, `revealable`, `forbiddenFieldUses` e `reason`); é **totalmente omitido** na serialização (`JsonInclude.Include.NON_EMPTY`) quando nulo ou vazio.
- **`_links` (opcional):** objeto indexado por `rel` (`RestApiLinks`), nunca um array `links` nem um envelope HAL completo com `_embedded`. Cada `rel` aponta para um objeto de link único (`{ "href": "..." }`) ou para uma lista desses objetos quando houver múltiplas ocorrências para o mesmo `rel`.
- **`timestamp`:** serializado no formato `yyyy-MM-dd'T'HH:mm:ss`.
- **Projeção OpenAPI de erro:** `RestApiErrorResponse` (subclasse concreta de `RestApiResponse<Object>`) é o tipo de referência usado na documentação OpenAPI para respostas de falha.

---

### 4.2 Envelope de falha e `CustomProblemDetail` (RFC 7807)

Em respostas de erro, `RestApiResponse.failure(message, errors)` retorna `status: "failure"`, uma `message` resumida e a lista `errors` composta por objetos `CustomProblemDetail` (extensão de `org.springframework.http.ProblemDetail`, seguindo a [RFC 7807](https://datatracker.ietf.org/doc/html/rfc7807) e sua sucessora retrocompatível [RFC 9457](https://datatracker.ietf.org/doc/html/rfc9457), que preserva integralmente `type`, `title`, `status`, `detail`, `instance` e membros de extensão planos):

```json
{
  "status": "failure",
  "message": "Validation error.",
  "errors": [
    {
      "type": "https://example.com/probs/validation-error",
      "title": "fullName",
      "status": 400,
      "instance": "/api/human-resources/employees",
      "message": "Campo obrigatório",
      "category": "VALIDATION",
      "code": "INVALID_PARAMETER",
      "target": "fullName",
      "traceId": "req-9f2a4c"
    }
  ],
  "timestamp": "2026-01-15T10:30:00"
}
```

#### Invariantes de serialização de `CustomProblemDetail`

- **Fonte tipada única:** os campos RFC (`type`, `title`, `status`, `detail`, `instance`) e os campos tipados (`message`, `category`, `code`, `target`) aparecem uma única vez no nível raiz de cada item de `errors[]`. Leia sempre `errors[].code` e `errors[].target` — não há espelhamento em `errors[].properties`.
- **Extensões planas:** extensões legítimas (como `traceId`, `decision`, `errorCode`, `outcome` ou `correlationId`) são serializadas no mesmo nível raiz via `@JsonAnyGetter` / `@JsonAnySetter`.
- **Nomes reservados protegidos:** na API Java, `setProperty(name, value)` e `setProperties(map)` rejeitam com `IllegalArgumentException` nomes nulos ou reservados (`type`, `title`, `status`, `detail`, `instance`, `message`, `category`, `code`, `target`, `properties`). Na desserialização JSON, um wrapper `"properties"` (mesmo nulo ou vazio) também é rejeitado.
- **`target` opcional:** valores nulos ou em branco são normalizados para `null` e omitidos na serialização.
- **Categorias (`ErrorCategory`):** `BUSINESS_LOGIC`, `CONFLICT`, `VALIDATION`, `SYSTEM`, `SECURITY` e `UNKNOWN`.

---

### 4.3 Falhas governadas de recurso (`ResourceOperationFailure`)

Para falhas funcionais conhecidas em operações de `create`, `update`, `delete` ou comandos de domínio, prefira lançar **`ResourceOperationFailureException`** (ou `BusinessException`, que é subclasse pré-configurada para `BUSINESS_RULE_VIOLATION`) em vez de combinar status HTTP e categorias arbitrariamente no controller.

O `ResourceOperationFailureKind` deriva de forma determinística o status HTTP, a `ErrorCategory`, o `title` e o `problemSlug`:

| `ResourceOperationFailureKind` | Status HTTP | `ErrorCategory` | `problemSlug` |
|---|---|---|---|
| `INVALID_INPUT` | `400 Bad Request` | `VALIDATION` | `validation-error` |
| `BUSINESS_RULE_VIOLATION` | `400 Bad Request` | `BUSINESS_LOGIC` | `business-logic` |
| `INVALID_ENTITY` | `422 Unprocessable Entity` | `VALIDATION` | `validation-error` |
| `PERMISSION_DENIED` | `403 Forbidden` | `SECURITY` | `security` |
| `NOT_FOUND` | `404 Not Found` | `BUSINESS_LOGIC` | `resource-not-found` |
| `CONFLICT_DUPLICATE` | `409 Conflict` | `BUSINESS_LOGIC` | `conflict` |
| `CONFLICT_DEPENDENCY` | `409 Conflict` | `BUSINESS_LOGIC` | `conflict` |
| `PRECONDITION_FAILED` | `412 Precondition Failed` | `VALIDATION` | `precondition-failed` |
| `UNAVAILABLE` | `503 Service Unavailable` | `SYSTEM` | `service-unavailable` |
| `UNEXPECTED_SANITIZED` | `500 Internal Server Error` | `SYSTEM` | `internal-server-error` |

#### Proteções embutidas no contrato

- `ResourceOperationFailure` limita `code` a **200** caracteres e `target` a **512** caracteres, rejeitando caracteres de controle ISO.
- `ResourceOperationFailureException` **proíbe** o uso de `UNEXPECTED_SANITIZED`: falhas internas desconhecidas não podem ser levantadas como exceções funcionais públicas — elas devem cair no `500` sanitizado do `GlobalExceptionHandler`.
- Quando uma causa privada (`cause`) é anexada à `ResourceOperationFailureException`, o `GlobalExceptionHandler` registra em log apenas os tokens públicos (`kind`, `code`, `target`), **nunca** expondo a mensagem privada ao cliente.

#### Exemplo compilável — Traduzindo violações de domínio para `ResourceOperationFailureException`

```java
package com.example.hr.employee.service;

import org.praxisplatform.uischema.rest.failure.ResourceOperationFailure;
import org.praxisplatform.uischema.rest.failure.ResourceOperationFailureException;
import org.praxisplatform.uischema.rest.failure.ResourceOperationFailureKind;

public final class EmployeeFailureTranslator {

    public ResourceOperationFailureException duplicateRegistration(String registration, Throwable privateCause) {
        return new ResourceOperationFailureException(
                new ResourceOperationFailure(
                        ResourceOperationFailureKind.CONFLICT_DUPLICATE,
                        "EMPLOYEE_REGISTRATION_ALREADY_EXISTS",
                        "Já existe um colaborador cadastrado com a matrícula informada.",
                        "registration"
                ),
                privateCause
        );
    }

    public ResourceOperationFailureException activeDependencies(Throwable privateCause) {
        return new ResourceOperationFailureException(
                ResourceOperationFailure.of(
                        ResourceOperationFailureKind.CONFLICT_DEPENDENCY,
                        "EMPLOYEE_HAS_ACTIVE_PAYROLL_LINKS",
                        "Não é possível excluir o colaborador enquanto houver lançamentos ativos vinculados."
                ),
                privateCause
        );
    }
}
```

---

### 4.4 Resultados de comandos governados (`ResourceCommandHttpResponseAdapter`)

Quando comandos `@WorkflowAction` retornam `ResourceCommandExecutionResult` pelo `ResourceCommandHttpResponseAdapter`, o mesmo padrão de envelope é mantido:

- **Sucessos** são convertidos conforme `responsePolicy()`: `200 OK` com `RestApiResponse.success(...)`, `202 Accepted` com `RestApiResponse.success(...)` ou `204 No Content`.
- **Falhas** produzem o mesmo envelope `RestApiResponse.failure(...)` com `type = https://example.com/probs/resource-command/<outcome>`, status e categoria derivados do `ResourceOperationFailureKind` equivalente e a extensão plana `outcome` (por exemplo, `VALIDATION_FAILED`, `PERMISSION_DENIED`, `CONFLICT_DUPLICATE`, `PRECONDITION_FAILED`, `UNAVAILABLE`). Em `UNAVAILABLE`, a mensagem e os códigos internos são substituídos pela mensagem pública sanitizada para não vazar detalhes de infraestrutura.

---

### 4.5 Correlação automática (`traceId`)

O `GlobalExceptionHandler` enriquece automaticamente cada `CustomProblemDetail` com a propriedade plana `traceId` na seguinte ordem de precedência:

1. **Headers HTTP da requisição:** `X-Request-ID` → `X-Correlation-ID` → `X-Trace-ID` → `traceparent`;
2. **Contexto MDC de logging:** `traceId` → `X-B3-TraceId`.

Assim, mesmo quando uma requisição falha com `500` sanitizado, o usuário ou o cliente HTTP recebe o `traceId` exato para localizar a pilha real nos logs do servidor.

---

## 5. Referência completa do `GlobalExceptionHandler`

O `@RestControllerAdvice` `GlobalExceptionHandler` traduz automaticamente exceções do ecossistema Spring, JPA, Praxis Rules, Bulk e Intelligence para `RestApiResponse.failure(...)`. Consulte esta referência para saber exatamente qual status, categoria e código saem em cada caso.

### 5.1 Validação, payload, filtros e ordenação

| Exceção | Status HTTP | `ErrorCategory` | `errors[].code` / comportamento |
|---|---|---|---|
| `MethodArgumentNotValidException` / `CustomFieldValidationException` | `400` | `VALIDATION` | `INVALID_PARAMETER` + `target = field` por campo inválido (atenção: `MethodArgumentNotValidException` mapeia `getFieldErrors()`, não `getGlobalErrors()`; constraints em nível de classe devem vincular o erro com `addPropertyNode(...)` ou lançar `ResourceOperationFailureException`) |
| `InvalidFilterPayloadException` (ou causa raiz em `HttpMessageNotReadableException` / `InvalidDataAccessApiUsageException`) | `400` | `VALIDATION` | `FILTER_PAYLOAD_INVALID` |
| `InvalidSortParameterException` / `PropertyReferenceException` | `400` | `VALIDATION` | `INVALID_SORT_FIELD` + `target` sanitizado |
| `BulkProtocolPayloadException` | `400` | `VALIDATION` | `BULK_PROTOCOL_PAYLOAD_INVALID` com mensagem pública fixa (sem expor Jackson ou payload) |
| `HttpMessageNotReadableException` (genérica ou contrato `org.praxisplatform.intelligence.contracts.*`) | `400` | `VALIDATION` | `REQUEST_PAYLOAD_INVALID` (preserva a mensagem do invariante quando `IllegalArgumentException` vier de `intelligence.contracts.*`) |
| `MissingRequestHeaderException` | `400` | `VALIDATION` | `MISSING_REQUEST_HEADER` |
| `MissingServletRequestParameterException` | `400` | `VALIDATION` | `MISSING_REQUEST_PARAMETER` |
| `MethodArgumentTypeMismatchException` | `400` | `VALIDATION` | `INVALID_PARAMETER` |
| `HttpRequestMethodNotSupportedException` | `405` | `VALIDATION` | `METHOD_NOT_ALLOWED` |

### 5.2 Negócio, regras, concorrência e integridade

| Exceção | Status HTTP | `ErrorCategory` | `errors[].code` / comportamento |
|---|---|---|---|
| `PraxisRuleViolationException` | `422` ou `409` | `BUSINESS_LOGIC` (`422`) / `CONFLICT` (`409`) | Um item por violação (`code`, `target`, `type = .../rule-violation`); propriedades diagnósticas (`decision`, proveniência de slot) anexadas no primeiro item |
| `ResourceOperationFailureException` / `BusinessException` | Derivado de `kind` | Derivada de `kind` | `failure.code()` e `failure.target()` (`BusinessException` usa `400` / `BUSINESS_RULE_VIOLATION`) |
| `EntityNotFoundException` | `404` | `BUSINESS_LOGIC` | `RESOURCE_NOT_FOUND` |
| `ResourceVersionPreconditionException` | `428` / `400` / `412` | `BUSINESS_LOGIC` (`428`/`412`) / `VALIDATION` (`400`) | `RESOURCE_VERSION_REQUIRED` (`428`), `INVALID_RESOURCE_VERSION` (`400`), `STALE_RESOURCE_VERSION` (`412`) |
| `ObjectOptimisticLockingFailureException` | `412` | `BUSINESS_LOGIC` | `STALE_RESOURCE_VERSION` — fecha a corrida entre validação de `If-Match` e commit JPA |
| `DataIntegrityViolationException` / Hibernate `ConstraintViolationException` | `409` | `BUSINESS_LOGIC` | `DATA_INTEGRITY_VIOLATION` com mensagem pública fixa (nunca vaza SQL ou nomes de constraint) |

### 5.3 Operações em lote (*Bulk*), inteligência estatística, segurança e infraestrutura

| Exceção | Status HTTP | `ErrorCategory` | `errors[].code` / comportamento |
|---|---|---|---|
| `BulkDurableExecutionException` | `404` / `409` / `410` / `422` / `429` / `503` | Derivada do status | `BULK_EXECUTION_<REASON>` com mensagem pública sanitizada |
| `BulkProposalStorageException` | `409` / `422` / `429` / `503` | Derivada do status | `BULK_PROPOSAL_<REASON>` com mensagem pública sanitizada |
| `BulkDiscoveryUnavailableException` | `503` | `SYSTEM` | `BULK_DISCOVERY_UNAVAILABLE` |
| `BulkAuthorizationDeniedException` | `403` / `503` | `SECURITY` / `SYSTEM` | `ex.reasonCode()` (*fail-closed*) |
| `IntelligenceExecutionException` | Derivado de `IntelligenceErrorCode` (`409`, `413`, `422`, `502`, `503`, `504`) | Derivada do status | `ex.errorCode().name()`, títulos semânticos (`DRIFT_CIRCUIT_OPEN`, `K_ANONYMITY_SUPPRESSED`, `JOB_TIMEOUT`, etc.) e propagação de `X-Correlation-ID` |
| `GovernedOpenApiPublicationUnavailableException` | `503` | `SYSTEM` | `GOVERNED_OPENAPI_PUBLICATION_UNAVAILABLE` com mensagem pública fixa (ver [lifecycle governado](../spec/BULK-OPERATION-LIFECYCLE.md)) |
| `TransactionTimedOutException` | `503` | `SYSTEM` | `TRANSACTION_TIMEOUT` — orienta a consultar o estado atual antes de reenviar uma escrita |
| `ResponseStatusException` ou exceções anotadas com `@ResponseStatus` | Status original | Derivada do status | Preserva status (`400`/`403`/`404`/`409`/`410`/`422`/`429`/`503`) sem rebaixar para `500` |
| `AccessDeniedException` / `AuthorizationDeniedException` / `AuthenticationException` | `403` / `401` | `SECURITY` | Mapeamento automático por nome de classe Spring Security (sem acoplamento obrigatório) |
| `NoHandlerFoundException` / `NoResourceFoundException` / `OpenApiResourceNotFoundException` | `404` | `SYSTEM` | `RESOURCE_NOT_FOUND` |
| `IllegalArgumentException` | `400` em `/schemas` e `/schemas/filtered`; **`500` fora desses endpoints** | `VALIDATION` (`400`) / `SYSTEM` (`500`) | Evita mascarar erro interno de programação como erro do cliente (exceto causas `InvalidSortParameterException` / `PropertyReferenceException`, que viram `400` / `INVALID_SORT_FIELD`) |
| `InvalidDataAccessApiUsageException` (sem causa de filtro/sort) | `500` | `SYSTEM` | `DATA_ACCESS_ERROR` com mensagem pública sanitizada (quando encapsula `InvalidFilterPayloadException` ou `InvalidSortParameterException`/`PropertyReferenceException`, delega para `400`) |
| `AsyncRequestNotUsableException` / `ClientAbortException` / `EOFException` | `204 No Content` | — | Conexão encerrada pelo cliente antes da escrita da resposta (registrada em `debug`) |
| `Exception` (fallback geral) | `500` | `SYSTEM` | `INTERNAL_SERVER_ERROR` com mensagem pública sanitizada |

---

## 6. Quando usar vs. quando não usar

| Cenário no código Java | Mecanismo canônico | Por quê |
|---|---|---|
| Validação estrutural de campo individual (`@NotBlank`, `@Size`, `@Email`, `@Min`) | **Jakarta Bean Validation** no DTO | Gera automaticamente `400` / `INVALID_PARAMETER` + `target = field` via `MethodArgumentNotValidException`. |
| Constraint em nível de classe (`@ValidPeriod`) que precisa aparecer em um campo | **Bean Validation com `addPropertyNode("endDate")`** ou `ResourceOperationFailureException` | `MethodArgumentNotValidException` mapeia `getFieldErrors()`, não `getGlobalErrors()`. |
| Violação funcional conhecida (duplicidade, dependência ativa, estado inválido) | **`ResourceOperationFailureException`** (ou `BusinessException`) | Deriva status (`400`/`404`/`409`/`412`/`422`), `ErrorCategory`, `code` e `target` com sanitização garantida. |
| Decisão determinística governada por regras de negócio (`BUSINESS`) | **`PraxisRuleViolationException`** (`praxis-rules-engine`) | Publica `422`/`409` com lista de violações e proveniência de slot/decisão. |
| Registro ausente por ID | **`EntityNotFoundException`** ou `ResourceOperationFailureKind.NOT_FOUND` | Ambos produzem `404 Not Found` / `BUSINESS_LOGIC` coerentes com o contrato. |
| Falha inesperada de banco, rede ou bug interno | **Deixar propagar para o `GlobalExceptionHandler`** | Garante `500` sanitizado sem vazar detalhes técnicos e com `traceId` para diagnóstico. |

---

## 7. Lista de verificação para revisão

Use esta lista ao revisar um PR que adicione validações, serviços de escrita ou comandos de negócio:

1. Nenhum controller monta respostas de erro artesanais (`Map.of("erro", ...)`, texto cru) fora de `RestApiResponse.failure(...)` / `GlobalExceptionHandler`?
2. Todas as violações funcionais conhecidas (matrícula duplicada, dependência ativa, limite excedido) lançam `ResourceOperationFailureException` (ou `BusinessException`) com `code` estável e mensagem clara em PT-BR?
3. Todo `target` informado corresponde exatamente ao nome público de um campo do DTO (nunca nome de coluna SQL, constraint ou rótulo de UI)?
4. Constraints de Bean Validation em nível de classe usam `addPropertyNode(...)` ou `ResourceOperationFailureException`, sem depender de `getGlobalErrors()`?
5. Nenhum bloco `catch` captura e mascara `ResourceVersionPreconditionException`, `ObjectOptimisticLockingFailureException` ou exceções de segurança?
6. Nenhuma mensagem de exceção interna (`ex.getMessage()` de JDBC/Hibernate/driver) é copiada para a mensagem pública de `ResourceOperationFailure`?
7. Falhas técnicas desconhecidas caem no `500` sanitizado (sem tentar usar `UNEXPECTED_SANITIZED` em `ResourceOperationFailureException`)?
8. Nos consumidores (frontend/integradores), a leitura de erros usa `errors[].code` e `errors[].target` na raiz do item — nunca `errors[].properties` nem busca por substring na mensagem?

### O que o starter já garante automaticamente vs. o que depende de revisão humana

| Garantido automaticamente pelo starter | Depende de revisão humana |
|---|---|
| Envelope `RestApiResponse<T>` / `CustomProblemDetail` (RFC 7807), bloqueio de nomes reservados e wrapper `"properties"`, sanitização de `DataIntegrityViolationException` / `Bulk*` / `500`, rejeição de `UNEXPECTED_SANITIZED` e caracteres de controle em `ResourceOperationFailure`, mapeamento `428`/`412` de concorrência e injeção de `traceId`. | Clareza e acentuação das mensagens públicas de negócio, escolha do `ResourceOperationFailureKind` adequado (`409` vs. `422` vs. `400`), preenchimento do `target` exato do DTO, tradução específica de constraints de banco relevantes e ausência de `catch` genérico engolindo exceções de concorrência/segurança. |

---

## 8. Glossário

| Termo | Significado neste guia |
|---|---|
| **`RestApiResponse<T>`** | Envelope HTTP canônico do starter contendo `status`, `message`, `data` (ou `errors`), `_fieldAccess`, `_links` e `timestamp` |
| **`CustomProblemDetail`** | Extensão tipada de `ProblemDetail` (RFC 7807) usada em `errors[]`, com `category`, `code`, `target` e extensões planas na raiz |
| **`FieldAccessProjection`** | Metadado opcional por campo enviado em `_fieldAccess` indicando visibilidade, escrita ou mascaramento condicional naquele registro |
| **`RestApiResource<T>`** | Wrapper com `@JsonUnwrapped` que injeta `_links` diretamente no topo de cada item de uma coleção HATEOAS |
| **`ResourceOperationFailure`** | Contrato público imutável de falha funcional (`kind`, `code`, `message`, `target`) que deriva status HTTP e `ErrorCategory` sem vazar detalhes internos |
| **`target`** | Caminho estável do campo no DTO público ao qual um erro se refere (ex.: `"registration"`), usado pelo formulário para destacar o campo exato |
| **`traceId`** | Identificador de correlação injetado automaticamente em `CustomProblemDetail` a partir dos headers da requisição ou do MDC de logging |
| **Sanitização** | Substituição de mensagens técnicas internas (SQL, constraints, stack traces, causas privadas) por mensagens públicas seguras antes de responder ao cliente |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Guia 02 — Recurso Semântico Metadata-Driven e Concorrência Otimista](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Checklist de Validação — Código Gerado por IA](CHECKLIST-VALIDACAO-IA.md)
- [Especificação: Lifecycle Governado de Operações em Lote](../spec/BULK-OPERATION-LIFECYCLE.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Erros e Semântica HTTP:** [RFC 9457 — Problem Details for HTTP APIs](https://datatracker.ietf.org/doc/html/rfc9457) (sucessor da [RFC 7807](https://datatracker.ietf.org/doc/html/rfc7807)) · [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 6585 — `428 Precondition Required`](https://datatracker.ietf.org/doc/html/rfc6585#section-3)
- **Validação, Hipermídia, Rastreabilidade e Segurança:** [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/) · [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html) · [W3C Trace Context](https://www.w3.org/TR/trace-context/) · [OWASP API Security Top 10](https://owasp.org/API-Security/)

# Erros e Envelope de Respostas

> **Relação com os demais guias:** este guia documenta o envelope HTTP canônico (`RestApiResponse<T>`), o contrato de problemas estruturados (`CustomProblemDetail` / RFC 7807), as falhas governadas de recurso (`ResourceOperationFailure`) e o mapeamento completo do `GlobalExceptionHandler` no `praxis-metadata-starter`.

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Entender o envelope de sucesso (`data`, `_fieldAccess`, `_links`, `timestamp`) | [Envelope de sucesso (`RestApiResponse`)](#envelope-de-sucesso-restapiresponse) |
| Entender a estrutura de erro, campos tipados e extensões planas (`CustomProblemDetail`) | [Envelope de falha e `CustomProblemDetail`](#envelope-de-falha-e-customproblemdetail) |
| Traduzir regras de negócio ou exceções privadas em falhas públicas seguras | [Falhas governadas de recurso (`ResourceOperationFailure`)](#falhas-governadas-de-recurso-resourceoperationfailure) |
| Consultar o mapeamento completo de exceções no `GlobalExceptionHandler` | [Tabela completa do `GlobalExceptionHandler`](#tabela-completa-do-globalexceptionhandler) |
| Entender correlação automática de `traceId` e boas práticas de segurança | [Correlação (`traceId`) e boas práticas](#correlação-traceid-e-boas-práticas) |

---

## Objetivo

No `praxis-metadata-starter`, toda resposta REST da superfície canônica segue um único envelope previsível (`RestApiResponse<T>`) e um formato estruturado de erros (`CustomProblemDetail` + `ErrorCategory`). Isso permite que o runtime Angular (`@praxisui/*`), o Cockpit, agentes de IA e integradores tratem validações de campo, conflitos de concorrência, violações de regras e indisponibilidades sem fazer *parsing* frágil de mensagens textuais.

---

## Envelope de sucesso (`RestApiResponse`)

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

### Regras do envelope de sucesso

- **`data`:** transporta o payload principal (item, lista, página, estatística ou resultado de comando). Em coleções (`/all`, `/filter`, `/filter/cursor`) com HATEOAS habilitado, cada item é serializado por **`RestApiResource<T>`** (`@JsonUnwrapped` + `_links` no topo do próprio objeto), preservando os campos do DTO sem wrapper extra.
- **`_fieldAccess` (opcional):** transporta projeções condicionais ou *row-level* por campo modeladas com **`FieldAccessProjection`** (`hidden(reason)`, `readOnly(reason)`, `masked(maskStrategy, revealable, reason)` ou `builder()` com `visible`, `writable`, `creatable`, `updatable`, `masked`, `maskStrategy`, `revealable`, `forbiddenFieldUses` e `reason`); é **totalmente omitido** na serialização (`JsonInclude.Include.NON_EMPTY`) quando nulo ou vazio.
- **`_links` (opcional):** objeto indexado por `rel` (`RestApiLinks`), nunca um array `links` nem um envelope HAL completo com `_embedded`. Cada `rel` aponta para um objeto de link único (`{ "href": "..." }`) ou para uma lista desses objetos quando houver múltiplas ocorrências para o mesmo `rel`.
- **`timestamp`:** serializado no formato `yyyy-MM-dd'T'HH:mm:ss`.
- **Projeção OpenAPI de erro:** `RestApiErrorResponse` (subclasse concreta de `RestApiResponse<Object>`) é o tipo de referência usado na documentação OpenAPI para respostas de falha.

---

## Envelope de falha e `CustomProblemDetail`

Em respostas de erro, `RestApiResponse.failure(message, errors)` retorna `status: "failure"`, uma `message` resumida e a lista `errors` composta por objetos `CustomProblemDetail` (extensão de `org.springframework.http.ProblemDetail`, RFC 7807):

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

### Invariantes de serialização de `CustomProblemDetail`

- **Fonte tipada única:** os campos RFC (`type`, `title`, `status`, `detail`, `instance`) e os campos tipados (`message`, `category`, `code`, `target`) aparecem uma única vez no nível raiz de cada item de `errors[]`. Leia sempre `errors[].code` e `errors[].target` — não há espelhamento em `errors[].properties`.
- **Extensões planas:** extensões legítimas (como `traceId`, `decision`, `errorCode` ou `correlationId`) são serializadas no mesmo nível raiz via `@JsonAnyGetter` / `@JsonAnySetter`.
- **Nomes reservados protegidos:** na API Java, `setProperty(name, value)` e `setProperties(map)` rejeitam com `IllegalArgumentException` nomes nulos ou reservados (`type`, `title`, `status`, `detail`, `instance`, `message`, `category`, `code`, `target`, `properties`). Na desserialização JSON, um wrapper `"properties"` (mesmo nulo ou vazio) também é rejeitado.
- **`target` opcional:** valores nulos ou em branco são normalizados para `null` e omitidos na serialização.
- **Categorias (`ErrorCategory`):** `BUSINESS_LOGIC`, `CONFLICT`, `VALIDATION`, `SYSTEM`, `SECURITY` e `UNKNOWN`.

---

## Falhas governadas de recurso (`ResourceOperationFailure`)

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

### Proteções embutidas no contrato

- `ResourceOperationFailure` limita `code` a **200** caracteres e `target` a **512** caracteres, rejeitando caracteres de controle ISO.
- `ResourceOperationFailureException` **proíbe** o uso de `UNEXPECTED_SANITIZED`: falhas internas desconhecidas não podem ser levantadas como exceções funcionais públicas — elas devem cair no `500` sanitizado do `GlobalExceptionHandler`.
- Quando uma causa privada (`cause`) é anexada à `ResourceOperationFailureException`, o `GlobalExceptionHandler` registra em log apenas os tokens públicos (`kind`, `code`, `target`), **nunca** expondo a mensagem privada ao cliente.

### Exemplo compilável — Traduzindo violações de domínio para `ResourceOperationFailureException`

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

## Tabela completa do `GlobalExceptionHandler`

O `@RestControllerAdvice` `GlobalExceptionHandler` traduz automaticamente exceções do ecossistema Spring, JPA, Praxis Rules, Bulk e Intelligence para `RestApiResponse.failure(...)`:

### Validação, payload, filtros e ordenação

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

### Negócio, regras, concorrência e integridade

| Exceção | Status HTTP | `ErrorCategory` | `errors[].code` / comportamento |
|---|---|---|---|
| `PraxisRuleViolationException` | `422` ou `409` | `BUSINESS_LOGIC` (`422`) / `CONFLICT` (`409`) | Um item por violação (`code`, `target`, `type = .../rule-violation`); propriedades diagnósticas (`decision`, proveniência de slot) anexadas no primeiro item |
| `ResourceOperationFailureException` / `BusinessException` | Derivado de `kind` | Derivada de `kind` | `failure.code()` e `failure.target()` (`BusinessException` usa `400` / `BUSINESS_RULE_VIOLATION`) |
| `EntityNotFoundException` | `404` | `BUSINESS_LOGIC` | `RESOURCE_NOT_FOUND` |
| `ResourceVersionPreconditionException` | `428` / `400` / `412` | `BUSINESS_LOGIC` (`428`/`412`) / `VALIDATION` (`400`) | `RESOURCE_VERSION_REQUIRED` (`428`), `INVALID_RESOURCE_VERSION` (`400`), `STALE_RESOURCE_VERSION` (`412`) |
| `ObjectOptimisticLockingFailureException` | `412` | `BUSINESS_LOGIC` | `STALE_RESOURCE_VERSION` — fecha a corrida entre validação de `If-Match` e commit JPA |
| `DataIntegrityViolationException` / Hibernate `ConstraintViolationException` | `409` | `BUSINESS_LOGIC` | `DATA_INTEGRITY_VIOLATION` com mensagem pública fixa (nunca vaza SQL ou nomes de constraint) |

### Operações em lote (*Bulk*), inteligência estatística, segurança e infraestrutura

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

### Resultados de comandos governados (`ResourceCommandHttpResponseAdapter`)

Quando comandos `@WorkflowAction` retornam `ResourceCommandExecutionResult` pelo `ResourceCommandHttpResponseAdapter`:

- Sucessos são convertidos conforme `responsePolicy()` (`200 OK` com `RestApiResponse.success(...)`, `202 Accepted` com `RestApiResponse.success(...)` ou `204 No Content`).
- Falhas produzem o mesmo envelope `RestApiResponse.failure(...)` com `type = https://example.com/probs/resource-command/<outcome>`, status/categoria derivados do `ResourceOperationFailureKind` equivalente e a extensão plana `outcome` (ex.: `VALIDATION_FAILED`, `PERMISSION_DENIED`, `CONFLICT_DUPLICATE`, `PRECONDITION_FAILED`, `UNAVAILABLE`). Em `UNAVAILABLE`, a mensagem e os códigos internos são substituídos pela mensagem pública sanitizada para não vazar detalhes de infraestrutura.

---

## Correlação (`traceId`) e boas práticas

### Propagação automática de `traceId`

O `GlobalExceptionHandler` enriquece cada `CustomProblemDetail` com a propriedade plana `traceId` na seguinte ordem de precedência:

1. Headers HTTP da requisição: `X-Request-ID` → `X-Correlation-ID` → `X-Trace-ID` → `traceparent`;
2. Contexto MDC de logging: `traceId` → `X-B3-TraceId`.

### Boas práticas para hosts corporativos

- **Use `ResourceOperationFailure` para falhas funcionais conhecidas:** traduza exceções privadas de negócio ou banco para um `ResourceOperationFailureKind` canônico em vez de expor mensagens cruas de driver/JPA.
- **Mantenha `target` no contrato público:** informe em `target` apenas o caminho estável do campo no DTO público que o consumidor pode corrigir — nunca publique rótulo de UI, nome de coluna, constraint, SQL, trigger, provider ou locator interno.
- **Preservação de `500` sanitizado:** falhas técnicas ou desconhecidas não devem ser mascaradas como falhas funcionais `400`; deixe-as cair no `500` correlacionado por `traceId`.
- **Não engula `ResourceVersionPreconditionException` nem `ObjectOptimisticLockingFailureException`:** deixe ambas propagarem ao `GlobalExceptionHandler` para preservar os contratos `428`/`400`/`412` esperados pelo frontend e pelos testes de concorrência.

---

## Referências

- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Especificação: Lifecycle Governado de Operações em Lote](../spec/BULK-OPERATION-LIFECYCLE.md)

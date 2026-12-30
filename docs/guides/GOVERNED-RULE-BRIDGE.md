# Ponte de Regras Governadas e Campos Customizados (`decisionKind = BUSINESS`)

> **Fronteira na Praxis Decision Platform (`decisionKind = BUSINESS` vs. `decisionKind = AUTHORIZATION`):** Este guia descreve a ponte de execução de **regras de negócio determinísticas (`decisionKind = BUSINESS`)** avaliadas pelo `praxis-rules-engine` (`RuleSetDefinition`, `DecisionBinding`, `GovernedRuleEngineTemplate`) e traduzidas em `409 Conflict` / `422 Unprocessable Entity` (`RestApiResponse.failure` com `CustomProblemDetail`), além da validação governada de **`CustomFieldDescriptor.validationRules` (`jsonLogic`)** em HTTP `400`. Políticas de autorização, controle de acesso contextual (ABAC), escopo relacional multi-organização (`DataScopePlan`) e mascaramento pós-leitura (`FieldMaskingPlan`) pertencem à trilha **`decisionKind = AUTHORIZATION`** (`praxis-authz-contracts`, `praxis-authz-enforcement-core`, `praxis-authz-opa`, `praxis-authz-starter`).

Este guia ensina como o `praxis-metadata-starter` conecta o motor Java puro **`praxis-rules-engine`** ao ciclo de vida HTTP/Spring do host — sem acoplar o motor ao Spring, sem criar decisões locais de fallback e garantindo que violações de regras e de campos customizados cheguem ao Angular e à IA com erro estruturado, campo-alvo exato e proveniência auditável.

O foco aqui é **a execução determinística de regras `BUSINESS`, a tradução HTTP (`409`/`422`/`400`) e o ciclo de validação `validationRules.jsonLogic` em campos customizados**. Para assuntos complementares, use os guias irmãos:

- [Ontologia e Catálogo Semântico de Domínio (`/schemas/domain`)](DOMAIN-CATALOG-ONTOLOGY.md) — como `RuleSetDefinition`, `ConceptRootBinding`, documentação didática e fatos são projetados na ontologia, na Gaveta "Regras de Negócio", na IA e no Policy Studio;
- [Erros e Respostas Canônicas](ERROS-E-RESPOSTAS.md) — anatomia completa de `RestApiResponse` e `CustomProblemDetail` (RFC 7807);
- [Campos Customizados por Tenant e Fatos de Domínio](../spec/custom-fields-and-resource-facts.md) — especificação estrutural de `@CustomFields`, JSONB e `@ResourceFact`;
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md) — como operações em lote reutilizam a mesma ponte de regras e validação de campos customizados.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender por que validar regras com `if` solto ou acoplar o motor ao Spring quebra a UX e a auditoria | [1. O problema: exceções opacas, duplicação de regras e validação frágil de campos customizados](#1-o-problema-exceções-opacas-duplicação-de-regras-e-validação-frágil-de-campos-customizados) |
| Guardar os princípios antes de integrar o motor ou `validationRules.jsonLogic` | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste entre um `RuntimeException` genérico e o envelope real `422`/`409`/`400` | [3. Antes e depois: exceção genérica vs. ponte governada com `422`/`409`/`400`](#3-antes-e-depois-exceção-genérica-vs-ponte-governada-com-422409400) |
| Entender `PraxisRuleViolationException`, `409` vs. `422`, bindings causais e `GovernedResourceCommandExecutor` | [4. Violação de regra (`PraxisRuleViolationException` e `GlobalExceptionHandler`)](#4-violação-de-regra-praxisruleviolationexception-e-globalexceptionhandler) |
| Dominar `validationRules.jsonLogic`, as 4 raízes explícitas, `CREATE`/`UPDATE`, comandos versionados e admissão | [5. Validação JSON Logic em campos customizados (`validationRules.jsonLogic`)](#5-validação-json-logic-em-campos-customizados-validationrulesjsonlogic) |
| Integrar corretamente o Angular sobre `decision`, `errors[].target` e mensagens localizadas | [6. Experiência de consumo no frontend Angular](#6-experiência-de-consumo-no-frontend-angular) |
| Decidir entre `RuleSetDefinition`, `validationRules.jsonLogic`, Bean Validation ou trilha `AUTHORIZATION` | [7. Quando usar vs. quando não usar](#7-quando-usar-vs-quando-não-usar) |
| Revisar um PR que integra regras governadas ou campos customizados | [8. Lista de verificação para revisão](#8-lista-de-verificação-para-revisão) |

Os termos técnicos usados neste guia estão explicados no [Glossário](#9-glossário).

---

## 1. O problema: exceções opacas, duplicação de regras e validação frágil de campos customizados

Imagine uma tela de solicitação de diária ou designação de chefia com duas exigências ao mesmo tempo: (a) regras corporativas versionadas no `praxis-rules-engine` (que podem bloquear a operação por regra de negócio ou por conflito de vigência), e (b) um campo customizado por tenant (`customFields.valorAdiantamento`) que não pode ultrapassar `draft.limit`.

Quando um host integra isso de forma improvisada, quatro problemas aparecem imediatamente:

1. **Exceções opacas sem campo-alvo nem proveniência:** o serviço lança um `IllegalStateException("Regra violada")` que vira `500` ou um `400` genérico — o Angular não sabe em qual campo destacar o erro, nem se a falha é corrigível pelo usuário (`DENY`) ou técnica (`TECHNICAL_ERROR`), e a Gaveta "Regras de Negócio" não consegue fazer o Raio-X da violação.
2. **Explosão quadrática ou vazamento de fatos no HTTP:** se um handler repetir o resumo completo de todas as violações dentro de cada item de `errors[]`, um erro com 20 violações explode para 400 objetos; pior ainda, serializar `facts`, `outputs` ou o valor submetido pelo cliente vaza dados sensíveis na resposta HTTP.
3. **Relógio implícito ou travessia acidental de JPA em campos customizados:** uma expressão em `validationRules.jsonLogic` que chama `now()` sem contexto temporal explícito ou navega associações *lazy* de uma entidade JPA dispara `LazyInitializationException` ou resultados não determinísticos entre ambientes.
4. **Sobrescrita indevida de campos `readOnly` em `PUT`:** sem capturar um snapshot único de definições e chaves `readOnly`, um `PUT` pode limpar ou alterar um campo customizado protegido pelo servidor.

### O que muda com a ponte governada do `praxis-metadata-starter`

O `praxis-rules-engine` continua 100% Java puro (sem dependência de Spring), e o `praxis-metadata-starter` fornece a ponte determinística:

- **Tradução HTTP canônica de `PraxisRuleViolationException`:** o `GlobalExceptionHandler` lê `ex.getHttpStatus()` de `PraxisRuleViolationException` (cuja derivação **`409 Conflict`** vs. **`422 Unprocessable Entity`** reside em `praxis-rules-engine`: `409` quando todas as violações têm `category = CONFLICT`, `422` nos demais casos), preservando a decisão de 5 estados (`ALLOW`, `DENY`, `NOT_APPLICABLE`, `INCONCLUSIVE`, `TECHNICAL_ERROR`), `reasonCodes`, `slotKeys`, `decisionSources`, `violations` (uma única vez no primeiro item de `errors[]`) e `target`/`targetField` por campo — **sem nunca expor `facts`, `outputs` ou `cause`**.
- **Comandos e lotes (`GovernedResourceCommandExecutor` vs. `JpaResourceBulkEngine`):** `GovernedResourceCommandExecutor` relança `PraxisRuleViolationException`, `CustomFieldValidationException` e `ResourceVersionPreconditionException` intactas até o `GlobalExceptionHandler`; já `JpaResourceBulkEngine` traduz `RuleDecision.DENY` (até 16 diagnósticos por alvo na avaliação; `TARGET_STATE_CONFLICT`/`TARGET_INVALID` na confirmação), `CustomFieldValidationException` (`TARGET_INVALID`) e `412` (`TARGET_VERSION_CONFLICT`) em rejeições por item do lote, relançando apenas desfechos não-`DENY` (`TECHNICAL_ERROR`, `INCONCLUSIVE`, `NOT_APPLICABLE`) e pré-condições não-`412`.
- **Ciclo seguro de `validationRules.jsonLogic` em campos customizados:** raízes fechadas (`value`, `customFields`, `draft`, `entity`), recusa de operadores contextuais na admissão (`CustomFieldValidationRules.validate(...)`), snapshot único por requisição em `prepareCustomFields(dto, schemaType)`, proteção de chaves `readOnly` e erros estruturados `400 Bad Request` em `errors[].target = customFields.<key>` sem ecoar o valor enviado.

### Como o fluxo percorre a ponte governada

```mermaid
flowchart TB
    REQ["Request HTTP\n(CREATE / UPDATE / Command / Bulk)"] --> CF["1. CustomFieldValidator\nprepareCustomFields → snapshot único\nGuardas primitivas + readOnly\n+ validationRules.jsonLogic"]
    CF -- "falha" --> E400["HTTP 400 Bad Request\nCustomFieldValidationException\ntarget = customFields.{key}"]
    CF -- "ok" --> ENG["2. GovernedRuleEngineTemplate.enforce\n(praxis-rules-engine · 5 estados)\nFatos preparados pelo host"]
    ENG -- "ALLOW" --> SAVE["3. Persistência no host\n(restaura readOnly em customFields)"]
    ENG -- "violação" --> ROUTE{"Origem da execução"}
    ROUTE -- "Command ou Bulk\n(não-DENY / ≠ 412)" --> GEH["GlobalExceptionHandler\nlê ex.getHttpStatus()\n→ 409 Conflict ou 422\nCustomProblemDetail (RFC 9457 / 7807)"]
    ROUTE -- "Bulk (JpaResourceBulkEngine)\nDENY / CustomField / 412" --> BULK["Rejeição por alvo no lote\n(até 16 diagnósticos na avaliação;\nTARGET_STATE_CONFLICT /\nINVALID / VERSION)"]
```

Por isso a regra central deste guia é:

> **A ponte governada traduz decisões determinísticas do `praxis-rules-engine` e de `validationRules.jsonLogic` em envelopes HTTP seguros e explicáveis — sem acoplar o motor ao Spring, sem criar fallbacks locais e sem vazar fatos internos.**

---

## 2. As quatro regras essenciais

Antes de ligar regras governadas ou `validationRules.jsonLogic` no seu serviço, guarde estes quatro princípios:

### Regra 1: mantenha o `praxis-rules-engine` puro e o host como dono de fatos, transação e efeitos

A ponte no `praxis-metadata-starter` **não** cria RuleSets, snapshots ou decisões locais de fallback. O host continua dono da autorização, da hidratação de fatos autorizados, da transação e dos efeitos de persistência — e mantém `praxis-rules-engine` e `praxis-metadata-starter` alinhados no `pom.xml` sem introduzir código específico de produto nos pacotes da plataforma.

### Regra 2: só projete erros de campo para bindings causais corrigíveis pelo usuário

No `GlobalExceptionHandler`, somente os bindings causais da decisão consolidada viram violações/alvos de campo (`errors[].target`). Em `TECHNICAL_ERROR`, `INCONCLUSIVE` ou `NOT_APPLICABLE`, o fluxo é interrompido pelo `enforce`, mas o Angular mantém a mensagem no resumo geral sem marcar controles como inválidos à toa.

### Regra 3: valide `validationRules` na admissão (`CustomFieldValidationRules.validate`) e sem relógio implícito

Todo serviço de autoria deve chamar `CustomFieldValidationRules.validate(validationRules)` **antes** de persistir ou ativar uma definição. Operadores com `purity = contextual` (como `now` e `daysSince`) são recusados na admissão porque o adapter de campos customizados não possui relógio/timezone implícito — use o template governado de regras quando precisar de contexto temporal explícito.

### Regra 4: capture um único snapshot de definições (`prepareCustomFields`) e nunca confie em `entity` vindo do cliente

A raiz `entity` só pode ser fornecida por código confiável do servidor após carregar e autorizar o registro persistido. Em criação (`validateForCreate()`), `entity` é `null` explícito; em validação standalone (`validateWithoutEntity()`), `entity` fica fora das raízes disponíveis e qualquer referência a ela falha fechado.

---

## 3. Antes e depois: exceção genérica vs. ponte governada com `422`/`409`/`400`

Compare um bloqueio artesanal no serviço com a ponte governada traduzida pelo `GlobalExceptionHandler` e a admissão/validação de `validationRules.jsonLogic`.

### Antes (anti-padrão — exceção genérica perde status, campo-alvo, decisão e linhagem)

```java
// Anti-padrão ilustrativo — vira 500 opaco ou 400 sem decisão de 5 estados, sem targetField e sem auditoria
if (draft.getRequestedAmount().compareTo(draft.getLimit()) > 0) {
    throw new IllegalStateException("Valor " + draft.getRequestedAmount() + " excede o limite " + draft.getLimit());
}
```

### Depois (compilável — exceção tipada de regra + admissão e validação de `validationRules.jsonLogic`)

```java
package com.example.workforce.bridge;

import org.praxisplatform.rules.contract.DecisionSource;
import org.praxisplatform.rules.contract.DecisionStage;
import org.praxisplatform.rules.contract.RuleDecision;
import org.praxisplatform.rules.violation.PraxisRuleViolationException;
import org.praxisplatform.rules.violation.SlotViolationDetail;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.customfields.CustomFieldDataType;
import org.praxisplatform.uischema.customfields.CustomFieldDescriptor;
import org.praxisplatform.uischema.customfields.CustomFieldValidationRules;
import org.praxisplatform.uischema.customfields.CustomFieldValidator;
import org.praxisplatform.uischema.customfields.CustomFields;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public final class GovernedRuleBridgeExample {

    public record AllowanceDraft(
            BigDecimal limit,
            @CustomFields(resourceKey = "workforce.allowances") Map<String, Object> customFields
    ) {}

    public PraxisRuleViolationException buildOverlapConflictViolation() {
        SlotViolationDetail detail = new SlotViolationDetail(
                "WF-01151",
                "assignment-guard",
                "overlap-check",
                DecisionSource.PRODUCT,
                DecisionStage.PROTECTED_GUARD,
                RuleDecision.DENY,
                "startDate",
                "Já existe uma designação ativa sobreposta para este colaborador no período informado.",
                "workforce.assignments.no-overlap",
                "CONFLICT"
        );
        return new PraxisRuleViolationException(detail);
    }

    public CustomFieldDescriptor buildValidatedAdvanceDescriptor() {
        Map<String, Object> validationRules = Map.of(
                "jsonLogic", Map.of("<=", List.of(Map.of("var", "value"), Map.of("var", "draft.limit"))),
                "message", "O valor solicitado ultrapassa o limite."
        );
        // Gate obrigatório de admissão antes de gravar ou ativar a definição
        CustomFieldValidationRules.validate(validationRules);

        return new CustomFieldDescriptor(
                "valorAdiantamento",
                "Valor do adiantamento",
                "Valor solicitado como adiantamento da diária pelo colaborador.",
                CustomFieldDataType.DECIMAL,
                FieldControlType.CURRENCY_INPUT,
                "financeiro",
                1,
                false,
                false,
                true,
                false,
                true,
                null, null, null, null, null,
                null, null, null, List.of(),
                List.of(), null, null, Map.of(),
                validationRules
        );
    }

    public void validateAdvanceForCreate(AllowanceDraft draft) {
        CustomFieldDescriptor descriptor = buildValidatedAdvanceDescriptor();
        CustomFieldValidator validator = new CustomFieldValidator(
                (resourceKey, tenantId, schemaType) -> List.of(descriptor)
        );
        validator.prepare(draft, "workforce.allowances", "default", "request").validateForCreate();
    }
}
```

### Wire-JSON real emitido pelo `GlobalExceptionHandler`

**1. `PraxisRuleViolationException` com `category = "CONFLICT"` → `HTTP 409 Conflict` (`handleRuleViolation`):**

```json
{
  "status": "failure",
  "message": "Já existe uma designação ativa sobreposta para este colaborador no período informado.",
  "timestamp": "2026-12-19T12:00:00",
  "errors": [
    {
      "message": "Já existe uma designação ativa sobreposta para este colaborador no período informado.",
      "type": "https://example.com/probs/rule-violation",
      "title": "Rule evaluation rejected the operation",
      "status": 409,
      "detail": "Já existe uma designação ativa sobreposta para este colaborador no período informado.",
      "instance": "/api/workforce/assignments",
      "category": "CONFLICT",
      "code": "WF-01151",
      "target": "startDate",
      "decision": "DENY",
      "reasonCodes": ["WF-01151"],
      "slotKeys": ["assignment-guard"],
      "decisionSources": ["PRODUCT"],
      "violations": [
        {
          "code": "WF-01151",
          "slotKey": "assignment-guard",
          "bindingKey": "overlap-check",
          "source": "PRODUCT",
          "stage": "PROTECTED_GUARD",
          "decision": "DENY",
          "targetField": "startDate",
          "messagePtBr": "Já existe uma designação ativa sobreposta para este colaborador no período informado.",
          "lineage": "workforce.assignments.no-overlap",
          "category": "CONFLICT"
        }
      ],
      "targetField": "startDate"
    }
  ]
}
```

**2. `CustomFieldValidationException` → `HTTP 400 Bad Request` (`handleCustomFieldValidation`):**

```json
{
  "status": "failure",
  "message": "Validation error.",
  "errors": [
    {
      "message": "O valor solicitado ultrapassa o limite.",
      "type": "https://example.com/probs/validation-error",
      "title": "customFields.valorAdiantamento",
      "status": 400,
      "detail": null,
      "instance": "/api/workforce/allowances",
      "category": "VALIDATION",
      "code": "INVALID_PARAMETER",
      "target": "customFields.valorAdiantamento"
    }
  ]
}
```

> **Nota sobre `traceId`:** quando cabeçalhos de correlação (`X-Request-ID`, `X-Correlation-ID`, `X-Trace-ID`, `traceparent`) ou MDC (`traceId`/`X-B3-TraceId`) estão presentes, `GlobalExceptionHandler.enrichErrorDetails(...)` inclui também `"traceId"` nos detalhes do erro.

| Aspecto | Antes (`IllegalStateException` genérico) | Depois (Ponte governada `GlobalExceptionHandler`) |
|---|---|---|
| **Status HTTP semântico** | `500` ou `400` indistinto | `409 Conflict` (conflito), `422` (regra de negócio) ou `400` (`customFields.<key>`) |
| **Destaque automático no formulário** | Usuário precisa adivinhar qual campo falhou | `target` / `targetField` aponta exatamente para `startDate` ou `customFields.valorAdiantamento` |
| **Proveniência e Raio-X** | Nenhuma | `decision`, `reasonCodes`, `slotKeys`, `decisionSources` e `violations[]` (sem repetição $O(N^2)$) |
| **Segurança da resposta** | Ecoa valores brutos/fatos na mensagem | Zero `facts`, `outputs`, `cause` ou valores submetidos na resposta HTTP |

---

## 4. Violação de regra (`PraxisRuleViolationException` e `GlobalExceptionHandler`)

### 4.1 Como lançar e preservar `PraxisRuleViolationException`

Lance a exceção por meio de `GovernedRuleEngineTemplate.enforce(...)` ou construa-a diretamente com `(RuleDecisionPlan, RuleEvaluationResult, RuleErrorCatalog)` — ou com `List<SlotViolationDetail>` para rejeição direta de slot. O `RuleErrorCatalog` contém **somente textos e linhagem publicáveis**.

- **`GovernedResourceCommandExecutor`:** preserva e relança `PraxisRuleViolationException`, `CustomFieldValidationException` e `ResourceVersionPreconditionException` ao atravessar o provider do host, permitindo que comandos governados (`@WorkflowAction`) publiquem exatamente o mesmo contrato RFC 9457 (evolução da RFC 7807). Outras exceções inesperadas continuam sanitizadas pelo executor.
- **`JpaResourceBulkEngine`:** captura e traduz `RuleDecision.DENY` (limitando diagnósticos em `evaluateTarget` a **16** `ResourceCommandMessage`s; em `confirm`, mapeando `409` → `TARGET_STATE_CONFLICT` e `422` → `TARGET_INVALID`), `CustomFieldValidationException` (`TARGET_INVALID`) e `ResourceVersionPreconditionException` com status `412` (`TARGET_VERSION_CONFLICT`) em rejeições por alvo no envelope do lote. Somente desfechos **não-`DENY`** (`TECHNICAL_ERROR`, `INCONCLUSIVE`, `NOT_APPLICABLE`) e pré-condições **não-`412`** são relançados até o `GlobalExceptionHandler`.

### 4.2 Regras exatas de tradução no `GlobalExceptionHandler`

- **Status HTTP:** o `GlobalExceptionHandler` lê `ex.getHttpStatus()` diretamente de `PraxisRuleViolationException` (cuja lógica em `praxis-rules-engine` deriva **`409 Conflict`** quando todas as violações possuem `category = "CONFLICT"` *case-insensitive*, e **`422 Unprocessable Entity`** nos demais casos) e não recalcula `CONFLICT` vs. `BUSINESS_LOGIC` localmente — sempre no envelope `RestApiResponse.failure(...)` com `status: "failure"`, `timestamp` e `errors[]` de `CustomProblemDetail` (RFC 9457 / RFC 7807).
- **Prevenção de expansão quadrática:** o **primeiro** item de `errors[]` publica as extensões agregadas planas (`decision`, `reasonCodes`, `slotKeys`, `decisionSources` e `violations`) **uma única vez** (sem wrapper `properties` nem exposição de `facts`/`outputs`/`cause`). Itens subsequentes de `errors[]` carregam seu `code`, `target`, `targetField` (quando existir) e `decision` sem repetir o agregado inteiro.
- **Conteúdo de cada entrada em `violations[]`:** preserva `code`, `slotKey`, `bindingKey`, `source`, `stage`, `decision`, `targetField`, `messagePtBr`, `lineage` e `category` (default `BUSINESS_LOGIC`). A mensagem principal da resposta é a primeira mensagem resolvida no catálogo, com fallback público genérico.
- **Somente bindings causais:** `reasonCodes` preserva as razões consolidadas de `RuleEvaluationResult`. Apenas os bindings causais dessa decisão são projetados como violações/campos de correção:
  - Um ramo `NOT_APPLICABLE` ou `INCONCLUSIVE` anterior ao `DENY` de outro ramo **não** acrescenta erro de campo;
  - Em resultado consolidado `NOT_APPLICABLE`, a projeção conserva os motivos dos bindings terminais;
  - Razões de dependências bloqueadas que o evaluator não consolidou não viram erros de campo.
- **Semântica das 5 decisões:** `TECHNICAL_ERROR` e `INCONCLUSIVE` permanecem decisões distintas em `decision` (ambas impedem a continuação via `enforce`). A categoria HTTP é `CONFLICT` para `409` e `BUSINESS_LOGIC` para `422`. O status dessa ponte **não** autoriza retry automático nem significa que toda falha seja corrigível pelo usuário; exceções inesperadas continuam no tratamento sanitizado de `HTTP 500`.

---

## 5. Validação JSON Logic em campos customizados (`validationRules.jsonLogic`)

### 5.1 Contrato de definição e projeção em `/schemas/filtered`

`CustomFieldDescriptor.validationRules` aceita um mapa com a chave obrigatória `jsonLogic` e a chave opcional `message` (string não vazia):

```json
{
  "jsonLogic": { "<=": [{ "var": "value" }, { "var": "draft.limit" }] },
  "message": "O valor solicitado ultrapassa o limite."
}
```

- O construtor sem regras continua disponível para definições sem restrição condicional.
- O schema público em `/schemas/filtered` sinaliza a existência da regra com **`x-ui.validationMode: "json-logic"`** (omitido em projeções de filtro). A árvore JSON Logic e a mensagem permanecem no servidor; o fingerprint de schema continua sensível à definição; o cliente usa os metadados de apresentação e exibe o erro retornado pelo servidor.

### 5.2 As 4 raízes explícitas (sem resolução implícita)

| Raiz | Origem | Disponível em |
|---|---|---|
| **`value`** | Valor do campo avaliado (`null` explícito tanto para omissão quanto para chave enviada com `null`) | Todos os modos |
| **`customFields`** | Container completo `customFields` submetido | Todos os modos |
| **`draft`** | DTO submetido (ou projeção efetiva hidratada pelo host); no overload de mapas, objeto contendo `customFields` | Todos os modos |
| **`entity`** | Estado previamente carregado e autorizado no servidor (`null` explícito em `CREATE`; **indisponível** em validação standalone) | `validateForCreate` (`null`), `validateForUpdate` (estado persistido) e `prepareDomainMutation` |

### 5.3 Ciclo de vida em `CREATE`, `UPDATE`, standalone e comandos versionados

As bases resource-oriented (`AbstractBaseResourceService`) executam `prepareCustomFields(dto, schemaType)` para capturar **um único snapshot** de definições por recurso/tenant/operação, validar tipos e restrições primitivas (obrigatoriedade, tipo, limites, tamanho, `pattern` e chaves desconhecidas) **antes** de carregar a entidade, e guardar cópia dos fatos do request e das atribuições `readOnly`:

- **Em `UPDATE` (e bulk):** a base carrega e autoriza a entidade (e valida precondição `If-Match` no update versionado), só então chama `PreparedValidation.validateForUpdate(existing)` — **antes** de `beforeUpdate`, mapper ou `save`. Snapshots `readOnly` idênticos ao valor persistido são aceitos; alterações e limpezas explícitas são rejeitadas; as chaves `readOnly` retornadas são restauradas após o mapper.
  - Regras que observam apenas `value`, `customFields` ou `draft` **não** percorrem a entidade.
  - Quando a expressão observa `entity` (ou o contexto completo `{"var": ""}`), `CustomFieldJsonLogic.entityFacts(entity)` desempacota o proxy Hibernate (`Hibernate.unproxy`) e projeta **apenas escalares, coleções escalares, valores embedded e o container JSON `customFields`** — nunca invoca getters de associações JPA. Fatos que dependam de relações exigem uma projeção JSON confiável preparada pelo domínio.
- **Em `CREATE`:** `validateForCreate()` injeta `entity = null` explicitamente. Quando uma regra observa `draft`, a base pode construir um candidato não persistido e chamar `prepareCreateValidationDraft(dto, candidate)` (em `UPDATE`, a base entrega a cópia destacada pré-update em `prepareUpdateValidationDraft(id, candidate, dto)`, e apenas a implementação padrão aplica o update no candidato e o mapeia para `toResponse(candidate)`, mantendo `entity` como o estado persistido original). O host pode hidratar o candidato com fatos autorizados do pai retornando uma projeção DTO explícita — nunca um grafo JPA nem com persistência dentro desse hook.
- **Validação standalone (`validateWithoutEntity` / `validateCustomFields`):** não há raiz `entity`; qualquer expressão que referencie `entity` falha fechado como configuração incompatível (não presume `CREATE`). Um chamador que conhece o contexto de criação deve usar explicitamente:

```java
// Dentro de um serviço customizado fora do ciclo herdado
var prepared = validator.prepare(dto, resourceKey, tenantId, "request");
prepared.validateForCreate(); // ou validateForCreate(trustedEffectiveDraft), após hidratação explícita
```

- **Comandos de domínio versionados (`executeVersionedMutation`):** `CustomFieldValidator.prepareDomainMutation(projection, entity, resourceKey, tenantId, schemaType)` captura o contrato DTO, uma única lista de definições e — somente se alguma regra observar `entity` — os fatos escalares anteriores + `customFields`. Após o callback, `DomainMutationValidation.validate(result, entity)` valida a projeção resultante antes do `save`, permitindo alterações `readOnly` calculadas pelo servidor enquanto mantém `entity` como o estado anterior. Requests que aceitem `customFields` do cliente continuam exigindo `prepareCustomFields(...)` antes dos efeitos, dentro da mesma transação (para que qualquer rejeição reverta flushes/efeitos).

### 5.4 Admissão, operadores contextuais e tratamento de `null`

- **Admissão obrigatória (`CustomFieldValidationRules.validate(validationRules)`):** rejeita chaves fora de `{jsonLogic, message}`, `message` em branco, operadores/raízes/limites inválidos e **qualquer operador com `purity = contextual`** (como `now` e `daysSince`), inclusive em ramos default ou não selecionados. Valores de datas já presentes em fatos e operadores puros continuam suportados.
- **Falha de negócio vs. erro técnico:** resultado falso da expressão gera `CustomFieldValidationException` → **`HTTP 400`** com `errors[].target = "customFields.<key>"` (sem ecoar valores submetidos). Erro de execução/tipo inesperado lança `IllegalStateException` → **`HTTP 500`** sanitizado.
- **Regra exata para campos opcionais omitidos ou `null`:**
  - Todas as guardas primitivas (`required`, tipo, limites, `pattern`, chaves desconhecidas) executam **antes** do JSON Logic — assim um operando obrigatório ausente ou mal tipado nunca é mascarado por falha de expressão de outro campo.
  - Omitir um campo opcional dispensa apenas restrições locais ao seu `value`; regras que observam `draft`, `entity`, `customFields` ou o contexto completo continuam rodando e podem tornar o campo condicionalmente obrigatório (decidido pelo parser do dialeto, não por busca de substrings).
  - Em regras cross-field com `value = null`: resultado falso mantém a rejeição condicional (`400`), enquanto `RULE_ARGUMENT_TYPE_INVALID` só é dispensado quando **`getNullOperandPaths()` comprova que todos os operandos nulos vieram exclusivamente da raiz `value`**. Erros em `draft`, divisões por zero ou origens locais de iteradores continuam técnicos (`500`). Zero (`0`) é valor presente e continua sendo validado; `{"var": ""}` dentro de iteradores (`all`, `some`, `none`, `map`, `filter`) refere-se ao item local e não exige `entity`.

---

## 6. Experiência de consumo no frontend Angular

O runtime Angular (`@praxisui/dynamic-form`, `@praxisui/crud` e a Gaveta "Regras de Negócio" de `PraxisDecisionInspectorService`) consome `errors[].target`, as mensagens do catálogo e `decision`:

- **`DENY`:** materializa a rejeição diretamente no controle do formulário correspondente a `errors[].target` (inclusive em `customFields.<key>` aninhados) e oferece o Raio-X da violação na gaveta de regras;
- **`TECHNICAL_ERROR`, `INCONCLUSIVE` e `NOT_APPLICABLE`:** permanecem no resumo geral de erro **sem** marcar campos do formulário como inválidos para o usuário tentar corrigir algo fora do seu controle;
- **Compatibilidade segura:** erros legados sem `decision` preservam a materialização pelo `target`; uma decisão desconhecida preserva a mensagem segura sem fabricar erro de campo.

Para fechar o contrato de UX no host (testes integrados HTTP/browser além dos unitários de normalizador):

1. Publique como erro de campo (`target`) apenas causas que o usuário possa de fato corrigir;
2. Preserve `decision` e `category` no consumo, tratando falhas de sistema sem exigir edição inútil;
3. Ofereça resumo localizado mantendo os detalhes em `pt-BR` e a correlação técnica (`code`, `slotKey`, `lineage`);
4. Prove em teste integrado os casos mistos de decisão, os campos customizados aninhados e a limpeza dos erros após a correção.

---

## 7. Quando usar vs. quando não usar

| Necessidade no host | Mecanismo canônico | Por quê |
|---|---|---|
| Regra corporativa versionada, auditável, com 5 estágios, aprovação 4-olhos ou contexto temporal (`now`/`daysSince`) | **`RuleSetDefinition` + `GovernedRuleEngineTemplate.enforce`** | Executa no `praxis-rules-engine`, publica na ontologia `/schemas/domain` e traduz em `409`/`422` com proveniência |
| Restrição simples por tenant em campo dinâmico JSONB (ex.: `value <= draft.limit`, sem relógio implícito) | **`CustomFieldDescriptor.validationRules` (`jsonLogic`)** | Admissão validada por `CustomFieldValidationRules.validate`, `x-ui.validationMode: json-logic` e erro `400` em `customFields.<key>` |
| Validação estrutural básica de campo fixo de DTO (`@NotBlank`, `@Size`, `@Min`) | **Jakarta Bean Validation** | Validado automaticamente em `400 Bad Request` antes de regras de domínio |
| Controle de acesso, escopo de dados multi-organização ou mascaramento LGPD | **Trilha `AUTHORIZATION` (`praxis-authz-*` / OPA)** | Pertence ao pipeline PEP de 15 etapas, jamais misturado à ponte `BUSINESS` |

---

## 8. Lista de verificação para revisão

Antes de aprovar um PR que integra regras governadas ou `validationRules.jsonLogic`:

1. O `pom.xml` mantém alinhadas as versões publicadas de `praxis-rules-engine` e `praxis-metadata-starter`, sem código específico de produto nos pacotes da plataforma?
2. Comandos governados (`GovernedResourceCommandExecutor`) relançam `PraxisRuleViolationException` e `CustomFieldValidationException` intactas, e `JpaResourceBulkEngine` mapeia apenas `DENY`/`CustomFieldValidationException`/`412` em rejeições por alvo (relançando desfechos não-`DENY` e pré-condições não-`412`)?
3. O `RuleErrorCatalog` contém apenas mensagens e `lineage` publicáveis (zero SQL, fatos internos ou dados pessoais)?
4. Toda admissão de `CustomFieldDescriptor.validationRules` chama `CustomFieldValidationRules.validate(...)` antes de persistir/ativar e não usa operadores contextuais (`now`, `daysSince`)?
5. Escritores customizados chamam `prepareCustomFields(dto, "request")` antes dos hooks, passam a entidade autorizada em `validateForUpdate(entity)` (ou `validateForCreate()` na criação) e preservam chaves `readOnly`?
6. O frontend Angular trata `DENY` como erro de campo e mantém `TECHNICAL_ERROR` / `INCONCLUSIVE` / `NOT_APPLICABLE` apenas no resumo geral?

### O que o starter garante automaticamente vs. o que depende de revisão humana

| Garantido automaticamente pelo starter | Depende de revisão humana |
|---|---|
| Tradução de `PraxisRuleViolationException` (`409`/`422`) sem expansão quadrática e sem expor `facts`/`outputs`/`cause`, relançamento intacto em `GovernedResourceCommandExecutor` (e tradução por alvo de `DENY`/`CustomField`/`412` com relançamento de falhas não-`DENY` em `JpaResourceBulkEngine`), validação fechada das 4 raízes e recusa de operadores contextuais em `CustomFieldValidationRules.validate`, proteção de chaves `readOnly` e projeção segura sem travessia de associações JPA em `entityFacts(...)`. | Modelar `RuleErrorCatalog` com `targetField` apenas em erros corrigíveis pelo usuário, manter hidratação de fatos autorizada no host sem efeitos colaterais em `prepare*ValidationDraft`, chamar `CustomFieldValidationRules.validate` na camada de autoria do host e cobrir em testes integrados cenários `409`, `422`, `400` e limpeza de erro na UI. |

---

## 9. Glossário

| Termo | Significado neste guia |
|---|---|
| **`PraxisRuleViolationException`** | Exceção tipada do `praxis-rules-engine` traduzida pelo `GlobalExceptionHandler` em `409 Conflict` ou `422 Unprocessable Entity` |
| **Decisão de 5 estados (`RuleDecision`)** | `ALLOW`, `DENY`, `NOT_APPLICABLE`, `INCONCLUSIVE` e `TECHNICAL_ERROR` — preservada no campo `decision` da resposta HTTP |
| **`SlotViolationDetail`** | Detalhe estruturado de uma violação de binding ou slot (`bindingKey`, `slotKey`, `source`, `stage`, `decision`, `code`, `targetField`, `category`, `lineage`) |
| **`validationRules.jsonLogic`** | Expressão JSON Logic opcional em `CustomFieldDescriptor` avaliada sobre as 4 raízes explícitas (`value`, `customFields`, `draft`, `entity`) |
| **Operador contextual (`purity = contextual`)** | Operador que depende de relógio/timezone (como `now`, `daysSince`), aceito no motor governado com contexto explícito, mas recusado em `CustomFieldValidationRules` |
| **`PreparedValidation`** | Snapshot imutável por requisição retornado por `CustomFieldValidator.prepare(...)` com definições ativas, fatos do request e chaves `readOnly` |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Ontologia e Catálogo Semântico de Domínio (`/schemas/domain`)](DOMAIN-CATALOG-ONTOLOGY.md)
- [Erros e Respostas Canônicas](ERROS-E-RESPOSTAS.md)
- [Campos Customizados por Tenant e Fatos de Domínio](../spec/custom-fields-and-resource-facts.md)
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Conceito: Motores de Regras, Especificações JPA e Determinações Reativas](../concepts/rules-engines-and-specifications.md)
- [Conceito: Governança, Linhagem e Autorização Zero-Blueprint](../concepts/domain-governance-lineage-and-authz.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Erros HTTP e Semântica:** [RFC 9457 — Problem Details for HTTP APIs (substitui RFC 7807)](https://datatracker.ietf.org/doc/html/rfc9457) · [RFC 9110 — HTTP Semantics (`400`, `409`, `412`, `422`, `500`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 8259 — JSON](https://datatracker.ietf.org/doc/html/rfc8259)
- **Regras, Validação e Segurança:** [JSON Logic](https://jsonlogic.com/) (dialeto determinístico sem I/O) · [Jakarta Bean Validation 3.0](https://jakarta.ee/specifications/bean-validation/) · [OWASP API Security Top 10](https://owasp.org/API-Security/)

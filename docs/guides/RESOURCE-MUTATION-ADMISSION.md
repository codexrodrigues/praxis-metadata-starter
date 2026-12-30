# Admissão Contextual de Mutações de Recurso

Este guia explica como usar os hooks de admissão contextual (`validateCreate`, `validateUpdate` e `validateDelete`) de `AbstractBaseResourceService` junto ao `ResourceMutationContext` gerado pelo ciclo de vida do `praxis-metadata-starter`, cobrindo escritas diretas (`POST`/`PUT`/`DELETE`), exclusões em lote e lotes declarativos de atualização de campos (`BulkDomainResourceAdapter`).

Ele trabalha em conjunto com os seguintes guias complementares:

- [Ponte de Regras Governadas e Campos Dinâmicos](GOVERNED-RULE-BRIDGE.md) — `PraxisRuleViolationException`, envelopes `409`/`422` e integração com `praxis-rules-engine`;
- [Core Resource Service, Exportação e Comandos Versionados](CORE-RESOURCE-SERVICE.md) — ciclo transacional completo de `AbstractBaseResourceService`, locks e versionamento;
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md) — propostas duráveis, `UNIFORM_UPDATE`, `PER_ITEM_UPDATE` e diagnósticos públicos;
- [Guia 01 — Backend para Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e [Guia 02 — Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md) — criação e evolução de recursos canônicos.

### Como ler este guia

| Perfil / Objetivo | Por onde começar |
|---|---|
| **Entendendo por que a admissão contextual existe e quando ela roda** | Leia as [Seções 1 e 2](#1-o-problema-real-por-que-validações-cegas-à-origem-da-escrita-quebram-em-lote). |
| **Implementando `validateCreate`, `validateUpdate` e `validateDelete` em um serviço** | Vá direto à [Seção 3 (Antes vs. Depois compilável)](#3-antes-vs-depois-guarda-cega-vs-admissão-contextual-canônica) e à [Seção 4](#4-matriz-de-origens-invariantes-do-contexto-e-exclusão-em-lote). |
| **Integrando lotes de campos e evidência protegida (`Candidate.facts`)** | Consulte a [Seção 5](#5-lotes-de-campos-relógio-de-execução-e-evidência-protegida). |
| **Migrando adaptadores bulk ou revisando um PR** | Consulte as [Seções 6 a 8](#6-migração-dos-consumidores-e-provas-exigidas). |

Se encontrar termos como *admissão contextual*, *instante de referência*, *evidência protegida (`Candidate.facts`)* ou *entidade gerenciada*, consulte o [Glossário](#9-glossário) ao final.

---

## 1. O problema real: por que validações cegas à origem da escrita quebram em lote

Em recursos corporativos maduros, uma alteração de estado raramente entra por um único caminho. O mesmo recurso pode ser alterado por um `POST` direto, por um `PUT` versionado, por uma exclusão em lote (`DELETE /batch`) ou por uma atualização declarativa em lote (`UNIFORM_UPDATE` / `PER_ITEM_UPDATE`) dividida em duas fases: **avaliação de proposta** (*preview*) e **confirmação sob lock**.

Sem um contexto de admissão produzido pelo próprio servidor, quatro defeitos surgem rapidamente:

1. **Seleção insegura de política via cliente:** o serviço tenta ler headers ou flags no payload HTTP para saber se está em lote ou em confirmação — abrindo brecha para um cliente forjar o modo de execução.
2. **Efeitos colaterais durante a prévia de lote:** uma validação escrita dentro de `beforeUpdate` acaba alterando a entidade gerenciada pelo JPA ou disparando escritas secundárias durante a etapa de `EVALUATION`, corrompendo o contexto de persistência antes da confirmação.
3. **Inconsistência de data civil no meio de um lote:** um lote de exclusão ou confirmação iniciado às `23:59:59` cruza a meia-noite no fuso de negócio; metade dos itens é avaliada com a data de ontem e a outra metade com a data de hoje.
4. **Regra aprovada na prévia que ficou obsoleta na confirmação:** um fato externo ou o conjunto de políticas mudou entre a criação da proposta de lote e sua confirmação, mas a fotografia do registro não incluía a evidência da decisão avaliada.

#### Fluxo 1 — Admissão em `DIRECT` e `Bulk EVALUATION`

```mermaid
flowchart TB
    Start["Entrada: DIRECT (POST / PUT / DELETE)\nou Bulk EVALUATION\n(UNIFORM_UPDATE / PER_ITEM_UPDATE)"] --> Prep["1. Preparação\nbeforeCreate / beforeUpdate / beforeDelete\nHidrata candidato, valida referências e escopo"]
    Prep --> Admit["2. Admissão Contextual (somente leitura)\nvalidateCreate / validateUpdate / validateDelete\nRecebe ResourceMutationContext do servidor"]
    Admit --> Decision{"Admissão aprovada?"}
    Decision -- "Não" --> Rej["DIRECT: reverte transação (sem efeito)\nBulk EVALUATION: marca alvo BLOCKED\n+ discardEvaluationState()\n(não aborta demais alvos)"]
    Decision -- "Sim" --> Ok["DIRECT: persiste + after* hooks + commit\nBulk EVALUATION: salva Candidate.facts\ne plan + discardEvaluationState()"]
```

#### Fluxo 2 — Reavaliação e integridade em `Bulk CONFIRMATION` (`UNIFORM_UPDATE` / `PER_ITEM_UPDATE`)

```mermaid
flowchart TB
    Gov["1. Governança comum (JpaResourceBulkEngine)\nDivergiu → STOP\n(COMMON_GOVERNANCE_CHANGED)"] --> Lock["2. Lock + fail-fast de versão (adaptador JPA)\nAdquire PESSIMISTIC_WRITE e checa\nobserved == expected\nDivergiu → TARGET_VERSION_CONFLICT\nantes de beforeUpdate / validateUpdate"]
    Lock --> Reeval["3. Reavaliação no adapter\n(no adaptador JPA: snapshot candidate sob lock\ncom beforeUpdate + validateUpdate)\nRejeitado → CONFLICT / DENIED / INVALID\nsem persistir domínio"]
    Reeval --> Check{"4. Rechecagem no motor\n(todos os adapters)\nobservedVersion, facts e plan íntegros?"}
    Check -- "Divergiu" --> Conflict["Rejeita alvo sem persistir domínio\nversão → TARGET_VERSION_CONFLICT\nfacts/plan → TARGET_DEPENDENCY_CHANGED"]
    Check -- "Íntegro" --> Persist["5. Persistência via domain.update()\n(no adaptador JPA: sob lock com beforeUpdate /\nvalidateUpdate / save / afterUpdate) + commit"]
```

> [!IMPORTANT]
> **Regra central:** `ResourceMutationContext` é produzido **exclusivamente pelo ciclo de vida do starter** no servidor. Nunca desserialize origem, modo ou etapa de headers ou payloads HTTP, nunca escreva ou altere a entidade gerenciada dentro de `validate*`, e nunca duplique em guardas estruturais os predicados já governados por um `RuleSet`.

---

## 2. As 4 regras essenciais do modelo mental

1. **Preparar, admitir e persistir são três fases distintas:** `beforeCreate`/`beforeUpdate` preparam e hidratam o candidato e conferem referências e escopo; `validateCreate`/`validateUpdate`/`validateDelete` avaliam a admissão **depois** da preparação e **antes** da persistência, sem escrever nem alterar a entidade gerenciada; `after*` executam efeitos somente após a admissão aprovada.
2. **Construa `NEW` e `OLD` independentes e avalie uma única vez:** em `validateUpdate(context, id, current, dto)`, o domínio constrói `NEW` e `OLD` independentes, aplica ao rascunho a mesma hidratação/mapeamento da escrita e avalia suas regras **uma única vez por admissão**.
3. **O contexto carrega origem, etapa, modo e relógio explícitos:** não tente adivinhar se a operação é lote ou confirmação pela presença de `OLD` nem dependa de `LocalDate.now()` solto em operações de lote; derive a data civil a partir de `context.referenceInstant()` e de um `ZoneId` explícito do domínio.
4. **Onde há `RuleSet`, o motor de regras governa a decisão:** guardas estruturais não devem repetir predicados que já pertencem ao `RuleSet` avaliado pela ponte governada (`GOVERNED-RULE-BRIDGE.md`).

---

## 3. Antes vs. Depois: guarda cega vs. admissão contextual canônica

### Antes (anti-pattern)

```java
// ANTI-PATTERN: confia em header HTTP, muta entidade gerenciada na validação e usa relógio solto
protected void beforeUpdate(Long id, AllocationEntity existing, AllocationUpdateDTO dto) {
    // 1. NUNCA selecione política lendo header HTTP do cliente
    boolean isBulkPreview = "true".equals(currentHttpRequest.getHeader("X-Bulk-Preview"));
    // 2. NUNCA altere a entidade gerenciada durante uma avaliação read-only
    existing.setLastValidatedAt(LocalDate.now()); // fuso implícito + suja o EntityManager!
    if (!isBulkPreview && existing.getEndDate().isBefore(LocalDate.now())) {
        throw new IllegalStateException("Período encerrado.");
    }
}
```

### Depois (exemplo canônico compilável Java 21)

O exemplo abaixo compila com Java 21 e demonstra o uso correto de `ResourceMutationContext`: derivação determinística da data civil a partir de `referenceInstant()` com `ZoneId` explícito, construção de evidência protegida `JsonNode` (somente digests de política e fatos — zero segredos) para comparação na confirmação de lote, e validação das combinações permitidas:

```java
package com.example.workforce.admission;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.praxisplatform.uischema.bulk.BulkMode;
import org.praxisplatform.uischema.service.base.ResourceMutationContext;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

public final class ResourceMutationAdmissionExample {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private ResourceMutationAdmissionExample() {
    }

    public record AllocationState(Long id, LocalDate effectiveUntil, String status) {
    }

    public record AllocationUpdateCommand(LocalDate effectiveUntil, String reason) {
    }

    /**
     * Simula a lógica canônica de {@code AbstractBaseResourceService.validateUpdate(context, id, current, dto)}:
     * - Nunca altera a entidade gerenciada;
     * - Deriva a data civil a partir de {@code context.referenceInstant()} quando em lote/coleção;
     * - Retorna evidência protegida (apenas digests) quando executa em lote de campos.
     */
    public static JsonNode admitUpdate(
            ResourceMutationContext context,
            AllocationState current,
            AllocationUpdateCommand dto,
            String policyDigest,
            String dependentFactsDigest,
            ObjectMapper objectMapper
    ) {
        Objects.requireNonNull(context, "context");
        Instant reference = context.referenceInstant() != null ? context.referenceInstant() : Instant.now();
        LocalDate businessDate = LocalDate.ofInstant(reference, BUSINESS_ZONE);

        // Constrói NEW independente de OLD (current) sem mutar current
        AllocationState candidateNew = new AllocationState(
                current.id(),
                dto.effectiveUntil(),
                current.status()
        );

        if (candidateNew.effectiveUntil() != null && candidateNew.effectiveUntil().isBefore(businessDate)) {
            throw new IllegalStateException("A data final não pode ser anterior à data civil de referência.");
        }

        // Em lote de campos (EVALUATION / CONFIRMATION), devolve evidência protegida sem segredos
        if (context.bulkMode() != null) {
            context.requireBulk();
            ObjectNode evidence = objectMapper.createObjectNode();
            evidence.put("policyDigest", policyDigest);
            evidence.put("dependentFactsDigest", dependentFactsDigest);
            evidence.put("businessDate", businessDate.toString());
            evidence.put("bulkMode", context.bulkMode().name());
            return evidence;
        }
        return null;
    }

    public static ResourceMutationContext createBulkEvaluationContext(Instant proposalInstant) {
        return ResourceMutationContext.bulkEvaluation(BulkMode.UNIFORM_UPDATE, proposalInstant);
    }

    public static ResourceMutationContext createBulkConfirmationContext(Instant confirmationInstant) {
        return ResourceMutationContext.bulkConfirmation(BulkMode.UNIFORM_UPDATE, confirmationInstant);
    }
}
```

| Aspecto | Antes (guarda cega) | Depois (`ResourceMutationContext` + `validate*`) |
|---|---|---|
| **Origem da mutação** | Inferida de header HTTP ou de `OLD != null` | Fornecida pelo servidor via `ResourceMutationContext` (*fail-closed*) |
| **Data civil em lote** | `LocalDate.now()` pode mudar no meio do lote | Derivada de `context.referenceInstant()` único + `ZoneId` explícito |
| **Consistência prévia → confirmação** | Regras podem divergir sem detecção | Evidência `JsonNode` salva em `Candidate.facts` e comparada sob lock |
| **Integridade da entidade gerenciada** | Avaliação pode sujar o `EntityManager` | `validate*` é somente leitura + `discardEvaluationState()` limpa estado |

---

## 4. Matriz de origens, invariantes do contexto e exclusão em lote

### Origens suportadas e valores exatos de `ResourceMutationContext`

| Origem | Factory canônica | `kind` | `stage` | `bulkMode` | `collection` | `referenceInstant` |
|---|---|---|---|---|---|---|
| **`POST` (criação direta)** | `create()` | `CREATE` | `DIRECT` | `null` | `false` | `null` |
| **`PUT` versionado (após lock e `If-Match`)** | `update()` | `UPDATE` | `DIRECT` | `null` | `false` | `null` |
| **`DELETE` de item** | `delete()` | `DELETE` | `DIRECT` | `null` | `false` | `null` |
| **`DELETE` em lote (`deleteAllById`)** | `deleteBatch()` | `DELETE` | `DIRECT` | `null` | `true` | Instante único da coleção |
| **Avaliação de lote de campos** | `bulkEvaluation(mode, instant)` | `UPDATE` | `EVALUATION` | `UNIFORM_UPDATE` ou `PER_ITEM_UPDATE` | `false` | Instante de criação da proposta |
| **Revalidação e confirmação de lote** | `bulkConfirmation(mode, instant)` | `UPDATE` | `CONFIRMATION` | `UNIFORM_UPDATE` ou `PER_ITEM_UPDATE` | `false` | Instante fresco da chamada |

### Combinações inválidas bloqueadas *fail-closed* no construtor

O construtor compacto de `ResourceMutationContext` rejeita com `IllegalArgumentException("Invalid native mutation context")` antes de qualquer callback de domínio ser invocado:

- `stage != DIRECT` sem `bulkMode` preenchido;
- `bulkMode != null` combinado com `stage == DIRECT`, `kind != UPDATE` ou `collection == true`;
- `bulkMode == BulkMode.DOMAIN_COMMAND` (comandos de domínio usam sua própria porta tipada e não passam como lote de campos);
- `collection == true` com `kind != DELETE`;
- `stage != DIRECT` com `referenceInstant == null`.

### Ordem transacional da exclusão em lote (`deleteAllById`)

1. A exclusão em lote adquire locks nos alvos na **ordem canônica** (prevenindo deadlocks);
2. Executa **todos** os `beforeDelete` e admite **todos** os alvos via `validateDelete` **antes** da primeira remoção física ou da primeira chamada a `afterDelete`;
3. Qualquer rejeição reverte toda a transação (isso não substitui FKs no banco, locks de dependências ou efeitos de domínio);
4. Consumidores que antes dependiam de intercalar a preparação do próximo alvo com o efeito do anterior devem reorganizar o comportamento separando **guardas anteriores à escrita** e **efeitos posteriores**, usando os hooks de coleção (`beforeDeleteAllById` / `afterDeleteAllById`) quando houver decisão conjunta;
5. O contexto da coleção (`deleteBatch()`) captura um **único `referenceInstant`** após a preparação do lote e o compartilha entre todos os alvos — garantindo consistência mesmo se a validação atravessar a mudança de data civil no fuso de negócio.

---

## 5. Lotes de campos, relógio de execução e evidência protegida

### Contrato explícito em `BulkDomainResourceAdapter`

- `evaluate(ID id, String expectedVersion, List<BulkFieldChange> changes, ResourceMutationContext context, BulkEditableFields fields)` e `update(ID id, String expectedVersion, JsonNode candidate, ResourceMutationContext context)` recebem o contexto explícito gerado pelo motor.
- `UNIFORM_UPDATE` e `PER_ITEM_UPDATE` conservam o **modo real** e a **etapa** (`EVALUATION` ou `CONFIRMATION`) da intenção congelada — nunca infira esses dados pela presença de `OLD`.
- `DOMAIN_COMMAND` mantém sua porta tipada própria e não é admitido como lote de campos por este contexto.
- Adaptadores com persistência gerenciada implementam `discardEvaluationState()` para descartar alterações acidentais de avaliação sem disparar *flush* antes do próximo alvo.

### Semântica do relógio de referência (`referenceInstant`)

- **Avaliação de proposta (`EVALUATION`):** usa o instante de criação da proposta.
- **Confirmação ou avanço (`CONFIRMATION`):** cada chamada captura um **instante fresco único**, compartilhado pela revalidação e pela escrita de todos os alvos daquela chamada.
- O domínio deriva sua data civil a partir desse instante e de um `ZoneId` explícito. Uma nova chamada ou retomada assíncrona pode receber um instante diferente — não existe promessa de relógio congelado por toda a vida útil de uma execução assíncrona.

### Evidência protegida da decisão (`JsonNode` em `Candidate.facts`)

- `validateUpdate(context, id, current, dto)` pode retornar um `JsonNode` com **evidência protegida da decisão** — por exemplo, digests do conjunto de políticas e dos fatos dependentes usados na avaliação.
- O adaptador armazena essa evidência junto à fotografia do recurso em `BulkDomainResourceAdapter.Candidate.facts`. Na confirmação, o protocolo nativo reavalia e compara essa evidência antes de gravar; se não houver evidência adicional (`null`), preserva-se a fotografia ordinária do recurso.
- **Sigilo obrigatório:** nunca inclua segredos, credenciais ou PII bruta na evidência nem projete `Candidate.facts` diretamente na resposta HTTP pública. O domínio continua responsável pela completude das populações, pela autorização e pelos locks que impedem mudanças concorrentes relevantes entre a avaliação bloqueada e a escrita.

---

## 6. Migração dos consumidores e provas exigidas

### Migração de código Java (incompatível na fonte)

- Implementações e decoradores de `BulkDomainResourceAdapter` devem aceitar e encaminhar:
  - o **4º argumento** (`ResourceMutationContext`) em `update(id, expectedVersion, candidate, context)`;
  - o **`ResourceMutationContext`** (no lugar do antigo parâmetro `BulkMode`) em `evaluate(id, expectedVersion, changes, context, fields)`.
- Atualize starter, decoradores e testes **no mesmo corte**; não crie overloads legados, aliases nem seleção de política por estado global (`ThreadLocal` ad hoc).
- O contrato HTTP de lote e o payload enviado pelo cliente permanecem os canônicos (sem quebra de API externa).

### Provas de regressão e aceite do host

- No starter, `ResourceMutationContextTest` e `ResourceMutationBulkContextTest` cobrem ordem de execução, combinações inválidas, os dois modos/etapas de lote, controle de versão e evidência protegida.
- A aceitação de um host corporativo exige, além disso, **provas transacionais** cobrindo regras de negócio reais, FKs no banco, efeitos colaterais, *rollback* em rejeição, camada HTTP/idempotência e o modelo de concorrência do recurso.

---

## 7. Quando usar `validate*` vs. `before*` vs. `RuleSet`

| Necessidade | Mecanismo canônico | O que evitar |
|---|---|---|
| **Hidratar campos, normalizar strings ou resolver referências JPA antes de salvar** | `beforeCreate` / `beforeUpdate` / `beforeDelete` | Misturar avaliação de regras de negócio sensíveis ao modo de lote na preparação |
| **Decisão de admissão que depende da origem (`POST`/`PUT`/`DELETE`/lote), da etapa ou do instante de referência, ou que produz evidência `JsonNode`** | `validateCreate` / `validateUpdate` / `validateDelete` com `ResourceMutationContext` | Ler headers HTTP, mutar entidade gerenciada ou usar `LocalDate.now()` solto |
| **Política declarativa governada com versionamento, 5 estágios e explicabilidade** | `RuleSet` (`praxis-rules-engine`) integrado via `validate*` | Duplicar os mesmos predicados em guardas imperativas no serviço |
| **Ação de negócio em lote que executa transição transacional dedicada** | `BulkMode.DOMAIN_COMMAND` (porta tipada própria) | Tentar modelar comando de domínio como lote de atualização de campos |

---

## 8. Checklist de revisão de PR e fronteira de responsabilidades

### Checklist objetivo para revisão de PR

- [ ] Nenhuma política de escrita lê headers HTTP ou flags de payload para inferir modo, etapa ou lote?
- [ ] `validateCreate`, `validateUpdate` e `validateDelete` são estritamente somente leitura (não persistem nem alteram entidades gerenciadas)?
- [ ] Em `validateUpdate`, `NEW` e `OLD` são construídos de forma independente com a mesma hidratação da escrita e avaliados uma única vez por admissão?
- [ ] Em exclusão em lote e lotes de campos, a data civil é derivada de `context.referenceInstant()` com `ZoneId` explícito?
- [ ] A evidência `JsonNode` retornada por `validateUpdate` contém apenas digests/metadados protegidos (zero segredos) e nunca é exposta diretamente na resposta pública?
- [ ] Implementações e decoradores de `BulkDomainResourceAdapter` encaminham `ResourceMutationContext` sem overloads legados nem estado global?
- [ ] Existem testes transacionais no host comprovando regras, FKs, rollback em rejeição e concorrência?

### O que o starter garante automaticamente vs. o que depende do host

| Responsabilidade | Starter (`praxis-metadata-starter`) | Host (aplicação corporativa) |
|---|---|---|
| **Geração *server-owned* de `ResourceMutationContext` e bloqueio de combinações impossíveis** | Garante no construtor compacto e no lifecycle de `AbstractBaseResourceService` / motor bulk. | Nunca substituir o contexto por dados vindos do cliente. |
| **Ordem `before*` → `validate*` → escrita (e admissão de todos os alvos antes da 1ª remoção em `deleteAllById`)** | Garante automaticamente em `AbstractBaseResourceService`. | Separar guardas anteriores à escrita de efeitos posteriores (`after*` / hooks de coleção). |
| **Captura do instante único de coleção/proposta/confirmação e comparação de `Candidate.facts`** | Garante em `ResourceMutationContext` e no protocolo nativo do motor bulk. | Derivar data civil com `ZoneId` explícito e gerar evidência `JsonNode` limpa (sem segredos). |
| **Completude de fatos, autorização, FKs, locks de dependências e provas transacionais** | Reverte a transação quando `validate*` lança exceção. | **Obrigatório no host:** manter FKs, autorização, locks de dependências e suíte transacional de aceite. |

---

## 9. Glossário

| Termo | Definição prática |
|---|---|
| **`ResourceMutationContext`** | Registro imutável produzido pelo servidor com `(kind, stage, bulkMode, collection, referenceInstant)` que identifica a origem confiável de uma admissão nativa. |
| **Admissão contextual (`validate*`)** | Fase somente leitura executada após `before*` e antes da persistência para aprovar ou rejeitar a escrita (e opcionalmente emitir evidência `JsonNode` em `validateUpdate`). |
| **Instante de referência (`referenceInstant`)** | `Instant` único capturado pelo servidor para um lote de exclusão, criação de proposta ou chamada de confirmação, garantindo data civil consistente para todos os alvos daquela chamada. |
| **Evidência protegida (`Candidate.facts`)** | Objeto `JsonNode` opcional retornado por `validateUpdate` (ex.: digests de políticas e fatos dependentes) guardado junto à fotografia do recurso e revalidado sob lock antes da escrita em lote. |
| **Entidade gerenciada** | Instância anexada ao contexto de persistência JPA (`EntityManager`) cujas alterações podem ser sincronizadas (*flush*) ao banco — nunca deve ser mutada dentro de hooks `validate*`. |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Ponte de Regras Governadas e Campos Dinâmicos](GOVERNED-RULE-BRIDGE.md) — integração com `praxis-rules-engine` e envelopes `409`/`422`;
- [Core Resource Service, Exportação e Comandos Versionados](CORE-RESOURCE-SERVICE.md) — `AbstractBaseResourceService`, locks e comandos versionados;
- [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md) — propostas duráveis, modos de lote e diagnósticos públicos;
- [Guia 01 — Backend para Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e [Guia 02 — Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md) — criação e evolução de recursos canônicos;
- [Status de Lote e Release Candidates](../technical/BULK-AND-RELEASE-CANDIDATES-STATUS.md) · [Hub de Conceitos Fundamentais](../concepts/index.md).

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Persistência, Tempo e JSON:** [Jakarta Persistence (`EntityManager` / `PESSIMISTIC_WRITE`)](https://jakarta.ee/specifications/persistence/) · [ISO 8601 / RFC 3339 (`Instant`)](https://datatracker.ietf.org/doc/html/rfc3339) + [IANA TZDB / RFC 9557 (`ZoneId`)](https://datatracker.ietf.org/doc/html/rfc9557) · [RFC 8259 — JSON](https://datatracker.ietf.org/doc/html/rfc8259)
- **HTTP e Segurança:** [RFC 9110 — HTTP Semantics (`409`, `412`, `422`)](https://datatracker.ietf.org/doc/html/rfc9110) · [OWASP API Security Top 10](https://owasp.org/API-Security/)

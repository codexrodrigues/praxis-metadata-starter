# Ordenação Padrão (`@DefaultSortColumn`) e Ordenação *Fail-Closed* (`ResourceSortRegistry`)

Este guia explica como o `praxis-metadata-starter` define uma ordenação padrão determinística nas listagens (`@DefaultSortColumn`) e como valida, traduz e publica a ordenabilidade de cada coluna em modo ***fail-closed*** por meio do `ResourceSortRegistry`.

Ele trabalha em conjunto com os seguintes recursos e guias complementares:

- Javadoc: [`@DefaultSortColumn`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/service/base/annotation/DefaultSortColumn.html) e [`BaseResourceQueryService`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/service/base/BaseResourceQueryService.html);
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — contrato HTTP de `/filter`, `/filter/cursor`, `/locate` e `@Filterable`;
- [Core Resource Service, Exportação e Comandos Versionados](CORE-RESOURCE-SERVICE.md) — cursor keyset, `getIdentityPaths()` e `resolveExportSort`;
- [Exportação de Coleções](COLLECTION-EXPORT.md) — validação de ordenação aplicada ao `POST /export`;
- [Erros e Respostas](ERROS-E-RESPOSTAS.md) — envelope de falha `HTTP 400` (`INVALID_SORT_FIELD`).

### Como ler este guia

| Perfil / Objetivo | Por onde começar |
|---|---|
| **Entendendo por que o sort padrão do Spring Data falha em tabelas corporativas** | Leia as [Seções 1 e 2](#1-o-problema-real-por-que-sort-livre-quebra-tabelas-e-esconde-registros). |
| **Configurando `@DefaultSortColumn`, `sortPath` e `@UISchema(sortable = false)`** | Vá direto à [Seção 3 (Antes vs. Depois compilável)](#3-antes-vs-depois-ordenação-frágil-vs-contrato-fail-closed). |
| **Entendendo a ordem de precedência, `LEFT JOIN` sort e `CollectionInvalidSortPolicy`** | Consulte as [Seções 4 e 5](#4-ordenação-padrão-com-defaultsortcolumn-e-fallback-de-identidade). |
| **Decidindo qual mecanismo usar ou revisando um PR** | Use as [Seções 6 e 7](#6-quando-usar-cada-mecanismo-de-ordenação). |

Se encontrar termos como *implicit inner join*, *sortPath server-side*, *LEFT JOIN sort* ou *CollectionInvalidSortPolicy*, consulte o [Glossário](#8-glossário) ao final.

---

## 1. O problema real: por que `sort` livre quebra tabelas e esconde registros

Imagine uma tabela corporativa de colaboradores exibindo 12 colunas: algumas mapeiam diretamente colunas do banco (`fullName`, `hireDate`), outras projetam campos de associações opcionais (`departmentName` vindo de `department.name`) e outras são puramente calculadas em memória no `ResponseDTO` (`tenureLabel`, `riskBadge`).

Sem um registro canônico de ordenação no backend, quatro falhas aparecem rapidamente em produção:

1. **Listagens não determinísticas:** quando o cliente não envia `?sort=...`, o banco devolve linhas em ordem arbitrária — a página 1 muda de ordem após um `UPDATE` e a paginação perde consistência.
2. **HTTP 500 ao clicar em coluna derivada:** a UI exibe todas as colunas como clicáveis; o usuário clica em `tenureLabel`, o Spring Data tenta traduzir para a entidade JPA e lança `PropertyReferenceException` ou `InvalidDataAccessApiUsageException`.
3. **Registros somem silenciosamente ao ordenar por associação opcional:** ao ordenar por `department.name` com navegação JPQL/Criteria padrão, o JPA gera um *implicit inner join* — colaboradores sem departamento (`department == null`) desaparecem da tabela ordenada!
4. **Vazamento do modelo interno de tabelas:** para contornar o mapeamento, o frontend passa a enviar caminhos internos da entidade JPA na URL, acoplando clientes à estrutura de banco.

```mermaid
flowchart LR
    subgraph Fontes["Metadados Estruturais do Recurso"]
        E["Entidade JPA\n@DefaultSortColumn\n@Id / @EmbeddedId"]
        D["ResponseDTO\n@UISchema(sortable, sortPath)\n@DomainLineage / @ResourceReference"]
        F["FilterDTO\n@Filterable(relation)"]
        S["Service\ngetSortPropertyAliases()"]
    end

    E --> R["ResourceSortRegistry\nFonte Única da Verdade\n(Fail-Closed)"]
    D --> R
    F --> R
    S --> R

    R --> UI["/schemas/filtered (response)\nResourceSortabilitySchemaEnricher\nPublica x-ui.sortable = true/false\n(Cache-Control: max-age=0, must-revalidate, public + ETag)"]
    R --> Q["Execução Runtime\n/filter, /filter/cursor, /locate, /export\nLEFT JOIN sort para associações opcionais\nInválido -> 400 INVALID_SORT_FIELD"]
```

> [!IMPORTANT]
> **Regra central:** o `ResourceSortRegistry` é a **fonte única da verdade** compartilhada entre o schema publicado para a UI (`x-ui.sortable`) e a execução SQL em runtime (`/filter`, `/filter/cursor`, `/locate`, `/export`). Nenhuma coluna clicável na tabela pode falhar com `500` em runtime, e nenhum caminho interno `sortPath` vaza para o OpenAPI.

---

## 2. As 4 regras essenciais do modelo mental

1. **Toda listagem tem ordem padrão determinística:** anote a entidade com `@DefaultSortColumn(priority = ..., ascending = ...)`; quando ausente, o starter aplica fallback automático para `identityPaths` em ordem ascendente (garantindo consistência em `/all`, `/filter` e `/filter/cursor`).
2. **Ordenabilidade é *fail-closed* por padrão:** qualquer propriedade do `ResponseDTO` que não resolva para um caminho escalar válido na entidade (via identidade, alias do serviço, `@UISchema(sortPath)`, `DtoEntityPathResolver` ou `@Filterable(relation)`) nasce bloqueada (`x-ui.sortable = false`), rejeitada com `HTTP 400` (`INVALID_SORT_FIELD`) sob a política padrão `REJECT`.
3. **`@UISchema(sortPath = "...")` é estritamente *server-side*:** permite que o cliente ordene pelo nome público do DTO (`?sort=departmentName,asc`) enquanto o servidor traduz para `"department.name"` sem jamais expor `"department.name"` no OpenAPI ou em `x-ui`.
4. **Associações opcionais preservam linhas nulas com `LEFT JOIN`:** quando o caminho resolvido atravessa `@ManyToOne` ou `@OneToOne` opcionais (`SortTarget.requiresLeftJoin == true`), o executor aplica **`LEFT JOIN`** em vez de *implicit inner join*, preservando registros sem associação.

---

## 3. Antes vs. Depois: ordenação frágil vs. contrato *fail-closed*

### Antes (anti-pattern)

```java
// ANTI-PATTERN: sem @DefaultSortColumn, sem @UISchema(sortPath) e sem bloquear campo calculado
@Entity
public class BadEmployee {
    @Id
    private Long id;
    private String fullName;
    @ManyToOne(optional = true)
    private Department department; // ordenar por "department.name" via inner join some com linhas sem unidade
}

public record BadEmployeeDTO(
        Long id,
        String fullName,
        String departmentName, // sem sortPath -> cliente precisa adivinhar "department.name" ou falha
        String tenureLabel     // calculado em memória, mas sem sortable = false
) {}
```

### Depois (exemplo canônico compilável Java 21)

O exemplo abaixo compila com Java 21 e constrói um `ResourceSortRegistry` real sobre entidades JPA, `ResponseDTO` e `@DefaultSortColumn`, demonstrando:
- ordenação composta por `@DefaultSortColumn` (`priority = 1` → `priority = 2`);
- tradução *server-side* de `departmentName` via `@UISchema(sortPath = "department.name")` com `requiresLeftJoin = true`;
- bloqueio incondicional via `@UISchema(sortable = false)` em `tenureLabel`;
- bloqueio *fail-closed* automático em `computedBadge` (campo derivado sem caminho JPA).

```java
package com.example.workforce.sorting;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.service.base.ResourceSortRegistry;
import org.praxisplatform.uischema.service.base.annotation.DefaultSortColumn;

import java.util.List;
import java.util.Map;

public final class DefaultSortAndRegistryExample {

    private DefaultSortAndRegistryExample() {
    }

    @Entity
    public static class DepartmentEntity {
        @Id
        private Long id;
        private String name;

        public Long getId() { return id; }
        public String getName() { return name; }
    }

    @Entity
    public static class EmployeeEntity {
        @Id
        private Long id;

        @DefaultSortColumn(priority = 1, ascending = true)
        private String departmentCode;

        @DefaultSortColumn(priority = 2, ascending = true)
        private String fullName;

        @ManyToOne(optional = true)
        private DepartmentEntity department;

        public Long getId() { return id; }
        public String getDepartmentCode() { return departmentCode; }
        public String getFullName() { return fullName; }
        public DepartmentEntity getDepartment() { return department; }
    }

    public record EmployeeSummaryDTO(
            @UISchema(label = "Código")
            Long id,

            @UISchema(label = "Código da unidade")
            String departmentCode,

            @UISchema(label = "Nome completo")
            String fullName,

            @UISchema(label = "Unidade", sortPath = "department.name")
            String departmentName,

            @UISchema(label = "Tempo de casa", sortable = false)
            String tenureLabel,

            @UISchema(label = "Selo calculado")
            String computedBadge
    ) {
    }

    public static ResourceSortRegistry buildEmployeeSortRegistry() {
        return ResourceSortRegistry.build(
                EmployeeEntity.class,
                EmployeeSummaryDTO.class,
                null,
                "workforce.employees",
                "id",
                List.of("id"),
                Map.of(),
                List.of("departmentCode", "fullName")
        );
    }
}
```

### Wire-JSON real emitido para propriedade não ordenável (`HTTP 400 Bad Request`)

Quando um consumidor solicita `?sort=computedBadge,asc` sob a política padrão `CollectionInvalidSortPolicy.REJECT`, o `GlobalExceptionHandler` devolve `HTTP 400 Bad Request` com `code = "INVALID_SORT_FIELD"` e `target` sanitizado:

```json
{
  "status": "failure",
  "message": "Sort property 'computedBadge' is not supported for this resource.",
  "errors": [
    {
      "message": "Sort property 'computedBadge' is not supported for this resource.",
      "type": "https://example.com/probs/validation-error",
      "title": "Invalid sort parameter",
      "status": 400,
      "detail": null,
      "instance": "/api/workforce/employees/filter",
      "category": "VALIDATION",
      "code": "INVALID_SORT_FIELD",
      "target": "computedBadge"
    }
  ],
  "timestamp": "2026-12-19T14:30:00"
}
```

| Aspecto | Antes (sort livre) | Depois (`@DefaultSortColumn` + `ResourceSortRegistry`) |
|---|---|---|
| **Ordem sem `?sort`** | Arbitrária no banco | `ORDER BY departmentCode ASC, fullName ASC` (determinística) |
| **Coluna de associação opcional** | *Implicit inner join* elimina registros com FK nula | `LEFT JOIN` preserva registros com `department == null` |
| **Caminho JPA na API** | Cliente precisa conhecer `department.name` | Cliente usa `departmentName`; `sortPath` fica restrito ao servidor |
| **Coluna derivada clicada** | HTTP `500` (`PropertyReferenceException`) | `x-ui.sortable = false` na UI e HTTP `400` (`INVALID_SORT_FIELD`) em chamadas diretas |

---

## 4. Ordenação padrão com `@DefaultSortColumn` e fallback de identidade

A anotação `@DefaultSortColumn` aceita `FIELD`, `METHOD` (getter não estático, não sintético/bridge) e `RECORD_COMPONENT` na hierarquia da entidade JPA:

- **`priority` (padrão `0`):** define a precedência na ordenação composta — **menor valor vence** (`priority = 1` antes de `priority = 2`). Use prioridades únicas para evitar ambiguidades.
- **`ascending` (padrão `true`):** `true` → `ASC`, `false` → `DESC`.
- **Onde é aplicada automaticamente (`BaseResourceQueryService.getDefaultSort()`):**
  - `GET /{resource}/all` → `ORDER BY departmentCode ASC, fullName ASC`;
  - `POST /{resource}/filter` e `POST /{resource}/export` → aplica a ordem padrão quando `sort` é omitido (um `sort` explícito válido da requisição sempre tem precedência);
  - `POST /{resource}/filter/cursor` → aplica a ordem padrão acrescida dos componentes de identidade (`getIdentityPaths()`) como desempate determinístico;
  - `filterRelatedChildResource(...)` → usa `childService.getDefaultSort()`.
- **Fallback quando não há `@DefaultSortColumn`:** `AbstractBaseQueryResourceService.getDefaultSort()` ordena automaticamente pelos caminhos configurados de identidade (`configuredIdentityPaths`) em ordem ascendente (expandindo chaves compostas via `JpaCriteriaPathSupport.expandCompositeSort`), ou retorna `Sort.unsorted()` se não houver identidade configurada.
- **Índices recomendados:** o `FilterableIndexAdvisor` inspeciona todos os campos, getters e record components anotados com `@DefaultSortColumn` para sugerir índices compostos no banco.

---

## 5. Resolução *fail-closed* no `ResourceSortRegistry` e `LEFT JOIN` sort

### Prioridade de resolução por propriedade `P` do `ResponseDTO`

O `ResourceSortRegistry.build(...)` avalia cada propriedade pública (incluindo aliases de serialização `@JsonProperty`) nesta ordem estrita:

1. **`@UISchema(sortable = false)` explícito:** vence incondicionalmente — a propriedade (e seus aliases Jackson) nunca é ordenável, mesmo que exista na entidade ou nos aliases do serviço.
2. **Identidade canônica (`"id"`, `idFieldName` e componentes de `identityPaths`):** mapeia para `identityPaths` (incluindo expansão de chaves compostas `CompositeResourceId`), salvo se desabilitada explicitamente por `sortable = false`.
3. **Aliases explícitos declarados no serviço (`getSortPropertyAliases()`):** mapeamentos `publicProperty -> jpaPath` declarados no serviço (verificando primeiro o nome Java e depois aliases `@JsonProperty`). Aliases apontando para caminhos JPA inválidos são ignorados com log de aviso.
4. **`@UISchema(sortPath = "...")` na propriedade do `ResponseDTO`:** caminho JPA interno (ex.: `"department.name"`), mantido **exclusivamente no servidor** e jamais publicado no OpenAPI ou em `x-ui`.
5. **`DtoEntityPathResolver`:** atributo escalar direto da entidade, `@DomainLineage` (`DIRECT` ou `ALIAS`) ou FK singular resolvível via `@ResourceReference`, validado por `JpaCriteriaPathSupport.analyzeSortableEntityPath`. Transformações não projetáveis (`DERIVED`, `FORMATTED`, `AGGREGATED`, `EXTERNAL_PROJECTION` e `FILTER_PREDICATE`) **nunca** são promovidas automaticamente.
6. **Campo correspondente no `FilterDTO`:** campo com um único `@Filterable(relation = "...")` validado como caminho ordenável na entidade.
7. **Caminhos declarados em `defaultSortPaths` (`@DefaultSortColumn`):** também são honrados quando não desabilitados explicitamente. **Qualquer outra propriedade falha fechado como não ordenável** (campos derivados em memória, coleções `1:N`, campos dinâmicos `@CustomFields` ou nomes desconhecidos).

### Alinhamento estrutural de `x-ui.sortable` e segurança de cache

- O `ResourceSortabilitySchemaEnricher` sincroniza `x-ui.sortable` em `/schemas/filtered?schemaType=response` com o `ResourceSortRegistry` usando exclusivamente metadados estruturais estáticos (`Entity` + `ResponseDTO` + `FilterDTO` + aliases do serviço). Isso preserva `Cache-Control: max-age=0, must-revalidate, public` e `ETag` forte nos schemas filtrados.
- Campos dinâmicos marcados com `x-ui.customField = true` recebem explicitamente `x-ui.sortable = false`, alinhando o schema ao runtime.
- Restrições dinâmicas de ordenação por usuário/authority pertencem ao `FilteredSchemaAuthorizationEnricher` (que alterna para `Cache-Control: private`) e à checagem em runtime.

### Suporte a `LEFT JOIN` sort e `CollectionInvalidSortPolicy`

- **`LEFT JOIN` sort (`SortTarget.requiresLeftJoin`):** quando um caminho resolvido atravessa associações `@ManyToOne` ou `@OneToOne` opcionais ou explícitas, o executor aplica **`LEFT JOIN`** em vez de *implicit inner join*, preservando registros cuja associação é `null` na listagem ordenada.
- **`CollectionInvalidSortPolicy` (`praxis.query.sort.invalid-policy`):**
  - **`REJECT` (padrão):** rejeita qualquer propriedade não registrada no `ResourceSortRegistry` com `InvalidSortParameterException` → `HTTP 400 Bad Request` (`INVALID_SORT_FIELD`) e `target` sanitizado;
  - **`IGNORE`:** registra aviso estruturado, descarta a cláusula de sort não suportada e recorre a `getDefaultSort()` caso não reste nenhuma cláusula válida.
- Serviços altamente especializados com delegação customizada podem sobrescrever `isStrictSortValidationEnabled()` (padrão `true`), mas recursos JPA canônicos devem manter a validação estrita ativa.

---

## 6. Quando usar cada mecanismo de ordenação

| Cenário | Mecanismo recomendado | Motivo |
|---|---|---|
| **Ordem padrão da tela quando o cliente não envia `?sort`** | **`@DefaultSortColumn(priority = ..., ascending = ...)`** na entidade JPA | Garante ordem determinística em `/all`, `/filter`, `/filter/cursor` e `/export`, além de orientar o `FilterableIndexAdvisor`. |
| **Coluna do `ResponseDTO` vem de uma associação (`departmentName` → `department.name`)** | **`@UISchema(sortPath = "department.name")`** (ou `@DomainLineage` `ALIAS`) | Habilita clique na coluna com `LEFT JOIN` sort sem expor o caminho JPA no OpenAPI. |
| **Mapeamento de alias de sort não vinculado a um único campo anotado no DTO** | Sobrescrever **`getSortPropertyAliases()`** no serviço | Centraliza o mapeamento explícito validado contra a entidade no `ResourceSortRegistry`. |
| **Campo calculado em memória, badge formatado ou coluna que não deve ser ordenável** | **`@UISchema(sortable = false)`** | Bloqueia incondicionalmente na UI (`x-ui.sortable = false`) e em runtime (`400 INVALID_SORT_FIELD`). |
| **Migração gradual de cliente legado que ainda envia chaves antigas em `?sort`** | Configurar **`praxis.query.sort.invalid-policy=IGNORE`** temporariamente (preferindo `REJECT`) | Evita quebra abrupta enquanto os clientes migram, mantendo log estruturado das cláusulas descartadas. |

---

## 7. Checklist de revisão de PR e fronteira de responsabilidades

### Checklist objetivo para revisão de PR

- [ ] A entidade JPA declara `@DefaultSortColumn` com prioridades únicas em campos indexados (ou o fallback pela chave primária é explicitamente aceitável)?
- [ ] Todos os campos projetados de associações no `ResponseDTO` que devem ser ordenáveis declaram `@UISchema(sortPath = "...")`, `@DomainLineage` ou alias em `getSortPropertyAliases()`?
- [ ] Campos calculados em memória ou sem caminho escalar JPA estão marcados com `@UISchema(sortable = false)` (ou confirmados como `x-ui.sortable = false` no schema)?
- [ ] Nenhuma coleção plural (`1:N` / `N:N`) foi configurada como `sortPath`?
- [ ] `praxis.query.sort.invalid-policy` permanece em `REJECT` (ou há justificativa documentada para `IGNORE`)?
- [ ] Existem índices de banco cobrindo as colunas de `@DefaultSortColumn` e os principais `sortPath`s (verificados com `FilterableIndexAdvisor`)?

### O que o starter garante automaticamente vs. o que depende do host

| Responsabilidade | Starter (`praxis-metadata-starter`) | Host (aplicação corporativa) |
|---|---|---|
| **Alinhamento entre `x-ui.sortable` no schema e validação em runtime** | Garante automaticamente via `ResourceSortRegistry` + `ResourceSortabilitySchemaEnricher`. | Declarar `@UISchema(sortPath / sortable)` e `getSortPropertyAliases()` corretamente. |
| **Ocultação de `sortPath` no OpenAPI e bloqueio de campos dinâmicos (`customField`)** | Garante automaticamente sem vazar caminhos JPA e preservando `Cache-Control: public`. | Não expor caminhos JPA internos manualmente em descrições ou contratos públicos. |
| **Preservação de linhas com FK nula (`LEFT JOIN` sort)** | Detecta `requiresLeftJoin` em `JpaCriteriaPathSupport` e aplica `LEFT JOIN`. | Declarar corretamente `optional = true` nas associações JPA quando nulas forem válidas. |
| **Rejeição sanitizada `HTTP 400 INVALID_SORT_FIELD`** | Garante em `GlobalExceptionHandler` + `InvalidSortParameterException.sanitizePropertyName`. | Manter `CollectionInvalidSortPolicy.REJECT` e `isStrictSortValidationEnabled() == true`. |
| **Índices de banco e escolha das colunas padrão de negócio** | Sugere índices em `FilterableIndexAdvisor`. | **Obrigatório no host:** criar os índices DDL no banco e escolher colunas de negócio adequadas em `@DefaultSortColumn`. |

---

## 8. Glossário

| Termo | Definição prática |
|---|---|
| **`@DefaultSortColumn`** | Anotação colocada em campos, getters ou record components da entidade JPA para definir a ordenação padrão composta (por `priority` crescente) quando o cliente omite `sort`. |
| **`ResourceSortRegistry`** | Registro estático *fail-closed* construído a partir de Entidade, `ResponseDTO`, `FilterDTO` e aliases do serviço; atua como fonte única entre `x-ui.sortable` e execução JPA. |
| **`sortPath` *server-side*** | Atributo de `@UISchema(sortPath = "...")` que mapeia uma propriedade pública do DTO para um caminho JPA interno sem jamais publicar esse caminho no OpenAPI ou em `x-ui`. |
| **`LEFT JOIN` sort (`requiresLeftJoin`)** | Estratégia do executor de queries que substitui *implicit inner join* por `LEFT JOIN` ao ordenar por associações opcionais, evitando ocultar linhas com relacionamento `null`. |
| **`CollectionInvalidSortPolicy`** | Enum (`REJECT` ou `IGNORE`, configurado via `praxis.query.sort.invalid-policy`) que define se um parâmetro `?sort` não registrado falha com `HTTP 400 INVALID_SORT_FIELD` ou é descartado com aviso. |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — contrato completo de `/filter`, `/filter/cursor`, `/locate` e `@Filterable`;
- [Core Resource Service, Exportação e Comandos Versionados](CORE-RESOURCE-SERVICE.md) — keyset cursor, tie-breaker por identidade e `resolveExportSort`;
- [Exportação de Coleções](COLLECTION-EXPORT.md) — uso de ordenação validada em `POST /export`;
- [Erros e Respostas](ERROS-E-RESPOSTAS.md) — estrutura canônica de erros de validação (`400`);
- [Cheat Sheet de Filtros, Cursor e Sort](../examples/FILTER-CHEATSHEET.md) — referência rápida de consultas e ordenação;
- [Conceito: Regras, Especificações JPA e Determinações](../concepts/rules-engines-and-specifications.md) · [Hub de Conceitos Fundamentais](../concepts/index.md).

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos, Cache e HTTP:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 9110 — HTTP Semantics (`400`, `ETag`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching (`Cache-Control: public/private`)](https://datatracker.ietf.org/doc/html/rfc9111)
- **Persistência e Segurança:** [Jakarta Persistence Criteria API (`LEFT JOIN` / `Order`)](https://jakarta.ee/specifications/persistence/) · [OWASP API Security Top 10 — API3:2023 (BOPLA)](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)

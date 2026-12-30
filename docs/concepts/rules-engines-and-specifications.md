# Motores de Regras, Especificações JPA e Determinações Reativas

## Definição

Em sistemas corporativos complexos, critérios de pesquisa, condicionais de formulário, cálculos prévios e invariantes de negócio degeneram rapidamente quando codificados como `if/else` imperativos espalhados entre frontend, controllers e services. A **Praxis Platform** unifica esse problema em **cinco mecanismos declarativos, tipados e determinísticos**, mantendo separação rigorosa entre **regras de negócio (`BUSINESS`)** e **políticas de acesso (`AUTHORIZATION`)**.

---

## 1. Separação Ortogonal: `decisionKind = BUSINESS` vs `AUTHORIZATION`

```mermaid
sequenceDiagram
    participant Req as "Requisição HTTP"
    participant PEP as "PEP 15 Etapas (praxis-authz-starter + OPA)"
    participant Rules as "Passo 12: praxis-rules-engine (BUSINESS)"
    participant Mask as "Passos 13-15: Outbox + Mascaramento LGPD"

    Req->>PEP: "1-11: Admissão, FIELD_USE, DATA_SCOPE (predicado SQL), ACCESS e FIELD_WRITE"
    PEP->>Rules: "12: Hidratação + PraxisRulesEngine sobre estado real NÃO mascarado"
    Rules-->>PEP: "ALLOW / DENY / NOT_APPLICABLE / INCONCLUSIVE / TECHNICAL_ERROR"
    PEP->>Mask: "13-15: Persistência, BEFORE_COMMIT_OUTBOX e DetachedDtoMaskingProcessor"
    Mask-->>Req: "200 OK (mascarado) ou 409 / 422 com RuleErrorCatalog"
```

Misturar regras de negócio com segurança gera vazamentos por mensagem de erro (*side-channel*) e falhas quando uma regra tenta ler um campo mascarado por LGPD. Na Praxis:
- **`decisionKind = AUTHORIZATION`** (`praxis-authz-*` + OPA Rego v1) decide *quem* pode ver/filtrar/escrever e aplica pushdown do escopo de dados em SQL e mascaramento pós-leitura.
- **`decisionKind = BUSINESS`** (`praxis-rules-engine`) executa exatamente no **Passo 12** sobre o **estado real não mascarado**, decidindo *se a operação de domínio é válida*.

---

## 2. Motor Determinístico de 5 Estados e Grafo Ontológico de Fatos (`praxis-rules-engine`)

- **Cinco estados fechados (sem colapso em boolean):** toda avaliação em DAG (`RuleSetDefinition` / `PublishedRuleSnapshot` + `DecisionBinding`) retorna `ALLOW`, `DENY`, `NOT_APPLICABLE`, `INCONCLUSIVE` ou `TECHNICAL_ERROR` com `planDigest` e `factsDigest`.
- **Grafo Ontológico de Fatos nas 5 raízes canônicas (`PraxisFactTreeBuilder`):** em vez de sacos achatados `facts.*`, os fatos são estruturados nas raízes **`draft`**, **`current`**, **`<conceito>`**, **`neighborhood`** e **`context`**, derivando automaticamente `availableRoots` e `requiredFactPaths` da AST JSON Logic.
- **Ponte de erros e *Clean Core*:** `GovernedRuleEngineTemplate` / `GovernedHostRuleBundleRuntime` (com *CommitFence*) integram `RuleErrorCatalog` para traduzir violações em HTTP `409 Conflict` ou `422 Unprocessable Entity` com `fieldErrors` e proveniência segura. Com `praxis-config-starter` e **Praxis Policy Studio (`praxis-policy-studio`)**, hosts aplicam o padrão ***Clean Core*** (baseline de produto + overlay por tenant sem fork).
- **Suporte temporal e calculadoras paramétricas determinísticas:** para vigências inclusivas no ciclo de vida do recurso, o `praxis-metadata-starter` fornece `EffectiveDatedResourceSupport`; já para tabelas progressivas, limites de teto e overrides tri-estado em apurações históricas/retroativas, o `praxis-rules-engine` fornece `EffectiveDatedBracketTable`, `ProgressiveBracketAndCapCalculator` e `TriStateOverrideResolver`.

---

## 3. Especificações Dinâmicas JPA, Filtros Rápidos e Ordenação *Fail-Closed*

Nos DTOs de consulta (`implements GenericFilterDTO`), `@Filterable` e `GenericSpecificationsBuilder` compilam consultas `Specification<E>` de forma *lazy* e segura para o banco:

- **Busca ampla unificada (*Omnibox* via `relations = {...}`):** um único campo de pesquisa pode declarar múltiplos caminhos (`relations = {"fullName", "taxId", "department.name", "dependents.fullName"}`), compilados em disjunção (`OR`) sem exigir vários inputs separados.
- **Relacionamentos sem produto cartesiano:** caminhos `@ManyToOne` reutilizam `LEFT JOIN` (`JpaCriteriaPathSupport` com `reuseLeftJoins = true`), enquanto coleções `@OneToMany` / `@ManyToMany` são compiladas com subqueries correlacionadas `EXISTS`.
- **Operadores *SARGable*, nulidade e cardinalidade:** igualdade, faixas (`BETWEEN`), janelas temporais relativas que preservam índices B-Tree (`IN_LAST_DAYS`, `IN_NEXT_DAYS`, `ON_DATE`, `EFFECTIVE_ON_DATE`), ausência/nulidade (`IS_NULL`, `IS_NOT_NULL`) e tamanho de coleção (`SIZE_GT`, `SIZE_EQ`, `SIZE_LT`).
- **`@QuickFilter` tipado (`@FilterCriterion`) e `QuickFilterDescriptor`:** filtros rápidos declarados no `@ApiResource` ou no controller usam critérios tipados validados contra os campos `@Filterable` do `FilterDTO` (substituindo `filter = "{...}"`, `@Deprecated(since = "2.1.0")`).
- **Ordenação *fail-closed* (`ResourceSortRegistry` + `sortPath`), escopo e índices:** ordenações recebidas na API são validadas pelo `ResourceSortRegistry` (traduzindo `sortPath` inclusive com `LEFT JOIN` seguro), isoladas pelo `ResourceFilterAccessScope` no servidor e auditadas por `FilterableIndexAdvisor` (B-Tree, `varchar_pattern_ops`, GIN `pg_trgm`).

---

## 4. Condicionais Locais em `x-ui` (JSON Logic Canônico & `@UiWhen`)

Propriedades como `conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`, `conditionalValidation[]` e `presentationRules` usam o mesmo dialeto **JSON Logic** compartilhado entre `@praxisui/core` e `praxis-rules-engine`. Em DTOs Java, declare condições de visibilidade, obrigatoriedade e somente leitura preferencialmente via **`@UiWhen` / `@UiCondition`**, que compila no `CustomOpenApiResolver` para o mesmo JSON Logic canônico com zero quebra de contrato. O starter audita operadores, aridade, referências de campo e tipos/enums no startup via `SemanticMetadataReviewer` (`uiwhen-*`) e `PraxisExpressionStaticValidator` (`validateDtoClasses`), rejeitando DSLs textuais ambíguas antes da publicação em `/schemas/filtered`.

---

## 5. Determinações Reativas de Formulário (`@ReactiveDetermination`)

Quando um formulário precisa de cálculo prévio ou autopreenchimento autoritativo no servidor **antes** de salvar (por exemplo, simular enquadramento ou impacto financeiro durante a digitação):
- O controller anota um endpoint `POST` não persistente com `@ReactiveDetermination` (`@DeterminationInput`, `@DeterminationOutput`, `@DeterminationScope`), suportando `ON_INIT`, `ON_CHANGE` e `ON_INIT_AND_CHANGE`.
- O starter publica os bindings estruturais tenant-neutral em `x-ui.reactiveDeterminations` (apenas no schema de `request` exato), validando JSON Pointers, impedindo sobreposição entre entradas e saídas e detectando ciclos.
- A prévia executa em leitura e **nunca** substitui as invariantes transacionais no `POST`/`PUT` final.

---

## Referências Cruzadas

- [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](domain-governance-lineage-and-authz.md)
- [Guia Prático de Annotations Tipadas `x-ui`](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [RFC (`PLAT-EVO-H`) — Annotations Condicionais Tipadas (`@UiWhen`)](../technical/TYPED-XUI-CONDITIONAL-ANNOTATIONS-RFC.md)
- [Guia da Ponte de Regras Governadas (`decisionKind = BUSINESS`)](../guides/GOVERNED-RULE-BRIDGE.md)
- [Determinações Reativas de Formulário](../spec/reactive-determinations.md)
- [Filtros e Paginação](../guides/FILTROS-E-PAGINACAO.md)
- [Exemplos de DTOs e Filtros](../examples/DTO-FILTROS-EXEMPLOS.md)
- [Referências públicas: Specification Pattern](https://martinfowler.com/apsupp/spec.pdf) · [Spring Data JPA Specifications](https://docs.spring.io/spring-data/jpa/reference/jpa/specifications.html) · [JsonLogic](https://jsonlogic.com/)

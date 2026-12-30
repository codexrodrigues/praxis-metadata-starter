# Governança de Domínio, Linhagem e Autorização Zero-Blueprint

## Definição

Em aplicações corporativas reguladas (LGPD, GDPR, LAI e políticas internas de sigilo), proteger dados não pode depender de verificações manuais espalhadas em cada endpoint nem da manutenção de um catálogo paralelo de segurança desconectado dos DTOs. A **Praxis Platform** resolve isso em dois níveis integrados:

1. **Classificação e Linhagem Semântica no Contrato (`praxis-metadata-starter`)**: todo DTO declara visibilidade, finalidade legal, elegibilidade de exportação, política de uso por IA e linhagem de atributo.
2. **Autorização e Privacidade *Fail-Closed* via Introspecção Zero-Blueprint (`praxis-authz-*` + OPA Rego v1)**: um pipeline PEP de 15 etapas deriva seus descritores de decisão diretamente das anotações do starter, aplicando pushdown do escopo de dados em SQL e mascaramento LGPD uniformemente em leituras, filtros, lookups, analytics, exportação, determinações e lotes.

---

## 1. Governança e Linhagem Direto no DTO (`@DomainGovernance` & `@DomainLineage`)

- **`@DomainGovernance` + `@AiUsagePolicy`:** declarada em campos sensíveis, pessoais, financeiros ou de segurança (e suportando herança monotônica em nível de classe/interface `@Target(ElementType.TYPE)`), publica `x-domain-governance` no OpenAPI e no catálogo `/schemas/domain`:
  - **Presets canônicos (`DomainGovernancePreset`):** `LGPD_PERSONAL_ID`, `LGPD_PERSONAL_CONTACT`, `LGPD_PERSONAL_DATA`, `LGPD_SENSITIVE_DATA` (Art. 11 LGPD: `RESTRICTED`, não exportável, `AiVisibilityMode.DENY`), `CONFIDENTIAL_FINANCIAL`, `PUBLIC_TRANSPARENCY_REMUNERATION` (`PUBLIC`, exportável sob transparência legal ativa, podendo coexistir no mesmo DTO com campos `CONFIDENTIAL_FINANCIAL`), `CONFIDENTIAL_OPERATIONAL`, `SECURITY_CREDENTIAL`, `INTERNAL_OPERATIONAL` e `LEGAL_COMPLIANCE`.
  - **Política de IA (`@AiUsagePolicy`):** governa separadamente `visibility` (`ALLOW` / `MASK` / `DENY`), `trainingUse`, `ruleAuthoring` e `reasoningUse`.
- **`@DomainLineage`:** declara `attributeId`, `sourceClass`, `sourcePaths` e `transformation`, publicando `x-domain-governance.lineage` e arestas (`same_as`, `materializes`, `depends_on`) em `/schemas/domain`. O `SemanticMetadataReviewer` bloqueia qualquer projeção que enfraqueça a classificação de governança do atributo de origem (`lineage-governance-weakened`).
- **`LegalTreatmentPurpose`:** em `@UiSurface` e `@WorkflowAction`, vincula a operação a uma finalidade jurídica explícita (`legalPurpose` + `legalBasisRef`), auditada em `/schemas/surfaces`, `/schemas/actions` e `/schemas/domain`.

---

## 2. Acesso Contextual em Schema e Resposta (`fieldAccess` e `_fieldAccess`)

- **`x-ui.fieldAccess`:** `@UISchema(visibleForAuthorities = ..., editableForAuthorities = ..., fieldAccessReason = ...)` informa a interfaces e agentes quais perfis podem ver ou editar o atributo.
- **Enriquecimento por requisição (`FilteredSchemaAuthorizationEnricher`) e `_fieldAccess`:** quando o host integra autorização dinâmica, o `FilteredSchemaAuthorizationEnricher` refina `/schemas/filtered` para o usuário atual (mantendo cabeçalho `Vary` consistente entre `200` e `304`), enquanto `RestApiResponse` e `ContextualSurfaceRead` projetam `_fieldAccess` no topo da resposta para que o frontend saiba exatamente quais campos foram mascarados ou restritos naquele registro.

---

## 3. Separação Ortogonal (`AUTHORIZATION` vs `BUSINESS`) e Pipeline PEP de 15 Etapas

A **Praxis Authorization Decision Platform** (`praxis-authz-contracts` → `praxis-authz-enforcement-core` → `praxis-authz-opa` → `praxis-authz-starter`) atua no plano **`decisionKind = AUTHORIZATION`**, compilando políticas para **OPA (`import rego.v1`)** e executando um **PEP (Policy Enforcement Point) de 15 etapas** dentro do ciclo do recurso:

```mermaid
flowchart TB
    req["Requisição Autenticada"] --> s1["Passos 1-3: Ponto de decisão e prontidão (1), extração de admissão/WriteIntent (2)\ne guarda FIELD_USE em FILTER/SORT/GROUP/JOIN (3)"]
    s1 --> s4["Passos 4-7: Avaliação SEARCH/admissão (4), normalização DENY sobre ALLOW (5),\nobrigações BEFORE_EXECUTION (6) e DataScopePlan Kleene 3VL + hardScope (7)"]
    s4 --> s8["Passos 8-11: Entidade no escopo (8), ContextSnapshot EXTRACT/ENRICH/DERIVE (9),\navaliação TARGET (10) e pré-mutação ACCESS, FIELD_WRITE e DualScope (11)"]
    s8 --> s12["Passo 12: Hidratação no host + PraxisRulesEngine (decisionKind = BUSINESS)\nExecutado SEMPRE sobre dados reais NÃO mascarados"]
    s12 --> s13["Passos 13-15: Persistência e hooks de domínio (13), BEFORE_COMMIT_OUTBOX (14)\ne DetachedDtoMaskingProcessor (7 estratégias LGPD) + DecisionEvidence (15)"]
    s13 --> resp["Resposta HTTP / Export / Stats / OptionSource / Bulk segura"]
```

### Garantias Estruturais do Pipeline
- **Introspecção Zero-Blueprint:** `AuthzResourceGovernanceSpec.fromAnnotatedResource(...)` lê diretamente `@ApiResource`, `@Filterable`, `@DomainGovernance`, `@DomainLineage`, `@UiSurface` e `@WorkflowAction` do `praxis-metadata-starter`, gerando `DecisionPointDescriptor` e `FactContract` sem duplicar mapas manuais de segurança.
- **Pushdown do escopo de dados em SQL com lógica de 3 valores (Kleene 3VL):** `JpaDataScopeAdapter` traduz `DataScopePlan` em predicados JPA combinados por `AND` com o `hardScope` do serviço (a *Row-Level Security* do PostgreSQL é uma camada separada, com isolamento de sessão e limpeza em `finally`).
- **Bloqueio pré-hidratação (`FIELD_USE` / `FIELD_WRITE`):** impede inferência indireta via filtros, ordenação ou agrupamentos em `/stats/*` sobre atributos aos quais o usuário não tem acesso, e impede alteração não autorizada de campos antes da persistência.
- **Mascaramento desanexado (`DetachedDtoMaskingProcessor`):** aplica 7 estratégias de mascaramento LGPD (`OMIT`, `NULLIFY`, `REDACT_CONSTANT`, `HASH_TOKEN_KEYED`, `SUMMARY_ONLY`, `CPF_CNPJ_PARTIAL`, `PARTIAL_MASK`) sobre cópias desanexadas na borda de saída, garantindo que a entidade JPA nunca seja corrompida nem que regras de negócio (Passo 12) avaliem valores mascarados.
- **Cobertura uniforme de vetores laterais:** a mesma governança protege `CollectionExport` (`GovernedCollectionExportGuard`), `OptionSource` (mascarando `OptionDTO.extra` sem vazar documentos), `Stats`, `ReactiveDetermination`, `Bulk` (`BulkAuthorizationGuard`) e `ResourceIntelligence` (`wrapResourceIntelligenceExecutor`).

---

## Referências Cruzadas

- [Motores de Regras, Especificações JPA e Determinações Reativas](rules-engines-and-specifications.md)
- [Ontologia e Catálogo Semântico de Domínio](../guides/DOMAIN-CATALOG-ONTOLOGY.md)
- [Operações em Lote Governadas](governed-bulk-operations.md)
- [Analytics Governado e Inteligência Epistêmica](analytics-explainability-and-epistemic-intelligence.md)
- [Ecossistema Praxis Platform — Arquitetura Completa](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)

# Verificação Estática, Qualidade Semântica e Prova Viva de Contratos

## Definição

Em arquiteturas guiadas por metadados, erros em anotações, expressões JSON Logic malformadas, campos sensíveis sem governança ou consultas N+1 não quebram apenas uma tela: corrompem o contrato consumido simultaneamente pela UI, pelas exportações, pelo catálogo e pelos agentes de IA. Por isso, a **Praxis Platform** adota verificação ***shift-left* e *fail-closed*** no build, nos testes JUnit, no startup do Spring Boot e em tempo real no `/praxis/cockpit`.

---

## Os 7 Mecanismos de Verificação do Ecossistema

```mermaid
flowchart LR
    dev["DTOs, Controllers, Filters e Registries"] --> static["1-5. Gates de Build & JUnit\nSemanticMetadataReviewer\nPraxisExpressionStaticValidator\nXUiFieldSchemaRegistry\nOptionSourcePublicationDiagnostics\nFilterableIndexAdvisor"]
    static --> boot["Startup Spring Boot\nValidação de @FormLayout, JSON Logic,\n@QuickFilter e AuthzHostReadinessReviewer"]
    boot --> runtime["6-7. Verificação Viva em Runtime\nGET /schemas/domain?strict=true\nGET /praxis/cockpit"]
```

| Mecanismo | Onde Atua | O Que Garante (*Fail-Closed*) |
| --- | --- | --- |
| **1. `SemanticMetadataReviewer`** | JUnit / CI | Audita qualidade editorial (`label` curto vs `@Schema(description)`), exclusividade de `optionItems`/`optionEnum`, ícones Material em `snake_case`, `@QuickFilter` contra campos `@Filterable`, governança obrigatória em campos sensíveis, integridade de `@DomainLineage` (bloqueia `lineage-governance-weakened`) e uso correto das annotations tipadas `@UiFormat`/`@UiRange`/`@UiPresentation`/`@UiDateRange`/`@UiInlineOverlay`. |
| **2. `PraxisExpressionStaticValidator` & `PraxisExpressionValidationOpenApiCustomizer`** | Startup & JUnit | Valida sintaxe, operadores e aridade de JSON Logic (`conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`, `conditionalValidation`, `presentationRules`), expressões `row.*` de `@MicroVisualization` (inclusive `emptyTextExpr`) e `@CalculationMemory`, além da estrutura completa de `@FormLayout` (IDs, `sections[*].groups`, `steps[*].sectionIds`). |
| **3. `XUiFieldSchemaRegistry`** | JUnit / Contrato | Expõe `x-ui-field.schema.json` (JSON Schema Draft 2020-12 empacotado em `META-INF/praxis/spec/`) para validar programaticamente todas as chaves publicadas em `properties.*.x-ui`. |
| **4. `OptionSourcePublicationDiagnostics`** | JUnit / Startup | Verifica coerência entre `OptionSourceRegistry`, `EntityLookupDescriptor`, filtros dependentes (`dependsOn` / `dependencyFilterMap`) e restrições de `@Filterable`. |
| **5. `FilterableIndexAdvisor`** | JUnit / DBA Review | Audita predicados `@Filterable` contra índices existentes (`B-Tree`, `varchar_pattern_ops`, GIN `pg_trgm`) para evitar degradação silenciosa e orientar orçamento fixo de queries (anti-N+1). |
| **6. `DomainCatalogSemanticValidator` (`?strict=true`)** | Runtime (`/schemas/domain?strict=true`) | Impede que pipelines RAG, `praxis-config-starter` ou agentes de IA consumam ontologia incompleta ou inconsistente. |
| **7. `/praxis/cockpit` (+ `AuthzHostReadinessReviewer`)** | Runtime embutido no JAR | Permite inspecionar visualmente todos os recursos, endpoints, filtros, formulários, gráficos, *workflow actions* e diagramas relacionais sem frontend dedicado; quando `praxis-authz-starter` está ativo, `AuthzHostReadinessReviewer` valida invariantes de segurança já no startup. |

---

## Referências Cruzadas

- [Conformidade da Especificação (`CONFORMANCE`)](../spec/CONFORMANCE.md)
- [Checklist de Validação Ponta a Ponta](../guides/CHECKLIST-VALIDACAO-IA.md)
- [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 06 — Redação Semântica de Annotations para IA](../guides/GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)

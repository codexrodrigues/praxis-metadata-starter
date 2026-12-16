# Data Schema, Domain Governance Schema e UI Schema

Em arquiteturas metadata-driven simples, costuma-se dividir o contrato em apenas dois lados: estrutura de dados (*Data Schema*) e renderização (*UI Schema*). Em aplicações corporativas *AI-native* construídas sobre a **Praxis Platform**, essa separação evolui para **quatro dimensões ortogonais dentro do mesmo contrato de recurso**, garantindo que **dados, significado de negócio, apresentação visual e descoberta operacional** jamais se confundam.

---

## 1. Os 4 Planos do Contrato de Recurso Praxis

```mermaid
flowchart TB
    dto["DTO Especializado no Backend\n(Response / Create / Update / Filter / Draft / Command)"] --> p1["1. Data & Transport Schema\nTipos Java, OpenAPI 3.0, Jakarta Validation,\nPartialUpdateInput, CompositeResourceId"]
    dto --> p2["2. Domain Semantics & Governance\n@Schema(description), @DomainGovernance,\n@AiUsagePolicy, @DomainLineage, @ResourceFact"]
    dto --> p3["3. UI Interaction & Presentation (x-ui)\n@UISchema, @UiFormat, @UiRange, @UiPresentation,\n@UiDateRange, @UiInlineOverlay, @FormLayout, @MicroVisualization"]
    dto --> p4["4. Operational Discovery\n@ApiResource, @ResourceIdentity, @ResourceReference,\n@UiSurface, @ResourceIntent, @WorkflowAction, @QuickFilter, @BulkEditable"]
    p1 --> filtered["/schemas/filtered\n(Contrato estrutural com x-ui)"]
    p3 --> filtered
    p2 --> domain["/schemas/domain\n(Ontologia e governança AI-operable)"]
    p4 --> discovery["/schemas/surfaces, /schemas/actions\ne /{resource}/capabilities"]
```

| Dimensão | Fontes no Código Java | Publicação no Contrato | Responsabilidade Central |
| --- | --- | --- | --- |
| **1. Data & Transport Schema** | Tipos Java, `@Schema` (estrutura), Jakarta Validation (`@NotBlank`, `@Size`, `@Positive`, `@Digits`), `PartialUpdateInput`, `CompositeResourceId` | Propriedades OpenAPI padrão (`type`, `format`, `required`, `minimum`, `nullable`) | Garantir integridade de transporte, presença vs omissão em `PATCH` e chaves compostas determinísticas. |
| **2. Domain Semantics, Governance & Lineage** | `@Schema(description = ...)`, `@DomainGovernance`, `@AiUsagePolicy`, `@DomainLineage`, `@ResourceFact`, `LegalTreatmentPurpose` | `description`, `x-domain-governance` (incluindo `lineage.*`) e `/schemas/domain` | Documentar o significado real de negócio, classificar PII/LGPD/sigilo financeiro, rastrear linhagem e governar o uso por IA. |
| **3. UI Interaction & Presentation (`x-ui`)** | `@UISchema`, `UISchemaPreset`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@MicroVisualization`, `@CalculationMemory`, `@FormLayout`, `@TableView` | Extensões `properties.*.x-ui`, `x-ui.formLayout`, `x-ui.calculationMemory`, `x-ui.optionSource`, `x-ui.fieldAccess` | Definir como humanos e runtimes visuais capturam, validam, formatam e explicam cada dado sem acoplar CSS. |
| **4. Operational & Discovery Metadata** | `@ApiResource`, `@ResourceIdentity`, `@ResourceReference`, `@UiSurface`, `@ResourceIntent`, `@WorkflowAction`, `@QuickFilter`, `@ReactiveDetermination`, `@UiAnalytics`, `@BulkEditable` | `x-ui.resource`, `/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`, `/{resource}/capabilities` | Tornar visíveis as operações permitidas, navegações 360°, prévias reativas, comandos de workflow e ações em lote. |

---

## 2. Separação Estrita de DTOs (Por que a Entidade JPA Nunca é Exposta)

No `praxis-metadata-starter`, um recurso **não** reutiliza a entidade JPA como payload HTTP nem usa um único DTO genérico para tudo. Cada intenção operacional possui seu próprio contrato:

- **`ResponseDTO`**: projeção de leitura enriquecida com `@ResourceIdentity`, `@ResourceReference`, `@MicroVisualization`, `@CalculationMemory`, `@TableView` e campos somente leitura.
- **`CreateDTO`**: contrato de criação com obrigatoriedades iniciais e `@FormLayout` (ex.: stepper ou abas).
- **`UpdateDTO`**: contrato de atualização cadastral (ou `PATCH` especializado via `@ResourceIntent` usando `PartialUpdateInput` para distinguir omissão de `null` explícito).
- **`FilterDTO`**: critérios de pesquisa implementando `GenericFilterDTO` e anotados com `@Filterable` (nunca altera editabilidade dos DTOs de escrita).
- **`DraftDTO` e Command DTOs**: `DuplicateDraftDTO` (com `@DraftCleared`) para duplicação assistida sem persistência e payloads dedicados para cada `@WorkflowAction`.

---

## 3. Regra Editorial Canônica (`label` vs `helpText` vs `@Schema(description)`)

Um erro frequente em APIs anotadas é colar descrições longas em rótulos de UI ou gerar descrições genéricas a partir do nome da variável em *camelCase*. A plataforma separa esses três campos estritamente (auditados pelo `SemanticMetadataReviewer`):

- **`@UISchema(label = ...)`**: rótulo curto de coluna/input (**1 a 4 palavras, máx. ~35 caracteres, sem ponto final**). Ex.: `"Salário base"`.
- **`@UISchema(helpText = ...)`**: dica operacional de preenchimento para o usuário na tela. Ex.: `"Informe o valor bruto mensal antes dos descontos."`.
- **`@Schema(description = ...)`**: documentação de produto e domínio consumida por humanos, catálogos e LLMs — explica **o que o atributo significa no negócio, limites, impactos e relações**. Ex.: `"Remuneração mensal bruta contratada em moeda corrente, utilizada como base para cálculos de benefícios e tetos orçamentários."`.

---

## 4. Regra Prática: Transporte Legado vs Semântica de Domínio

Nunca deixe o tipo físico de uma coluna legada ditar a apresentação ou validação da UI quando a semântica for textual ou de identificador:

- Códigos numéricos, documentos fiscais (`CPF`/`CNPJ`), telefones, CEPs e matrículas **devem** declarar `@UISchema(type = FieldDataType.TEXT, ...)` (ou controle específico como `CPF_CNPJ_INPUT`, `PHONE`, `UISchemaPreset.ENTERPRISE_CODE`), evitando separadores de milhar ou formatação matemática em tabelas e exportações.
- Anos civis ou contadores inteiros devem declarar `NumericFormat.YEAR` ou `NumericFormat.INTEGER` explicitamente para evitar casas decimais (`,00`) e preservar a exportação adequada.

---

## Referências Cruzadas

- [Conceito: `@UISchema`, Annotations Tipadas e Metadados `x-ui`](ui-schema.md)
- [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](domain-governance-lineage-and-authz.md)
- [Redação Semântica de Annotations para IA](../guides/GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Presença, Omissão e Null Explícito em `PATCH` Tipado](../spec/PARTIAL-UPDATE-PRESENCE.md)
- [Exemplos de DTOs e Filtros](../examples/DTO-FILTROS-EXEMPLOS.md)

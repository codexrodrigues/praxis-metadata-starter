# Conceito: `@UISchema`, Annotations Tipadas e Metadados `x-ui`

A anotação `@UISchema` é a porta de entrada no Java para descrever **a intenção de apresentação e interação na UI** de campos definidos em DTOs (Create, Update, Response, Filter, Draft ou Command). Em conjunto com a família de annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@UiWhen`), `@MicroVisualization`, `@FormLayout`, `@TableView`, `@DomainGovernance` e Bean Validation, ela é processada pelo [`CustomOpenApiResolver`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/extension/CustomOpenApiResolver.html) para enriquecer o OpenAPI 3.0 com metadados `x-ui` publicados em `/schemas/filtered`.

> **Fronteira fundamental:** `@UISchema` descreve apresentação, controle visual, ordenação, agrupamento e interações de campo. A **semântica real de negócio** pertence a `@Schema(description = ...)`, a **classificação LGPD/IA** pertence a `@DomainGovernance` e `@DomainLineage`, e o **enforcement de acesso** pertence ao backend do host (ou `praxis-authz-starter`).

---

## Por que usar `@UISchema` e o vocabulário `x-ui`?

- **Contrato único e vivo:** os mesmos metadados alimentam interfaces tradicionais (`@praxisui/*`), interfaces generativas (`A2UI v1.0`), o `/praxis/cockpit`, catálogos de descoberta e agentes de IA.
- **Zero duplicação de validações:** anotações Jakarta Bean Validation (`@NotNull`, `@NotBlank`, `@Size`, `@Min`, `@Max`, `@DecimalMin`, `@DecimalMax`, `@Pattern`, `@Email`, `@Digits`) são convertidas automaticamente em `x-ui.validation`.
- **Segurança de tipos em compilação:** opções estáticas (`@UiOption` / `optionEnum`), formatação (`@UiFormat`), faixas (`@UiRange`), apresentação (`@UiPresentation`), calendários (`@UiDateRange`), overlays inline (`@UiInlineOverlay`) e regras condicionais (`@UiWhen` / `@UiCondition`) usam annotations tipadas em vez de JSON escapado em string.
- **Validação estrutural contra JSON Schema:** todo bloco `x-ui` publicado pode ser verificado em build e JUnit contra [`x-ui-field.schema.json`](../spec/x-ui-field.schema.json) por meio de `XUiFieldSchemaRegistry`.

---

## Estrutura Canônica da Anotação `@UISchema`

Os valores padrão reais declarados em [`UISchema.java`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/extension/annotation/UISchema.html) privilegiam inferência segura (*opt-in* por atributo explícito):

```java
@Target({FIELD, METHOD, PARAMETER, TYPE, ANNOTATION_TYPE, RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface UISchema {
    UISchemaPreset preset() default UISchemaPreset.NONE;

    // Identificação e semântica visual
    String label() default "";
    FieldDataType type() default FieldDataType.TEXT;
    FieldControlType controlType() default FieldControlType.AUTO;
    String placeholder() default "";
    String defaultValue() default "";
    String helpText() default "";
    String hint() default "";
    String tooltipOnHover() default "";

    // Layout, ordenação e visibilidade contextual
    String group() default "";
    int order() default 0;
    int colSpan() default 0; // 1..12 no grid de formulário; 0 = automático
    boolean readOnly() default false;
    boolean disabled() default false;
    boolean hidden() default false;
    boolean tableHidden() default false;
    boolean formHidden() default false;
    boolean quickViewVisible() default false;
    int quickViewOrder() default 0;

    // Ordenação segura e acesso contextual
    String sortPath() default ""; // somente servidor; nunca publicado em x-ui
    String[] visibleForAuthorities() default {};
    String[] editableForAuthorities() default {};
    String fieldAccessReason() default "";

    // Regras condicionais em JSON Logic canônico
    String conditionalDisplay() default "";
    String conditionalRequired() default "";
    String conditionalReadOnly() default "";

    // Ícones, tons e atalhos booleanos na raiz
    String icon() default ""; // ligadura Material Icons em snake_case minúsculo
    String tone() default "";
    String labelTrue() default "";
    String labelFalse() default "";
    String toneTrue() default "";
    String toneFalse() default "";
    String iconTrue() default "";
    String iconFalse() default "";

    // Opções estáticas tipadas (substituem o legado options = "..." @Deprecated)
    UiOption[] optionItems() default {};
    Class<?> optionEnum() default Void.class;

    // Formatação numérica e granularidade temporal
    NumericFormat numericFormat() default NumericFormat.AUTO;
    DateGranularity defaultGranularity() default DateGranularity.AUTO;

    // Escape controlado para chaves especializadas
    ExtensionProperty[] extraProperties() default {};
}
```

> **Atenção ao `NumericFormat.AUTO`:** o padrão real de `@UISchema.numericFormat()` é `NumericFormat.AUTO` (e não `INTEGER`). Declare `NumericFormat.INTEGER` explicitamente para contadores/inteiros sem casas decimais, `NumericFormat.YEAR` para anos civis sem separador de milhar (e exportação `"0"`), `NumericFormat.FRACTION` para promover automaticamente `x-ui.valuePresentation.type = "percentage"`, ou `NumericFormat.CURRENCY` / `PERCENT` / `DECIMAL` conforme a grandeza matemática. Códigos, documentos fiscais (`CPF`/`CNPJ`), telefones e CEPs devem declarar `type = FieldDataType.TEXT` mesmo quando armazenados em colunas numéricas legadas.

---

## Ordem de Precedência no `CustomOpenApiResolver`

Em `CustomOpenApiResolver.resolveSchemaWithPrecedence`, cada etapa sobrescreve ou enriquece a anterior nesta sequência exata (do menor para o maior peso):

```mermaid
flowchart LR
    E1["1. Defaults @UISchema\n(applyUISchemaDefaults)"] --> E2["2. Detecção OpenAPI + @Filterable\n+ Heurística por Nome"]
    E2 --> E25["2.5. Presets (UISchemaPreset)\n+ @MicroVisualization"]
    E25 --> E3["3. Atributos Explícitos @UISchema\n(controlType != AUTO, label, order, mask)"]
    E3 --> E4["4. Bean Validation & Tipadas\n(Jakarta -> 4.2 @UiFormat/Range/\nPresentation/DateRange/InlineOverlay/UiWhen)"]
    E4 --> E5["5. extraProperties\n(precedência máxima; proibido duplicar tipadas)"]
```

1. **Etapa 1 — Defaults de `@UISchema` (`applyUISchemaDefaults`):** aplica valores padrão não explícitos da anotação.
2. **Etapa 2 — Detecção OpenAPI, `@Filterable` de faixa e heurística por nome (`applySchemaBasedDetection` + `OpenApiUiUtils`):** analisa `type`, `format`, `enum`, `maxLength`, intervalos `BETWEEN` em listas e nome do campo.
3. **Etapa 2.5 — Presets e micro-visualizações (`applyUISchemaPreset` + `applyMicroVisualization`):** aplica `UISchemaPreset` e metadados de `@MicroVisualization`.
4. **Etapa 3 — Valores explícitos de `@UISchema` (`applyUISchemaExplicitValues` + `applyTextualPresentationOverrides`):** decisões explícitas do desenvolvedor vencem detecções e presets (e garantem `type = "text"` quando há máscara ou semântica textual explícita).
5. **Etapa 4 e 4.2–4.6 — Jakarta Validation, Annotations Tipadas, `valuePresentation` e `@ResourceReference`:** converte restrições Bean Validation em `x-ui.validation.*`, aplica `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay` e `@UiWhen` (com merge por atributo ou composição via `and` sobre estereótipos compostos e detecção *fail-closed* de conflito contra `@UISchema(conditional*)` e `extraProperties` no mesmo efeito), publica `x-ui.valuePresentation` e resolve `@ResourceReference`. *(Em seguida, `applyFilterableMetadata` trata `@Filterable` e promoções `IN`/`NOT_IN` quando `controlType = AUTO`.)*
6. **Etapa 5 — `extraProperties` (`applyExtraProperties`):** mantém prioridade máxima apenas para extensões especializadas não cobertas por atributos tipados (como `presentationRules` e `inlineDistribution`). Declarar a mesma chave em annotation tipada e em `extraProperties` é bloqueado pelo `SemanticMetadataReviewer`.

---

## Família de Annotations Tipadas `x-ui` (Sem JSON Escapado)

Todas as seis annotations abaixo possuem `@Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})` e suportam **estereótipos compostos** no host (por exemplo, `@BrlCurrency` anotada com `@UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)` com override seletivo no DTO, ou `@OnlyForLegalEntity` anotada com `@UiWhen`):

| Annotation | Propósito | O que publica em `x-ui` |
| --- | --- | --- |
| **`@UiFormat`** | Formatação escalar monetária, numérica e temporal (com herança automática para `FilterDTO` compatível) | `currency`, `locale`, `currencyPosition`, `showCurrencySymbol`, `decimalPlaces`, `allowNegative`, `displayFormat` + promoção automática de `valuePresentation.type = "currency"` |
| **`@UiRange`** | Sliders contínuos e popovers monetários/numéricos (`PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `RANGE_SLIDER`, `INLINE_RANGE`, `SLIDER`) | `quickPresets` (`@UiRangePreset`), `marks` (`@UiRangeMark`), `semanticBands` (`@UiRangeBand`), `operatorModes`, `defaultOperatorMode`, `showAnchors`, `sliderStep`, `inlinePanelTitle`, `inlinePanelIcon` |
| **`@UiPresentation`** | Apresentação rica em leitura, fichas 360° e células de tabela (com merge não destrutivo sobre `@MicroVisualization`) | `presentation.presenter` (`badge`, `chip`, `status`, `iconValue`, etc.), `appearance` (`PresentationAppearance`), `tone` (`PresentationTone`), `icon`, `prefix`, `suffix`, `labelTrue`/`False`, `toneTrue`/`False`, `iconTrue`/`False`, `copyable`, `details`, `expandable`, `linkable` |
| **`@UiDateRange`** | Atalhos estáticos e exibição rápida em controles temporais de intervalo | `shortcuts` (built-ins + `@UiDateRangePreset`) e `inlineQuickPresets` |
| **`@UiInlineOverlay`** | Comportamento ortogonal de confirmação/limpeza para qualquer controle `INLINE_*` | `inlineOverlay.applyMode`, `actions.apply`, `actions.cancel`, `actions.clear` (`@UiOverlayAction`) |
| **`@UiWhen` / `@UiCondition`** (`@Repeatable(UiWhens.class)`) | Condicionais declarativas tipadas em compilação para visibilidade, obrigatoriedade e somente leitura (com composição em estereótipos e suporte a múltiplos efeitos sem duplicação) | `conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly` (compilados para o mesmo JSON Logic canônico de `@UISchema`) |

### Atalhos Dinâmicos de Data por Requisição (`DateRangeShortcutProvider`)

Atalhos que dependem da data civil corrente, do fuso horário operacional ou do tenant **nunca** pertencem ao cache estático do `CustomOpenApiResolver`. Implemente a SPI `DateRangeShortcutProvider` (`context.referenceDate(ZoneId)`, `withOrder(...)`, `withPlacement(...)`): o `DateRangeShortcutSchemaEnricher` injeta os atalhos por requisição em `/schemas/filtered`, incorpora o fingerprint no `ETag`/`X-Schema-Hash` e responde com `Cache-Control: private` e cabeçalho `Vary` consistente entre `200` e `304`.

---

## `UISchemaPreset` e Opções Tipadas (`@UiOption` / `optionEnum`)

- **`UISchemaPreset` (18 presets corporativos):** `ENTERPRISE_ID`, `ENTERPRISE_CODE`, `ENTERPRISE_NAME`, `ENTERPRISE_STATUS`, `DATE_RANGE`, `MONETARY_AMOUNT`, `BOOLEAN_FLAG`, `LEGAL_DOCUMENT_REFERENCE`, `TENANT_LABEL`, `AUDIT_TIMESTAMP`, `CPF_CNPJ`, `EMAIL_CONTACT`, `PHONE_CONTACT`, `INTEGER_COUNTER`, `PERCENTAGE_RATE`, `LOCAL_DATE`, `LOCAL_DATE_TIME` e `ENTITY_LOOKUP`. Presets configuram exclusivamente apresentação, controle, formato e ícone — **jamais** geram `@Schema(description)` nem substituem `@DomainGovernance`.
- **Domínios fechados tipados:** declare `optionItems = {@UiOption(value = "...", label = "...", icon = "...", tone = QuickFilterTone.*)}` ou `optionEnum = MeuEnum.class` (incluindo enums que implementam `PraxisUiOptionEnum` com `label`, `icon`, `tone`, `selectableInLookup()` e `workflowInitial()`). Ambos são mutuamente exclusivos, substituem `@UISchema(options = "...")` (`@Deprecated(since = "2.1.0")`) e promovem automaticamente campos escalares com `controlType = AUTO` (sem `endpoint`/`optionSource`) para `select`.

---

## Lookups Governados (`OptionSourceDescriptor`) vs Atributos Legados

Para seletores remotos, autocompletes e buscas corporativas (`ENTITY_LOOKUP`), o contrato canônico é registrado no **`OptionSourceRegistry`** do host por meio de `OptionSourceDescriptor` (com `EntityLookupDescriptor`, política de seleção, detalhe 360° e cascata declarativa via `dependsOn` + `dependencyFilterMap`). O starter materializa o bloco completo em `x-ui.optionSource`, incluindo `filterEndpoint` e `byIdsEndpoint`.

Os atributos legados `@UISchema(endpoint = ..., valueField = ..., displayField = ...)` existem apenas para compatibilidade com endpoints `OptionDTO` preexistentes. Novos recursos devem publicar `x-ui.optionSource` via `OptionSourceRegistry` e centralizar caminhos em `ApiPaths`, sem concatenar URLs manualmente no DTO nem no frontend.

---

## Regras Condicionais em `x-ui` (JSON Logic Canônico)

- A superfície primária em DTOs Java para condicionais declarativas de UX é **`@UiWhen` / `@UiCondition`** (`@Repeatable(UiWhens.class)`), que compila no `CustomOpenApiResolver` para exatamente os mesmos metadados JSON Logic canônicos na raiz: **`conditionalDisplay`**, **`conditionalRequired`** e **`conditionalReadOnly`**.
- Os atributos **`@UISchema(conditionalDisplay, conditionalRequired, conditionalReadOnly)`** permanecem como *escape hatch* suportado para JSON Logic composto avançado (ex.: `yearsSince`, aritmética, `if`, árvores mistas `and`/`or`), mas é proibido declarar o mesmo efeito simultaneamente em `@UiWhen` e em `@UISchema(conditional*)` ou `extraProperties` (*fail-closed*). Já **`conditionalValidation[]`** e **`presentationRules`** são contratos JSON/config-driven ou de `extraProperties` estruturado.
- O starter valida operadores, aridade, referências de propriedades contra o DTO (sempre nomes planos na raiz do DTO, como `"personType"`, nunca `"form.personType"`) e compatibilidade de tipos/enums no startup (`SemanticMetadataReviewer`, `JsonLogicExpressionValidator` e `PraxisExpressionStaticValidator`), rejeitando cedo DSLs textuais ambíguas ou condicionais proprietárias.
- Como `@UiWhen` é repetível e possui `@Target(ElementType.ANNOTATION_TYPE)`, você pode declarar múltiplos efeitos (`DISPLAY` + `REQUIRED`) sem duplicar a condição nem sombrear o `@UISchema` do campo quando encapsulada em um estereótipo de domínio. Para regras de UX editadas visualmente em runtime por tenant sem alterar código Java, utilize `@praxisui/visual-builder` persistido via `praxis-config-starter`; para invariantes autoritativas de negócio, utilize `praxis-rules-engine`.
- O mesmo dialeto JSON Logic é compartilhado entre `@praxisui/core` (frontend) e `praxis-rules-engine` (backend).

```java
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@UiWhen(
    effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
    field = "personType",
    values = "LEGAL_ENTITY"
)
public @interface OnlyForLegalEntity {}
```

```java
@Schema(description = "E-mail corporativo utilizado para comunicações formais de pessoa jurídica.")
@OnlyForLegalEntity
@UISchema(
    label = "E-mail corporativo",
    controlType = FieldControlType.EMAIL_INPUT,
    icon = "mail",
    group = "contato",
    order = 20,
    colSpan = 6
)
private String corporateEmail;
```

---

## Convenções Editoriais, Acesso de Campo e Projeções Estruturais no DTO

- **`label` vs `helpText` vs `@Schema(description)`:** `label` é curto (1 a 4 palavras, máx. ~35 caracteres, sem ponto final); `helpText` orienta o preenchimento; `@Schema(description)` documenta o significado de negócio, limites e efeitos reais no domínio.
- **Ícones Material:** sempre em `snake_case` minúsculo (`"assured_workload"`, `"account_balance"`), nunca `PascalCase`.
- **Somente leitura e visibilidade:** use `readOnly = true` para campos calculados, espelhos e `ResponseDTO`. Use `hidden` apenas para ocultar de todas as superfícies; prefira `tableHidden` (mantendo 5 a 10 colunas escaneáveis na tabela) ou `formHidden` para intenção contextual.
- **Ordenação segura (`sortPath`):** traduza campos de projeção pública para caminhos JPA internos via `sortPath` (servidor-only, nunca publicado em `x-ui`) combinado com `ResourceSortRegistry`.
- **Acesso contextual (`x-ui.fieldAccess`):** `visibleForAuthorities`, `editableForAuthorities` e `fieldAccessReason` orientam a UI e assistentes; quando combinado com `FilteredSchemaAuthorizationEnricher` ou `praxis-authz-starter`, o host aplica enforcement real no servidor e projeta `_fieldAccess` no payload.
- **Projeções especializadas no mesmo contrato:**
  - **`@TableView`**: projeção tabular declarativa (`columns`, `pinnedStart`, `pinnedEnd`).
  - **`@MicroVisualization` + `@Threshold`**: micro-visualizações in-cell (`BULLET`, `RADIAL`, `HARVEY_BALL`, `STACKED_BAR`, `COMPARISON`, `DELTA`, `PROCESS_FLOW`) com separação entre `emptyText` (valor nulo legítimo) e `fallbackText` (acessibilidade e proteção contra mascaramento).
  - **`@CalculationMemory` + `@CalculationTrail` + `@CalculationStep`**: memória de cálculo explicável publicada em `x-ui.calculationMemory` exclusivamente em `schemaType=response`.
  - **`@CustomFields`**: container dinâmico de campos por tenant em JSONB (`x-ui.customFieldsContainer = true`).

---

## Organização Estrutural do Formulário (`@FormLayout` e `x-ui.formLayout`)

Para fluxos cadastrais com múltiplas seções, o DTO de comando/detalhe (ou método específico do controller) pode declarar opcionalmente `@FormLayout` (`@FormLayoutSection[]` e `@FormLayoutStep[]`), materializado por `FormLayoutMetadataResolver` em `x-ui.formLayout`:

- **Opt-in estrito:** DTOs e endpoints sem `@FormLayout` não emitem `x-ui.formLayout` nem alteram `X-Schema-Hash` / `ETag`. Em endpoints de filtro (`GenericFilterDTO`, `/filter`, `/filter/cursor`, `/by-ids`), listagens de coleção (`GET /{resource}`), analíticos (`/stats/*`), opções (`/options/*`) e exportação (`/export`), `formLayout` é automaticamente suprimido em `/schemas/filtered`.
- **Compacta, `AUTO` ou explícita:**
  - **Compacta (`FormLayoutMode.STEPPER`, `TABS`, `ACCORDION`, `FLAT`):** deriva as seções pela ordem de aparição dos grupos de `@UISchema(group = ...)`.
  - **Heurística `FormLayoutMode.AUTO`:** seleciona `stepper` quando `steps.length >= 2`, `effectiveGroupCount >= 4` ou `effectiveGroupCount >= 3` com `>= 12` campos (ativando automaticamente `stepperReviewStep = true` e `draftPersistence = true` quando `effectiveGroupCount >= 4` ou `steps.length >= 3`); `tabs` quando `effectiveGroupCount >= 2` com `>= 6` campos ou `sections.length >= 2`; ou `flat` nos demais casos.
  - **Explícita:** combina `sections` (`id`, `title`, `subtitle`, `icon`, `order`, `optional`, `groups`) e `steps` (`id`, `label`, `description`, `icon`, `sectionIds`, `optional`) com flags como `defaultTabId`, `tabsAppearance`, `accordionMulti`, `hideSectionHeaderInTabs`, `hideSectionHeaderInStepper`, `stepperInReadMode`, `stepperReviewStep` e `draftPersistence`.
- **Precedência ponta a ponta:** no backend, `@FormLayout` no método do controller (`request` ou `GET` unitário `response`) sobrepõe o `@FormLayout` do DTO mesmo sob proxies Spring AOP. No `@praxisui/dynamic-form`, `x-ui.formLayout` atua como fallback de 4º nível (`[layoutMode]` > `[formLayout]` > `FormConfig.layout` > `x-ui.formLayout` > `'vertical'`), preservando preferências salvas do usuário.
- **Validação no startup:** `FormLayoutMetadataResolver` e `PraxisExpressionStaticValidator` rejeitam IDs duplicados ou em branco, `defaultTabId` inexistente, `steps[*].sectionIds` órfãos e `sections[*].groups` inexistentes (incluindo DTOs aninhados via `$ref`).

```java
@FormLayout(
    mode = FormLayoutMode.STEPPER,
    hideSectionHeaderInStepper = UiBoolean.FALSE,
    sections = {
        @FormLayoutSection(id = "identificacao", title = "Identificação", icon = "badge", order = 1, groups = {"dadosPessoais"}),
        @FormLayoutSection(id = "contato", title = "Contato", subtitle = "Canais corporativos", icon = "mail", order = 2, groups = {"contato"})
    }
)
public class CreateEmployeeDTO {
    @Schema(description = "Nome civil completo do colaborador registrado no contrato.")
    @UISchema(label = "Nome completo", group = "dadosPessoais", order = 1)
    private String name;

    @Schema(description = "Endereço de e-mail corporativo principal para comunicações.")
    @UISchema(label = "E-mail corporativo", group = "contato", order = 1)
    private String email;
}
```

---

## Referências Cruzadas

- [Guia Prático de Annotations Tipadas `x-ui`](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [RFC (`PLAT-EVO-H`) — Typed Conditional UI Annotations (`@UiWhen` / `@UiCondition`)](../technical/TYPED-XUI-CONDITIONAL-ANNOTATIONS-RFC.md)
- [Heurística de `FieldControlType` e Catálogo de Controles](CONTROLTYPE-HEURISTICA.md)
- [Data Schema, Domain Governance Schema e UI Schema](ui-schema-vs-data-schema.md)
- [Authoring Semântico de Metadata](../guides/SEMANTIC-METADATA-AUTHORING.md)
- [Verificação Estática e Qualidade Semântica](semantic-contract-verification.md)
- [Visão Arquitetural](../architecture-overview.md)

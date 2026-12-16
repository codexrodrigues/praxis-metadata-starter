# Heurística de `FieldControlType` e Catálogo Canônico de Controles

Esta página documenta como o [`CustomOpenApiResolver`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/extension/CustomOpenApiResolver.html) e o [`OpenApiUiUtils`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/util/OpenApiUiUtils.html) inferem `x-ui.controlType` a partir do schema OpenAPI, de formatos, de `@Filterable` e do nome do campo, além de apresentar o catálogo completo dos **79 valores** de [`FieldControlType`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/FieldControlType.html).

---

## 1. Precedência Geral de Resolução

1. **Escolha explícita em `@UISchema(controlType != FieldControlType.AUTO)`** — vence todas as heurísticas e promoções automáticas (inclusive declarar explicitamente `FieldControlType.INPUT` quando quiser suprimir uma inferência para `textarea` ou `currency`).
2. **Preset em `@UISchema(preset != UISchemaPreset.NONE)`** — aplica o controle canônico do preset corporativo escolhido (como `ENTITY_LOOKUP`, `MONETARY_AMOUNT`, `LOCAL_DATE`, `CPF_CNPJ`), ainda passível de override por atributo explícito.
3. **Promoções pós-resolução quando `controlType = AUTO`:**
   - Em `applyFilterableMetadata` (`@Filterable(operation = IN | NOT_IN)` em `array` com `options` ou `endpoint` presente) → `promoteArrayMultiSelectIfDefaulted` promove para `multiSelect`.
   - Em campos escalares (`input`, `numericTextBox`, `email`, `phone`, `url`) com `optionItems` / `optionEnum` (sem `endpoint` nem `optionSource`) → `promoteScalarSelectIfDefaulted` promove para `select`.
4. **Detecção por schema OpenAPI + `@Filterable` de faixa + heurística por nome (`applySchemaBasedDetection`):**
   - Formatos e `enum` OpenAPI são avaliados primeiro (incluindo arrays `BETWEEN` para `dateRange`, `dateTimeRange`, `priceRange` e `rangeSlider` com `mode = "range"` e contrato `oneOf`).
   - A heurística por nome (`OpenApiUiUtils.determineSmartControlTypeByFieldName`) atua **somente** quando o controle corrente ainda é ausente, `input` ou `textarea` — portanto formatos explícitos (`email`, `password`, `url`, `date/date-time`, `color`, `phone`) e `enum` têm precedência e não são sobrescritos pelo nome.
5. **Defaults do tipo base.**

---

## 2. Regras de Detecção Automática (Código Real)

### Strings (`type = "string"`)

- **Formatos OpenAPI prioritários:**
  - `format = "date"` → `date` (`DATE_PICKER`)
  - `format = "date-time"` → `dateTime` (`DATE_TIME_PICKER`)
  - `format = "time"` → `timePicker` (`TIME_PICKER`)
  - `format = "email"` → `email` (`EMAIL_INPUT`)
  - `format = "password"` → `password` (`PASSWORD`)
  - `format = "uri"` / `"url"` / `"uri-reference"` → `url` (`URL_INPUT`)
  - `format = "binary"` / `"byte"` → `upload` (`FILE_UPLOAD`)
  - `format = "color"` → `color` (`COLOR_INPUT`)
  - `format = "phone"` → `phone` (`PHONE`)
  - `format = "composite-id"` (`CompositeResourceId`) → `input` com `x-ui.compositeIdComponents` e `x-ui.compositeIdSeparator`
- **Tamanho (`@Size(max = ...)`):** se `maxLength > 300`, promove `input` para `textarea` (`TEXTAREA`).
- **Heurísticas por nome do campo (`determineSmartControlTypeByFieldName`, sobre `input`/`textarea`/ausente):**
  - `nome`, `name`, `titulo`, `title`, `assunto`, `subject` → **`input`** (prevalece até sobre `maxLength > 300`, evitando que títulos virem `textarea`)
  - `descricao`, `observacao`, `description`, `comment` → **`textarea`**
  - `valor`, `preco`, `price`, `amount`, `salario`, `salary` → **`currency`**
  - `url`, `link`, `website`, `site` → **`url`**
  - `cor`, `color` → **`color`**
  - `senha`, `password` → **`password`**
  - `email` → **`email`**
  - `data`, `date` → **`date`**
  - `imagem`, `foto`, `image`, `photo`, `arquivo`, `file` → **`upload`**

### Enums, Booleanos, Numéricos e Arrays

- **Enums em string (`type = "string"` com `enum`):** o `CustomOpenApiResolver` aplica diretamente `OpenApiUiUtils.determineEnumControlBySize(count)`: **≤ 5** opções → `radio`, **6–25** opções → `select`, **> 25** opções → `autoComplete`.
- **Enums numéricos (`number` / `integer` com `enum`):** resolvem diretamente para `select`.
- **Opções tipadas em escalares (`optionItems` / `optionEnum` com `controlType = AUTO`, sem `endpoint` nem `optionSource`):** promovidas automaticamente para `select` via `promoteScalarSelectIfDefaulted`.
- Sempre que desejar garantir `radio`, `buttonToggle`, `select`, `searchable-select` ou `autoComplete` independentemente da cardinalidade, declare o `controlType` explicitamente em `@UISchema`.
- **Booleanos (`type = "boolean"`):**
  - Padrão → `checkbox` (`CHECKBOX`), ou `toggle` (`TOGGLE`) quando declarado explicitamente.
  - Enum binário (2 valores, ex.: `"Sim"` / `"Não"`) → `radio` (`RADIO`).
- **Numéricos (`number` / `integer`):**
  - Padrão → `numericTextBox` (`NUMERIC_TEXT_BOX`).
  - `format = "currency"` (ou nome monetário) → `currency` (`CURRENCY_INPUT`).
  - `format = "percent"` → `numericTextBox` com `numericFormat = "percent"`, `numericStep = "0.01"`, `numericMin = "0"`, `numericMax = "100"` e `placeholder = "0–100%"` (quando ausentes).
  - `@Digits(fraction = n)` → calcula `numericStep` automaticamente (`fraction = 2` → `"0.01"`).
- **Arrays (`type = "array"`):**
  - Array de objetos (`items` com propriedades ou `$ref` de objeto) → `array` (`ARRAY`) publicando `x-ui.array` (`itemType = "object"`, `mode = "cards"`, `deleteMode = "removeFromPayload"`).
  - Array de enums (`determineArrayEnumControlBySize`): **≤ 5** itens → `chipInput` (`CHIP_INPUT`), **> 5** itens → `multiSelect` (`MULTI_SELECT`).
  - Array livre (sem enum) → `chipInput` (`CHIP_INPUT`), ou `multiSelect` quando anotado com `@Filterable(operation = IN | NOT_IN)` e dotado de `options`/`endpoint`.
  - Array com `@Filterable(operation = BETWEEN)` → `dateRange` (`items.format = date`), `dateTimeRange` (`items.format = date-time`), `priceRange` (faixa monetária) ou `rangeSlider` (demais faixas numéricas, com `mode = "range"`).
- **Objetos puros (`type = "object"`):** não recebem `controlType` visual automático (`null`).

---

## 3. Catálogo Completo dos 79 Valores de `FieldControlType`

O contrato canônico do starter publica apenas valores de `FieldControlType` que possuem paridade no runtime dinâmico Angular (`@praxisui/*`):

| Família | Constantes `FieldControlType` (`valor wire`) |
| --- | --- |
| **Texto & Documentos** | `AUTO` (`"auto"`), `INPUT` (`"input"`), `TEXTAREA` (`"textarea"`), `EMAIL_INPUT` (`"email"`), `PASSWORD` (`"password"`), `URL_INPUT` (`"url"`), `PHONE` (`"phone"`), `CPF_CNPJ_INPUT` (`"cpfCnpjInput"`), `SEARCH_INPUT` (`"search"`) |
| **Numéricos & Faixas** | `NUMERIC_TEXT_BOX` (`"numericTextBox"`), `CURRENCY_INPUT` (`"currency"`), `SLIDER` (`"slider"`), `RANGE_SLIDER` (`"rangeSlider"`), `PRICE_RANGE` (`"priceRange"`) |
| **Temporais & Agendamento** | `DATE_PICKER` (`"date"`), `DATE_INPUT` (`"dateInput"`), `DATE_RANGE` (`"dateRange"`), `DATE_TIME_PICKER` (`"dateTime"`), `DATE_TIME_RANGE` (`"dateTimeRange"`), `DATETIME_LOCAL_INPUT` (`"dateTimeLocal"`), `TIME_INPUT` (`"time"`), `TIME_PICKER` (`"timePicker"`), `TIME_RANGE` (`"timeRange"`), `MONTH_INPUT` (`"month"`), `WEEK_INPUT` (`"week"`), `YEAR_INPUT` (`"year"`), `CRON_BUILDER` (`"cronBuilder"`) |
| **Seleção, Lookups & Árvores** | `SELECT` (`"select"`), `SEARCHABLE_SELECT` (`"searchable-select"`), `ASYNC_SELECT` (`"async-select"`), `AUTO_COMPLETE` (`"autoComplete"`), `ENTITY_LOOKUP` (`"entityLookup"`), `MULTI_SELECT` (`"multiSelect"`), `MULTI_SELECT_TREE` (`"multiSelectTree"`), `TREE_SELECT` (`"treeSelect"`), `TREE_VIEW` (`"treeView"`), `RADIO` (`"radio"`), `CHECKBOX` (`"checkbox"`), `TOGGLE` (`"toggle"`), `BUTTON_TOGGLE` (`"buttonToggle"`), `SELECTION_LIST` (`"selectionList"`), `TRANSFER_LIST` (`"transferList"`), `CHIP_INPUT` (`"chipInput"`), `CHIP_LIST` (`"chipList"`) |
| **Mídia, Visual, Ação & Coleções** | `FILE_UPLOAD` (`"upload"`), `AVATAR` (`"avatar"`), `COLOR_INPUT` (`"color"`), `COLOR_PICKER` (`"colorPicker"`), `RATING` (`"rating"`), `BUTTON` (`"button"`), `ARRAY` (`"array"`) |
| **Família Compacta `INLINE_*` (28 controles)** | `INLINE_SELECT` (`"inlineSelect"`), `INLINE_SEARCHABLE_SELECT` (`"inlineSearchableSelect"`), `INLINE_ASYNC_SELECT` (`"inlineAsyncSelect"`), `INLINE_ENTITY_LOOKUP` (`"inlineEntityLookup"`), `INLINE_AUTOCOMPLETE` (`"inlineAutocomplete"`), `INLINE_INPUT` (`"inlineInput"`), `INLINE_NUMBER` (`"inlineNumber"`), `INLINE_CURRENCY` (`"inlineCurrency"`), `INLINE_CURRENCY_RANGE` (`"inlineCurrencyRange"`), `INLINE_MULTISELECT` (`"inlineMultiSelect"`), `INLINE_TOGGLE` (`"inlineToggle"`), `INLINE_RANGE` (`"inlineRange"`), `INLINE_DATE` (`"inlineDate"`), `INLINE_DATE_RANGE` (`"inlineDateRange"`), `INLINE_PERIOD_RANGE` (`"inlinePeriodRange"`), `INLINE_YEAR_RANGE` (`"inlineYearRange"`), `INLINE_MONTH_RANGE` (`"inlineMonthRange"`), `INLINE_TIME` (`"inlineTime"`), `INLINE_TIME_RANGE` (`"inlineTimeRange"`), `INLINE_TREE_SELECT` (`"inlineTreeSelect"`), `INLINE_RATING` (`"inlineRating"`), `INLINE_DISTANCE_RADIUS` (`"inlineDistanceRadius"`), `INLINE_PIPELINE_STATUS` (`"inlinePipelineStatus"`), `INLINE_SCORE_PRIORITY` (`"inlineScorePriority"`), `INLINE_RELATIVE_PERIOD` (`"inlineRelativePeriod"`), `INLINE_SENTIMENT` (`"inlineSentiment"`), `INLINE_COLOR_LABEL` (`"inlineColorLabel"`), `INLINE_PHONE` (`"inlinePhone"`) |

*(Observação: o enum totaliza 79 constantes ao incluir `AUTO`, os controles padrão e os 28 controles da família `INLINE_*`.)*

### Regras Específicas da Família `INLINE_*` e Controles Explícitos

- **Nunca inferidos automaticamente:** a heurística automática não promove variantes `INLINE_*`, `SEARCHABLE_SELECT`, `ASYNC_SELECT`, `BUTTON_TOGGLE`, `SELECTION_LIST`, `TRANSFER_LIST` nem `ENTITY_LOOKUP` de forma implícita — declare-os explicitamente com `@UISchema(controlType = ...)`.
- **Overlays inline (`@UiInlineOverlay`):** qualquer controle `INLINE_*` (em barras de filtro com `@Filterable(inline = true)` ou edição inline) pode ser configurado de modo ortogonal por `@UiInlineOverlay(applyMode = ..., applyAction = ..., cancelAction = ..., clearAction = ...)`.
- **`INLINE_RELATIVE_PERIOD`:** normalizado semanticamente no starter antes da desserialização do `FilterDTO`, usando timezone padrão `UTC` com override via `praxis.filter.relative-period.zone-id`.
- **`COLOR_INPUT` vs `COLOR_PICKER`:** `COLOR_INPUT` captura uma cor única (e é inferido para `format = "color"` ou nomes com `cor`/`color`); `COLOR_PICKER` permanece para paletas ricas e presets expandidos mediante declaração explícita.
- **Lookups remotos:** para entidades de negócio com diálogo de pesquisa, seleção condicional e detalhe 360°, prefira `ENTITY_LOOKUP` (ou `INLINE_ENTITY_LOOKUP`) vinculado ao `OptionSourceRegistry` (`x-ui.optionSource`).

---

## 4. Exemplos Práticos de Resolução

| Declaração no DTO | Resultado em `x-ui.controlType` | Motivo |
| --- | --- | --- |
| `String fullName;` (`@Size(max = 200)`) | `"input"` | Nome contém `name` e `maxLength <= 300` |
| `String title;` (`@Size(max = 500)`) | `"input"` | Heurística de nome (`title`) mantém single-line acima de `maxLength > 300` |
| `String description;` (`@Size(max = 1000)`) | `"textarea"` | Heurística por nome e `maxLength > 300` |
| `String email;` (`@Email` / `format = "email"`) | `"email"` | Formato `email` (`FieldControlType.EMAIL_INPUT`) |
| `BigDecimal baseSalary;` | `"currency"` | Nome contém `salary` (`CURRENCY_INPUT`) |
| `Boolean active;` | `"checkbox"` | Padrão booleano sem enum |
| `List<LocalDate> hiredBetween;` (`@Filterable(BETWEEN)`) | `"dateRange"` | Array `date` com operador de intervalo |
| `@UISchema(controlType = ENTITY_LOOKUP)` | `"entityLookup"` | Escolha explícita do domínio associada a `x-ui.optionSource` |

---

## Referências

- [Conceito: `@UISchema`, Annotations Tipadas e Metadados `x-ui`](ui-schema.md)
- [Guia de Annotations Tipadas `x-ui`](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- Javadoc: [`FieldControlType`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/FieldControlType.html) · [`OpenApiUiUtils`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/util/OpenApiUiUtils.html) · [`CustomOpenApiResolver`](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/org/praxisplatform/uischema/extension/CustomOpenApiResolver.html)

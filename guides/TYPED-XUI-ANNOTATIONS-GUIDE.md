# Guia Prático — Anotações Tipadas de Metadados `x-ui` (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@UiWhen`)

Este guia ensina a declarar formatação monetária e temporal, faixas numéricas, apresentação em tabelas, atalhos de intervalo de datas (estáticos e dinâmicos por requisição), *overlays* de filtros inline e regras condicionais usando **anotações Java tipadas** — sem escrever JSON escapado nem expressões soltas dentro de strings em `@UISchema`.

O foco aqui é **como expressar comportamento visual e condicional com segurança de compilação** no DTO e no SPI do `praxis-metadata-starter`. Para tarefas vizinhas, use os guias irmãos:

- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) — como escrever bons textos de negócio em `@Schema`, `@Operation`, `@UiSurface` e `@WorkflowAction`;
- [Semantic Metadata Authoring](SEMANTIC-METADATA-AUTHORING.md) — presets de `@UISchema`, governança LGPD (`@DomainGovernance`), `@DomainLineage`, `@TableView` e `@FormLayout`;
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — como declarar predicados `@Filterable`, relacionamentos, busca ampla e paginação no `GenericFilterDTO`;
- [Guia 08 — Determinações Reativas e Fórmulas](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md) — quando um campo precisa calcular valores derivados ou consultar outro serviço (como busca de CEP), em vez de apenas exibir/ocultar ou travar campos.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender o problema que essas anotações resolvem | [1. O problema: quando o contrato de UI vira texto solto](#1-o-problema-quando-o-contrato-de-ui-vira-texto-solto) |
| Guardar os princípios antes de escrever código | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste imediato entre o jeito frágil e o jeito tipado | [3. Antes e depois: o mesmo campo sob os dois modelos](#3-antes-e-depois-o-mesmo-campo-sob-os-dois-modelos) |
| Aprender cada uma das 6 anotações com código compilável e saída `x-ui` real | [4. Guia prático das 6 anotações](#4-guia-prático-das-6-anotações) |
| Consultar precedência, conflitos e o mapa completo de pacotes Java | [5. Referência: precedência, conflitos e mapa de pacotes](#5-referência-precedência-conflitos-e-mapa-de-pacotes) |
| Saber quando usar anotação tipada, *escape hatch*, Visual Builder ou Rules Engine | [6. Quando usar vs. quando não usar](#6-quando-usar-vs-quando-não-usar) |
| Revisar um PR ou conferir o que o revisor automático já valida | [7. Lista de verificação para revisão](#7-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#8-glossário).

---

## 1. O problema: quando o contrato de UI vira texto solto

Imagine uma equipe de engenharia financeira construindo o módulo de **Centros de Custo e Propostas Contratuais**. Em um único ciclo de entrega, o produto pede quatro comportamentos perfeitamente comuns em aplicações corporativas:

1. Exibir e editar um **valor unitário** em reais (`BRL`, `pt-BR`) com **4 casas decimais**, reutilizando o padrão monetário da empresa em dezenas de DTOs.
2. Mostrar a coluna de **situação ativa** na tabela como um *badge* colorido com ícone (`Ativo` / `Suspenso`) e sem botão de copiar.
3. Oferecer no filtro inline de **orçamento mensal** um seletor de faixa monetária com modos de operador (`entre`, `>=`, `<=`, `=`), degrau de teclado de R$ 1.000, atalho rápido *"Até R$ 10 mil"* e confirmação explícita no popover.
4. No formulário de proposta, exibir e tornar obrigatório o campo **CNPJ** apenas quando o tipo de pessoa for `LEGAL_ENTITY`, e travar o **valor teto aprovado** sempre que o status for `APPROVED`/`CLOSED` ou a proposta estiver bloqueada por auditoria.

No início do projeto, parece tentador resolver tudo isso empurrando propriedades cruas para `@UISchema(extraProperties = ...)` e escrevendo JSON Logic dentro de strings Java:

```java
// Exemplo ilustrativo do anti-padrão (não copie para novos DTOs)
@UISchema(
    label = "Orçamento mensal",
    controlType = FieldControlType.INLINE_CURRENCY_RANGE,
    extraProperties = {
        @ExtensionProperty(name = "currency", value = "BRL"),
        @ExtensionProperty(name = "locale", value = "pt-BR"),
        @ExtensionProperty(name = "decimalPlaces", value = "2"),
        @ExtensionProperty(name = "operatorModes", value = "[\"between\",\"gte\",\"lte\",\"eq\"]"),
        @ExtensionProperty(name = "quickPresets", value = "[{\"id\":\"upto-10k\",\"label\":\"Até R$ 10 mil\",\"max\":10000,\"mode\":\"lte\"}]"),
        @ExtensionProperty(name = "inlineOverlay", value = "{\"applyMode\":\"explicit\"}")
    }
)
private List<BigDecimal> monthlyBudgetRange;
```

No começo isso até compila. Mas, conforme a aplicação cresce para dezenas de telas, **quatro problemas aparecem rápido**:

1. **O compilador Java não protege nada:** uma vírgula fora do lugar, uma aspa mal escapada, um código de moeda inválido (`"R$"` em vez de `"BRL"`), um locale malformado (`"pt_BR"` em vez de `"pt-BR"`) ou um nome de operador digitado errado passam pelo `javac` sem um único aviso e só quebram quando alguém abre a tela.
2. **Copiar e colar sem reutilização:** repetir `currency = "BRL"`, `locale = "pt-BR"` e `decimalPlaces = 2` em 40 campos espalha detalhes de apresentação por todo o código. Se a empresa precisar ajustar o padrão de moeda ou criar um perfil de auditoria, precisa caçar strings em dezenas de arquivos.
3. **Refatoração cega na IDE:** quando alguém renomeia `personType` para `contractorType` no DTO, a string `"{\"===\":[{\"var\":\"personType\"},\"LEGAL_ENTITY\"]}"` continua compilando normalmente — e o campo CNPJ simplesmente para de aparecer no formulário.
4. **A armadilha das datas dinâmicas no cache estático:** quando o time tenta adicionar o atalho *"Competência atual"* no filtro de período usando JSON estático no DTO, o OpenAPI guarda uma data congelada (ou empurra lógica de calendário fiscal para o frontend), quebrando na virada do mês ou entre fusos horários e tenants diferentes.

### O que muda com as anotações tipadas

As seis anotações tipadas do `praxis-metadata-starter` — **`@UiFormat`**, **`@UiRange`**, **`@UiPresentation`**, **`@UiDateRange`**, **`@UiInlineOverlay`** e **`@UiWhen`** — substituem essas strings frágeis por **contratos Java verificados em compilação**, com preenchimento automático (*autocomplete*) na IDE, suporte a **estereótipos compostos** do próprio domínio (como `@BrlCurrency`) e auditoria estática pelo `SemanticMetadataReviewer`.

E o ponto mais importante para a arquitetura: **nada muda no contrato JSON consumido pelo frontend ou pelos agentes de IA**. O starter compila as anotações tipadas exatamente para as mesmas chaves oficiais de extensão `x-ui` sobre **[OpenAPI 3.0 (`Specification Extensions`)](https://spec.openapis.org/oas/v3.0.3)** e **[JSON Schema](https://json-schema.org/)** documentadas em [`x-ui-field.schema.json`](../spec/x-ui-field.schema.json) — adotando padrões internacionais para moedas (**[ISO 4217](https://www.iso.org/iso-4217-currency-codes.html)**), datas (**[ISO 8601](https://www.iso.org/iso-8601-date-and-time-format.html)**), locales (**[IETF BCP 47 / RFC 5646](https://datatracker.ietf.org/doc/html/rfc5646)**), expressões condicionais (**[JSON Logic](https://jsonlogic.com/)**) e cache condicional de schemas (**[RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)** / **[RFC 9111](https://datatracker.ietf.org/doc/html/rfc9111)**).

### De onde o metadado sai e para onde vai

```mermaid
flowchart LR
    DTO["DTO Java (@UISchema + @UiFormat / @UiRange / @UiPresentation / @UiDateRange / @UiInlineOverlay / @UiWhen)"] --> JAVAC["Compilação: javac (tipos e enums)"]
    DTO --> REV["Testes: SemanticMetadataReviewer + UiWhenStaticReviewer"]
    DTO --> OAPI["Startup OpenAPI: CustomOpenApiResolver + PraxisExpressionStaticValidator (JSON Logic)"]
    OAPI --> FILT["GET /schemas/filtered (Herança FilterDTO + DateRangeShortcutSchemaEnricher + ETag/Vary)"]
    FILT --> CONS["Runtime Angular (@praxisui/*), Cockpit e Assistentes de IA"]
```

| Etapa | Quem consome | O que faz com a anotação tipada |
|---|---|---|
| **Compilação** | `javac` | Garante em tempo de compilação que atributos, enums e tipos de literais existem e são válidos. |
| **Testes e auditoria estática** | `SemanticMetadataReviewer` / `UiWhenStaticReviewer` | Impede controles incompatíveis, valores inválidos de enum/`@JsonValue`, ciclos entre campos, ícones fora do padrão e duplicidade com `extraProperties`. |
| **Geração OpenAPI** | `CustomOpenApiResolver` + `PraxisExpressionStaticValidator` | Serializa as anotações em `x-ui.*` canônico (incluindo `valuePresentation`, `presentation`, `inlineOverlay` e JSON Logic em `conditional*`). |
| **Projeção por requisição** | `FilteredSchemaProjectionService` + `DateRangeShortcutSchemaEnricher` | Herda formatação do `ResponseDTO` para o `FilterDTO` e injeta atalhos dinâmicos por data corrente, fuso e tenant com `ETag` e `Cache-Control: private`. |
| **Experiência final** | `@praxisui/dynamic-form`, `@praxisui/table`, `@praxisui/dynamic-fields`, IA | Renderiza máscaras, badges, sliders, popovers, atalhos de calendário e regras de visibilidade/obrigatoriedade sem código duplicado no frontend. |

Por isso a regra central deste guia é:

> **Metadado visual e condicional é contrato de compilação, não texto solto em string.**

---

## 2. As quatro regras essenciais

Se você quiser guardar apenas os princípios estruturantes antes de olhar a sintaxe de cada anotação, guarde estes quatro:

### Regra 1: use a anotação tipada por padrão — guarde `extraProperties` e `conditional*` como *escape hatch*

Sempre que o comportamento existir em `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay` ou `@UiWhen`, declare-o na anotação tipada. Reserve `@UISchema(extraProperties = ...)` e `@UISchema(conditional*)` exclusivamente para casos que realmente extrapolam o modelo tipado (por exemplo, JSON Logic com funções avançadas como `yearsSince`, aritmética ou árvores mistas aninhadas de `and`/`or`).

Se você declarar o mesmo atributo em uma anotação tipada **e** em `extraProperties` (ou o mesmo efeito condicional em `@UiWhen` **e** em `@UISchema(conditional*)`), o `SemanticMetadataReviewer` acusa `ERROR` — e, no caso de `@UiWhen`, o próprio `CustomOpenApiResolver` falha em modo *fail-closed* lançando `IllegalArgumentException`.

### Regra 2: transforme padrões repetitivos em estereótipos de domínio

Todas as seis anotações possuem `@Target({FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})`. Em vez de repetir `currency = "BRL"`, `locale = "pt-BR"`, `decimalPlaces = 2` em cada campo de valor, crie uma meta-anotação como `@BrlCurrency` no seu projeto host e reutilize-a nos DTOs. Quando um campo específico precisar de 4 casas decimais, basta empilhar `@UiFormat(decimalPlaces = 4)` no campo — ele herda `currency` e `locale` do estereótipo e sobrescreve só o atributo diferente.

### Regra 3: separe o que é estático do que depende de "hoje", do fuso ou do tenant

O `CustomOpenApiResolver` gera o documento OpenAPI estático e cacheável. Por isso:
- **Atalhos fixos ou relativos nativos** (como *"Este mês"*, *"Mês passado"* ou uma janela fechada de exercício fiscal `2026-01-01..2026-12-31`) vão na anotação `@UiDateRange`.
- **Atalhos calculados na hora** (como *"Competência atual"* no fuso operacional do cliente ou janelas específicas por tenant) vão em um bean `DateRangeShortcutProvider`, enriquecido por requisição em `/schemas/filtered` com isolamento de cache (`Cache-Control: private`, `ETag`, `X-Schema-Hash` e `Vary`).

### Regra 4: não confunda regra de experiência (`@UiWhen`) com regra autoritativa de negócio

`@UiWhen` governa **ergonomia de formulário**: ocultar um campo irrelevante, marcar um campo como obrigatório enquanto o usuário preenche ou travar a edição visual de um valor já aprovado. Ela **não** substitui validações de integridade no backend, políticas de autorização nem o `praxis-rules-engine`. Um cliente HTTP direto ainda pode enviar um payload fora da UI; toda invariante de negócio continua precisando de proteção no servidor.

---

## 3. Antes e depois: o mesmo campo sob os dois modelos

Para enxergar o ganho na prática, compare o mesmo campo de proposta contratual escrito da forma antiga (com strings cruas) e da forma tipada.

### Antes (frágil e propenso a erro silencioso)

```java
// Anti-padrão ilustrativo — dispara warnings *-prefer-typed-annotation no SemanticMetadataReviewer
@Schema(description = "Valor teto aprovado para contratos de serviço ou consultoria.")
@UISchema(
    label = "Valor teto aprovado",
    controlType = FieldControlType.CURRENCY_INPUT,
    order = 60,
    conditionalDisplay = "{\"in\":[{\"var\":\"contractCategory\"},[\"SERVICE\",\"CONSULTING\"]]}",
    conditionalReadOnly = "{\"or\":[{\"in\":[{\"var\":\"status\"},[\"APPROVED\",\"CLOSED\"]]},{\"===\":[{\"var\":\"lockedByAudit\"},true]}]}",
    extraProperties = {
        @ExtensionProperty(name = "currency", value = "BRL"),
        @ExtensionProperty(name = "locale", value = "pt-BR"),
        @ExtensionProperty(name = "decimalPlaces", value = "2")
    }
)
private BigDecimal approvedCeiling;
```

### Depois (tipado, reutilizável e auditado em compilação)

```java
// Forma canônica com estereótipo de domínio + @UiWhen tipado
@Schema(description = "Valor teto aprovado para contratos de serviço ou consultoria.")
@BrlCurrency
@UiWhen(
    effects = UiConditionEffect.READ_ONLY,
    match = ConditionMatch.ANY,
    conditions = {
        @UiCondition(field = "status", operator = ConditionOperator.IN, values = {"APPROVED", "CLOSED"}),
        @UiCondition(field = "lockedByAudit", bool = true)
    }
)
@UiWhen(
    effects = UiConditionEffect.DISPLAY,
    field = "contractCategory",
    values = {"SERVICE", "CONSULTING"}
)
@UISchema(label = "Valor teto aprovado", controlType = FieldControlType.CURRENCY_INPUT, order = 60)
private BigDecimal approvedCeiling;
```

### O que mudou ponto a ponto

| Aspecto | Antes (strings soltas) | Depois (anotações tipadas) |
|---|---|---|
| **Moeda e locale** | 3 `@ExtensionProperty` repetidos em cada campo | `@BrlCurrency` reutilizável em toda a aplicação |
| **JSON Logic** | Aspas escapadas à mão, difícil de ler e revisar em PR | Enum `ConditionOperator`, `ConditionMatch` e slots tipados (`values`, `bool`, `number`, `decimal`) |
| **Erro de digitação no nome do campo** | Só aparece quando alguém testa a tela | `UiWhenStaticReviewer` valida contra os nomes *wire* reais do DTO (`uiwhen-field-unknown`) |
| **Incompatibilidade de tipo (ex.: string em campo `Boolean`)** | Falha silenciosa em runtime | Bloqueado estaticamente (`uiwhen-value-type-incompatible`) |
| **Contrato `x-ui` publicado para o Angular** | Mesmo JSON na saída | **Exatamente o mesmo JSON canônico** (zero *breaking change*) |

### O que o starter publica em `x-ui` (principais chaves do `CustomOpenApiResolver`)

Mesmo sem nenhuma linha de JSON manual no Java, o `CustomOpenApiResolver` publica estas chaves em `x-ui` para o campo `approvedCeiling` acima (omitindo propriedades padrão como `editable`, `sortable`, `iconPosition` e `order` para foco didático):

```json
{
  "name": "approvedCeiling",
  "label": "Valor teto aprovado",
  "type": "number",
  "controlType": "currency",
  "currency": "BRL",
  "locale": "pt-BR",
  "decimalPlaces": 2,
  "valuePresentation": {
    "type": "currency"
  },
  "conditionalDisplay": {
    "in": [{ "var": "contractCategory" }, ["SERVICE", "CONSULTING"]]
  },
  "conditionalReadOnly": {
    "or": [
      { "in": [{ "var": "status" }, ["APPROVED", "CLOSED"]] },
      { "===": [{ "var": "lockedByAudit" }, true] }
    ]
  }
}
```

---

## 4. Guia prático das 6 anotações

A partir daqui, vamos construir passo a passo os cinco arquivos Java compiláveis do domínio financeiro (`BrlCurrency`, `CostCenterResponseDTO`, `CostCenterFilterDTO`, `FiscalQuarterShortcutProvider` e `ContractProposalDTO`), mostrando **por que** cada anotação existe, **o que** ela publica em `x-ui` e **quais armadilhas** evitar.

### 4.1 `@UiFormat` — Formatação escalar, temporal e herança em filtros

**Quando usar:** sempre que um campo monetário, decimal, numérico ou temporal precisar controlar `currency`, `locale`, `currencyPosition` (`CurrencyPosition.AUTO | BEFORE | AFTER`), `showCurrencySymbol`, `decimalPlaces`, `allowNegative` ou `displayFormat`.

#### Passo 1: crie um estereótipo de domínio reutilizável

Em vez de espalhar moeda e locale por dezenas de DTOs, defina uma meta-anotação no seu módulo compartilhado:

```java
package com.example.finance.ui;

import org.praxisplatform.uischema.annotation.UiFormat;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
public @interface BrlCurrency {}
```

#### Passo 2: aplique o estereótipo e sobrescreva apenas o que mudar

No `CostCenterResponseDTO` abaixo, `unitCost` herda `currency = "BRL"` e `locale = "pt-BR"` de `@BrlCurrency`, mas sobrescreve apenas `decimalPlaces = 4` porque preços unitários de custo exigem maior precisão. O segundo campo (`active`) já demonstra `@UiPresentation`, detalhado na próxima seção:

```java
package com.example.finance.costcenter.dto;

import com.example.finance.ui.BrlCurrency;
import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.PresentationAppearance;
import org.praxisplatform.uischema.annotation.PresentationPresenter;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.annotation.UiBoolean;
import org.praxisplatform.uischema.annotation.UiFormat;
import org.praxisplatform.uischema.annotation.UiPresentation;
import org.praxisplatform.uischema.extension.annotation.UISchema;

import java.math.BigDecimal;

@Schema(description = "Projeção de leitura de um centro de custo operacional.")
public class CostCenterResponseDTO {

    @Schema(description = "Valor unitário de referência do item na tabela de custos.")
    @UISchema(label = "Valor unitário", controlType = FieldControlType.CURRENCY_INPUT, order = 10)
    @BrlCurrency
    @UiFormat(decimalPlaces = 4) // herda currency="BRL" e locale="pt-BR" do estereótipo
    private BigDecimal unitCost;

    @Schema(description = "Indica se o centro de custo está ativo para novos lançamentos.")
    @UISchema(label = "Situação", controlType = FieldControlType.TOGGLE, order = 20)
    @UiPresentation(
        presenter = PresentationPresenter.BADGE,
        appearance = PresentationAppearance.SOFT,
        iconTrue = "check_circle",
        iconFalse = "pause_circle",
        labelTrue = "Ativo",
        labelFalse = "Suspenso",
        toneTrue = PresentationTone.SUCCESS,
        toneFalse = PresentationTone.WARNING,
        copyable = UiBoolean.FALSE
    )
    private Boolean active;

    public BigDecimal getUnitCost() { return unitCost; }
    public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}
```

**Principais chaves publicadas em `x-ui` para `unitCost` (omitindo chaves padrão como `editable`, `sortable`, `iconPosition` e `order`):**

```json
{
  "name": "unitCost",
  "label": "Valor unitário",
  "type": "number",
  "controlType": "currency",
  "currency": "BRL",
  "locale": "pt-BR",
  "decimalPlaces": 4,
  "valuePresentation": {
    "type": "currency"
  }
}
```

#### Dois comportamentos automáticos que economizam trabalho

1. **Promoção automática de `valuePresentation`:** quando um campo escalar (com controle escalar e schema OpenAPI diferente de `array`/`object`) publica `x-ui.currency` via `@UiFormat(currency = ...)`, o `CustomOpenApiResolver` promove automaticamente `x-ui.valuePresentation.type = "currency"` — mesmo sem `preset = MONETARY_AMOUNT` ou `numericFormat = CURRENCY`. Em controles de faixa ou schemas `array`/`object`, `valuePresentation` não é gerado.
2. **Herança automática do `ResponseDTO` para o `FilterDTO`:** para que você não precise repetir moeda, casas decimais ou `displayFormat` em todos os filtros, o `FilterFieldMetadataInheritanceSupport` copia automaticamente chaves omitidas de `@UiFormat` do `ResponseDTO` (ou de campos irmãos no próprio `FilterDTO`) quando o tipo ou controle do filtro for compatível:
   - **chaves numéricas** (`currency`, `locale`, `decimalPlaces`, `currencyPosition`, `showCurrencySymbol`, `allowNegative`) → filtros numéricos/faixa compatíveis (`BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `GREATER_THAN`, `GREATER_OR_EQUAL`, `LESS_THAN`, `LESS_OR_EQUAL`, `EQUAL`);
   - **chaves temporais** (`locale`, `displayFormat`) → filtros temporais compatíveis (`BETWEEN`, `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `ON_DATE`, `EFFECTIVE_ON_DATE`, `GREATER_THAN`, `GREATER_OR_EQUAL`, `LESS_THAN`, `LESS_OR_EQUAL`);
   - **proteção contra contaminação:** filtros com controle explícito de texto livre (`INPUT`, `SEARCH_INPUT`, `CHIP_INPUT`, `TEXTAREA`), operações textuais (`LIKE`, `NOT_LIKE`, `STARTS_WITH`, `ENDS_WITH`), booleanos (`IS_TRUE`/`IS_FALSE`/`IS_NULL`/`IS_NOT_NULL`), cardinalidade (`SIZE_*`) e janelas relativas inteiras (`IN_LAST_DAYS`/`IN_NEXT_DAYS`) **não** herdam formatação monetária nem `displayFormat`.

#### Armadilhas comuns de `@UiFormat`

- Declarar atributos monetários/decimais em campos textuais ou não numéricos (ex.: `INPUT` sobre `String`) dispara `ERROR` (`uiformat-currency-on-non-numeric-control`).
- `currency` exige código ISO-4217 válido de 3 letras maiúsculas (`uiformat-currency-invalid-iso4217`); `locale` exige tag BCP-47 válida como `"pt-BR"` (`uiformat-locale-invalid`); `decimalPlaces < -1` falha tanto no resolver quanto no revisor (`uiformat-decimal-places-invalid`).
- `displayFormat` só é aceito em controles/tipos temporais (`uiformat-display-format-incompatible`).

---

### 4.2 `@UiPresentation` — Como o dado aparece em leitura e tabela

**Por que existe separado de `controlType`?** Porque **como o usuário edita** um dado em formulário (por exemplo, um `TOGGLE` booleano) raramente é **como o dado deve aparecer** em uma tabela densa ou em um painel de detalhe (onde um *badge* suave com `check_circle` "Ativo" em verde ou `pause_circle` "Suspenso" em amarelo comunica muito mais rápido).

No campo `active` do `CostCenterResponseDTO` acima, o `CustomOpenApiResolver` publica o bloco `x-ui.presentation`:

```json
{
  "presentation": {
    "presenter": "badge",
    "appearance": "soft",
    "iconTrue": "check_circle",
    "iconFalse": "pause_circle",
    "labelTrue": "Ativo",
    "labelFalse": "Suspenso",
    "toneTrue": "success",
    "toneFalse": "warning",
    "interactions": {
      "copy": false
    }
  }
}
```

#### Pontos de atenção de `@UiPresentation`

- **Interações de exibição:** `copyable`, `details`, `expandable` e `linkable` são serializados sob `x-ui.presentation.interactions` (`copy`, `details`, `expand`, `link`), usando `UiBoolean` (`AUTO`/`TRUE`/`FALSE`) para nunca emitir chaves desnecessárias.
- **Convivência com `@MicroVisualization`:** `@UiPresentation` faz merge não destrutivo de submapas com `@MicroVisualization` (útil para adicionar `tooltip` ou `interactions` sem perder a visualização in-cell). Porém, declarar `presenter` explícito diferente de `PresentationPresenter.MICRO_VISUALIZATION` junto de `@MicroVisualization` lança `IllegalArgumentException` no resolver e `ERROR` no revisor (`uipresentation-conflict-with-microvisualization`). Da mesma forma, declarar `presenter = MICRO_VISUALIZATION` sem `@MicroVisualization` (nem `presentation.visualization`) dispara `uipresentation-microvisualization-missing`.
- **Higiene de ícones e afixos:** `icon`, `iconTrue` e `iconFalse` exigem ligaduras Material Icons em `snake_case` minúsculo (`uipresentation-icon-invalid`). Além disso, o revisor sinaliza redundâncias visuais entre ícone e formato/afixo (`presentation-icon-affix-redundant`) — como colocar `icon = "attach_money"` em um campo já formatado como moeda ou com prefixo `$`, ícone `percent` junto de `%` ou ícone de cerquilha junto de `#`.

---

### 4.3 `@UiRange` — Sliders, popovers monetários e modos de operador

**Por que existe?** Um filtro de faixa de orçamento ou salário não precisa só de mínimo e máximo. Em telas reais, o usuário quer alternar entre *"entre X e Y"*, *"a partir de X"*, *"até Y"* ou *"exatamente X"*, clicar em um atalho rápido (*"Até R$ 10 mil"*), mover o controle com degraus confortáveis (`sliderStep`/`shiftStep`) ou enxergar marcos (`@UiRangeMark`) e bandas de referência (`@UiRangeBand`) na trilha do slider.

O `CostCenterFilterDTO` abaixo reúne **`@UiRange`**, **`@UiDateRange`** (seção 4.4) e **`@UiInlineOverlay`** (seção 4.5) em um único filtro completo e compilável:

```java
package com.example.finance.costcenter.dto;

import com.example.finance.ui.BrlCurrency;
import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.annotation.DateRangeBuiltInShortcut;
import org.praxisplatform.uischema.annotation.DateRangeOverlayApplyMode;
import org.praxisplatform.uischema.annotation.DateRangePresetsPosition;
import org.praxisplatform.uischema.annotation.OverlayActionAppearance;
import org.praxisplatform.uischema.annotation.OverlayActionColorRole;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.annotation.RangeOperatorMode;
import org.praxisplatform.uischema.annotation.RangeSemanticTone;
import org.praxisplatform.uischema.annotation.UiAutoBoolean;
import org.praxisplatform.uischema.annotation.UiBoolean;
import org.praxisplatform.uischema.annotation.UiDateRange;
import org.praxisplatform.uischema.annotation.UiDateRangePreset;
import org.praxisplatform.uischema.annotation.UiInlineOverlay;
import org.praxisplatform.uischema.annotation.UiOverlayAction;
import org.praxisplatform.uischema.annotation.UiRange;
import org.praxisplatform.uischema.annotation.UiRangeBand;
import org.praxisplatform.uischema.annotation.UiRangeMark;
import org.praxisplatform.uischema.annotation.UiRangePreset;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Critérios inline avançados para filtragem de centros de custo.")
public class CostCenterFilterDTO implements GenericFilterDTO {

    @Schema(description = "Faixa de orçamento mensal alocada ao centro de custo.")
    @UISchema(
        label = "Orçamento mensal",
        type = FieldDataType.NUMBER,
        controlType = FieldControlType.INLINE_CURRENCY_RANGE,
        numericMin = "0",
        numericMax = "100000",
        numericStep = "500",
        icon = "payments",
        order = 10
    )
    @BrlCurrency
    @UiRange(
        panelTitle = "Faixa orçamentária",
        panelIcon = "payments",
        showAnchors = UiAutoBoolean.AUTO,
        operatorModes = {
            RangeOperatorMode.BETWEEN,
            RangeOperatorMode.GTE,
            RangeOperatorMode.LTE,
            RangeOperatorMode.EQ
        },
        defaultOperatorMode = RangeOperatorMode.BETWEEN,
        sliderStep = "1000",
        presets = {
            @UiRangePreset(id = "upto-10k", label = "Até R$ 10 mil", max = "10000", mode = RangeOperatorMode.LTE)
        },
        marks = {
            @UiRangeMark(value = "50000", label = "Meta", tone = RangeSemanticTone.INFO)
        },
        semanticBands = {
            @UiRangeBand(start = "75000", end = "100000", label = "Acima do teto", tone = RangeSemanticTone.WARNING)
        }
    )
    @UiInlineOverlay(applyMode = DateRangeOverlayApplyMode.EXPLICIT)
    @Filterable(operation = FilterOperation.BETWEEN, relation = "monthlyBudget", inline = true)
    private List<BigDecimal> monthlyBudgetRange;

    @Schema(description = "Intervalo de competência para apuração dos lançamentos.")
    @UISchema(label = "Competência", controlType = FieldControlType.INLINE_DATE_RANGE, order = 20)
    @UiDateRange(
        builtInShortcuts = {DateRangeBuiltInShortcut.THIS_MONTH, DateRangeBuiltInShortcut.LAST_MONTH},
        presets = {
            @UiDateRangePreset(
                id = "fy-2026",
                label = "Exercício 2026",
                startDate = "2026-01-01",
                endDate = "2026-12-31",
                timeZone = "America/Sao_Paulo",
                tone = PresentationTone.INFO
            )
        },
        quickPresetsEnabled = UiBoolean.TRUE,
        quickPresetsMaxVisible = 3,
        quickPresetsPosition = DateRangePresetsPosition.FOOTER
    )
    @UiInlineOverlay(applyMode = DateRangeOverlayApplyMode.ON_DONE)
    @Filterable(operation = FilterOperation.BETWEEN, relation = "referenceDate", inline = true)
    private List<LocalDate> competencePeriod;

    @Schema(description = "Departamentos vinculados ao centro de custo.")
    @UISchema(label = "Departamento", controlType = FieldControlType.INLINE_ENTITY_LOOKUP, order = 30)
    @UiInlineOverlay(
        applyMode = DateRangeOverlayApplyMode.CONFIRM,
        applyAction = @UiOverlayAction(label = "Aplicar filtro", icon = "done", colorRole = OverlayActionColorRole.PRIMARY),
        clearAction = @UiOverlayAction(label = "Limpar", icon = "clear_all", appearance = OverlayActionAppearance.TEXT)
    )
    @Filterable(operation = FilterOperation.IN, relation = "department.id", inline = true)
    private List<Long> departmentIds;

    public List<BigDecimal> getMonthlyBudgetRange() { return monthlyBudgetRange; }
    public void setMonthlyBudgetRange(List<BigDecimal> monthlyBudgetRange) { this.monthlyBudgetRange = monthlyBudgetRange; }
    public List<LocalDate> getCompetencePeriod() { return competencePeriod; }
    public void setCompetencePeriod(List<LocalDate> competencePeriod) { this.competencePeriod = competencePeriod; }
    public List<Long> getDepartmentIds() { return departmentIds; }
    public void setDepartmentIds(List<Long> departmentIds) { this.departmentIds = departmentIds; }
}
```

**Principais chaves publicadas em `x-ui` para `monthlyBudgetRange` (recorte didático):**

```json
{
  "controlType": "inlineCurrencyRange",
  "currency": "BRL",
  "locale": "pt-BR",
  "decimalPlaces": 2,
  "inlinePanelTitle": "Faixa orçamentária",
  "inlinePanelIcon": "payments",
  "showAnchors": "auto",
  "operatorModes": ["between", "gte", "lte", "eq"],
  "defaultOperatorMode": "between",
  "sliderStep": 1000,
  "quickPresets": [
    { "id": "upto-10k", "label": "Até R$ 10 mil", "max": 10000, "mode": "lte" }
  ],
  "marks": [
    { "value": 50000, "label": "Meta", "tone": "info" }
  ],
  "semanticBands": [
    { "start": 75000, "end": 100000, "label": "Acima do teto", "tone": "warning" }
  ],
  "inlineOverlay": {
    "applyMode": "explicit"
  }
}
```

#### Armadilhas comuns de `@UiRange`

- **Controle escalar `SLIDER` não usa `@UiRange`:** os 11 controles aceitos em `RANGE_COMPATIBLE_CONTROLS` são `PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `RANGE_SLIDER`, `INLINE_RANGE`, `INLINE_RATING`, `INLINE_DISTANCE_RADIUS`, `INLINE_SCORE_PRIORITY`, `TIME_RANGE`, `INLINE_PERIOD_RANGE`, `INLINE_YEAR_RANGE` e `INLINE_MONTH_RANGE`. Declarar `@UiRange` em `SLIDER` escalar ou `INPUT` dispara `ERROR` (`uirange-control-type-incompatible`).
- **Sliders puramente contínuos não consomem operadores:** `RANGE_SLIDER` e `INLINE_RANGE` não suportam `operatorModes`, `defaultOperatorMode`, `showOperatorModes` nem `mode` explícito em `@UiRangePreset` — o `SemanticMetadataReviewer` acusa `ERROR` (`uirange-operator-modes-unsupported`).
- **Limites coerentes:** `min`, `max` e `value` nos presets, marcos (`@UiRangeMark`) e bandas (`@UiRangeBand`) precisam respeitar `numericMin`/`numericMax` e `@Min`/`@Max`/`@DecimalMin`/`@DecimalMax` (`uirange-bounds-invalid`). Além disso, em `@UiRangePreset`, `value` é mutuamente exclusivo com `min`/`max` e declarar um preset sem nenhum de `min`, `max` ou `value` lança `IllegalArgumentException`; em `@UiRangeBand`, `start` precisa ser estritamente menor que `end`.

---

### 4.4 `@UiDateRange` e `DateRangeShortcutProvider` SPI — Atalhos estáticos e dinâmicos

Para atalhos nativos de calendário (`DateRangeBuiltInShortcut`: `TODAY`, `YESTERDAY`, `THIS_WEEK`, `LAST_WEEK`, `THIS_MONTH`, `LAST_MONTH`, `THIS_YEAR`, `LAST_YEAR`), presets fechados (`@UiDateRangePreset`) e opções visuais de chips rápidos (`quickPresetsEnabled`, `quickPresetsMaxVisible`, `quickPresetsPosition`), declare `@UiDateRange` diretamente no campo — como no campo `competencePeriod` de `CostCenterFilterDTO`.

#### Por que atalhos móveis precisam de um SPI separado?

Suponha que o financeiro queira um atalho chamado **"Competência atual"** que calcule o primeiro e o último dia do mês vigente no fuso `America/Sao_Paulo` (ou siga o calendário fiscal próprio de cada tenant). Se você tentasse colocar `LocalDate.now()` no OpenAPI estático, o schema ficaria congelado na data em que o servidor subiu — ou vazaria o calendário de um tenant para outro via cache HTTP compartilhado.

Por isso o starter separa as responsabilidades: você implementa um bean `DateRangeShortcutProvider` e o `DateRangeShortcutSchemaEnricher` o executa **por requisição** dentro de `/schemas/filtered`:

```java
package com.example.finance.costcenter.schema;

import org.praxisplatform.uischema.annotation.DateRangePresetPlacement;
import org.praxisplatform.uischema.schema.DateRangeShortcutContext;
import org.praxisplatform.uischema.schema.DateRangeShortcutProvider;
import org.praxisplatform.uischema.schema.StaticDateRangePreset;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Component
public class FiscalQuarterShortcutProvider implements DateRangeShortcutProvider {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    @Override
    public List<StaticDateRangePreset> resolveShortcuts(DateRangeShortcutContext context) {
        if (!"cost-centers".equals(context.resourceKey()) || !"competencePeriod".equals(context.fieldName())) {
            return List.of();
        }
        LocalDate today = context.referenceDate(BUSINESS_ZONE);
        LocalDate monthStart = today.withDayOfMonth(1);
        return List.of(
            new StaticDateRangePreset(
                    "current-competence",
                    "Competência atual",
                    monthStart,
                    monthStart.withDayOfMonth(today.lengthOfMonth())
            )
                .withOrder(1)
                .withPlacement(DateRangePresetPlacement.BEFORE_BUILT_INS)
        );
    }
}
```

**Saída real em `x-ui.shortcuts` após o `DateRangeShortcutSchemaEnricher` (para uma requisição em 15/03/2026 — combinando o preset dinâmico `BEFORE_BUILT_INS`, os *built-ins* e o `@UiDateRangePreset` estático `fy-2026`):**

```json
{
  "shortcuts": [
    {
      "id": "current-competence",
      "label": "Competência atual",
      "startDate": "2026-03-01",
      "endDate": "2026-03-31",
      "order": 1
    },
    "thisMonth",
    "lastMonth",
    {
      "id": "fy-2026",
      "label": "Exercício 2026",
      "startDate": "2026-01-01",
      "endDate": "2026-12-31",
      "timeZone": "America/Sao_Paulo",
      "tone": "info"
    }
  ]
}
```

Repare nos detalhes operacionais que tornam esse SPI seguro em produção:

- **Fuso horário sem virada errada de dia:** `context.referenceDate(ZoneId)` projeta o instante do `Clock` do enricher para o fuso informado (evitando que 22h em São Paulo vire "amanhã" em UTC).
- **Ordenação e posicionamento:** `withOrder(Integer)` ordena os presets (menor aparece primeiro) e é serializado em `x-ui.shortcuts[].order`. Já `withPlacement(BEFORE_BUILT_INS | AFTER_BUILT_INS)` controla apenas no servidor onde o preset entra em relação aos atalhos do DTO — por isso não aparece no JSON final.
- **Substituição por `id` e proteção contra duplicidade:** se um preset dinâmico retornar o mesmo `id` de um `@UiDateRangePreset` estático do DTO, ele **substitui** o estático na posição original. Já retornar `null` ou IDs dinâmicos duplicados entre provedores para o mesmo campo lança `IllegalArgumentException`.
- **Cache HTTP e subobjetos aninhados:** o `DateRangeShortcutSchemaEnricher` também percorre subobjetos aninhados (como `properties.filter.properties` em `/stats/*`). Sempre que algum provedor contribui atalhos, `/schemas/filtered` incorpora o *fingerprint* SHA-256 em `ETag` e `X-Schema-Hash`, responde com `Cache-Control: max-age=0, must-revalidate, private` e inclui cabeçalhos contextuais em `Vary` (`Accept-Encoding`, `Accept-Language`, `X-Tenant`, `X-Tenant-ID`, `X-Tenant-Realm`, `X-Organization-ID`).
- **Armadilha em controles não inline:** evite configurar `quickPresetsEnabled`, `quickPresetsPosition` ou opções de `inlineOverlay` dentro de `@UiDateRange` em `DATE_RANGE` ou `DATE_TIME_RANGE` (não inline), pois dispara `WARNING` (`uidaterange-inline-options-on-non-inline-control`).

---

### 4.5 `@UiInlineOverlay` — Overlays para qualquer controle `INLINE_*`

**Por que existe?** Qualquer filtro inline que abre um popover (`INLINE_ENTITY_LOOKUP`, `INLINE_CURRENCY_RANGE`, `INLINE_MULTISELECT`, `INLINE_DATE_RANGE`, `INLINE_NUMBER`, entre outros) precisa decidir **quando** o valor escolhido aplica o filtro (`applyMode`) e **como** rotular ou estilizar os botões de rodapé (`applyAction`, `cancelAction`, `clearAction`).

> **Nota sobre o nome `DateRangeOverlayApplyMode`:** a enum nasceu originalmente nos filtros de intervalo de datas e preservou o nome por compatibilidade, mas é o tipo oficial usado por `@UiInlineOverlay` em **qualquer** controle `INLINE_*` (como `INLINE_ENTITY_LOOKUP` ou `INLINE_CURRENCY_RANGE`).

| Valor de `DateRangeOverlayApplyMode` | Valor *wire* | Quando escolher |
|---|---|---|
| `AUTO` | `"auto"` | Deixa o componente escolher o comportamento padrão do controle |
| `IMMEDIATE` | `"immediate"` | Aplica o filtro imediatamente assim que o usuário escolhe um valor/atalho |
| `ON_DONE` | `"onDone"` | Aplica ao concluir ou fechar o popover, sem exigir um botão de confirmação separado |
| `EXPLICIT` | `"explicit"` | Exige acionamento explícito da ação de aplicar (ideal para faixas com múltiplos ajustes) |
| `CONFIRM` | `"confirm"` | Exige confirmação dedicada com barra de ações explícita (ideal para seleções múltiplas em lookup) |

No campo `departmentIds` de `CostCenterFilterDTO`, `@UiInlineOverlay` personaliza o modo de confirmação e os botões de ação, gerando exatamente este bloco em `x-ui`:

```json
{
  "inlineOverlay": {
    "applyMode": "confirm",
    "actions": {
      "apply": {
        "label": "Aplicar filtro",
        "icon": "done",
        "colorRole": "primary"
      },
      "clear": {
        "label": "Limpar",
        "icon": "clear_all",
        "appearance": "text"
      }
    }
  }
}
```

#### Pontos de atenção de `@UiInlineOverlay`

- **Só em controles inline:** declarar `@UiInlineOverlay` em controle que não começa com `INLINE_` (como `INPUT` ou `DATE_RANGE`) acusa `ERROR` (`uiinlineoverlay-incompatible-control`).
- **Convivência com `@UiDateRange`:** os atributos `overlayApplyMode`, `applyAction`, `cancelAction` e `clearAction` em `@UiDateRange` continuam funcionando por compatibilidade, mas prefira `@UiInlineOverlay` como superfície ortogonal única. Se ambos coexistirem no mesmo campo, o `CustomOpenApiResolver` aplica `@UiInlineOverlay` **depois** de `@UiDateRange` com merge atributo a atributo (prevalecendo `@UiInlineOverlay` em caso de sobreposição).

---

### 4.6 `@UiWhen`, `@UiWhens` e `@UiCondition` — Regras condicionais tipadas

**Por que existe?** Formulários corporativos quase sempre têm campos que aparecem, ficam obrigatórios ou passam a somente leitura conforme o preenchimento de outros campos. Escrever essas regras em strings JSON Logic dificulta a revisão de código, quebra silenciosamente em refatorações e não dá nenhum retorno da IDE.

Com `@UiWhen`, você declara os três efeitos — visibilidade (`UiConditionEffect.DISPLAY`), obrigatoriedade (`UiConditionEffect.REQUIRED`) e estado somente leitura (`UiConditionEffect.READ_ONLY`) — em Java tipado. O `CustomOpenApiResolver` compila tudo para exatamente o mesmo contrato JSON Logic na raiz de `x-ui` (`conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly`).

O `ContractProposalDTO` abaixo demonstra os quatro usos mais frequentes: forma curta *inline*, múltiplos efeitos compartilhando a mesma condição, forma composta com `ConditionMatch.ANY` e `@UiWhen` repetível no mesmo campo:

```java
package com.example.finance.contract.dto;

import com.example.finance.ui.BrlCurrency;
import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.ConditionMatch;
import org.praxisplatform.uischema.annotation.ConditionOperator;
import org.praxisplatform.uischema.annotation.UiCondition;
import org.praxisplatform.uischema.annotation.UiConditionEffect;
import org.praxisplatform.uischema.annotation.UiWhen;
import org.praxisplatform.uischema.extension.annotation.UISchema;

import java.math.BigDecimal;

@Schema(description = "Proposta contratual com regras condicionais declarativas.")
public class ContractProposalDTO {

    @Schema(description = "Natureza jurídica do contratado (INDIVIDUAL ou LEGAL_ENTITY).")
    @UISchema(label = "Tipo de pessoa", order = 10)
    private String personType;

    @Schema(description = "Situação atual no fluxo de aprovação da proposta.")
    @UISchema(label = "Status", order = 20)
    private String status;

    @Schema(description = "Indica se a proposta está travada para conferência de auditoria.")
    @UISchema(label = "Travada por auditoria", order = 30)
    private Boolean lockedByAudit;

    @Schema(description = "Categoria contratual (SERVICE, CONSULTING ou SUPPLY).")
    @UISchema(label = "Categoria", order = 40)
    private String contractCategory;

    @Schema(description = "Registro fiscal da pessoa jurídica exigido quando o contratado é empresa.")
    @UiWhen(
        effects = {UiConditionEffect.DISPLAY, UiConditionEffect.REQUIRED},
        field = "personType",
        values = "LEGAL_ENTITY"
    )
    @UISchema(label = "CNPJ", controlType = FieldControlType.CPF_CNPJ_INPUT, group = "documentos", order = 50)
    private String taxRegistration;

    @Schema(description = "Valor máximo aprovado para contratos de serviço ou consultoria.")
    @BrlCurrency
    @UiWhen(
        effects = UiConditionEffect.READ_ONLY,
        match = ConditionMatch.ANY,
        conditions = {
            @UiCondition(field = "status", operator = ConditionOperator.IN, values = {"APPROVED", "CLOSED"}),
            @UiCondition(field = "lockedByAudit", bool = true)
        }
    )
    @UiWhen(
        effects = UiConditionEffect.DISPLAY,
        field = "contractCategory",
        values = {"SERVICE", "CONSULTING"}
    )
    @UISchema(label = "Valor teto aprovado", controlType = FieldControlType.CURRENCY_INPUT, order = 60)
    private BigDecimal approvedCeiling;

    public String getPersonType() { return personType; }
    public void setPersonType(String personType) { this.personType = personType; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Boolean getLockedByAudit() { return lockedByAudit; }
    public void setLockedByAudit(Boolean lockedByAudit) { this.lockedByAudit = lockedByAudit; }
    public String getContractCategory() { return contractCategory; }
    public void setContractCategory(String contractCategory) { this.contractCategory = contractCategory; }
    public String getTaxRegistration() { return taxRegistration; }
    public void setTaxRegistration(String taxRegistration) { this.taxRegistration = taxRegistration; }
    public BigDecimal getApprovedCeiling() { return approvedCeiling; }
    public void setApprovedCeiling(BigDecimal approvedCeiling) { this.approvedCeiling = approvedCeiling; }
}
```

**Principais chaves publicadas em `x-ui` para `taxRegistration` (recorte didático — a saída de `approvedCeiling` está na [seção 3](#3-antes-e-depois-o-mesmo-campo-sob-os-dois-modelos)):**

```json
{
  "name": "taxRegistration",
  "label": "CNPJ",
  "type": "text",
  "controlType": "cpfCnpjInput",
  "group": "documentos",
  "conditionalDisplay": {
    "===": [{ "var": "personType" }, "LEGAL_ENTITY"]
  },
  "conditionalRequired": {
    "===": [{ "var": "personType" }, "LEGAL_ENTITY"]
  }
}
```

#### Como ler e escrever cada recurso de `@UiWhen`

- **Inferência de `ConditionOperator.AUTO`:**
  - `1` literal em `values`/`number`/`decimal`/`bool` ou `valueField = "..."` → operador `===`;
  - `2+` literais em `values`/`number`/`decimal` → operador `in` (não use `2+` literais em `bool` nem `IN`/`NOT_IN` sobre campos booleanos ou coleções, pois dispara `uiwhen-operator-type-incompatible`);
  - operadores unários (`TRUTHY`, `FALSY`, `IS_NULL`, `IS_NOT_NULL`, `IS_BLANK`, `IS_NOT_BLANK`) não recebem literais nem `valueField`.
- **Slots tipados sem ambiguidade:** escolha exatamente um slot por cláusula — `values` (`String[]`, enums e datas/instantes ISO-8601), `number` (`long[]`), `decimal` (`double[]`, normalizados sem notação científica), `bool` (`boolean[]`) ou `valueField` (para comparação campo a campo, como `discountAmount > maxDiscountAmount`). Use `negate = true` para envolver a cláusula ou o grupo inteiro em `{"!": [...]}`.
- **Catálogo completo de `ConditionOperator`:** `AUTO`, `EQUALS`, `NOT_EQUALS`, `IN`, `NOT_IN`, `TRUTHY`, `FALSY`, `IS_NULL`, `IS_NOT_NULL`, `IS_BLANK`, `IS_NOT_BLANK`, `GREATER_THAN`, `GREATER_THAN_OR_EQUALS`, `LESS_THAN`, `LESS_THAN_OR_EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `STARTS_WITH`, `ENDS_WITH`.
- **Compatibilidade por tipo:**
  - em campos de coleção/array, use `CONTAINS`/`NOT_CONTAINS` ou `IS_BLANK`/`IS_NOT_BLANK` (evite `EQUALS`/`NOT_EQUALS` com literais escalares ou `IN`/`NOT_IN`);
  - comparações ordenadas (`>`, `>=`, `<`, `<=`) em `OffsetDateTime`/`ZonedDateTime` emitem `WARNING` (`uiwhen-temporal-offset-comparison`) por usarem comparação lexicográfica ISO (se puderem ocorrer fusos mistos, use JSON Logic bruto `{"date": ...}`).
- **Repetibilidade (`@Repeatable(UiWhens.class)`) e atenção ao `READ_ONLY`:** múltiplos `@UiWhen` sobre o mesmo efeito são compostos via `and`, com achatamento de `and` aninhados e deduplicação de cláusulas idênticas. Por isso, empilhar dois `@UiWhen(effects = READ_ONLY)` exige que **ambas** as condições sejam verdadeiras ao mesmo tempo — o revisor emite `WARNING` (`uiwhen-stacked-readonly-implicit-and`) para lembrar de usar `match = ConditionMatch.ANY` quando a intenção for *"trava se A **ou** B"*.
- **Coerência com o resto do DTO:**
  - `REQUIRED`/`READ_ONLY` em `FilterDTO` emite `WARNING` (`uiwhen-effect-unusual-on-filter-dto`), pois filtros normalmente só variam visibilidade (`DISPLAY`);
  - combinar `@UiWhen` com restrições incondicionais (`@NotNull`/`@NotBlank`/`@NotEmpty`, `@UISchema(required = true / readOnly = true / hidden = true / formHidden = true)`) emite `WARNING` de redundância ou conflito (`uiwhen-required-redundant-with-unconditional`, `uiwhen-readonly-redundant-with-unconditional`, `uiwhen-display-conflicts-with-unconditional-hidden`).

---

## 5. Referência: precedência, conflitos e mapa de pacotes

Esta seção serve para consulta rápida quando você estiver configurando estereótipos, investigando conflitos ou conferindo imports.

### Resumo das 6 anotações e seus alvos

| Anotação | Alvo principal | Contrato publicado em `x-ui` |
|---|---|---|
| `@UiFormat` | Campos monetários, decimais, numéricos escalares/faixa e temporais | `currency`, `locale`, `currencyPosition`, `showCurrencySymbol`, `decimalPlaces`, `allowNegative`, `displayFormat` (+ promoção automática de `valuePresentation`) |
| `@UiRange` | `PRICE_RANGE`, `INLINE_CURRENCY_RANGE`, `RANGE_SLIDER`, `INLINE_RANGE`, `INLINE_RATING`, `INLINE_DISTANCE_RADIUS`, `INLINE_SCORE_PRIORITY`, `TIME_RANGE`, `INLINE_PERIOD_RANGE`, `INLINE_YEAR_RANGE`, `INLINE_MONTH_RANGE` | `quickPresets`, `quickPresetsAuto`, `operatorModes`, `defaultOperatorMode`, `marks`, `semanticBands`, `inlinePanelTitle`, `sliderStep`, `minDistance`, etc. |
| `@UiPresentation` | Colunas/campos de exibição (badges, chips, booleanos, ícones, afixos, interações) | `presentation.*` (com merge não destrutivo sobre `@MicroVisualization` e atributos de `@UISchema`) |
| `@UiDateRange` | `DATE_RANGE`, `DATE_TIME_RANGE`, `INLINE_DATE_RANGE`, `INLINE_PERIOD_RANGE`, `INLINE_YEAR_RANGE`, `INLINE_MONTH_RANGE` | `shortcuts` (built-ins + estáticos `@UiDateRangePreset`) e `inlineQuickPresets` |
| `@UiInlineOverlay` | Qualquer controle `INLINE_*` (`INLINE_CURRENCY_RANGE`, `INLINE_ENTITY_LOOKUP`, `INLINE_MULTISELECT`, `INLINE_DATE_RANGE`, ...) | `inlineOverlay` (`applyMode`, `actions.apply`, `actions.cancel`, `actions.clear`) |
| `@UiWhen` / `@UiCondition` (`@Repeatable(UiWhens.class)`) | Campos de formulário, DTOs e estereótipos que governam visibilidade, obrigatoriedade ou somente leitura | `conditionalDisplay`, `conditionalRequired`, `conditionalReadOnly` (em JSON Logic canônico na raiz de `x-ui`) |

### Ordem de precedência e comportamento de conflitos

1. **Estereótipos mais profundos / meta-anotações** (ex.: `@BrlCurrency` ou `@OnlyForLegalEntity`).
2. **Anotação tipada declarada diretamente no campo/getter/componente de `record`:**
   - nas anotações de valor único (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), faz **merge por atributo**, sobrescrevendo apenas os atributos explicitamente informados;
   - em **`@UiWhen` (`@Repeatable`)**, declarações em efeitos ortogonais coexistem livremente e declarações que compartilham o mesmo `UiConditionEffect` são compostas deterministicamente via `and` (com achatamento e deduplicação, do estereótipo mais profundo para a declaração direta).
3. **`@UISchema(extraProperties = ...)` e atributos legados `conditionalDisplay`/`conditionalRequired`/`conditionalReadOnly`:**
   - em **`@UiWhen`**, declarar o mesmo `UiConditionEffect` em `@UiWhen` e em `@UISchema(conditional*)` ou `extraProperties` (`conditionalDisplay`, `conditionalRequired`, `validation.conditionalRequired`, `conditionalReadOnly`) falha ***fail-closed*** (`IllegalArgumentException`) no `CustomOpenApiResolver` **e** gera `ERROR` no `SemanticMetadataReviewer` (`uiwhen-legacy-conflict` / `uiwhen-extra-property-conflict`). Efeitos ortogonais no mesmo campo continuam permitidos;
   - nas demais anotações (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), o `CustomOpenApiResolver` aplica `extraProperties` na etapa final (fazendo merge nos submapas `presentation`, `inlineQuickPresets` e `inlineOverlay`), enquanto o **`SemanticMetadataReviewer`** bloqueia qualquer duplicidade com `ERROR` (`uiformat-extra-property-conflict`, `uirange-extra-property-conflict`, `uipresentation-extra-property-conflict`, `uidaterange-extra-property-conflict`, `uiinlineoverlay-extra-property-conflict`);
   - erros estruturais da própria anotação (como `decimalPlaces < -1`, `sliderStep <= 0`, `minDistance > maxDistance`, `showOperatorModes = FALSE` com `operatorModes`, `showMarks = FALSE` com `marks`, `@UiPresentation` incompatível com `@MicroVisualization`, datas/fusos inválidos ou `id` duplicado em `@UiDateRangePreset`, `quickPresetsMaxVisible < 1`) lançam `IllegalArgumentException` diretamente no `CustomOpenApiResolver`.

### Mapa rápido de pacotes Java (evite erros de import)

| Pacote | Tipos principais |
|---|---|
| `org.praxisplatform.uischema` | `FieldControlType`, `FieldDataType`, `NumericFormat` |
| `org.praxisplatform.uischema.extension.annotation` | `@UISchema`, `UISchemaPreset` |
| `org.praxisplatform.uischema.annotation` | `@UiFormat`, `@UiRange`, `@UiRangePreset`, `@UiRangeMark`, `@UiRangeBand`, `@UiPresentation`, `@UiDateRange`, `@UiDateRangePreset`, `@UiInlineOverlay`, `@UiOverlayAction`, `@UiWhen`, `@UiWhens`, `@UiCondition`, `@SemanticDimension`, `@ResourceHierarchy`, `@ResourceTimelineLanes`, `@VerifiedAnalyticalRecipe`, `@AnalyticalRecipeKpiHint`, `@AnalyticalRecipeKpiThreshold`, `UiConditionEffect`, `ConditionOperator`, `ConditionMatch`, `CurrencyPosition`, `RangeOperatorMode`, `RangeSemanticTone`, `PresentationPresenter`, `PresentationAppearance`, `PresentationTone`, `DateRangeBuiltInShortcut`, `DateRangePresetsPosition`, `DateRangePresetPlacement`, `DateRangeOverlayApplyMode`, `OverlayActionColorRole`, `OverlayActionAppearance`, `UiBoolean`, `UiAutoBoolean` |
| `org.praxisplatform.uischema.schema` | `DateRangeShortcutProvider`, `DateRangeShortcutContext`, `StaticDateRangePreset` |

### Anotações tipadas de páginas compostas e visualizações especializadas

| Anotação | Alvo | Contrato publicado em `x-ui` | Uso principal |
|---|---|---|---|
| `@SemanticDimension("workforce.unit_code")` | Campo / getter / componente de `record` / estereótipo (`ANNOTATION_TYPE`) | `x-ui.semanticDimensionKey` (`^[a-z][a-z0-9._:-]*$`) | Liga filtros globais de dashboards declarativos a campos equivalentes em recursos diferentes, de forma ortogonal a `@ContextScopeBinding` (`ScopeDimension`). |
| `@ResourceHierarchy(...)` | Classe `ResponseDTO` (`TYPE`) | `x-ui.hierarchy` (`parentField`, `parentLabelField`, `hierarchyPathField`, `levelField`, `childrenCountField`, `leafIndicatorField`, `effectiveFromField`, `effectiveToField`, `extinctField`, `referenceDateFilterField`, `subtreeFilterField`, `includeSubtreeFilterField`, `hierarchyKindFilterField`, `auxiliaryParentFields`) | Descreve contratos auto-referenciados pai-filho para `<praxis-organogram>` e agregações `/stats/hierarchy`. |
| `@ResourceTimelineLanes(...)` | Classe `ResponseDTO` (`TYPE`) | `x-ui.timelineLanes` (`laneKeyField`, `laneLabelField`, `groupField`, `titleField`, `startDateField`, `endDateField`, `kindField`, `statusField`, `toneField`, `openEndedPolicy`, `mutuallyExclusiveGroupField`, ...) | Publica contratos neutros de raias temporais paralelas (Gantt / escalas) com paridade 1:1 com `PraxisSchemaTimelineLanesMetadata` (`<praxis-timeline-lanes>`). |
| `@VerifiedAnalyticalRecipe(preferredChartType = ..., kpiHint = @AnalyticalRecipeKpiHint(...))` | Controller / método (`TYPE`, `METHOD`) | `x-ui.analytics.verifiedRecipes[]` (`preferredChartType`, `kpiHint` com `polarity`, `unitSingular`, `unitPlural`, `suggestedDerivationKind`, `suggestedVisualizationKind`, `referenceTarget`, `suggestedThresholds[]` via `@AnalyticalRecipeKpiThreshold(min, max, value, tone, label, operator)`) | Informa ao `@praxisui/charts`, KPI cards e agentes de IA a visualização preferencial (`donut`, `sunburst`, `treemap`, `sankey`, `chord`, etc.) e limiares semânticos governados no backend. |

---

## 6. Quando usar vs. quando não usar

| Necessidade | Mecanismo canônico | Por quê |
|---|---|---|
| Formatação, faixas, apresentação visual, atalhos estáticos de data, overlays inline ou condicionais simples/compostas no DTO Java | **Anotações tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@UiWhen`)** | Segurança de compilação, estereótipos reutilizáveis e auditoria estática completa. |
| Atalhos de data que dependem de "hoje", do fuso horário civil ou do tenant | **`DateRangeShortcutProvider` SPI** | Enriquecido por requisição em `/schemas/filtered`, sem congelar data no OpenAPI estático e com cache `private`. |
| JSON Logic avançado (`yearsSince`, aritmética, `if`, árvores mistas `and`/`or`) | **`@UISchema(conditional*)`** como *escape hatch* | Mantém expressividade total para casos que vão além de cláusulas planas. |
| Campos derivados ou preenchimento automático via serviço externo (ex.: CEP → endereço, total calculado) | **`@ReactiveDetermination`** ([Guia 08](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)) | `@UiWhen` só controla `DISPLAY`, `REQUIRED` e `READ_ONLY`; não calcula nem atribui valores. |
| Regras de UX customizadas por tenant em runtime sem deploy Java | **`@praxisui/visual-builder` + `praxis-config-starter`** | Permite sobrepor comportamento visual por cliente/ambiente sem recompilar o backend. |
| Invariantes de negócio autoritativas, validações *cross-record* e bloqueios de transição | **`praxis-rules-engine`** (e `conditionalValidation[]` quando *config-driven*) | Garante aplicação (*enforcement*) determinística no servidor independentemente da interface usada. |

---

## 7. Lista de verificação para revisão

Use esta lista ao revisar um PR que adicione ou altere metadados visuais e condicionais. Um único "não" indica ponto de ajuste antes do merge:

1. Todo formato monetário/decimal/temporal, faixa, apresentação, atalho de data, overlay inline e condicional simples usa anotação tipada em vez de `extraProperties` ou JSON em string?
2. Padrões repetidos entre vários campos (como moeda `BRL`/`pt-BR` ou pré-condições de pessoa jurídica) foram extraídos para estereótipos reutilizáveis no host?
3. Atalhos de data dependentes da data corrente, fuso horário ou tenant foram implementados em `DateRangeShortcutProvider` (usando `context.referenceDate(ZoneId)`) em vez de ficarem fixos no DTO?
4. Nenhum campo declara o mesmo atributo ou `UiConditionEffect` simultaneamente em anotação tipada e em `@UISchema(extraProperties / conditional*)`?
5. Todo `@UiRange` está aplicado apenas a controles de faixa compatíveis (nunca em `SLIDER` escalar ou `INPUT`) e sem `operatorModes` em `RANGE_SLIDER`/`INLINE_RANGE`?
6. Todo `@UiInlineOverlay` está aplicado apenas a controles `INLINE_*`?
7. Em `@UiWhen`, regras disjuntivas de `READ_ONLY` ("trava se A ou B") usam `match = ConditionMatch.ANY` em vez de empilhar dois `@UiWhen(READ_ONLY)` (que compõem via `and`)?
8. As referências de `field` e `valueField` em `@UiWhen` usam os nomes *wire* reais do DTO (respeitando `@JsonProperty`) e não contêm prefixo legado `"form."`?
9. Toda regra de integridade que não pode ser burlada por chamada direta à API está protegida no backend / `praxis-rules-engine`, e não apenas em `@UiWhen`?
10. O `SemanticMetadataReviewer` roda na suíte de testes do DTO sem `ERROR` (e sem `WARNING` ignorado sem justificativa)?

### O que já é conferido automaticamente vs. o que depende de revisão humana

| Camada automática | O que bloqueia ou alerta sozinha |
|---|---|
| **`CustomOpenApiResolver`** | Erros estruturais (`decimalPlaces < -1`, `sliderStep <= 0`, `minDistance > maxDistance`, `showOperatorModes = FALSE` + `operatorModes`, `showMarks = FALSE` + `marks`, `@UiPresentation` incompatível com `@MicroVisualization`, datas/fusos inválidos ou `id` duplicado em `@UiDateRangePreset`, `quickPresetsMaxVisible < 1`) e conflitos *fail-closed* de `@UiWhen` com `@UISchema(conditional*)` ou `extraProperties` (`validation.conditionalRequired` inclusive). |
| **`SemanticMetadataReviewer` / `UiWhenStaticReviewer`** | Conflitos com `extraProperties` (`*-extra-property-conflict`), sugestões de migração (`*-prefer-typed-annotation`), controle incompatível (`uiformat-currency-on-non-numeric-control`, `uirange-control-type-incompatible`, `uirange-operator-modes-unsupported`, `uiinlineoverlay-incompatible-control`, `uidaterange-inline-options-on-non-inline-control`), ícones inválidos/redundantes (`uipresentation-icon-invalid`, `presentation-icon-affix-redundant`), caminhos desconhecidos ou renomeados por `@JsonProperty` (`uiwhen-field-unknown`), autorreferência (`uiwhen-self-reference`), ciclos (`uiwhen-dependency-cycle`), tipos/enums/opções inválidos (`uiwhen-value-type-incompatible`, `uiwhen-enum-value-unknown`, `uiwhen-option-value-unknown`), `OffsetDateTime`/`ZonedDateTime` ordenado (`uiwhen-temporal-offset-comparison`), `FilterDTO` com `REQUIRED`/`READ_ONLY` (`uiwhen-effect-unusual-on-filter-dto`), redundâncias incondicionais e prefixo legado `"form."` (`uischema-conditional-legacy-form-prefix`). |
| **`PraxisExpressionStaticValidator`** | No startup da aplicação, valida as árvores JSON Logic compiladas em `x-ui.conditional*` e `validation.conditionalRequired` contra as propriedades do schema OpenAPI publicado. |

**Continua dependendo de revisão humana:** escolher se o `applyMode` do popover combina com a ergonomia da tela, decidir quando criar um estereótipo de domínio, avaliar se uma restrição de negócio pertence ao `praxis-rules-engine` (e não só a `@UiWhen`) e verificar se os rótulos dos atalhos fazem sentido para o usuário final.

---

## 8. Glossário

| Termo | Significado neste guia |
|---|---|
| **`x-ui`** | Extensão OpenAPI publicada pelo `praxis-metadata-starter` em cada campo para descrever apresentação, controles, atalhos e regras de UI |
| **Estereótipo (meta-anotação)** | Anotação customizada do projeto host (como `@BrlCurrency`) anotada com uma ou mais anotações tipadas Praxis para reutilização consistente |
| ***Escape hatch*** | Saída controlada (`extraProperties` ou `conditional*`) para expressões ou chaves avançadas que não cabem nas anotações tipadas |
| ***Fail-closed*** | Comportamento de interromper com exceção (`IllegalArgumentException`) diante de contrato ambíguo ou inválido, em vez de publicar metadado silenciosamente quebrado |
| **JSON Logic** | Formato JSON declarativo e determinístico usado pela plataforma para representar condições (`===`, `in`, `and`, `or`, `!`, etc.) avaliáveis tanto no backend quanto no Angular |
| **Nome *wire*** | Nome efetivo da propriedade no JSON serializado (respeitando `@JsonProperty`, componentes de `record` e herança), usado em `field` e `valueField` de `@UiWhen` |
| **Overlay inline** | Popover aberto por controles `INLINE_*` em barras de filtro para editar e confirmar critérios sem sair da listagem |
| **SPI (*Service Provider Interface*)** | Interface de extensão do starter (como `DateRangeShortcutProvider`) que o host implementa como bean Spring para injetar lógica própria por requisição |
| ***Fingerprint* / `ETag`** | Resumo criptográfico (SHA-256) do schema projetado e dos atalhos dinâmicos injetados, usado para cache condicional seguro em `/schemas/filtered` |

---

## Relação com os demais guias e especificações

### Documentação Interna da Praxis Platform

- [Conceito: UI Schema (`x-ui`)](../concepts/ui-schema.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)
- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Semantic Metadata Authoring](SEMANTIC-METADATA-AUTHORING.md)
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Guia 08 — Determinações Reativas e Fórmulas](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- [RFC — Typed Field-Level `x-ui` Annotations](../technical/TYPED-XUI-FIELD-METADATA-ANNOTATIONS-RFC.md)
- [RFC — Typed Conditional UI Annotations (`@UiWhen` / `@UiCondition`)](../technical/TYPED-XUI-CONDITIONAL-ANNOTATIONS-RFC.md)
- [JSON Schema oficial `x-ui-field.schema.json`](../spec/x-ui-field.schema.json)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos, Schemas e Expressões:** [OpenAPI Specification 3.0 (`Specification Extensions`)](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [JSON Logic](https://jsonlogic.com/)
- **Formatação Internacional e Cache HTTP:** [ISO 4217 (Códigos de Moeda)](https://www.iso.org/iso-4217-currency-codes.html) · [ISO 8601 (Datas e Intervalos)](https://www.iso.org/iso-8601-date-and-time-format.html) · [IETF BCP 47 / RFC 5646 (Tags de Locale)](https://datatracker.ietf.org/doc/html/rfc5646) · [RFC 9110 — HTTP Semantics (`ETag`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching (`Vary`, `Cache-Control`)](https://datatracker.ietf.org/doc/html/rfc9111)

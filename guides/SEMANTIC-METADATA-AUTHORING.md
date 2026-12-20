# Autoria de Metadados Semânticos (*Semantic Metadata Authoring*)

Este guia ensina como acelerar a autoria de metadados em DTOs — usando presets de apresentação (`UISchemaPreset`), presets de governança (`DomainGovernancePreset`), linhagem semântica (`@DomainLineage`), opções tipadas (`PraxisUiOptionEnum`), microvisualizações (`@MicroVisualization`) e o trio de revisão estática (`SemanticMetadataReviewer`, `PraxisExpressionStaticValidator` e `XUiFieldSchemaRegistry`) — **sem transformar a IA em geradora de texto de domínio plausível** nem enfraquecer regras LGPD.

O foco aqui é **como combinar apresentações, governança, linhagem e revisão automatizada em DTOs corporativos**. Para assuntos vizinhos, consulte os guias irmãos:

- [Guia 06 — Redação Semântica de Anotações para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) — como redigir `@Schema(description = ...)` e `@UISchema` com semântica real de negócio;
- [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md) — `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@UiWhen` e meta-anotações compostas;
- [Ontologia do Catálogo de Domínio (`/schemas/domain`)](DOMAIN-CATALOG-ONTOLOGY.md) — como `x-domain-governance` e `@DomainLineage` alimentam o catálogo semântico;
- [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md) — `@ResourceIdentity`, `@QuickViewField`, `@TableView` e projeções executivas;
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md) — `EntityLookupDescriptor` e `OptionSourceDescriptor`.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender por que scripts de preenchimento automático e DTOs repetitivos quebram a governança | [1. O problema: DTOs repetitivos, governança inconsistente e IA inventando significado](#1-o-problema-dtos-repetitivos-governança-inconsistente-e-ia-inventando-significado) |
| Guardar os princípios antes de anotar seus DTOs | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste entre um DTO sem governança e um DTO corporativo validado em tempo real | [3. Antes e depois: DTO improvisado vs. autoria semântica validada](#3-antes-e-depois-dto-improvisado-vs-autoria-semântica-validada) |
| Consultar fronteiras, os 18 `UISchemaPreset`, os 10 `DomainGovernancePreset` e anotações zero-duplicação | [4. Guia prático: fronteiras, presets e anotações zero-duplicação](#4-guia-prático-fronteiras-presets-e-anotações-zero-duplicação) |
| Configurar `@MicroVisualization` com precedência, `fallbackText` obrigatório e escala comparativa | [5. `@MicroVisualization`: precedência efetiva, fallback obrigatório e escala comparativa](#5-microvisualization-precedência-efetiva-fallback-obrigatório-e-escala-comparativa) |
| Rodar `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator` e `XUiFieldSchemaRegistry` em testes | [6. Validação automatizada: o trio de gates estáticos](#6-validação-automatizada-o-trio-de-gates-estáticos) |
| Escolher entre preset, anotação tipada, meta-anotação composta, `extraProperties` e `@DomainLineage` | [7. Quando usar vs. quando não usar](#7-quando-usar-vs-quando-não-usar) |
| Revisar um PR de DTOs antes do merge | [8. Lista de verificação para revisão](#8-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#9-glossário).

---

## 1. O problema: DTOs repetitivos, governança inconsistente e IA inventando significado

Imagine um time construindo 15 recursos de RH e orçamento em Spring Boot: unidades orçamentárias, colaboradores, contratos, afastamentos e metas de SLA. Cada `ResponseDTO` tem códigos únicos, CPF do responsável, status com cor e ícone, ano de exercício, competência mensal e uma barra de meta percentual.

Sem presets canônicos nem gates estáticos de revisão, quatro problemas se instalam rapidamente no projeto:

1. **Repetição manual e deriva visual:** cada desenvolvedor repete à mão `controlType`, `icon`, `numericFormat`, `complianceTags`, `exportable` e `aiUsage` em dezenas de campos — e dois campos de CPF em recursos diferentes acabam com máscaras e políticas LGPD divergentes.
2. **Descrições geradas em lote que não dizem nada:** para "acelerar" a documentação, alguém escreve um script ou pede para uma IA preencher `@Schema(description = ...)` a partir do nome da propriedade (`code` → `"Código do registro"`). A UI e os agentes de IA ficam cegos quanto a regras de unicidade, integrações e impacto de negócio.
3. **Enfraquecimento silencioso de governança LGPD:** a entidade JPA marca `responsibleCpf` como confidencial e não exportável, mas o DTO projeta o campo sem `@DomainGovernance` (ou como `PUBLIC`), vazando dado pessoal em `/export`, analytics ou prompts de IA.
4. **Expressões e chaves `x-ui` quebradas só descobertas em produção:** um erro de digitação em `valueExpr = "row.percentualAtendmento"` ou uma chave inventada em `extraProperties` passa pela compilação Java e só falha quando o Angular tenta renderizar a tabela.

### O que muda com a autoria semântica do `praxis-metadata-starter`

O starter separa o que é **padrão reutilizável** do que exige **decisão humana de domínio**:

- **Presets (`UISchemaPreset` e `DomainGovernancePreset`) e meta-anotações compostas** eliminam o boilerplate visual e de LGPD, mantendo 100% da semântica publicada em `x-ui` e `x-domain-governance`.
- **`@DomainLineage`** vincula o campo do DTO à propriedade autoritativa da entidade, bloqueando automaticamente qualquer tentativa de enfraquecer a classificação da origem (`lineage-governance-weakened`).
- **`PraxisUiOptionEnum`** unifica `value`, `label`, `icon`, `tone` e elegibilidade de lookup em um único enum Java.
- **O trio de gates estáticos** (`SemanticMetadataReviewer`, `PraxisExpressionStaticValidator` e `XUiFieldSchemaRegistry`) audita qualidade editorial (alinhada à **Linguagem Ubíqua / DDD** — [Martin Fowler](https://martinfowler.com/bliki/UbiquitousLanguage.html)), governança LGPD/LAI e proteção contra exposição indevida de propriedades ([OWASP API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)), expressões ([JSON Logic](https://jsonlogic.com/)) e aderência ao **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)** / **[JSON Schema](https://json-schema.org/)** no build — **sem nunca inventar texto de negócio**, alimentando o runtime Angular e agentes **[MCP](https://modelcontextprotocol.io/)**.

### De onde os metadados saem e como são validados

```mermaid
flowchart LR
    SRC["Entidade JPA (@DomainGovernance) + DTO (@Schema, @UISchema, @DomainGovernance, @DomainLineage, @MicroVisualization)"] --> RES["CustomOpenApiResolver"]
    RES --> PUB["x-ui + x-domain-governance (/schemas/filtered e /schemas/domain)"]
    SRC --> GATES["Trio de Gates Estáticos (JUnit / Build)"]
    GATES --> G1["SemanticMetadataReviewer (editorial, LGPD, linhagem, P50, @UiWhen)"]
    GATES --> G2["PraxisExpressionStaticValidator (*Expr, @CalculationTrail, JSON Logic)"]
    GATES --> G3["XUiFieldSchemaRegistry (x-ui-field.schema.json)"]
    PUB --> CONS["Runtime Angular (@praxisui/*), Cockpit e Assistentes de IA (MCP)"]
```

Por isso a regra central deste guia é:

> **Presets e revisão automatizada eliminam repetição e pegam desvios estruturais — mas o significado de domínio em `@Schema(description = ...)` e a classificação de governança sempre pertencem à autoria humana.**

---

## 2. As quatro regras essenciais

Antes de anotar um DTO, guarde estes quatro princípios:

### Regra 1: respeite a fronteira entre as cinco anotações canônicas

`@Schema` explica o **negócio**; `@UISchema` (e as annotations tipadas `@Ui*`) define **apresentação e controle**; `@DomainGovernance` declara **classificação, exportação e uso por IA**; `@DomainLineage` rastreia **origem semântica**; e `LegalTreatmentPurpose` (`legalPurpose` / `legalBasisRef` em `@UiSurface` e `@WorkflowAction`) declara a **finalidade e base legal LGPD** de cada tela ou comando. Nunca misture essas responsabilidades.

### Regra 2: use presets para reduzir repetição — nunca para pular `@Schema(description = ...)`

`@UISchema(preset = ...)` e `@DomainGovernance(preset = ...)` fornecem defaults consistentes que podem ser sobrescritos por atributos explícitos no mesmo campo. Contudo, nenhum preset escreve a explicação de negócio: usar `preset` sem `@Schema(description = ...)` falha no `SemanticMetadataReviewer` com `preset-without-domain-description`.

### Regra 3: `@DomainLineage` complementa `@DomainGovernance` em DTOs e nunca pode enfraquecer a origem

Em DTOs corporativos, `@DomainLineage` enriquece `x-domain-governance.lineage`, amarra o `attributeId` único no `/schemas/domain` e herda/compõe a governança da origem via `DomainSchemaGovernance.mergeOrCopy` — permitindo apenas **estreitamento restritivo** e reprovando qualquer enfraquecimento com `lineage-governance-weakened`. Ele complementa (e não substitui) a declaração explícita de `@DomainGovernance` no DTO.

### Regra 4: passe todo DTO novo ou alterado pelo trio de gates estáticos

Antes de abrir PR, valide o DTO com `SemanticMetadataReviewer` (incluindo `reviewStrictGovernance` em recursos corporativos), `PraxisExpressionStaticValidator` (para qualquer `*Expr`, `@CalculationTrail` ou condicional) e `XUiFieldSchemaRegistry.findUnknownTopLevelKeys(...)` (garantindo zero chaves inventadas em `x-ui`).

---

## 3. Antes e depois: DTO improvisado vs. autoria semântica validada

Compare um DTO anotado às pressas com um DTO corporativo que usa presets, `PraxisUiOptionEnum`, `@DomainLineage` e `@MicroVisualization` e passa com **zero pendências** nos três gates estáticos.

### Antes (anti-padrão — descrição copia o rótulo, dado pessoal sem governança e opções soltas)

```java
// Anti-padrão ilustrativo — reprovado pelo SemanticMetadataReviewer
public class LegacyBudgetUnitDTO {

    @Schema(description = "Código") // schema-description-copies-ui-label + preset-without-domain-description
    @UISchema(label = "Código", preset = UISchemaPreset.ENTERPRISE_CODE)
    private String code;

    @Schema(description = "CPF do responsável pela unidade.") // sensitive-field-without-governance (ERROR em modo estrito)
    @UISchema(label = "CPF do responsável")
    private String responsibleCpf;
}
```

### Depois (compilável e validado com zero issues em `reviewStrictGovernance`, `PraxisExpressionStaticValidator` e `XUiFieldSchemaRegistry`)

```java
package com.example.budget.unit;

import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.DateGranularity;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.annotation.DomainLineageTransformation;
import org.praxisplatform.uischema.annotation.MicroVisualization;
import org.praxisplatform.uischema.annotation.MicroVisualizationKind;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;
import org.praxisplatform.uischema.option.PraxisUiOptionEnum;

import java.time.LocalDate;

public class BudgetUnitAuthoringExample {

    public enum BudgetUnitStatus implements PraxisUiOptionEnum {
        DRAFT("Rascunho", "edit_note", QuickFilterTone.NEUTRAL, false, true),
        ACTIVE("Ativa", "check_circle", QuickFilterTone.SUCCESS, true, false),
        SUSPENDED("Suspensa", "pause_circle", QuickFilterTone.WARNING, false, false);

        private final String label;
        private final String icon;
        private final QuickFilterTone tone;
        private final boolean selectableInLookup;
        private final boolean workflowInitial;

        BudgetUnitStatus(String label, String icon, QuickFilterTone tone, boolean selectableInLookup, boolean workflowInitial) {
            this.label = label;
            this.icon = icon;
            this.tone = tone;
            this.selectableInLookup = selectableInLookup;
            this.workflowInitial = workflowInitial;
        }

        @Override public String label() { return label; }
        @Override public String icon() { return icon; }
        @Override public QuickFilterTone tone() { return tone; }
        @Override public boolean selectableInLookup() { return selectableInLookup; }
        @Override public boolean workflowInitial() { return workflowInitial; }
    }

    public static class BudgetUnitEntity {
        @DomainGovernance(
                preset = DomainGovernancePreset.LGPD_PERSONAL_ID,
                reason = "Documento fiscal do gestor responsável pela unidade orçamentária."
        )
        private String responsibleCpf;

        public String getResponsibleCpf() { return responsibleCpf; }
    }

    public static class BudgetUnitResponseDTO {

        @Schema(description = "Código operacional único utilizado para identificar a unidade orçamentária nas integrações financeiras.")
        @UISchema(label = "Código", preset = UISchemaPreset.ENTERPRISE_CODE, order = 1)
        @DomainGovernance(
                preset = DomainGovernancePreset.INTERNAL_OPERATIONAL,
                reason = "Identificador operacional interno da unidade orçamentária."
        )
        private String code;

        @Schema(description = "Cadastro de Pessoa Física do gestor legalmente responsável pela execução orçamentária da unidade.")
        @UISchema(label = "CPF do gestor", preset = UISchemaPreset.CPF_CNPJ, order = 2)
        @DomainGovernance(
                preset = DomainGovernancePreset.LGPD_PERSONAL_ID,
                reason = "Dado pessoal identificador mascarado para IA e bloqueado em exportações em massa."
        )
        @DomainLineage(
                attributeId = "budget.unit.responsible_cpf",
                sourceClass = BudgetUnitEntity.class,
                sourcePaths = "responsibleCpf",
                sourceResourceKey = "budget.units",
                transformation = DomainLineageTransformation.DIRECT
        )
        private String responsibleCpf;

        @Schema(description = "Situação operacional vigente da unidade no ciclo orçamentário, determinando se ela aceita novos empenhos.")
        @UISchema(label = "Situação", optionEnum = BudgetUnitStatus.class, order = 3)
        @DomainGovernance(
                preset = DomainGovernancePreset.INTERNAL_OPERATIONAL,
                reason = "Estado operacional de controle do fluxo orçamentário."
        )
        private BudgetUnitStatus status;

        @Schema(description = "Ano civil de exercício financeiro ao qual o limite orçamentário da unidade está vinculado.")
        @UISchema(label = "Exercício", numericFormat = NumericFormat.YEAR, order = 4)
        @DomainGovernance(
                preset = DomainGovernancePreset.INTERNAL_OPERATIONAL,
                reason = "Ano de referência contábil sem dado pessoal."
        )
        private Integer fiscalYear;

        @Schema(description = "Competência mensal de início da vigência da unidade, usada para apuração de saldos e bloqueios.")
        @UISchema(label = "Competência inicial", preset = UISchemaPreset.LOCAL_DATE, defaultGranularity = DateGranularity.MONTH, order = 5)
        @DomainGovernance(
                preset = DomainGovernancePreset.INTERNAL_OPERATIONAL,
                reason = "Data de início de vigência contábil."
        )
        private LocalDate referenceMonth;

        @Schema(description = "Percentual de atendimento das metas de SLA da unidade no trimestre corrente, em escala de 0 a 100.")
        @MicroVisualization(
                kind = MicroVisualizationKind.BULLET,
                target = 90,
                valueExpr = "row.slaAttendanceRate",
                valueSuffix = "%",
                fallbackText = "Meta trimestral de atendimento SLA: 90%"
        )
        @UISchema(
                label = "Atendimento SLA",
                order = 6,
                extraProperties = @ExtensionProperty(name = "presentation.visualization.tone", value = "warning")
        )
        @DomainGovernance(
                preset = DomainGovernancePreset.INTERNAL_OPERATIONAL,
                reason = "Indicador agregado de desempenho operacional da unidade."
        )
        private Double slaAttendanceRate;

        public String getCode() { return code; }
        public String getResponsibleCpf() { return responsibleCpf; }
        public BudgetUnitStatus getStatus() { return status; }
        public Integer getFiscalYear() { return fiscalYear; }
        public LocalDate getReferenceMonth() { return referenceMonth; }
        public Double getSlaAttendanceRate() { return slaAttendanceRate; }
    }
}
```

### Wire-JSON real emitido pelo `CustomOpenApiResolver`

Para o campo `code`, o preset `UISchemaPreset.ENTERPRISE_CODE` publica `x-ui.presentationPreset = "enterprise-code"` e o bloco `x-ui.presentation`, preservando integralmente a descrição humana em `description`:

```json
{
  "name": "code",
  "label": "Código",
  "type": "text",
  "controlType": "input",
  "order": "1",
  "icon": "tag",
  "iconPosition": "left",
  "width": "12rem",
  "editable": true,
  "sortable": true,
  "presentationPreset": "enterprise-code",
  "presentation": {
    "presenter": "iconValue",
    "prefix": "#",
    "appearance": "soft"
  }
}
```

Para o campo `slaAttendanceRate`, `@MicroVisualization` publica a base de `x-ui.presentation` e o override folha `presentation.visualization.tone = "warning"` sobrescreve **apenas** o tom sem destruir `kind`, `target`, `valueExpr`, `valueSuffix` nem `fallbackText`:

```json
{
  "name": "slaAttendanceRate",
  "label": "Atendimento SLA",
  "type": "number",
  "controlType": "numericTextBox",
  "order": "6",
  "iconPosition": "left",
  "editable": true,
  "sortable": true,
  "valuePresentation": {
    "type": "number"
  },
  "presentation": {
    "presenter": "microVisualization",
    "visualization": {
      "kind": "bullet",
      "surface": "table-cell",
      "size": "sm",
      "valueExpr": "row.slaAttendanceRate",
      "target": 90.0,
      "fallbackText": "Meta trimestral de atendimento SLA: 90%",
      "valueSuffix": "%",
      "tone": "warning"
    }
  }
}
```

| Aspecto | Antes (DTO improvisado) | Depois (DTO com presets, linhagem e gates) |
|---|---|---|
| **Descrição de negócio (`@Schema`)** | Copia o `label` ou usa texto genérico gerado por script | Explica regra, unicidade, escala e impacto real |
| **Governança LGPD (`@DomainGovernance`)** | Ausente ou repetida manualmente com divergências | `DomainGovernancePreset` + `reason` explícito, auditado em modo estrito |
| **Rastreabilidade de origem (`@DomainLineage`)** | Inexistente — DTO pode enfraquecer a entidade | Linhagem determinística bloqueia `lineage-governance-weakened` |
| **Opções de status (`PraxisUiOptionEnum`)** | Duplicadas entre Java, `extraProperties` e Angular | Enum único gera `x-ui.options` (`value`, `label`, `icon`, `tone`) e lookup |
| **Microvisualização (`@MicroVisualization`)** | JSON cru em `extraProperties` sem validação de expressão | Tipada, com `fallbackText` obrigatório e `valueExpr` validada no build |

---

## 4. Guia prático: fronteiras, presets e anotações zero-duplicação

### 4.1 Fronteiras das cinco anotações canônicas

| Mecanismo | Responsabilidade exata | Onde é publicado | Observação importante |
|---|---|---|---|
| **`@Schema(description = ...)`** | Significado de negócio, limites, unidades e impacto do campo | `description` no OpenAPI / `/schemas/filtered` | Sempre de autoria humana; nunca gerado em lote a partir do nome/label |
| **`@UISchema` e `@Ui*`** | Apresentação, controle, layout, validação visual e condicionais | `x-ui` em `/schemas/filtered` | Prefira `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay` e `@UiWhen` em vez de `extraProperties` |
| **`@DomainGovernance`** | Classificação (`preset`, `kind`, `classification`, `dataCategory`, `complianceTags`, `reason`, `confidence`), `exportable` e `@AiUsagePolicy` | `x-domain-governance` e `/schemas/domain` | `@Target({TYPE, FIELD, METHOD, RECORD_COMPONENT, ANNOTATION_TYPE})` — suporta herança monotônica da classe/interface para os campos. Metadados organizacionais (`owner`, `steward`, `retentionPolicy`) pertencem a `GovernanceSummary` em `/schemas/domain` e a `DomainRuleDefinition` no `praxis-config-starter`, **não** a atributos de `@DomainGovernance` |
| **`@DomainLineage`** | Linhagem semântica (`attributeId`, `sourceClass`, `sourcePaths`, `sourceResourceKey`, `transformation`) | `x-domain-governance.lineage` e `/schemas/domain` | Valida que o DTO não enfraquece a origem (`lineage-governance-weakened`) com limites determinísticos (`MAX_LINEAGE_DEPTH = 8`, `MAX_LINEAGE_SOURCES = 16`); aceita `sourceClass = Void.class` para fontes externas sem entidade JPA e, em DTOs, **complementa** (não substitui) `@DomainGovernance` |
| **`LegalTreatmentPurpose`** | Finalidade (`legalPurpose`) e base legal (`legalBasisRef`) LGPD de superfícies e comandos | `@UiSurface` e `@WorkflowAction` (`/surfaces`, `/actions`, `/capabilities`) | Auditado por `legal-basis-without-legal-purpose` e `legal-purpose-without-legal-basis-ref` |

### 4.2 Os 18 presets de apresentação (`UISchemaPreset`)

Todos os valores abaixo (além da sentinela `NONE`) definem apresentação, controle, ícone e formatação base; **qualquer atributo explícito em `@UISchema` sempre prevalece sobre o preset**:

| Grupo | Presets disponíveis (`UISchemaPreset.*`) | Observação prática |
|---|---|---|
| **Identidade e organização** | `ENTERPRISE_ID`, `ENTERPRISE_CODE`, `ENTERPRISE_NAME`, `ENTERPRISE_STATUS`, `TENANT_LABEL`, `LEGAL_DOCUMENT_REFERENCE` | `ENTERPRISE_CODE` publica `presenter: "iconValue"`, `prefix: "#"`, `appearance: "soft"` e ícone `"tag"`; `ENTERPRISE_ID` oculta na tabela (`tableHidden = true`); `TENANT_LABEL` marca `readOnly = true` |
| **Datas e auditoria** | `DATE_RANGE`, `AUDIT_TIMESTAMP`, `LOCAL_DATE`, `LOCAL_DATE_TIME` | `LOCAL_DATE`: `DATE` + `DATE_PICKER`, ícone `"calendar_today"`; `LOCAL_DATE_TIME`: `DATE` + `DATE_TIME_PICKER`, ícone `"schedule"` |
| **Valores e contadores** | `MONETARY_AMOUNT`, `INTEGER_COUNTER`, `PERCENTAGE_RATE`, `BOOLEAN_FLAG` | `INTEGER_COUNTER` força `numericFormat = "integer"` |
| **Contato e documento civil** | `CPF_CNPJ`, `EMAIL_CONTACT`, `PHONE_CONTACT` | Combine sempre com `@DomainGovernance(preset = ...)` adequado (LGPD) |
| **Relacionamento** | `ENTITY_LOOKUP` | `NUMBER` + `ENTITY_LOOKUP`, `valueField = "id"`, `displayField = "label"`, ícone `"link"` |

### 4.3 Os 10 presets de governança (`DomainGovernancePreset`) e meta-anotações compostas

Use `preset = DomainGovernancePreset.*` em `@DomainGovernance` (`reason` continua recomendado para documentar a justificativa específica do campo). Atenção à regra real de sobrescrita implementada em `DomainLineageResolver.toGovernanceNode(...)`:

- **Atributos diferentes do default da anotação** sobrescrevem o preset (por exemplo, `complianceTags`, `classification` diferente de `INTERNAL`, `kind` diferente de `PRIVACY`, `dataCategory` diferente de `OPERATIONAL` ou `@AiUsagePolicy` customizado); valores iguais ao default preservam o preset;
- **`exportable` é restritivo em presets:** `exportable = false` restringe um preset que era `true` (como `LGPD_PERSONAL_DATA`), mas `exportable = true` (default da anotação) **não** relaxa um preset que define `exportable = false` (como `LGPD_PERSONAL_ID` ou `CONFIDENTIAL_FINANCIAL`) — para isso, declare os atributos sem esse preset.

| Preset | `kind` | `classification` | `dataCategory` | `exportable` | `aiUsage` (`visibility` / `training` / `ruleAuthoring` / `reasoning`) | `complianceTags` |
|---|---|---|---|---|---|---|
| **`LGPD_PERSONAL_ID`** | `PRIVACY` | `CONFIDENTIAL` | `PERSONAL` | `false` | `MASK` / `DENY` / `REVIEW_REQUIRED` / `ALLOW` | `LGPD`, `PII` |
| **`LGPD_PERSONAL_CONTACT`** | `PRIVACY` | `CONFIDENTIAL` | `PERSONAL` | `true` | `MASK` / `DENY` / `REVIEW_REQUIRED` / `ALLOW` | `LGPD`, `PII` |
| **`LGPD_PERSONAL_DATA`** | `PRIVACY` | `CONFIDENTIAL` | `PERSONAL` | `true` | `MASK` / `DENY` / `REVIEW_REQUIRED` / `ALLOW` | `LGPD`, `PII` |
| **`LGPD_SENSITIVE_DATA`** | `PRIVACY` | `RESTRICTED` | `SENSITIVE_PERSONAL` | `false` | `DENY` / `DENY` / `DENY` / `DENY` | `LGPD`, `LGPD_ART_11`, `SENSITIVE_PII` |
| **`CONFIDENTIAL_FINANCIAL`** | `COMPLIANCE` | `CONFIDENTIAL` | `FINANCIAL` | `false` | `MASK` / `DENY` / `REVIEW_REQUIRED` / `ALLOW` | `LGPD`, `FINANCIAL_CONFIDENTIAL` |
| **`PUBLIC_TRANSPARENCY_REMUNERATION`** | `COMPLIANCE` | `PUBLIC` | `FINANCIAL` | `true` | `ALLOW` / `DENY` / `REVIEW_REQUIRED` / `ALLOW` | `LAI`, `LGPD_ART_23`, `PUBLIC_TRANSPARENCY_REMUNERATION` |
| **`SECURITY_CREDENTIAL`** | `SECURITY` | `RESTRICTED` | `CREDENTIAL` | `false` | `DENY` / `DENY` / `DENY` / `DENY` | `SECURITY`, `CREDENTIAL` |
| **`INTERNAL_OPERATIONAL`** | `COMPLIANCE` | `INTERNAL` | `OPERATIONAL` | `true` | `ALLOW` / `DENY` / `REVIEW_REQUIRED` / `ALLOW` | `INTERNAL_POLICY` |
| **`CONFIDENTIAL_OPERATIONAL`** | `SECURITY` | `CONFIDENTIAL` | `OPERATIONAL` | `true` | `SUMMARIZE_ONLY` / `DENY` / `REVIEW_REQUIRED` / `REVIEW_REQUIRED` | `INTERNAL_POLICY`, `OPERATIONAL_SECURITY` |
| **`LEGAL_COMPLIANCE`** | `COMPLIANCE` | `INTERNAL` | `LEGAL` | `true` | `ALLOW` / `DENY` / `REVIEW_REQUIRED` / `ALLOW` | `COMPLIANCE`, `INTERNAL_POLICY`, `REGULATORY` |

**Meta-anotações compostas:** `@UISchema`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@UiWhen`, `@DomainGovernance`, `@DomainLineage` e `@MicroVisualization` suportam `@Target(ElementType.ANNOTATION_TYPE)`. Isso permite criar meta-anotações reutilizáveis do seu domínio (ex.: `@CpfField`, `@CurrencyBrlField`), resolvidas automaticamente por `ResolverUtils` — veja exemplos compiláveis no [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md).

### 4.4 Formatação numérica (`NumericFormat`), `DateGranularity` e `PraxisUiOptionEnum`

- **`NumericFormat` (`AUTO` como padrão):**
  - `NumericFormat.AUTO` evita emitir `"integer"` indevidamente em campos decimais ou não-inteiros;
  - `NumericFormat.INTEGER` (ou `UISchemaPreset.INTEGER_COUNTER`) publica `"numericFormat": "integer"` em `x-ui`;
  - `NumericFormat.YEAR` formata anos civis sem separador de milhar — publicando `x-ui.valuePresentation = { "type": "number", "number": { "useGrouping": false, "defaultPrecision": 0 } }` (e formato `"0"` em exportações);
  - `NumericFormat.FRACTION` promove automaticamente `x-ui.valuePresentation.type = "percentage"`.
- **`DateGranularity` (`DAY`, `MONTH`, `YEAR`, com `AUTO` como sentinela):** em controles temporais (`date`, `dateRange`, `inlineDate`, `inlineDateRange`), declare `@UISchema(defaultGranularity = DateGranularity.MONTH)` em vez de usar `extraProperties` (preservando payload ISO `YYYY-MM-DD`).
- **Opções tipadas (`PraxisUiOptionEnum`):** quando um `enum` passado em `@UISchema(optionEnum = MeuEnum.class)` implementa `PraxisUiOptionEnum` (`value()`, `label()`, `icon()`, `tone()`, `selectableInLookup()`, `workflowInitial()`):
  - o starter publica `value`, `label`, `icon` (quando não vazio) e `tone` em `x-ui.options` no formato canônico de `@UiOption`;
  - campos escalares com `controlType = AUTO` (sem `endpoint` nem `optionSource`) são promovidos automaticamente para `select`;
  - `EntityLookupDescriptor.directoryBuilderFromDto(...)` detecta automaticamente esse campo (ou `@ResourceState`) para preencher `status`, `statusLabels` e `selectionPolicy` com base em `selectableInLookup()`.

### 4.5 Anotações estruturais zero-duplicação

- **Projeção tabular (`@TableView`):** declara `columns`, `pinnedStart` e `pinnedEnd` no `ResponseDTO`, marcando automaticamente `tableHidden = true` nas demais propriedades e atribuindo `tableOrder`/`pinned`.
- **Layout, condicionais e visibilidade de formulário:** `@FormLayout` / `@FormLayoutSection` / `@FormLayoutStep` (incluindo `FormLayoutMode.AUTO`, `stepperReviewStep`, `draftPersistence` e flags de exibição por modo), `@UiFormLayout` e `@UiSection` organizam `x-ui.formLayout`; `@UiWhen` / `@UiCondition` declara condicionais tipadas (`DISPLAY`, `REQUIRED`, `READ_ONLY`) em tempo de compilação sem JSON Logic cru; `@UISchema` aceita `colSpan` (`1..12`), `sortPath` (somente servidor) e atributos condicionais legados como *escape hatch* para expressões complexas.
- **Ciclo de vida, rascunho, contexto e visões temporais:** `@ResourceState` identifica o campo de estado (`initialStates`/`putMutableStates`); `@DraftCleared` zera campos protegidos/únicos automaticamente em `duplicate-draft` (`x-ui.draftCleared = true`); `@ContextScopeBinding` vincula campo ou recurso a `ScopeDimension` (`x-ui.contextBinding`); `@ResourceProgression`, `@ResourceTimeline` e `@ResourceSchedule` publicam `x-ui.progression`, `x-ui.timeline` e `x-ui.schedule` apenas em `schemaType = response`.
- **Ergonomia de ações, analytics, ordenação, lote e cálculo:** `@UiAnalytics` aceita nível de classe (`ElementType.TYPE`, anexando a `/stats/group-by` ou `/filter`); `@BulkEditable` e `@DefaultSortColumn` aceitam getters e componentes de `record`; `@WorkflowAction` suporta `icon`, `tone`, `modifiedFields` e `disallowedStateReason`; e `@CalculationTrail#steps` aceita etapas arbitrárias `@CalculationStep` validadas por `PraxisExpressionStaticValidator`.

---

## 5. `@MicroVisualization`: precedência efetiva, fallback obrigatório e escala comparativa

### Precedência efetiva e overrides seguros

1. Presets de `@UISchema` aplicam a base inicial;
2. `@MicroVisualization` publica `x-ui.presentation = { presenter: "microVisualization", visualization: { ... } }` após os presets;
3. `@UISchema.extraProperties` é aplicado **por último**.

Prefira sempre **paths folha** em `extraProperties` — como `presentation.visualization.tone` — para substituir somente uma propriedade e preservar `kind`, `target` e demais atributos. Sobrescrever o objeto completo (`presentation` ou `presentation.visualization`) substitui o objeto inteiro, não faz *merge* de folhas. Metadados de controle, rótulo, validação e `options` permanecem independentes.

### Regra *fail-closed* de `fallbackText` vs. `emptyText`

- Quando o `presenter` efetivo é `microVisualization`, `presentation.visualization.fallbackText` **ou** `presentation.visualization.fallbackTextExpr` **deve estar preenchido** (string não vazia ou objeto JSON Logic com texto real do domínio para acessibilidade e indisponibilidade do gráfico, vindo de `@MicroVisualization` ou de `extraProperties` e validado após os overrides). Se ambos estiverem ausentes ou vazios, o `CustomOpenApiResolver` lança `IllegalArgumentException` impedindo publicar o schema — o starter nunca inventa texto de negócio. Um presenter alternativo explícito (como `chip`) substitui a microvisualização e não exige esse fallback.
- `emptyText` / `emptyTextExpr` é o texto exibido quando o valor do campo é **legitimamente nulo no domínio** (por exemplo, `"Sem prazo"` em vigência aberta), estritamente separado de `fallbackText` e protegido contra vazamento em células mascaradas por autorização.

### As 10 modalidades (`MicroVisualizationKind`) e recursos comparativos

O enum `MicroVisualizationKind` publica 10 modalidades *cell-safe*: `line`, `area`, `column`, `comparison`, `stackedBar`, `radial`, `harveyBall`, `bullet`, `delta` e `processFlow`.

Principais atributos disponíveis diretamente em `@MicroVisualization` (ou via override folha em `extraProperties`):

- **`scaleScope`:** `"row"` (padrão, normaliza a série por linha) ou `"page"` (sincroniza `min`/`max` entre todas as linhas visíveis da página na tabela para comparação justa de magnitude);
- **`min` / `minExpr` e `max` / `maxExpr`:** limites explícitos ou dinâmicos por linha (quando definidos na linha, vencem a sincronização de página);
- **`valueSuffix` / `valueSuffixExpr`:** unidade ou sufixo contextual (`"%"`, `" ms"`, `" pts"`) exibido nos HUDs sem alterar o valor numérico bruto;
- **`target` / `targetExpr`, `targetLabel` / `targetLabelExpr`, `baseline` / `baselineExpr` e `pointsExpr`:** além de `bullet`, `target` e `baseline` projetam linhas horizontais tracejadas de meta/referência nas famílias de séries (`line`, `area`, `column`);
- **`segmentsExpr`, `legend`, `itemsExpr`, `stepLabelWidth`, `stepLabelLineClamp`, `thresholds` / `thresholdsExpr`:** vinculam segmentos de `stackedBar` (com legenda compacta opcional), etapas de `processFlow` e faixas de limiares declarativos;
- **`title` / `titleExpr`, `ariaLabel` / `ariaLabelExpr`, `fallbackText` / `fallbackTextExpr` e `emptyText` / `emptyTextExpr`:** títulos contextuais, acessibilidade e estados vazios diretamente governados pelo servidor.

> O Angular consome esse contrato efetivo sem corrigir schemas inválidos com texto ou regras locais. A validação do resolver em teste unitário complementa (mas não substitui) a prova HTTP no host.

---

## 6. Validação automatizada: o trio de gates estáticos

Combine sempre as três ferramentas nativas do starter nos testes do host:

```java
package com.example.budget.unit;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Schema;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewReport;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewer;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.extension.CustomOpenApiResolver;
import org.praxisplatform.uischema.validation.PraxisExpressionStaticValidator;

import java.util.List;
import java.util.Map;

public final class BudgetUnitMetadataGateVerifier {

    public record GateSummary(int reviewerIssues, int expressionErrors, int unknownXUiKeys) {}

    public GateSummary verify(Class<?> dtoClass) {
        // 1. Governança estrita, qualidade editorial, linhagem e @UiWhen
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();
        SemanticMetadataReviewReport strictReport = reviewer.reviewStrictGovernance(dtoClass);

        // 2. Validação estática de expressões (*Expr, @CalculationTrail e JSON Logic)
        PraxisExpressionStaticValidator exprValidator = new PraxisExpressionStaticValidator();
        List<String> exprErrors = exprValidator.validateDtoClass(dtoClass, true);

        // 3. Aderência de todas as chaves de topo de x-ui ao x-ui-field.schema.json oficial
        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(io.swagger.v3.core.util.Json.mapper()));
        Schema<?> schema = converters.readAllAsResolvedSchema(new AnnotatedType(dtoClass)).schema;

        int unknownKeys = 0;
        if (schema != null && schema.getProperties() != null) {
            for (Schema<?> prop : schema.getProperties().values()) {
                if (prop.getExtensions() != null && prop.getExtensions().get("x-ui") instanceof Map<?, ?> rawXui) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> xui = (Map<String, Object>) rawXui;
                    unknownKeys += XUiFieldSchemaRegistry.findUnknownTopLevelKeys(xui).size();
                }
            }
        }

        return new GateSummary(strictReport.issues().size(), exprErrors.size(), unknownKeys);
    }
}
```

### Principais métodos de auditoria do `SemanticMetadataReviewer`

| Método | O que audita |
|---|---|
| `review(Class<?> dto)` | Revisão editorial, `@UiWhen`, opções, `@TableView`, `@FormLayout`, `@BulkEditable` e governança básica do DTO |
| `review(Class<?> dto, Iterable<OptionSourceDescriptor> sources, StatsFieldRegistry stats)` | Inclui o **gate `P50`**: cruza campos `RESTRICTED`/`SENSITIVE_PERSONAL`/`CREDENTIAL` contra lookups e analytics |
| `reviewStrictGovernance(Class<?> dto)` | Promove `public-private-context-field-without-governance` e `sensitive-field-without-governance` de `WARNING` para **`ERROR` bloqueante** |
| `reviewSortContract(Class<?> dto, Class<?> entity)` | Valida contrato de ordenação *fail-closed* entre `ResponseDTO` e Entidade |
| `reviewResourceController(Class<?> controller, Class<?> responseDto, Class<?> filterDto)` | Audita `@ApiResource`, `@QuickFilter`, `@UiSurface` (Quick View 360°), `@ResourceIdentity`, `@ResourceFact` e finalidade legal LGPD |
| `reviewOptionSourceRegistry(OptionSourceRegistry registry)` | Audita integridade dos `OptionSourceDescriptor` e subcontratos de `EntityLookupDescriptor` |
| `reviewResourceFacts(Class<?> targetType)` | Audita `@ResourceFact` e consistência de `legalPurpose`/`legalBasisRef` |

### Principais códigos de diagnóstico do `SemanticMetadataReviewer`

- **Qualidade editorial (`@Schema` / `@UISchema`):** `schema-description-missing`, `schema-description-copies-ui-label`, `schema-description-derived-from-field-name`, `preset-without-domain-description`, `ui-label-looks-like-sentence`.
- **Condicionais tipadas (`@UiWhen`) e JSON Logic em `@UISchema`:** `uiwhen-field-unknown`, `uiwhen-value-type-incompatible`, `uiwhen-enum-value-unknown`, `uiwhen-option-value-unknown`, `uiwhen-operator-type-incompatible`, `uiwhen-operator-value-mismatch`, `uiwhen-self-reference`, `uiwhen-dependency-cycle`, `uiwhen-legacy-conflict`, `uiwhen-extra-property-conflict`, `uiwhen-stacked-readonly-implicit-and`, `uiwhen-prefer-typed-annotation`, `uischema-conditional-display-invalid`, `uischema-conditional-required-invalid`, `uischema-conditional-readonly-invalid`, `uischema-conditional-legacy-form-prefix`.
- **Quick Filters, opções tipadas (`@UiOption`/`optionEnum`), bulking e determinações:** `quick-filter-target-field-not-filterable`, `quick-filter-criteria-and-filter-conflict`, `quick-filter-count-insufficient`, `quick-filter-single-field-concentration`, `quick-filter-label-sentence-like`, `quick-filter-icon-not-snake-case`, `uischema-options-source-conflict`, `uischema-option-duplicate-value`, `uischema-option-label-blank`, `uischema-option-label-looks-like-sentence`, `uischema-option-icon-invalid`, `uischema-option-enum-invalid`, `bulk-protected-field-conflicts-with-bulk-editable`, `bulk-editable-clear-requires-nullable-schema`, `reactive-determination-duplicate-id`, `reactive-determination-input-field-unknown`, `reactive-determination-output-field-unknown`, `reactive-determination-scope-conflict`.
- **Governança, sensibilidade, linhagem e `P50`:** `public-private-context-field-without-governance`, `sensitive-field-without-governance`, `sensitive-field-public-classification`, `sensitive-field-allows-ai-training`, `lineage-governance-weakened`, `invalid-domain-lineage`, `restricted-field-in-analytics-or-option-source`.
- **Finalidade legal LGPD e fatos determinísticos (`@ResourceFact`):** `legal-basis-without-legal-purpose`, `legal-purpose-without-legal-basis-ref`, `resource-fact-authority-invalid`, `resource-fact-evaluation-phase-invalid`, `resource-fact-missing-value-policy-invalid`, `resource-fact-scope-invalid`, `resource-fact-duplicate-key`, `resource-fact-source-field-unknown`, `resource-fact-label-looks-like-sentence`, `resource-fact-icon-not-snake-case`.

---

## 7. Quando usar vs. quando não usar

| Situação no DTO | Mecanismo recomendado | O que evitar |
|---|---|---|
| Campo recorrente (código, CPF, moeda, data, lookup) | `UISchemaPreset.*` + `@Schema(description = ...)` humano | Copiar `controlType`/`icon`/`presentation` manualmente ou omitir `@Schema` |
| Mesma combinação de `@UISchema` + `@UiFormat` + `@DomainGovernance` em vários DTOs | Meta-anotação composta (`@Target(ANNOTATION_TYPE)`) | Copiar blocos gigantes de 5 anotações por campo |
| Classificação LGPD, sigilo financeiro ou credencial | `@DomainGovernance(preset = DomainGovernancePreset.*, reason = ...)` | Deixar campo pessoal sem governança esperando heurística de fallback |
| Campo de DTO projetado ou derivado de uma Entidade JPA | `@DomainLineage` + `@DomainGovernance` explícito | Confiar só em `@DomainLineage` sem `@DomainGovernance` no DTO ou enfraquecer a origem |
| Ajuste pontual em uma propriedade de `@MicroVisualization` | `@ExtensionProperty(name = "presentation.visualization.tone", ...)` (path folha) | Sobrescrever o objeto inteiro `presentation.visualization` ou omitir `fallbackText` |
| Opções de enum com ícone, tom e elegibilidade de lookup | `enum implements PraxisUiOptionEnum` + `optionEnum = ...` | Duplicar JSON de opções em `extraProperties` e no Angular |

---

## 8. Lista de verificação para revisão

Antes de aprovar um PR que cria ou altera DTOs de recurso:

1. Todo campo novo ou alterado possui `@Schema(description = ...)` redigido com significado real de negócio (zero cópia do `label`, zero script de preenchimento em lote)?
2. Campos pessoais, financeiros confidenciais, sensíveis (Art. 11 LGPD) e credenciais declaram `@DomainGovernance(preset = ...)` explícito e passam em `reviewStrictGovernance(Dto.class)`?
3. Campos projetados de entidades com governança usam `@DomainLineage` sem enfraquecer a origem (`lineage-governance-weakened` = 0)?
4. Enums de domínio usados em filtros/colunas implementam `PraxisUiOptionEnum` com `label`, `icon` (`snake_case`), `tone` e `selectableInLookup()`?
5. Todo `@MicroVisualization` declara `fallbackText` ou `fallbackTextExpr` não vazio do domínio (e usa `emptyText` apenas para nulos legítimos) e passa em `PraxisExpressionStaticValidator.validateDtoClass(Dto.class, true)`?
6. Todas as chaves `x-ui` emitidas passam em `XUiFieldSchemaRegistry.findUnknownTopLevelKeys(...)` com lista vazia?
7. Recursos com `StatsFieldRegistry` ou `OptionSourceDescriptor` passam no gate `P50` (`review(Dto.class, optionSources, statsRegistry)`) sem expor campos `RESTRICTED`/`SENSITIVE_PERSONAL`/`CREDENTIAL`?

### O que o starter já garante automaticamente vs. o que depende de revisão humana

| Garantido automaticamente pelo starter / trio estático | Depende de revisão humana |
|---|---|
| Resolução determinística de `UISchemaPreset`, `DomainGovernancePreset` e meta-anotações compostas (`ResolverUtils`), bloqueio de enfraquecimento em `@DomainLineage`, validação de `fallbackText` em `@MicroVisualization`, validação sintática e de propriedades em `*Expr` (`PraxisExpressionStaticValidator`), checagem de chaves contra `x-ui-field.schema.json` (`XUiFieldSchemaRegistry`) e detecção de 100+ códigos em `SemanticMetadataReviewer`. | Escrever `@Schema(description = ...)` verdadeiro e útil para negócio/IA, decidir a classificação LGPD correta de cada atributo, escolher `exportable` e `AiUsagePolicy`, definir `legalPurpose`/`legalBasisRef` em superfícies e comandos e validar o contrato HTTP real no host. |

---

## 9. Glossário

| Termo | Significado neste guia |
|---|---|
| **`UISchemaPreset`** | Conjunto canônico de 18 presets de apresentação (controle, ícone, `presentation`) que reduz repetição sem substituir `@Schema(description = ...)` |
| **`DomainGovernancePreset`** | Conjunto canônico de 10 presets de privacidade/LGPD/segurança (`kind`, `classification`, `dataCategory`, `exportable`, `aiUsage`, `complianceTags`) |
| **`@DomainLineage`** | Declaração determinística da origem de um campo de DTO em relação à Entidade/contrato autoritativo, impedindo enfraquecimento de governança |
| **`PraxisUiOptionEnum`** | Interface para enums Java que publica `value`, `label`, `icon`, `tone` e regras de lookup/workflow automaticamente em `x-ui.options` |
| **`@MicroVisualization`** | Anotação declarativa para gráficos ultraleves em célula (`bullet`, `line`, `stackedBar`, `processFlow`, etc.) com `fallbackText` obrigatório |
| **Gate `P50`** | Cruzamento no `SemanticMetadataReviewer` que impede expor campos `RESTRICTED`, `SENSITIVE_PERSONAL` ou `CREDENTIAL` em `StatsFieldRegistry` ou `OptionSourceDescriptor` |
| **`XUiFieldSchemaRegistry`** | Acesso programático ao `META-INF/praxis/spec/x-ui-field.schema.json` empacotado no starter para rejeitar chaves `x-ui` fora do contrato oficial |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Guia 06 — Redação Semântica de Anotações para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Ontologia do Catálogo de Domínio (`/schemas/domain`)](DOMAIN-CATALOG-ONTOLOGY.md)
- [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md)
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md)
- [Governança de Domínio, Linhagem e Autorização](../concepts/domain-governance-lineage-and-authz.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos, Schemas e Expressões:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [JSON Logic](https://jsonlogic.com/)
- **Linguagem de Domínio, Segurança e IA:** [Ubiquitous Language (Martin Fowler / DDD)](https://martinfowler.com/bliki/UbiquitousLanguage.html) · [Model Context Protocol (MCP)](https://modelcontextprotocol.io/) · [OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)

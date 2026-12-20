# Quick View 360° e Curadoria Executiva Inteligente

Este guia estabelece o padrão canônico de engenharia e de curadoria de negócio para os cartões **Quick View** e gavetas (*drawers*) de **Visão 360°** em aplicações construídas com `praxis-metadata-starter` e `@praxisui/*` (`@praxisui/core`, `@praxisui/dialog`, `@praxisui/table`, `@praxisui/crud`).

Ele trabalha em conjunto com os seguintes guias complementares:

- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) — redação de `@Schema`, `@UISchema` e convenção de *Sentence case* em PT-BR;
- [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md) — `@UISchemaPreset`, `@MicroVisualization`, `@DomainGovernance`, `@DomainLineage` e `PraxisExpressionStaticValidator`;
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md) — `OptionSourceDescriptor`, `EntityLookupDescriptor.directoryBuilderFromDto(...)` e resolução de catálogos relacionais;
- [Adoção de Disponibilidade Corporativa](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `@UiSurface`, `ResourceStateSnapshotScope` e avaliação contextual de disponibilidade;
- [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md) — limpeza de chaves únicas com `@DraftCleared`.

### Como ler este guia

| Perfil / Objetivo | Por onde começar |
|---|---|
| **Primeiro contato com Quick View 360°** | Leia as [Seções 1 a 3](#1-o-problema-real-por-que-cartões-improvisados-falham-em-operação) para entender o problema, o modelo mental e a anatomia real do cartão no Angular. |
| **Implementando ou evoluindo um `ResponseDTO` e `Controller`** | Vá direto à [Seção 4 (Antes vs. Depois compilável)](#4-antes-vs-depois-ficha-improvisada-vs-curadoria-executiva-canônica) e aplique os [8 Pilares da Seção 5](#5-os-8-pilares-da-curadoria-executiva-quick-view-curation-gate). |
| **Otimizando latência, segurança LGPD e leitura compacta** | Consulte a [Seção 6 (`/{id}/surfaces/{surfaceId}/summary`)](#6-leitura-contextual-compacta-segurança-lgpd-e-performance-da-gaveta-360). |
| **Revisando um PR antes de publicar** | Use a [Seção 7 (Quando usar)](#7-quando-usar-e-quando-não-usar-quick-view-360-e-leitura-contextual-compacta) e o [Checklist da Seção 8](#8-checklist-de-revisão-de-pr-e-fronteira-de-responsabilidades). |

Se encontrar termos como *eyebrow*, `COMPANION_VALUE`, *fence de publicação* ou *boneca russa*, consulte o [Glossário](#9-glossário) ao final.

---

## 1. O problema real: por que cartões improvisados falham em operação

Imagine uma analista de gestão de pessoas analisando uma lista com dezenas de colaboradores alocados em diferentes unidades. Antes de aprovar uma movimentação ou responder a uma solicitação no canal interno da empresa, ela precisa responder a **4 perguntas em menos de 2 segundos** — sem abrir cinco abas nem disparar consultas pesadas no banco:

1. **Quem é este registro?** (nome humano, código estável, subtítulo contextual e situação operacional imediata);
2. **Qual é o enquadramento decisório?** (documento governado, lotação, vínculo, faixa ou indicadores quantitativos);
3. **O que posso fazer agora a partir daqui?** (ações contextuais permitidas para o meu perfil naquele registro);
4. **Posso copiar e compartilhar esse resumo com segurança?** (sem vazar dados protegidos por LGPD para a área de transferência).

Sem curadoria estrutural no backend, os cartões de inspeção rápida degeneram rapidamente em cinco falhas recorrentes:

- **Efeito "boneca russa":** o cartão repete `id`, `nome` ou `subtítulo` tanto no cabeçalho quanto nas primeiras linhas do corpo, desperdiçando espaço nobre.
- **Códigos crus de banco na tela:** o analista lê `ON_LEAVE`, `MESTRADO`, `10` ou `departmentId = 42` em vez de rótulos humanos traduzidos e navegáveis.
- **Ruído numérico:** contadores inteiros como dias de casa ou saldo de vagas aparecem formatados como `1.826,00` por ausência de `NumericFormat.INTEGER`.
- **Latência multiplicada no hover:** cada pré-visualização dispara `GET /{id}` completo com `enrichResponses` (contagens agregadas e coleções filhas) e múltiplas chamadas de descoberta sem reuso.
- **Vazamento silencioso de dados sensíveis:** um botão "Copiar resumo" construído só no frontend pode copiar um CPF ou dado restrito que deveria ter sido omitido *fail-closed* no servidor.

```mermaid
flowchart TB
    A["Backend: ResponseDTO + Controller\n@ResourceIdentity + @UISchema\n@ResourceReference + @MicroVisualization\n@DomainGovernance"] --> B["Backend: GET /{id}/surfaces/{surfaceId}/summary\nContextualSurfaceSummaryProjector\n+ visibleForAuthorities fail-closed\n+ sanitizeContextualSurfaceSummary"]
    B --> C["Resposta: ContextualSurfaceRead\nCache-Control: no-store\nsurfaceId + schemaPublication\ndata + destinations\n(+ _fieldAccess opcional do host/authz)"]
    C --> D["Angular: ResourceQuickViewService\nMescla x-ui.fieldAccess + _fieldAccess\nResolve @UiOption e microvisualizações\nSeleciona até 4 ações contextuais"]
    D --> E["Angular: PraxisQuickViewOverlayComponent\nCabeçalho 3 níveis + badge de status\nCorpo sem overlap + badge LGPD\nCopiar linha / Copiar resumo / IA / Detalhe"]
```

> [!IMPORTANT]
> **Regra central:** um cartão Quick View **não é** um despejo aleatório de colunas da tabela nem um mini-formulário técnico. Ele é uma **ficha executiva de inspeção instantânea** curada declarativamente no `ResponseDTO`, projetada *fail-closed* no servidor e materializada pelo runtime Angular em menos de 2 segundos.

---

## 2. As 4 regras essenciais do modelo mental

Antes de memorizar anotações ou códigos do `SemanticMetadataReviewer`, internalize estes quatro princípios:

1. **Identidade no topo, decisão no corpo — zero overlap:** `@ResourceIdentity` no `ResponseDTO` define o cabeçalho (`keyField`, `titleField`, `subtitleField`, `avatarField`) e as 2 a 3 linhas de enquadramento imediato (`metadataFields`). Os demais 4 a 8 campos decisórios recebem `@UISchema(quickViewVisible = true, quickViewOrder = 1..N)`. Nenhum campo pode aparecer em dois lugares ao mesmo tempo.
2. **Leitura compacta e *fail-closed* antes de abrir a gaveta:** superfícies `ITEM` do tipo `VIEW` ou `READ_PROJECTION` que retornam o `ResponseDTO` canônico ganham automaticamente o endpoint compacto `GET /{id}/surfaces/{surfaceId}/summary`. Ele projeta somente os campos do Quick View, aplica `@UISchema(visibleForAuthorities)` *fail-closed* e invoca `sanitizeContextualSurfaceSummary(...)` antes de qualquer dado sair do servidor.
3. **Zero códigos crus e zero ruído visual:** domínios fechados usam `@UiOption` ou `PraxisUiOptionEnum` com rótulos curtos em *Sentence case* PT-BR; entidades relacionadas usam o campo de nome resolvido com `@ResourceReference`; inteiros e contadores declaram `NumericFormat.INTEGER`.
4. **Cópia e navegação em 1 clique sem vazar LGPD:** cada linha copiável oferece cópia pontual, e o rodapé oferece `Copiar resumo`, `Perguntar à IA` (quando habilitado) e `Abrir detalhe`. Qualquer campo mascarado exibe o badge `LGPD`, bloqueia a cópia da linha e é omitido do resumo copiado.

---

## 3. Anatomia real do cartão Quick View no runtime Angular

Para curar o backend com precisão, vale enxergar exatamente como `ResourceQuickViewService` (`@praxisui/core`) e `PraxisQuickViewOverlayComponent` (`@praxisui/dialog`) transformam `/schemas/filtered` + `ContextualSurfaceRead` em interface:

```text
+----------------------------------------------------------------------+
| [AVATAR]  [icon] COLABORADORES  [#1042]  (• Ativo)               [x] |  <- Nível 1 (Eyebrow + Chave + Status)
|           Helena Vasconcelos de Albuquerque                          |  <- Nível 2 (titleField)
|           Analista de arquitetura de sistemas                        |  <- Nível 3 (subtitleField)
+----------------------------------------------------------------------+
|  [badge]  CPF                     •••.456.789-••    [LGPD]           |  <- Linhas 1..M: metadataFields
|  [apt]    Unidade                 Arquitetura de plataforma     [cp] |
|  [work]   Cargo                   Arquiteta de sistemas         [cp] |  <- Linhas M+1..N: quickViewVisible=true
|  [event]  Admissão                15/03/2021                    [cp] |     ordenados por quickViewOrder
|  [time]   Tempo de casa           1.826 dias                    [cp] |
|  [chart]  Alocação                [========--] 82% / 100%       [cp] |  <- @MicroVisualization inline/bar
+----------------------------------------------------------------------+
|  [tune] Transferir unidade   [edit] Editar cadastro   [>] Vínculos   |  <- Até 4 ações contextuais (ITEM)
+----------------------------------------------------------------------+
|  [Copiar resumo]  [IA]                           [Abrir detalhe ->]  |  <- Rodapé operacional
+----------------------------------------------------------------------+
```

### As 4 zonas materializadas pelo runtime

1. **Cabeçalho coeso em 3 níveis (`@ResourceIdentity` → `x-ui.resource.identity`):**
   - **Nível 1 (Eyebrow + Chave + Status):** exibe `[icon] CONTEXTO` (derivados de `@UiSurface` / `@ApiResource`), a pílula compacta do `keyField` (`[data-testid="quick-view-key-badge"]`, com deduplicação automática caso o valor da chave seja idêntico ao título) e o badge de status promovido (`[data-testid="quick-view-status-badge"]`) quando há campo de situação não mascarado (`valueKind === 'status'`, priorizando nomes de ciclo de vida como `status`/`situacao`/`estado` e excluindo `estadoCivil`). Ao promover esse campo (`promotedToHeader = true`), o componente remove-o de `visibleSummaryItems()` para não duplicá-lo no corpo `<dl>`. O `<praxis-resource-identity>` recebe `[showKey]="false"` para eliminar linhas órfãs entre o *eyebrow* e o título.
   - **Nível 2 (`titleField` + `avatarField`):** título humano principal acompanhado do avatar validado (`[data-testid="quick-view-avatar"]`) quando configurado.
   - **Nível 3 (`subtitleField`):** subtítulo contextual imediatamente abaixo do título.
2. **Corpo executivo (`summaryItems` em `[data-testid="quick-view-summary-list"]`):**
   - Quando há itens no corpo (`summaryItems.length > 0`), o componente `PraxisResourceIdentityComponent` oculta os chips de `metadata` do cabeçalho para impedir o efeito "boneca russa".
   - `ResourceQuickViewService.buildSummaryItems` monta as linhas em ordem estrita:
     1. **Linhas `1..M`:** campos de `@ResourceIdentity(metadataFields = {...})` não nulos, não ocultos e que não repitam o cabeçalho;
     2. **Linhas `M+1..N`:** campos com `@UISchema(quickViewVisible = true)` ordenados por `quickViewOrder` crescente (desempate por `order`).
   - Campos anotados com `@MicroVisualization` renderizam componentes inline (`[data-testid="quick-view-micro-vis-inline"]`) ou em barra (`[data-testid="quick-view-micro-vis-bar"]`).
3. **Barra de ações contextuais (`[data-testid="quick-view-contextual-actions"]`):**
   - A partir das superfícies `ITEM` autorizadas (`availability.allowed === true`), `ResourceQuickViewService.buildContextualActions` seleciona até **4** ações adicionais, excluindo a superfície de preview ativa, o destino primário de `"Abrir detalhe"` e superfícies genéricas de leitura redundantes (`detail`, `view`, `item` ou mesmo `path`).
   - Prioridade de ordenação: `PARTIAL_FORM` (`1`) → `FORM` (`2`) → `VIEW` / `READ_PROJECTION` (`3`) → demais (`4`), desempatando por `order`.
   - Cada botão é renderizado com `.pdx-quick-view__contextual-btn` e `[attr.data-surface-id]`/`[attr.data-surface-kind]`; ao clicar, `openSurfaceFromActivePreview(surfaceId)` fecha o popover e abre diretamente a superfície escolhida.
4. **Rodapé, cópia e proteção LGPD fail-closed:**
   - **Cópia por linha (`.pdx-quick-view__copy-btn`):** ícone discreto exibido em `:hover` / `:focus-within` (ou modo mobile), com confirmação visual (`data-copied="true"`) por `1800ms`.
   - **Cópia do resumo (`[data-testid="quick-view-copy-summary"]`):** copia uma ficha multi-linha estruturada com cabeçalho e itens não mascarados.
   - **Perguntar à IA (`[data-testid="quick-view-ask-ai"]`):** aciona o assistente operacional já contextualizado no registro, quando habilitado no host.
   - **Abrir detalhe (`[data-testid="quick-view-open-detail"]`):** revalida `recordOpen` e abre a superfície completa (`drawer` ou `modal`).
   - **Proteção LGPD Fail-Closed:** `ResourceQuickViewService` mescla `x-ui.fieldAccess` do schema com a projeção *row-level* `_fieldAccess` da resposta e também detecta tokens mascarados (`••` / `**`). Qualquer campo bloqueado ou mascarado exibe o badge **`LGPD`** (`[data-testid="quick-view-masked-indicator"]`), recebe `copyable = false`, oculta o botão de cópia da linha e **é omitido do texto gerado por `Copiar resumo`**.

---

## 4. Antes vs. Depois: ficha improvisada vs. curadoria executiva canônica

### Antes (anti-pattern)

O DTO abaixo compila, mas falha na curadoria executiva e é bloqueado pelo `SemanticMetadataReviewer`:

```java
// ANTI-PATTERN: overlap de identidade, código cru, sem @ResourceReference e sem NumericFormat.INTEGER
@ResourceIdentity(
        keyField = "id",
        titleField = "fullName",
        metadataFields = {"id", "fullName", "salutation"} // repete cabeçalho + campo protocolar de baixo valor
)
public class BadEmployeeDTO {
    private Long id;
    @UISchema(label = "Nome", quickViewVisible = true, quickViewOrder = 1) // repete titleField
    private String fullName;
    private String salutation;   // "Sra." no topo do cartão
    private Long departmentId;   // FK numérica bruta sem campo humano
    @UISchema(label = "Dias", quickViewVisible = true, quickViewOrder = 2)
    private Integer tenureDays;  // sem NumericFormat.INTEGER -> risco de exibir 1.826,00
    @UISchema(label = "Status", quickViewVisible = true, quickViewOrder = 3)
    private String status;       // código cru "ACTIVE" sem @UiOption / tone
}
```

### Depois (exemplo canônico compilável Java 21)

O exemplo abaixo é autossuficiente, compila com Java 21, passa com **0 erros e 0 avisos** em `SemanticMetadataReviewer.reviewResourceController(...)` e demonstra a projeção compacta via `ContextualSurfaceSummaryProjector`:

```java
package com.example.workforce.quickview;

import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.annotation.DraftCleared;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.MicroVisualization;
import org.praxisplatform.uischema.annotation.MicroVisualizationKind;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.ResourceReference;
import org.praxisplatform.uischema.annotation.ResourceState;
import org.praxisplatform.uischema.annotation.TableView;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.option.PraxisUiOptionEnum;
import org.praxisplatform.uischema.surface.ContextualSurfaceSummaryProjector;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

public final class EmployeeQuickViewExample {

    private EmployeeQuickViewExample() {
    }

    public enum EmploymentStatus implements PraxisUiOptionEnum {
        ACTIVE("ACTIVE", "Ativo", "check_circle", QuickFilterTone.SUCCESS),
        ON_LEAVE("ON_LEAVE", "Afastado", "pause_circle", QuickFilterTone.WARNING),
        SECONDED("SECONDED", "Cedido", "swap_horiz", QuickFilterTone.INFO);

        private final String value;
        private final String label;
        private final String icon;
        private final QuickFilterTone tone;

        EmploymentStatus(String value, String label, String icon, QuickFilterTone tone) {
            this.value = value;
            this.label = label;
            this.icon = icon;
            this.tone = tone;
        }

        @Override public String value() { return value; }
        @Override public String label() { return label; }
        @Override public String icon() { return icon; }
        @Override public QuickFilterTone tone() { return tone; }
    }

    @ResourceIdentity(
            keyField = "id",
            titleField = "fullName",
            displayLabelField = "fullName",
            subtitleField = "roleTitle",
            metadataFields = {"taxId", "departmentName"}
    )
    @TableView(
            columns = {"id", "fullName", "departmentName", "status", "hireDate", "tenureDays"},
            pinnedStart = {"id", "fullName"},
            pinnedEnd = {"status"}
    )
    public record EmployeeProfileDTO(
            @DraftCleared
            @Schema(description = "Identificador único do colaborador.", accessMode = Schema.AccessMode.READ_ONLY)
            @UISchema(label = "Código", icon = "tag", numericFormat = NumericFormat.INTEGER, readOnly = true)
            Long id,

            @Schema(description = "Nome civil completo do colaborador.")
            @UISchema(label = "Nome completo", icon = "person")
            @ResourceReference(
                    resourceKey = "workforce.employees",
                    valueField = "id",
                    surfaceId = "detail",
                    previewSurfaceId = "hero-profile",
                    detailPresentation = "drawer"
            )
            String fullName,

            @Schema(description = "Título funcional principal ocupado atualmente.")
            @UISchema(label = "Cargo atual", icon = "work")
            String roleTitle,

            @DraftCleared
            @Schema(description = "Cadastro de Pessoa Física do colaborador.", accessMode = Schema.AccessMode.READ_ONLY)
            @DomainGovernance(preset = DomainGovernancePreset.LGPD_PERSONAL_ID)
            @UISchema(
                    label = "CPF",
                    icon = "badge",
                    visibleForAuthorities = {"ROLE_HR_READ", "ROLE_HR_ADMIN"}
            )
            String taxId,

            @Schema(description = "Identificador técnico da unidade de lotação.", accessMode = Schema.AccessMode.READ_ONLY)
            @UISchema(label = "Código da unidade", hidden = true, tableHidden = true, formHidden = true)
            Long departmentId,

            @Schema(description = "Nome da unidade organizacional de lotação atual.")
            @UISchema(label = "Unidade", icon = "apartment")
            @ResourceReference(
                    resourceKey = "workforce.departments",
                    valueField = "departmentId",
                    surfaceId = "detail",
                    previewSurfaceId = "department-card",
                    detailPresentation = "drawer"
            )
            String departmentName,

            @ResourceState(initialStates = {"ACTIVE"}, putMutableStates = {"ACTIVE", "ON_LEAVE"})
            @Schema(description = "Situação funcional vigente do colaborador.")
            @UISchema(
                    label = "Situação",
                    icon = "verified",
                    preset = UISchemaPreset.ENTERPRISE_STATUS,
                    controlType = FieldControlType.SELECT,
                    optionEnum = EmploymentStatus.class,
                    quickViewVisible = true,
                    quickViewOrder = 1
            )
            String status,

            @Schema(description = "Data oficial de admissão na organização.")
            @UISchema(
                    label = "Data de admissão",
                    icon = "event",
                    controlType = FieldControlType.DATE_PICKER,
                    quickViewVisible = true,
                    quickViewOrder = 2
            )
            LocalDate hireDate,

            @Schema(description = "E-mail corporativo institucional do colaborador.")
            @UISchema(
                    label = "E-mail corporativo",
                    icon = "email",
                    controlType = FieldControlType.EMAIL_INPUT,
                    quickViewVisible = true,
                    quickViewOrder = 3
            )
            String workEmail,

            @Schema(description = "Total de dias corridos desde a admissão.", accessMode = Schema.AccessMode.READ_ONLY)
            @UISchema(
                    label = "Tempo de casa",
                    icon = "timelapse",
                    numericFormat = NumericFormat.INTEGER,
                    readOnly = true,
                    quickViewVisible = true,
                    quickViewOrder = 4
            )
            Integer tenureDays,

            @Schema(description = "Percentual de alocação atual frente à meta semanal.", accessMode = Schema.AccessMode.READ_ONLY)
            @UISchema(
                    label = "Alocação",
                    icon = "donut_large",
                    numericFormat = NumericFormat.INTEGER,
                    readOnly = true,
                    quickViewVisible = true,
                    quickViewOrder = 5
            )
            @MicroVisualization(
                    kind = MicroVisualizationKind.BULLET,
                    valueExpr = "allocationPercent",
                    targetExpr = "allocationTargetPercent",
                    tone = "info",
                    fallbackText = "Alocação indisponível"
            )
            Integer allocationPercent,

            @Schema(description = "Meta de alocação semanal em percentual.", accessMode = Schema.AccessMode.READ_ONLY)
            @UISchema(label = "Meta de alocação", hidden = true, tableHidden = true, formHidden = true)
            Integer allocationTargetPercent
    ) {
    }

    public static final class EmployeeFilterDTO implements GenericFilterDTO {
        @Filterable(operation = Filterable.FilterOperation.EQUAL)
        @Schema(description = "Filtra colaboradores pela situação funcional vigente.")
        @UISchema(label = "Situação", controlType = FieldControlType.SELECT, optionEnum = EmploymentStatus.class)
        private String status;

        @Filterable(operation = Filterable.FilterOperation.GREATER_OR_EQUAL)
        @Schema(description = "Filtra colaboradores com tempo de casa mínimo em dias.")
        @UISchema(label = "Tempo de casa mínimo", numericFormat = NumericFormat.INTEGER)
        private Integer minTenureDays;

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Integer getMinTenureDays() { return minTenureDays; }
        public void setMinTenureDays(Integer minTenureDays) { this.minTenureDays = minTenureDays; }
    }

    @RestController
    @RequestMapping("/api/workforce/employees")
    @ApiResource(
            value = "/api/workforce/employees",
            resourceKey = "workforce.employees",
            title = "Colaboradores",
            description = "Cadastro corporativo de colaboradores e lotações vigentes.",
            icon = "badge",
            quickFilters = {
                    @QuickFilter(
                            id = "active-employees",
                            label = "Ativos",
                            icon = "check_circle",
                            tone = QuickFilterTone.SUCCESS,
                            defaultActive = true,
                            criteria = @FilterCriterion(field = "status", values = "ACTIVE")
                    ),
                    @QuickFilter(
                            id = "veteran-employees",
                            label = "Mais de 3 anos",
                            icon = "timelapse",
                            tone = QuickFilterTone.INFO,
                            criteria = @FilterCriterion(field = "minTenureDays", number = 1095)
                    )
            }
    )
    public static class EmployeeProfileController {

        @GetMapping("/{id}")
        @UiSurface(
                id = "detail",
                kind = SurfaceKind.VIEW,
                scope = SurfaceScope.ITEM,
                title = "Ficha completa",
                description = "Visão 360° completa do colaborador."
        )
        public EmployeeProfileDTO getById(@PathVariable Long id) {
            return null;
        }

        @GetMapping("/{id}/profile")
        @UiSurface(
                id = "hero-profile",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Resumo executivo",
                description = "Projeção executiva do colaborador para Quick View."
        )
        public EmployeeProfileDTO getHeroProfile(@PathVariable Long id) {
            return null;
        }
    }

    public static Map<String, Object> projectCompactSummary(
            EmployeeProfileDTO dto,
            Set<String> principalAuthorities
    ) {
        ContextualSurfaceSummaryProjector.ProjectionPlan plan =
                ContextualSurfaceSummaryProjector.planFor(
                        EmployeeProfileController.class,
                        EmployeeProfileDTO.class,
                        "id"
                );
        return plan.project(dto, principalAuthorities, (field, rawValue, authorities) -> {
            if ("taxId".equals(field.name()) && !authorities.contains("ROLE_HR_ADMIN")) {
                return ContextualSurfaceSummaryProjector.FieldDecision.keep("•••.456.789-••");
            }
            return ContextualSurfaceSummaryProjector.FieldDecision.keep(rawValue);
        });
    }
}
```

### Wire-JSON real emitido por `GET /{id}/surfaces/{surfaceId}/summary`

Quando o runtime consulta `GET /api/workforce/employees/1042/surfaces/hero-profile/summary`, o starter devolve `ContextualSurfaceRead` com `Cache-Control: no-store`:

```json
{
  "surfaceId": "hero-profile",
  "schemaPublication": "42:sha256:9f86d081884c7d65",
  "data": {
    "id": 1042,
    "fullName": "Helena Vasconcelos de Albuquerque",
    "roleTitle": "Analista de arquitetura de sistemas",
    "taxId": "•••.456.789-••",
    "departmentName": "Arquitetura de plataforma",
    "status": "ACTIVE",
    "hireDate": "2021-03-15",
    "workEmail": "helena.albuquerque@example.org",
    "tenureDays": 1826,
    "allocationPercent": 82,
    "departmentId": 14,
    "allocationTargetPercent": 100
  },
  "destinations": {
    "resourceKey": "workforce.employees",
    "resourcePath": "/api/workforce/employees",
    "group": "workforce",
    "resourceId": 1042,
    "surfaces": [
      {
        "id": "hero-profile",
        "resourceKey": "workforce.employees",
        "kind": "READ_PROJECTION",
        "scope": "ITEM",
        "title": "Resumo executivo",
        "description": "Projeção executiva do colaborador para Quick View.",
        "intent": "read",
        "icon": "badge",
        "operationId": "getHeroProfile",
        "path": "/api/workforce/employees/{id}/profile",
        "method": "GET",
        "schemaId": "workforce-employees-hero-profile-response",
        "schemaUrl": "/schemas/filtered?path=/api/workforce/employees/{id}/profile&operation=get&schemaType=response",
        "responseCardinality": "OBJECT",
        "availability": {
          "allowed": true,
          "reason": null,
          "metadata": {}
        },
        "order": 1,
        "tags": ["workforce"],
        "relatedResource": null,
        "contextualReadPath": "/api/workforce/employees/{id}/surfaces/hero-profile/summary"
      },
      {
        "id": "detail",
        "resourceKey": "workforce.employees",
        "kind": "VIEW",
        "scope": "ITEM",
        "title": "Ficha completa",
        "description": "Visão 360° completa do colaborador.",
        "intent": "read",
        "icon": "person",
        "operationId": "getById",
        "path": "/api/workforce/employees/{id}",
        "method": "GET",
        "schemaId": "workforce-employees-detail-response",
        "schemaUrl": "/schemas/filtered?path=/api/workforce/employees/{id}&operation=get&schemaType=response",
        "responseCardinality": "OBJECT",
        "availability": {
          "allowed": true,
          "reason": null,
          "metadata": {}
        },
        "order": 2,
        "tags": ["workforce"],
        "relatedResource": null,
        "contextualReadPath": "/api/workforce/employees/{id}/surfaces/detail/summary"
      }
    ]
  },
  "_fieldAccess": {
    "taxId": {
      "visible": true,
      "writable": false,
      "masked": true,
      "maskStrategy": "MASK_PARTIAL",
      "revealable": false,
      "reason": "LGPD_PERSONAL_ID"
    }
  }
}
```

> **Nota sobre `_fieldAccess`:** `SurfaceCatalogService.readContextualSurface(...)` retorna `fieldAccess = null` por padrão (omitido na serialização por `@JsonInclude(NON_EMPTY)` em `ContextualSurfaceRead`). O bloco `_fieldAccess` acima ilustra um payload enriquecido pelo host ou pela camada `praxis-authz-*` via `ContextualSurfaceRead.withFieldAccess(...)`, com valores ilustrativos de `maskStrategy` e `reason`.

Observe dois detalhes sutis produzidos automaticamente pelo `ContextualSurfaceSummaryProjector` sobre `EmployeeProfileDTO`:

- **`departmentId` e `allocationTargetPercent`** estão marcados como `hidden = true`, mas **entram automaticamente em `data`** com o papel `FieldRole.COMPANION_VALUE` porque são referenciados, respectivamente, por `@ResourceReference(valueField = "departmentId")` e por `@MicroVisualization(targetExpr = "allocationTargetPercent")`.
- **`taxId`** declara `visibleForAuthorities = {"ROLE_HR_READ", "ROLE_HR_ADMIN"}`: um usuário sem essas authorities recebe o mapa **sem a chave `taxId`** (*fail-closed*); um usuário com `ROLE_HR_READ` recebe o valor mascarado pelo `ContextualSurfaceFieldSanitizer` (e `_fieldAccess.taxId.masked = true` quando o host/camada `praxis-authz-*` anexa `_fieldAccess` via `withFieldAccess(...)`).

| Aspecto | Antes (ficha improvisada) | Depois (curadoria executiva canônica) |
|---|---|---|
| **Identidade e corpo** | Repete `id` e `fullName` no cabeçalho e no corpo | Zero overlap verificado pelo `SemanticMetadataReviewer` |
| **Códigos de domínio** | Exibe `"ACTIVE"` e `departmentId = 14` | Exibe badge `"Ativo"` (verde) e link `"Arquitetura de plataforma"` |
| **Formatação numérica** | `tenureDays` pode renderizar casas decimais | `NumericFormat.INTEGER` → `1.826` |
| **Governança LGPD** | Risco de exibir/copiar CPF sem controle | `visibleForAuthorities` *fail-closed* + `_fieldAccess` + badge `LGPD` bloqueando cópia |
| **Payload de rede** | Carrega DTO inteiro + coleções agregadas no hover | `ContextualSurfaceRead` compacto com `Cache-Control: no-store` |

---

## 5. Os 8 Pilares da Curadoria Executiva (`Quick View Curation Gate`)

### Pilar 1 — Identidade única e proibição absoluta de overlap
- Declare `@ResourceIdentity` como fonte única na classe `ResponseDTO` (opcional no Controller ou em `@ApiResource(identity = ...)`; se declarado em ambos, todos os atributos devem ser idênticos).
- Preencha `keyField`, `titleField` e `subtitleField` com propriedades reais do DTO (opcionalmente `avatarField` e `displayLabelField`).
- **Nunca** repita `keyField`, `titleField`, `subtitleField` ou `avatarField` em `metadataFields`.
- **Nunca** marque um campo listado em `@ResourceIdentity` com `@UISchema(quickViewVisible = true)`.
- Evite atribuir `@DomainGovernance` restritivo (`LGPD_SENSITIVE_DATA`, `SECURITY_CREDENTIAL`, `CONFIDENTIAL_FINANCIAL`, `RESTRICTED` ou `CONFIDENTIAL`) ou `visibleForAuthorities` mais restrito que `keyField` no próprio `titleField` — caso contrário o `SemanticMetadataReviewer` emite o aviso `resource-identity-title-restricted`, pois usuários restritos veriam um cabeçalho sem título.

### Pilar 2 — Hierarquia executiva (`metadataFields` = topo; `quickViewOrder = 1..8` = corpo)
- **`metadataFields` (2 a 3 campos de enquadramento imediato; ou 1 a 3 quando o DTO possui apenas 1 escalar elegível além do cabeçalho):**
  - *Colaborador / Pessoa:* `{"taxId", "departmentName"}` ou `{"taxId", "ageYears"}`;
  - *Alocação / Vínculo:* `{"departmentName", "employmentRegime", "category"}`;
  - *Cargo / Função:* `{"positionType", "occupationCode"}`;
  - *Unidade / Organização:* `{"legalName", "phone", "email"}`.
- **`quickViewVisible = true` (4 a 8 campos com `quickViewOrder = 1..N` sequencial):**
  1. **`quickViewOrder = 1` — Situação operacional:** campo de status com `UISchemaPreset.ENTERPRISE_STATUS` + `tone` (também promovido ao cabeçalho);
  2. **`quickViewOrder = 2..3` — Papel, classificação ou contexto estrutural:** tipo de vínculo, cargo, categoria ou escolaridade resolvidos;
  3. **`quickViewOrder = 4..5` — Marcos temporais, vigência ou contato direto:** `hireDate`, `effectiveFrom`, `effectiveTo`, `workEmail`, `mobilePhone`;
  4. **`quickViewOrder = 6..8` — Indicadores quantitativos e microvisualizações:** `tenureDays`, `weeklyHours`, `availableSlots`, `allocationPercent` com `@MicroVisualization`.
- **O que é proibido promover ao Quick View:**
  - Campos protocolares de baixo valor decisório (ex.: pronome de tratamento `"Sra."` no topo);
  - Campos majoritariamente nulos ou constantes em quase toda a base (ex.: `notes` livres, país padrão único, UF isolada sem município);
  - Chaves estrangeiras numéricas brutas (`companyId`, `departmentId`, `managerId`) no lugar do campo humano resolvido (`companyName`, `departmentName`, `managerName`).

### Pilar 3 — Tradução semântica obrigatória (`@UiOption` / `PraxisUiOptionEnum` vs. `OptionSource`)
Nenhum campo exibido no Quick View, tabela ou gaveta 360° deve apresentar códigos técnicos crus:

- **Domínios fechados estáveis:** declare `controlType = FieldControlType.SELECT` com `optionItems = {@UiOption(...)}` **ou** `optionEnum = MeuEnum.class` (mutuamente exclusivos; não use a string legada `options = "..."`). Redija `label` em *Sentence case* PT-BR preservando siglas (`CPF`, `CBO`, `LGPD`), curto (`<= 36` caracteres, verificado automaticamente pelo `SemanticMetadataReviewer`), sem ponto final e com `icon` em `snake_case` minúsculo. O `ResourceQuickViewService` traduz `rawValue -> option.label` tanto na tela quanto em `Copiar resumo`.
- **Catálogos dinâmicos ou entidades relacionadas:** exponha o campo humano resolvido (`departmentName`) com `@ResourceReference(...)` e vincule o campo de edição/filtro via `OptionSourceDescriptor` (veja [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md)).

### Pilar 4 — Formatação numérica estrita (`NumericFormat.INTEGER`)
Contadores de dias, idades, jornadas inteiras, anos e quantidades de vagas nunca devem exibir casas decimais artificiais (`1.826,00`). Declare `numericFormat = NumericFormat.INTEGER` no `@UISchema` desses atributos. O runtime `@praxisui/core` também preserva `precision = 0` por padrão para propriedades OpenAPI `integer` (`int32`/`int64`).

### Pilar 5 — Ícones semânticos e status com `tone`
- Declare `icon = "..."` em `snake_case` minúsculo (Material Icons: `verified`, `badge`, `work`, `event`, `email`, `smartphone`, `apartment`, `timelapse`, `schedule`) em todos os campos de `metadataFields` e `quickViewVisible = true` para criar âncoras visuais imediatas no `<dl class="pdx-quick-view__summary-list">`.
- Todo campo com `UISchemaPreset.ENTERPRISE_STATUS` e `optionItems` / `PraxisUiOptionEnum` deve definir `tone` (`QuickFilterTone.SUCCESS`, `WARNING`, `DANGER`, `INFO`, `NEUTRAL`) nas opções; omitir `tone` em `optionItems` gera o aviso `quick-view-status-missing-tone`.

### Pilar 6 — Navegação cross-resource e auto-referência em 1 clique (`@ResourceReference`)
- O `titleField` do próprio recurso deve declarar auto-referência `@ResourceReference(resourceKey = "<resourceKey do próprio recurso>", valueField = "<keyField>", surfaceId = "detail", previewSurfaceId = "<surface de preview>", detailPresentation = "drawer")`.
- Todo campo humano que representa outro recurso (`departmentName`, `managerName`, `positionName`) deve declarar `@ResourceReference` apontando para o `resourceKey`, `valueField`, `surfaceId` e `previewSurfaceId` do destino, com `detailPresentation` igual a `"drawer"` ou `"modal"`.

### Pilar 7 — Projeções tabulares, estados e visões especializadas (`schemaType=response`)
- **`@TableView(columns = {...}, pinnedStart = {...}, pinnedEnd = {...})`:** define em um único ponto as colunas visíveis por padrão (`x-ui.tableOrder` e `x-ui.pinned`), ocultando automaticamente as demais (`x-ui.tableHidden = true`).
- **`@ResourceState`:** marca o campo de ciclo de vida (`initialStates`, `putMutableStates`), integrando-se com `EntityLookupDescriptor.directoryBuilderFromDto(...)`.
- **`@DraftCleared`:** marca chaves únicas e identificadores que devem ser limpos em `duplicate-draft` (`x-ui.draftCleared = true`).
- **`@ResourceProgression`, `@ResourceTimeline`, `@ResourceTimelineLanes` e `@ResourceSchedule`:** publicam contratos estruturais de visões especializadas (`x-ui.progression`, `x-ui.timeline`, `x-ui.timelineLanes`, `x-ui.schedule`) exclusivamente na variante `schemaType=response` de `/schemas/filtered`.

### Pilar 8 — Validação nativa determinística (`SemanticMetadataReviewer` e `PraxisExpressionStaticValidator`)
Em tempo de teste JUnit, `SemanticMetadataReviewer.review(dtoClass)` e `reviewResourceController(controllerClass, responseDtoClass, filterDtoClass)` aplicam o gate completo antes mesmo de subir o servidor:

| Código de issue | Severidade | O que detecta |
|---|---|---|
| `resource-identity-missing` / `resource-identity-subtitle-missing` | `ERROR` | Falta de `@ResourceIdentity`, `keyField`, `titleField` ou `subtitleField` |
| `resource-identity-controller-dto-mismatch` | `ERROR` | Divergência entre `@ResourceIdentity` no Controller e no `ResponseDTO` |
| `resource-identity-field-missing` | `ERROR` | Campo citado em `@ResourceIdentity` não existe no DTO |
| `resource-identity-metadata-duplicate` / `resource-identity-metadata-repeats-header-field` | `ERROR` | Duplicidade em `metadataFields` ou repetição de campos do cabeçalho |
| `resource-identity-metadata-count-out-of-range` | `ERROR` | Quantidade de `metadataFields` fora da faixa executiva (`2..3`, ou `1..3` quando há apenas 1 escalar elegível) |
| `quick-view-repeats-identity-field` / `quick-view-field-count-out-of-range` | `ERROR` | Overlap entre `quickViewVisible = true` e `@ResourceIdentity`, ou contagem fora da faixa (`4..8`) |
| `resource-identity-title-restricted` / `quick-view-status-missing-tone` | `WARNING` | `titleField` com governança restrita ou campo `ENTERPRISE_STATUS` com `optionItems` sem `tone` |
| `resource-reference-value-field-missing` / `resource-reference-preview-surface-missing` / `resource-reference-detail-presentation-invalid` | `ERROR` | `valueField` inexistente, `previewSurfaceId` em branco ou `detailPresentation` fora de `drawer`/`modal` |
| `title-field-self-reference-missing` / `resource-reference-surface-unresolved` | `ERROR` | `titleField` sem auto-referência ou `surfaceId`/`previewSurfaceId` ausente das surfaces de leitura do Controller |
| `tableview-columns-empty` / `tableview-column-duplicate` / `tableview-column-unknown` / `tableview-pinned-conflict` | `ERROR` | Inconsistências de colunas ou fixação em `@TableView` |
| `uischema-options-source-conflict` / `uischema-option-duplicate-value` / `uischema-option-label-looks-like-sentence` / `uischema-option-icon-invalid` | `ERROR` | Múltiplas fontes de opções estáticas, valores duplicados, rótulos inválidos ou ícones fora de `snake_case` |

Expressões em `@CalculationMemory`, `@MicroVisualization` e `conditionalReadOnly` são validadas estaticamente em paralelo por `PraxisExpressionStaticValidator` (veja [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md)).

---

## 6. Leitura contextual compacta, segurança LGPD e performance da gaveta 360°

### Como funciona `GET /{id}/surfaces/{surfaceId}/summary`

```mermaid
sequenceDiagram
    participant UI as Angular<br/>QuickView
    participant Ctrl as Query<br/>Controller
    participant Cat as Surface<br/>Catalog
    participant Fence as OpenAPI<br/>Fence
    participant Svc as QueryService<br/>+ Projector

    UI->>Ctrl: GET /{id}/surfaces/{surfaceId}/summary
    Ctrl->>Cat: readContextualSurface(<br/>key, id, surfaceId, authorizedRead)
    Cat->>Fence: admitContextualReadPublication()
    Note over Cat: Valida surface ITEM (contextualReadPath<br/>e requiredAuthorities) antes do banco
    Cat->>Ctrl: executa lambda authorizedRead
    Ctrl->>Svc: assertContextualSurfaceReadScope(surfaceId)<br/>(em memória, antes do JDBC)
    Svc->>Svc: findById + Projector<br/>+ visibleForAuthorities + sanitize
    Cat->>Cat: materializeItemSurfaces<br/>(só permitidas, sem filhos)
    alt Superfície indisponível após materialização
        Cat-->>UI: 403 Forbidden<br/>(Contextual read unavailable)
    else Superfície disponível
        Cat->>Fence: fence.verify()
        alt Publicação OpenAPI mudou
            Fence-->>UI: 503 Service Unavailable<br/>GOVERNED_OPENAPI_PUBLICATION_UNAVAILABLE
        else Publicação consistente
            Ctrl-->>UI: 200 OK (Cache-Control: no-store)<br/>ContextualSurfaceRead (data + destinations,<br/>_fieldAccess opcional via withFieldAccess)
        end
    end
```

### Quando `contextualReadPath` é publicado automaticamente

O `AnnotationDrivenSurfaceDefinitionRegistry` publica automaticamente `{resourcePath}/{id}/surfaces/{surfaceId}/summary` quando **todas** as condições abaixo são verdadeiras:

1. A `@UiSurface` não é uma superfície de recurso filho (`relatedResource == null`);
2. `scope == SurfaceScope.ITEM`, método HTTP `GET`, cardinalidade `OBJECT` e `kind` igual a `VIEW` ou `READ_PROJECTION`;
3. `surfaceId` casa com `[A-Za-z0-9_-]+`;
4. O Controller estende `AbstractResourceQueryController` e herda o mapeamento `ITEM_SURFACE_SUMMARY_SUBPATH`;
5. O tipo de retorno da operação (desembrulhando `ResponseEntity` e `RestApiResponse`) é exatamente o `ResponseDTO` canônico do Controller.

`@UiSurface(contextualReadPath = "...")` explícito fica reservado para projeções customizadas que retornam um DTO diferente do `ResponseDTO` canônico e expõem um endpoint `GET` próprio no mesmo Controller (validado em startup com `contextualSurfaceRead(...)`).

### Como `ContextualSurfaceSummaryProjector` seleciona os campos

O plano de projeção (`ProjectionPlan`, cacheado por `(controllerClass, dtoClass, fallbackIdField)`) seleciona e ordena as propriedades do DTO em cinco papéis (`FieldRole`):

1. `IDENTITY_KEY`: `identity.keyField()` (ou `fallbackIdField` / `"id"`);
2. `IDENTITY_HEADER`: `titleField`, `displayLabelField`, `subtitleField`, `avatarField`;
3. `IDENTITY_METADATA`: campos listados em `identity.metadataFields()`;
4. `SUMMARY_ITEM`: campos com `@UISchema(quickViewVisible = true)` ordenados por `quickViewOrder`, `order` e ordem de declaração. Se **nenhum** campo tiver `quickViewVisible = true`, o projetor faz *fallback* para até **8** campos com `@UISchema(tableHidden = false)`;
5. `COMPANION_VALUE`: campos auxiliares referenciados por `@ResourceReference(valueField = ...)` e identificadores usados nas expressões de `@MicroVisualization` de qualquer campo já selecionado.

Na execução de `plan.project(dto, principalAuthorities, sanitizer)`, propriedades `null` são omitidas, `@UISchema(visibleForAuthorities)` é aplicado *fail-closed* (se o usuário não possui nenhuma authority declarada, o campo é descartado) e o host pode centralizar mascaramento ou omissão LGPD sobrescrevendo `BaseResourceQueryService.sanitizeContextualSurfaceSummary(...)`. Quando o host ou a camada de autorização aplica mascaramento *row-level*, os metadados por campo são anexados via `ContextualSurfaceRead.withFieldAccess(...)` usando `FieldAccessProjection.masked(...)` (ou `.readOnly(...)` / `.hidden(...)`). Além disso, `assertContextualSurfaceReadScope(surfaceId)` executa em memória antes de abrir a transação JPA/JDBC, bloqueando chamadas fora de escopo ou cross-tenant antes de adquirir conexão do pool.

### Governança de publicação OpenAPI e consistência de schema

- Quando a publicação OpenAPI do host é governada, `SurfaceCatalogService.readContextualSurface(...)` captura um *fence* (`admitContextualReadPublication()`) antes de ler o item e volta a validá-lo (`fence.verify()`) antes de responder. Autorização, projeção de campos e avaliação dos destinos rodam fora do lock dos documentos.
- Se a publicação local mudar entre a admissão e a verificação final, a leitura falha *fail-closed* com **HTTP 503** e código `GOVERNED_OPENAPI_PUBLICATION_UNAVAILABLE`.
- Cada verificação independente atesta o papel e o catálogo PostgreSQL e lê a publicação na mesma transação. O host pode fornecer um `DataSourceTransactionManager` para leituras independentes ao construir `BulkExecutionInfrastructure` (usando a mesma instância de `DataSource` operacional cuja sessão JDBC atende à atestação); chamadas dentro de escopos transacionais do host (ou hosts sem vínculo JDBC dedicado) usam o gerenciador operacional do host.
- A resposta inclui `Cache-Control: no-store` e o campo `schemaPublication`. No Angular, o `@praxisui/core` só reutiliza o schema em cache quando o cabeçalho `X-Praxis-Schema-Publication` de `/schemas/filtered` coincide com a revisão confirmada em `schemaPublication`. Ao clicar em **Abrir detalhe**, o runtime revalida novamente as permissões da superfície de destino.

### Performance da gaveta 360° e descoberta sem `enrichResponses` duplicado

- **`assertItemAccessible(id)` na descoberta de item:** nos endpoints `GET /{id}/surfaces`, `GET /{id}/actions`, `GET /{id}/capabilities` e na consulta de recursos filhos relacionados, `AbstractResourceQueryController` delega a `service.assertItemAccessible(id)` quando o serviço estende `AbstractBaseQueryResourceService`. A implementação padrão carrega apenas a entidade via `findEntityById(id)` (validando `404` e `assertEntityAccessAllowed` para `403`) e semeia o `ResourceStateSnapshotScope` compartilhado **sem** executar `toResourceRepresentation` nem `enrichResponses`.
  - *Atenção:* se o serviço do host sobrescrever `findById(ID)`, `AbstractBaseQueryResourceService.assertItemAccessible(id)` faz fallback seguro para `findById(id)` para não ignorar validações customizadas do host. Prefira estender `assertEntityAccessAllowed(E)` ou `enrichResponses(...)` em vez de sobrescrever `findById(ID)` sem necessidade.
- **Reuso de payload (`sameAsItemEndpoint`):** no `ResourceRecordOpenService`, quando uma superfície `VIEW` / `READ_PROJECTION` aponta para o mesmo endpoint canônico `GET /{id}`, o payload já carregado é reutilizado sem segunda chamada HTTP.
- **Deduplicação in-flight no frontend:** `ResourceDiscoveryService.getCapabilitiesByUrl` deduplica requisições concorrentes equivalentes (`shareReplay({ bufferSize: 1, refCount: true })` + limpeza em `finalize`), evitando rajadas de HTTP ao abrir tabelas e gavetas 360°.

---

## 7. Quando usar (e quando NÃO usar) Quick View 360° e leitura contextual compacta

| Cenário | Decisão recomendada | Motivo |
|---|---|---|
| **Inspeção rápida de registro em tabela, lista, gráfico ou link cross-resource** | **Usar** Quick View com `@ResourceIdentity` + `4..8` campos `quickViewVisible = true` | Responde às 4 perguntas decisórias em < 2s sem navegar para outra rota. |
| **Projeção `VIEW`/`READ_PROJECTION` retornando o `ResponseDTO` canônico** | **Usar** a leitura contextual compacta automática (`/{id}/surfaces/{surfaceId}/summary`) | Evita trafegar o DTO completo e garante projeção + LGPD *fail-closed* com `Cache-Control: no-store`. |
| **Projeção reduzida com DTO próprio distinto do `ResponseDTO` principal** | **Usar** `@UiSurface(contextualReadPath = "...")` apontando para endpoint `GET` dedicado que delega a `contextualSurfaceRead(...)` | Mantém o mesmo *fence* de publicação, `Cache-Control: no-store` e catálogo de destinos. |
| **Edição completa de formulário, anexos ou fluxos com múltiplas seções** | **NÃO usar** Quick View como substituto — abrir superfície `FORM` / `VIEW` em gaveta (`drawer`) ou `modal` | Quick View é ficha de leitura instantânea, não formulário de entrada de dados. |
| **Ação de negócio mutável (aprovar, cancelar, estornar)** | **NÃO colocar** mutação na leitura contextual — publicar `@WorkflowAction` ou `@ResourceIntent` (`PARTIAL_FORM`) | Leitura contextual é estritamente `GET` idempotente e sem efeitos colaterais. |

---

## 8. Checklist de revisão de PR e fronteira de responsabilidades

### Checklist objetivo para revisão de PR

- [ ] `@ResourceIdentity` está declarado no `ResponseDTO` (sem divergência com o Controller) com `keyField`, `titleField`, `subtitleField` e `2..3` `metadataFields`?
- [ ] Nenhum campo do cabeçalho (`keyField`, `titleField`, `subtitleField`, `avatarField`) se repete em `metadataFields` ou em `quickViewVisible = true`?
- [ ] Existem `4..8` campos decisórios com `quickViewVisible = true` e `quickViewOrder` sequencial, sem campos protocolares, quase sempre nulos ou FKs numéricas brutas?
- [ ] Todos os domínios fechados usam `@UiOption` ou `PraxisUiOptionEnum` (em *Sentence case* PT-BR, sem ponto final, ícones em `snake_case`, com `tone` nos status)?
- [ ] Todos os contadores/inteiros declaram `numericFormat = NumericFormat.INTEGER`?
- [ ] `titleField` declara auto-referência `@ResourceReference` e cada FK humana declara `@ResourceReference` com `valueField`, `surfaceId`, `previewSurfaceId` e `detailPresentation` (`drawer` ou `modal`)?
- [ ] Dados pessoais/sensíveis expostos no Quick View possuem `@DomainGovernance`, `visibleForAuthorities` e sanitização em `sanitizeContextualSurfaceSummary(...)` quando aplicável?
- [ ] Existe teste JUnit executando `SemanticMetadataReviewer.reviewResourceController(...)` e `PraxisExpressionStaticValidator` com `0` erros?

### O que o starter garante automaticamente vs. o que depende de revisão humana

| Responsabilidade | Starter (`praxis-metadata-starter` / `@praxisui/*`) | Revisão humana (engenharia / produto) |
|---|---|---|
| **Overlap de identidade, faixas de contagem e referências quebradas** | Bloqueia em JUnit via `SemanticMetadataReviewer` (`ERROR`). | — |
| **Aplicação de `visibleForAuthorities` e remoção de `null` no summary** | Garante *fail-closed* em `ContextualSurfaceSummaryProjector`. | Definir quais authorities podem ver cada campo e qual máscara aplicar em `sanitizeContextualSurfaceSummary`. |
| **Bloqueio de cópia e badge `LGPD` para campos mascarados** | Garante automaticamente em `ResourceQuickViewService` + `PraxisQuickViewOverlayComponent`. | Confirmar que nenhum dado sensível ficou sem `@DomainGovernance` / mascaramento. |
| **Inclusão de `valueField` e variáveis de `@MicroVisualization`** | Inclui automaticamente como `FieldRole.COMPANION_VALUE`. | Escolher microvisualizações que realmente agreguem sinal decisório. |
| **Consistência de publicação OpenAPI (`503` se mudar durante a leitura)** | Garante automaticamente via `admitContextualReadPublication()` e `fence.verify()`. | Configurar `DataSourceTransactionManager` em `BulkExecutionInfrastructure` quando usar publicação governada. |
| **Qualidade editorial (valor decisório, ausência de campos protocolares, *Sentence case* e ícones em todos os campos)** | Valida formato técnico (`snake_case` em opções/filtros, `tone` em status). | **Exige revisão humana:** avaliar se os 2–3 `metadataFields` e 4–8 itens de `quickViewVisible` respondem de fato às 4 perguntas do analista. |
| **Evitar `enrichResponses` desnecessário na descoberta de item** | Usa `assertItemAccessible(id)` automaticamente quando o serviço não sobrescreve `findById`. | **Exige revisão humana:** evitar sobrescrever `findById(ID)` sem necessidade; preferir `assertEntityAccessAllowed` e `enrichResponses`. |

---

## 9. Glossário

| Termo | Definição prática |
|---|---|
| **Eyebrow** | Linha superior compacta do cabeçalho do Quick View que agrupa ícone do contexto, nome da superfície/recurso, pílula da chave (`#id`) e badge de status. |
| **Efeito "boneca russa"** | Duplicação visual de metadados ou contêineres (ex.: repetir `metadataFields` como chips no cabeçalho e novamente como linhas no corpo do cartão). |
| **`ContextualSurfaceRead`** | Envelope enxuto retornado por `GET /{id}/surfaces/{surfaceId}/summary`, contendo `surfaceId`, `schemaPublication`, `data`, `destinations` e, opcionalmente, `_fieldAccess`. |
| **`FieldRole.COMPANION_VALUE`** | Papel interno do `ContextualSurfaceSummaryProjector` atribuído a campos auxiliares ocultos necessários para navegar (`@ResourceReference.valueField`) ou avaliar expressões de `@MicroVisualization`. |
| **Fence de publicação OpenAPI** | Verificação dupla (`admitContextualReadPublication()` antes da leitura e `fence.verify()` antes da resposta) que devolve `HTTP 503` (`GOVERNED_OPENAPI_PUBLICATION_UNAVAILABLE`) caso a publicação estrutural mude no meio da leitura contextual. |
| **`sameAsItemEndpoint`** | Otimização do `ResourceRecordOpenService` no Angular que reaproveita o payload já carregado de `GET /{id}` quando a superfície de detalhe aponta para o mesmo caminho. |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) — convenções de texto, *Sentence case* e `@UISchema` para humanos e LLMs;
- [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md) — `@UISchemaPreset`, `@MicroVisualization`, `@DomainGovernance` e `@DomainLineage`;
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md) — `OptionSourceDescriptor`, `EntityLookupDescriptor.directoryBuilderFromDto(...)` e resolução de catálogos;
- [Adoção de Disponibilidade Corporativa](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `@UiSurface`, `ResourceStateSnapshotScope` e regras contextuais de disponibilidade;
- [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md) — limpeza de chaves únicas com `@DraftCleared`;
- [Conceito: Modelo Semântico de Recursos](../concepts/semantic-resource-model.md) · [Hub de Conceitos Fundamentais](../concepts/index.md).

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos, HTTP e UI:** [OpenAPI Specification 3.0 (`x-ui.*`)](https://spec.openapis.org/oas/v3.0.3) · [RFC 9110 — HTTP Semantics (`Cache-Control: no-store`, `403`, `503`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 8259 — JSON](https://datatracker.ietf.org/doc/html/rfc8259)
- **Privacidade e Acessibilidade:** [W3C WCAG 2.2](https://www.w3.org/TR/WCAG22/) (status com ícone + texto, confirmação acessível de cópia) · LGPD (Lei nº 13.709/2018 — minimização e *privacy by default*)

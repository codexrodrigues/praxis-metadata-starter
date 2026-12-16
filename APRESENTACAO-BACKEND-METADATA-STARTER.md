# Praxis Metadata Starter: APIs Autodescritivas e Contratos que Guiam a UI e a IA

Em muitos times, a camada de apresentação sofre com telas rígidas e divergência constante de regras entre backend e frontend. O **Praxis Metadata Starter** resolve esse problema na origem: publica um contrato rico e autodescritivo (OpenAPI + `x-ui` + discovery semântico) que runtimes tradicionais (`@praxisui/*`), interfaces generativas (`A2UI v1.0`), agentes de IA e integrações interpretam em tempo de execução — sem gerar código estático e sem acoplamento frágil.

Resultado prático: menos boilerplate, regras consistentes ponta a ponta, governança explícita de domínio e evolução contínua com segurança.

---

## O que o Starter entrega, na prática

- **Anotações Semânticas, Tipadas, Linhagem e Governança (`@UISchema`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@DomainGovernance`, `@DomainLineage`, `LegalTreatmentPurpose`, `@ResourceFact`, `@Filterable`):** declare metadados de apresentação (`UISchemaPreset`), formatação monetária/numérica/temporal, faixas e overlays inline, classificação/privacidade (`DomainGovernancePreset`), linhagem de origem (`x-domain-governance.lineage`), finalidade legal LGPD em superfícies e comandos, fatos determinísticos de domínio, permissões de campo (`fieldAccess` / `_fieldAccess`) e políticas de IA (`@AiUsagePolicy`) diretamente nos DTOs e controllers — conectando os 7 planos da plataforma, incluindo a trilha de regras de negócio (`decisionKind = BUSINESS` no `praxis-rules-engine`), autorização/proteção de dados (`decisionKind = AUTHORIZATION` via `praxis-authz-*` / `OPA`), plano de controle (`praxis-config-starter`) e inteligência estatística *opt-in* (`praxis.intelligence/v1`).
- **Enriquecimento Automático do OpenAPI (`x-ui`):** traduz tipos, formatos, `DateGranularity`, `NumericFormat` (`YEAR` sem separador, `FRACTION` promovendo `percentage`, `INTEGER`, `CURRENCY`), opções tipadas (`@UiOption`/`optionEnum` com promoção automática de escalares para `select`), `CompositeResourceId` e restrições Jakarta Bean Validation em `x-ui` e `x-ui.validation` (validado contra `x-ui-field.schema.json` por `XUiFieldSchemaRegistry`).
- **Layout, Explicabilidade, Filtros Rápidos, Lote e Reatividade no Mesmo Contrato:** `@FormLayout` (abas, acordeão e stepper), `@MicroVisualization` (`emptyText` separado de `fallbackText`), `@CalculationMemory`, `@QuickFilter` (`@FilterCriterion`), `@ReactiveDetermination`, `@CustomFields` (JSONB por tenant) e protocolo de lote em 3 modos (`UNIFORM_UPDATE`, `PER_ITEM_UPDATE`, `DOMAIN_COMMAND` com `BulkAuthorizationGuard`).
- **Contrato Estrutural Versionado (`/schemas/filtered`):** entrega o schema exato da operação (`request` ou `response`) com `x-ui.resource.idField`, `ETag`, `X-Schema-Hash` e `Vary` consistente entre `200` e `304`, além de suporte a `DateRangeShortcutProvider` e `FilteredSchemaAuthorizationEnricher` por requisição (`Cache-Control: private`).
- **Descoberta Semântica Completa (`resource`, `surface`, `action`, `capability`, `HATEOAS`):**
  - `/schemas/catalog` (catálogo documental e exemplos)
  - `/schemas/domain` (ontologia de domínio `praxis.domain-catalog/v0.2`, fatos, regras e governança para IA, com `?strict=true`)
  - `/schemas/surfaces` (`@UiSurface`: projeções 360°, formulários parciais `@ResourceIntent`, visões analíticas e sub-coleções `relatedResource`)
  - `/schemas/actions` (`@WorkflowAction`: comandos explícitos de negócio com `If-Match` e `Idempotency-Key`)
  - `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` (snapshot agregado do que existe e do que está permitido agora)
- **Praxis Cockpit Embutido (`GET /praxis/cockpit`):** inventário visual automático do serviço com recursos, filtros, tabelas, formulários, gráficos, *actions* e gaveta de auditoria de contratos.
- **Infraestrutura Resource-Oriented Base:** `AbstractResourceController`, `AbstractReadOnlyResourceController`, `AbstractBulkGovernedResourceController`, `AbstractBaseResourceService`, `ResourceMapper`, `ResourceSortRegistry` *fail-closed* (com `sortPath` e `LEFT JOIN` sort), `ResourceGovernanceInterceptor`, exportação canônica (`POST /{resource}/export`), estatísticas (`POST /{resource}/stats/*` e `/stats/recipes`), lookups (`OptionSourceRegistry` + `EntityLookupDescriptor`) e `RestApiResponse` com Spring HATEOAS (`_links`) e `_fieldAccess`.

```mermaid
sequenceDiagram
  autonumber
  participant Dev as "Dev (DTOs + @ApiResource)"
  participant OAS as "OpenAPI + x-ui + Discovery"
  participant DOCS as "/schemas/filtered & /capabilities"
  participant UI as "Frontend (@praxisui/*) / IA"
  Dev->>OAS: "Modela DTOs separados + @UISchema + @UiFormat + @DomainGovernance"
  UI->>DOCS: "GET /schemas/filtered?path=/api/... (If-None-Match)"
  DOCS-->>UI: "200/304 (schema + x-ui + idField + ETag)"
  UI->>DOCS: "GET /api/{resource}/capabilities"
  DOCS-->>UI: "Operações suportadas, surfaces, actions e availability"
  UI->>OAS: "Executa filter, cursor, options, CRUD, actions, bulk, stats e export"
```

---

## Como modelar: do DTO ao contrato

1. **Modele DTOs separados (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`) com Bean Validation, `@UISchema` e governança:**

```java
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.annotation.UiFormat;
import org.praxisplatform.uischema.extension.annotation.UISchema;

public class CreateEmployeeDTO {

    @NotBlank
    @Size(max = 120)
    @Schema(description = "Nome civil completo do colaborador registrado no contrato de trabalho.")
    @UISchema(label = "Nome completo", order = 10)
    private String fullName;

    @NotNull
    @Schema(description = "Departamento organizacional de lotação inicial do colaborador.")
    @UISchema(label = "Departamento", controlType = FieldControlType.ENTITY_LOOKUP, icon = "apartment", order = 20)
    private Long departmentId;

    @NotNull
    @Positive
    @Schema(description = "Remuneração mensal bruta contratada utilizada como referência em folha.")
    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL)
    @UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
    @UISchema(label = "Salário base", controlType = FieldControlType.CURRENCY_INPUT, order = 30)
    private BigDecimal baseSalary;
}
```

2. **Exponha recursos no baseline canônico com `@ApiResource` e `@ApiGroup`:**

```java
@ApiResource(
    value = ApiPaths.Workforce.EMPLOYEES,
    resourceKey = "workforce.employees",
    title = "Colaboradores",
    description = "Gestão cadastral, lotação e ciclo de vida funcional de colaboradores."
)
@ApiGroup("workforce")
public class EmployeeController extends AbstractResourceController<
        EmployeeResponseDTO,
        Long,
        EmployeeFilterDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO> {

    private final EmployeeService service;

    public EmployeeController(EmployeeService service) {
        this.service = service;
    }

    @Override
    protected EmployeeService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(EmployeeResponseDTO dto) {
        return dto.getId();
    }
}
```

3. **Registre fontes de opções governadas (`OptionSourceRegistry`) ou mapeie `OptionMapper` no Service:**

```java
@Override
public OptionMapper<Employee, Long> getOptionMapper() {
    return entity -> OptionDTO.of(entity.getId(), entity.getFullName());
}
```

---

## Ordem de precedência (como o `x-ui` nasce no `CustomOpenApiResolver`)

Em `CustomOpenApiResolver.resolveSchemaWithPrecedence`, cada etapa enriquece ou sobrescreve a anterior nesta sequência exata:

1. **Etapa 1 — Defaults de `@UISchema`** (`applyUISchemaDefaults`)
2. **Etapa 2 — Detecção automática por schema OpenAPI, `@Filterable` de faixa e heurística por nome** (`applySchemaBasedDetection` + `OpenApiUiUtils`)
3. **Etapa 2.5 — Presets (`UISchemaPreset`) e `@MicroVisualization`** (`applyUISchemaPreset` + `applyMicroVisualization`)
4. **Etapa 3 — Valores explícitos de `@UISchema`** (`applyUISchemaExplicitValues` + `applyTextualPresentationOverrides`)
5. **Etapa 4 e 4.2–4.6 — Jakarta Bean Validation, annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`), `valuePresentation` e `@ResourceReference`** *(seguido por `applyFilterableMetadata` quando `controlType = AUTO`)*
6. **Etapa 5 — `extraProperties`** (`applyExtraProperties`, precedência máxima para extensões avançadas não cobertas por annotations tipadas)

---

## `/schemas/filtered`: contrato público e versionado

O endpoint filtra e mescla metadados para a operação exata (`request` ou `response`), inclui `x-ui.resource.idField` e responde com `ETag`, `X-Schema-Hash` e cabeçalho `Vary` consistente:

```bash
# Response schema (usado para colunas de tabela/grid e Quick View)
curl -i "http://localhost:8080/schemas/filtered?path=/api/workforce/employees/all&operation=get&schemaType=response"

# Request schema (usado para montar barra de filtro dinâmico)
curl -i "http://localhost:8080/schemas/filtered?path=/api/workforce/employees/filter&operation=post&schemaType=request"
```

---

## Testabilidade do contrato

```java
mockMvc.perform(get("/schemas/filtered")
        .param("path", "/api/workforce/employees/all")
        .param("operation", "get")
        .param("schemaType", "response"))
    .andExpect(status().isOk())
    .andExpect(jsonPath("$.['x-ui']").exists())
    .andExpect(header().exists("ETag"));
```

---

## Próximo passo

Consulte o [README principal](README.md), o [Hub de Conceitos Fundamentais (17 Artigos)](docs/concepts/index.md), o [Ecossistema Praxis Platform](docs/overview/PRAXIS-PLATFORM-ECOSYSTEM.md), o [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares)](docs/guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md), o [Guia 01 — Nova Aplicação](docs/guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e explore o [Praxis Cockpit ao vivo](https://praxis-api-quickstart.onrender.com/praxis/cockpit).

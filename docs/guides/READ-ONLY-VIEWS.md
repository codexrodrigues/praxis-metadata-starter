# Recursos Somente Leitura (Views JPA e `@Immutable`)

> **Relação com os demais guias:** este guia mostra como publicar views de banco de dados, relatórios analíticos ou entidades `@Immutable` usando o trilho somente leitura canônico do `praxis-metadata-starter` (`AbstractReadOnlyResourceController` + `AbstractReadOnlyResourceService`), mantendo a fronteira *query-only* desde a camada HTTP.

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Ver todos os endpoints publicados automaticamente no modo somente leitura | [Superfície HTTP somente leitura](#superfície-http-somente-leitura) |
| Conferir a ordem exata dos parâmetros genéricos em cada camada | [Assinaturas genéricas](#assinaturas-genéricas) |
| Copiar uma fatia vertical completa (Entidade, DTOs, Repository, Mapper, Service, Controller) que compila de primeira | [Passo a passo completo (compila de primeira)](#passo-a-passo-completo-compila-de-primeira) |
| Entender filtros, ordenação, `x-ui.valuePresentation`, *k-anonymity* e consumo Angular | [Boas práticas de filtros, ordenação, sigilo e UI](#boas-práticas-de-filtros-ordenação-sigilo-e-ui) |

---

## Objetivo

Quando um recurso representa uma **view SQL**, uma **projeção analítica** ou uma entidade marcada com `@Immutable`, você não precisa escrever endpoints manuais nem herdar rotas de escrita para depois bloqueá-las.

Ao estender `AbstractReadOnlyResourceController` e `AbstractReadOnlyResourceService`:

- **Segurança por design:** o controller sequer mapeia operações de mutação (`POST /`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch`) e publica `readOnly = true` nos links de schema;
- **Consulta e analytics nativos:** filtros dinâmicos, paginação *offset*/cursor, `locate`, *options*, exportação, estatísticas (`/stats/*`), `/capabilities` e `/schemas/filtered` já funcionam prontos para `@praxisui/table`, `@praxisui/charts` e agentes de IA.

---

## Superfície HTTP somente leitura

Herdando de `AbstractReadOnlyResourceController` (subclasse de `AbstractResourceQueryController`), o recurso publica automaticamente:

- **Consultas e paginação:**
  - `GET /{id}` — busca item por ID (com `_links` e `ETag`);
  - `GET /all` — lista completa ordenada por `@DefaultSortColumn`;
  - `GET /by-ids` — múltiplos registros por IDs na ordem solicitada;
  - `POST /filter` — filtragem e paginação *offset* via `GenericSpecificationsBuilder`;
  - `POST /filter/cursor` — paginação *keyset* por cursor (`after`/`before`);
  - `POST /locate` — posição absoluta e página de um ID no conjunto filtrado.
- **Lookups e *option sources*:**
  - `POST /options/filter` e `GET /options/by-ids` — projeção `OptionDTO{id, label}` para selects e autocompletes;
  - `POST /option-sources/{sourceKey}/options/filter` e `GET`/`POST /option-sources/{sourceKey}/options/by-ids`.
- **Exportação:**
  - `POST /export` — exportação CSV, JSON e XLSX governada (quando `supportsCollectionExport() == true`).
- **Analytics e receitas verificadas:**
  - `POST /stats/group-by`, `POST /stats/timeseries`, `POST /stats/distribution`, `POST /stats/comparison` — ativos quando `StatsFieldRegistry` e `getStatsSupportConfig()` habilitam os respectivos modos;
  - `GET /stats/capabilities`, `GET /stats/recipes`, `POST /stats/recipes/{recipeId}` e, quando habilitados, `/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual` (e respectivas rotas `/jobs`).
- **Descoberta semântica e schemas:**
  - `GET /capabilities` e `GET /{id}/capabilities`;
  - `GET /surfaces`, `GET /{id}/surfaces`, `GET /{id}/summary`, `GET /actions` e `GET /{id}/actions`;
  - `GET /schemas` — redirecionamento para `/schemas/filtered` do recurso com `readOnly=true`.

> **Rotas propositalmente ausentes:** `POST /`, `PUT /{id}`, `DELETE /{id}` e `DELETE /batch`.

---

## Assinaturas genéricas

| Camada | Classe / Interface base | Ordem dos parâmetros genéricos |
|---|---|---|
| **Repository** | `BaseResourceRepository` | `<E, ID>` *(2 parâmetros)* |
| **Mapper** | `ResourceMapper` | `<E, ResponseDTO, Void, Void, ID>` *(5 parâmetros — use `Void` em `CreateDTO` e `UpdateDTO`)* |
| **Service** | `AbstractReadOnlyResourceService` | `<E, ResponseDTO, ID, FilterDTO>` *(4 parâmetros — `E` é o 1.º, `ID` é o 3.º)* |
| **Controller** | `AbstractReadOnlyResourceController` | `<ResponseDTO, ID, FilterDTO>` *(3 parâmetros — **sem `E`**, `ID` é o 2.º)* |

---

## Passo a passo completo (compila de primeira)

Os 7 arquivos abaixo formam uma fatia vertical completa, pronta para compilar e passar no `SemanticMetadataReviewer`.

### 1. Entidade JPA (view / `@Immutable`)

```java
package com.example.reports.sales;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.praxisplatform.uischema.annotation.OptionLabel;
import org.praxisplatform.uischema.service.base.annotation.DefaultSortColumn;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Immutable
@Table(name = "vw_vendas_resumo")
public class VendaResumo {

    @Id
    private Long id;

    @OptionLabel
    @Column(nullable = false)
    private String regional;

    @Column(nullable = false)
    private String categoria;

    @DefaultSortColumn(priority = 1, ascending = false)
    @Column(name = "data_competencia", nullable = false)
    private LocalDate dataCompetencia;

    @Column(name = "valor_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal valorTotal;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRegional() { return regional; }
    public void setRegional(String regional) { this.regional = regional; }
    public String getCategoria() { return categoria; }
    public void setCategoria(String categoria) { this.categoria = categoria; }
    public LocalDate getDataCompetencia() { return dataCompetencia; }
    public void setDataCompetencia(LocalDate dataCompetencia) { this.dataCompetencia = dataCompetencia; }
    public BigDecimal getValorTotal() { return valorTotal; }
    public void setValorTotal(BigDecimal valorTotal) { this.valorTotal = valorTotal; }
}
```

### 2. DTO de resposta (`VendaResumoDTO`)

```java
package com.example.reports.sales;

import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.ResourceReference;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Projeção consolidada de vendas por regional, categoria e competência.")
@ResourceIdentity(
        keyField = "id",
        titleField = "regional",
        subtitleField = "categoria",
        metadataFields = {"dataCompetencia"}
)
public class VendaResumoDTO {

    @Schema(description = "Identificador único da linha consolidada na visão de vendas.")
    @UISchema(label = "ID", readOnly = true, tableHidden = true)
    private Long id;

    @Schema(description = "Regional comercial responsável pelo faturamento consolidado.")
    @UISchema(label = "Regional", order = 10)
    @ResourceReference(
            resourceKey = "relatorios.vendas-resumo",
            valueField = "id",
            surfaceId = "detail",
            previewSurfaceId = "detail"
    )
    private String regional;

    @Schema(description = "Categoria de produto agrupada no resumo comercial.")
    @UISchema(label = "Categoria", order = 20)
    private String categoria;

    @Schema(description = "Data de competência contábil considerada na consolidação.")
    @UISchema(label = "Competência", preset = UISchemaPreset.LOCAL_DATE, order = 30)
    private LocalDate dataCompetencia;

    @Schema(description = "Valor monetário total consolidado para a regional e categoria na competência.")
    @UISchema(label = "Valor total", preset = UISchemaPreset.MONETARY_AMOUNT, order = 40, quickViewVisible = true, quickViewOrder = 10)
    private BigDecimal valorTotal;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRegional() { return regional; }
    public void setRegional(String regional) { this.regional = regional; }
    public String getCategoria() { return categoria; }
    public void setCategoria(String categoria) { this.categoria = categoria; }
    public LocalDate getDataCompetencia() { return dataCompetencia; }
    public void setDataCompetencia(LocalDate dataCompetencia) { this.dataCompetencia = dataCompetencia; }
    public BigDecimal getValorTotal() { return valorTotal; }
    public void setValorTotal(BigDecimal valorTotal) { this.valorTotal = valorTotal; }
}
```

### 3. DTO de filtro (`VendaResumoFilterDTO`)

```java
package com.example.reports.sales;

import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.annotation.Filterable.FilterOperation;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.time.LocalDate;
import java.util.List;

@Schema(description = "Critérios de filtragem da visão consolidada de vendas.")
public class VendaResumoFilterDTO implements GenericFilterDTO {

    @Schema(description = "Filtra exatamente pela regional comercial informada.")
    @UISchema(label = "Regional", order = 10)
    @Filterable(operation = FilterOperation.EQUAL, inline = true)
    private String regional;

    @Schema(description = "Filtra por texto parcial na categoria de produto.")
    @UISchema(label = "Categoria", order = 20)
    @Filterable(operation = FilterOperation.LIKE, inline = true)
    private String categoria;

    @Schema(description = "Intervalo inclusivo de datas de competência no formato [início, fim].")
    @UISchema(label = "Período de competência", order = 30)
    @Filterable(operation = FilterOperation.BETWEEN, relation = "dataCompetencia", inline = true)
    private List<LocalDate> competenciaEntre;

    public String getRegional() { return regional; }
    public void setRegional(String regional) { this.regional = regional; }
    public String getCategoria() { return categoria; }
    public void setCategoria(String categoria) { this.categoria = categoria; }
    public List<LocalDate> getCompetenciaEntre() { return competenciaEntre; }
    public void setCompetenciaEntre(List<LocalDate> competenciaEntre) { this.competenciaEntre = competenciaEntre; }
}
```

### 4. Repository

```java
package com.example.reports.sales;

import org.praxisplatform.uischema.repository.base.BaseResourceRepository;

public interface VendaResumoRepository extends BaseResourceRepository<VendaResumo, Long> {
}
```

### 5. Mapper somente leitura (`ResourceMapper`)

```java
package com.example.reports.sales;

import org.mapstruct.Mapper;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.mapper.config.CorporateMapperConfig;

@Mapper(config = CorporateMapperConfig.class)
public interface VendaResumoMapper extends ResourceMapper<
        VendaResumo,
        VendaResumoDTO,
        Void,
        Void,
        Long> {

    @Override
    default VendaResumo newEntity(Void dto) {
        throw new UnsupportedOperationException("Read-only resource");
    }

    @Override
    default void applyUpdate(VendaResumo entity, Void dto) {
        throw new UnsupportedOperationException("Read-only resource");
    }

    @Override
    default Long extractId(VendaResumo entity) {
        return entity.getId();
    }
}
```

### 6. Service somente leitura (com `StatsFieldRegistry` e `StatsSupportConfig`)

```java
package com.example.reports.sales;

import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.service.base.AbstractReadOnlyResourceService;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsSupportConfig;
import org.praxisplatform.uischema.stats.StatsSupportMode;
import org.springframework.stereotype.Service;

@Service
public class VendaResumoService extends AbstractReadOnlyResourceService<
        VendaResumo,
        VendaResumoDTO,
        Long,
        VendaResumoFilterDTO> {

    private final VendaResumoMapper mapper;
    private final StatsFieldRegistry statsFieldRegistry = StatsFieldRegistry.builder()
            .categoricalGroupByBucket("regional", "regional")
            .categoricalGroupByBucket("categoria", "categoria")
            .temporalTimeSeriesField("dataCompetencia", "dataCompetencia")
            // numericHistogramMeasureField já habilita medidas numéricas + histogramas (/stats/distribution)
            .numericHistogramMeasureField("valorTotal", "valorTotal")
            .build();

    public VendaResumoService(VendaResumoRepository repo, VendaResumoMapper mapper) {
        super(repo, VendaResumo.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<VendaResumo, VendaResumoDTO, ?, ?, Long> getResourceMapper() {
        return mapper;
    }

    @Override
    public StatsFieldRegistry getStatsFieldRegistry() {
        return statsFieldRegistry;
    }

    @Override
    public StatsSupportConfig getStatsSupportConfig() {
        return StatsSupportConfig.builder()
                .groupBy(StatsSupportMode.AUTO)
                .timeSeries(StatsSupportMode.AUTO)
                .distribution(StatsSupportMode.AUTO)
                .comparison(StatsSupportMode.AUTO)
                .build();
    }
}
```

> **Atenção no `StatsFieldRegistry.Builder`:** o builder indexa os descritores por nome de campo (`Map.put`). Nunca registre o mesmo campo duas vezes (por exemplo, `numericHistogramMeasureField("valorTotal", ...)` seguido de `numericMeasureField("valorTotal", ...)`), pois a segunda chamada sobrescreve a primeira e desabilita a elegibilidade de histograma (`/stats/distribution`). Use apenas `numericHistogramMeasureField(...)`, que já habilita tanto medidas numéricas quanto distribuição por histograma.

### 7. Controller somente leitura (`AbstractReadOnlyResourceController`)

```java
package com.example.reports.sales;

import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@ApiResource(
        value = "/api/relatorios/vendas-resumo",
        resourceKey = "relatorios.vendas-resumo",
        identity = @ResourceIdentity(
                keyField = "id",
                titleField = "regional",
                subtitleField = "categoria",
                metadataFields = {"dataCompetencia"}
        ),
        quickFilters = {
            @QuickFilter(
                    id = "regional-sudeste",
                    label = "Sudeste",
                    icon = "map",
                    tone = QuickFilterTone.INFO,
                    description = "Vendas consolidadas da regional Sudeste.",
                    criteria = @FilterCriterion(field = "regional", values = "SUDESTE")
            ),
            @QuickFilter(
                    id = "regional-sul",
                    label = "Sul",
                    icon = "south",
                    tone = QuickFilterTone.NEUTRAL,
                    description = "Vendas consolidadas da regional Sul.",
                    criteria = @FilterCriterion(field = "regional", values = "SUL")
            )
        }
)
@ApiGroup("relatorios")
public class VendaResumoController extends AbstractReadOnlyResourceController<
        VendaResumoDTO,
        Long,
        VendaResumoFilterDTO> {

    private final VendaResumoService service;

    public VendaResumoController(VendaResumoService service) {
        this.service = service;
    }

    @Override
    @GetMapping("/{id}")
    @Operation(
            operationId = "getVendaResumoById",
            summary = "Consultar resumo consolidado de vendas por ID",
            description = "Retorna os detalhes consolidados de uma competência comercial para exibição na ficha 360°."
    )
    @UiSurface(
            id = "detail",
            title = "Detalhes do resumo de vendas",
            description = "Projeção de leitura detalhada da linha consolidada de vendas.",
            kind = SurfaceKind.VIEW,
            scope = SurfaceScope.ITEM,
            order = 10
    )
    public ResponseEntity<RestApiResponse<VendaResumoDTO>> getById(@PathVariable Long id) {
        return super.getById(id);
    }

    @Override
    protected BaseResourceQueryService<VendaResumoDTO, Long, VendaResumoFilterDTO> getService() {
        return service;
    }

    @Override
    protected Long getResponseId(VendaResumoDTO dto) {
        return dto.getId();
    }
}
```

---

## Boas práticas de filtros, ordenação, sigilo e UI

- **Filtros e ordenação *fail-closed*:** declare `@Filterable` no `FilterDTO`, `@DefaultSortColumn` na entidade e `@UISchema(sortPath = ...)` / `sortable = false` conforme o `ResourceSortRegistry`. Use `@OptionLabel` na entidade para projeção automática de `OptionDTO`.
- **Formatação automática (`x-ui.valuePresentation`):** o starter publica `x-ui.valuePresentation` automaticamente para `currency` (`UISchemaPreset.MONETARY_AMOUNT` / `NumericFormat.CURRENCY`), `percentage` (`NumericFormat.FRACTION`), `date`, `datetime`, `time`, `number` e `boolean`.
- **Sigilo agregacional (*k-anonymity*):** para endpoints analíticos somente leitura que exigem supressão de coortes pequenas, configure `minBucketCount` no `StatsFieldRegistry` e consulte [Declarative `k-anonymity`](../technical/READ-ONLY-K-ANONYMITY-RFC.md).
- **Isolamento por linha (*row-level security*):** `AbstractReadOnlyResourceService` herda `resolveResourceFilterAccessScope()` — sobrescreva-o sempre que a view ou projeção analítica precisar de filtro obrigatório por tenant/unidade (veja [Filtros e Paginação](FILTROS-E-PAGINACAO.md#escopo-de-acesso-server-side-resourcefilteraccessscope)).
- **Consumo no Angular (`@praxisui/crud`):** para telas somente leitura alimentadas por recursos remotos, mantenha `interactionMode: 'interactive'` (nunca `'inspect-only'` sem dados locais), permitindo que filtros, paginação, exportação e Quick View 360° funcionem normalmente enquanto os botões de escrita ficam ausentes pelo próprio `/capabilities`.

---

## Referências

- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Declarative `k-anonymity` em Recursos Somente Leitura](../technical/READ-ONLY-K-ANONYMITY-RFC.md)
- [Conceito: Analytics, Explicabilidade e Inteligência Epistêmica](../concepts/analytics-explainability-and-epistemic-intelligence.md)

# Recursos Somente Leitura (Views JPA / @Immutable)

Acelere telas baseadas em views do banco, relatorios analiticos ou entidades marcadas como `@Immutable` com o modo read-only canonico do Starter.

- **Sem escrever endpoints manuais**: herde de `AbstractReadOnlyResourceController` e `AbstractReadOnlyResourceService` e ganhe automaticamente filtros dinamicos, paginacao offset/cursor, locate, opcoes `id/label`, estatisticas (`/stats/*`), `/capabilities`, `/surfaces` e `/schemas/filtered`.
- **Seguranca por design**: a superficie read-only canonica nao publica endpoints de escrita (`POST /`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch`).

<a id="endpoints-readonly"></a>
<details open>
<summary><strong>Endpoints disponiveis (read-only)</strong></summary>

- `GET /{id}` - busca registro por ID (com HATEOAS `_links` e `ETag`)
- `GET /all` - lista completa ordenada por `@DefaultSortColumn`
- `POST /filter` - paginacao e filtragem via `GenericSpecificationsBuilder`
- `POST /filter/cursor` - paginacao keyset por cursor (`after`/`before`)
- `POST /locate` - retorna a posicao absoluta e pagina de um ID no conjunto filtrado
- `GET /by-ids` - multiplos registros por IDs na ordem solicitada
- `POST /options/filter` - opcoes `OptionDTO{id,label}` paginadas para selects/autocompletes
- `GET /options/by-ids` - reidratacao de opcoes por IDs com ordem preservada
- `POST /stats/group-by`, `POST /stats/timeseries`, `POST /stats/distribution`, `POST /stats/comparison` - agregacoes analiticas automaticas quando `StatsFieldRegistry` + `getStatsSupportConfig()` (`StatsSupportMode.AUTO`) estao ativos no service
- `POST /stats/hierarchy`, `POST /stats/flow` - agregacoes hierarquicas (`ADJACENCY`/`DIMENSIONS` para Sunburst/Treemap) e de fluxo (`PAIR`/`STAGES` para Sankey/Chord) quando habilitadas opt-in via `getStatsSupportConfig()` (`.hierarchy(StatsSupportMode.AUTO)` / `.flow(StatsSupportMode.AUTO)`)
- `GET /capabilities` e `GET /{id}/capabilities` - snapshot agregado de operacoes, surfaces, actions e stats/export
- `GET /schemas` - redirect para `/schemas/filtered` do recurso

> Nao publicadas: `POST /`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch`.

</details>

<a id="como-usar"></a>
<details open>
<summary><strong>Como usar (Compila de Primeira)</strong></summary>

### Assinaturas Genericas Read-Only

| Camada | Tipo Base | Ordem dos Parametros Genericos |
| --- | --- | --- |
| **Repository** | `BaseResourceRepository` | `<E, ID>` *(2 parametros)* |
| **Mapper** | `ResourceMapper` | `<E, ResponseDTO, Void, Void, ID>` *(5 parametros — use `Void` em `CreateDTO` e `UpdateDTO`)* |
| **Service** | `AbstractReadOnlyResourceService` | `<E, ResponseDTO, ID, FilterDTO>` *(4 parametros — `E` e o 1º, `ID` e o 3º)* |
| **Controller** | `AbstractReadOnlyResourceController` | `<ResponseDTO, ID, FilterDTO>` *(3 parametros — **sem `E`**, `ID` e o 2º)* |

### 1) Entidade (view / `@Immutable`)

```java
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.hibernate.annotations.Immutable;
import org.praxisplatform.uischema.annotation.OptionLabel;
import org.praxisplatform.uischema.service.base.annotation.DefaultSortColumn;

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

    // getters e setters
}
```

### 2) Repository

```java
import org.praxisplatform.uischema.repository.base.BaseResourceRepository;

public interface VendaResumoRepository extends BaseResourceRepository<VendaResumo, Long> {
}
```

### 3) Mapper Read-Only (`CorporateMapperConfig`)

```java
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

### 4) Service Read-Only (com `StatsFieldRegistry` + `getStatsSupportConfig()`)

```java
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
            .numericHistogramMeasureField("valorTotal", "valorTotal")
            .numericMeasureField("valorTotal", "valorTotal")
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

### 5) Controller Read-Only

```java
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;

// `field` em @FilterCriterion referencia uma propriedade @Filterable de VendaResumoFilterDTO
// (aqui assumida `String regional` com FilterOperation.EQUAL). O valor é coagido pelo tipo do campo.
@ApiResource(
        value = "/api/relatorios/vendas-resumo",
        resourceKey = "relatorios.vendas-resumo",
        identity = @ResourceIdentity(keyField = "id", titleField = "regional", subtitleField = "categoria"),
        quickFilters = {
            @QuickFilter(
                    id = "regional-sudeste",
                    label = "Sudeste",
                    icon = "map",
                    tone = QuickFilterTone.INFO,
                    description = "Vendas consolidadas da regional Sudeste.",
                    criteria = @FilterCriterion(field = "regional", values = "SUDESTE"))
        })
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
    protected BaseResourceQueryService<VendaResumoDTO, Long, VendaResumoFilterDTO> getService() {
        return service;
    }

    @Override
    protected Long getResponseId(VendaResumoDTO dto) {
        return dto.getId();
    }
}
```

### 6) Filtros, ordenacao e semantica de display

- Use `@Filterable` no `FilterDTO` (`LIKE`, `EQUAL`, `IN`, `BETWEEN`, `IN_LAST_DAYS`) para `GenericSpecificationsBuilder`.
- Defina `@DefaultSortColumn` na entidade para ordenacao padrao (e configure `@UISchema(sortPath = ...)` / `sortable = false` conforme o `ResourceSortRegistry` *fail-closed*) e `@OptionLabel` para projecao automatica de `OptionDTO`.
- O starter publica `x-ui.valuePresentation` automaticamente para `currency` (`UISchemaPreset.MONETARY_AMOUNT` / `NumericFormat.CURRENCY`), `percentage` (`NumericFormat.FRACTION`), `date`, `datetime`, `time`, `number` e `boolean`.
- Para endpoints analíticos read-only que exigem sigilo agregacional por coorte, veja [Declarative `k-anonymity` (`READ-ONLY-K-ANONYMITY-RFC.md`)](../technical/READ-ONLY-K-ANONYMITY-RFC.md).
- Em views `@Immutable` que projetam uma linha operacional por unidade/registro combinando tabelas filhas `1:N` (por exemplo, titular vigente ou evento mais recente), prefira `LEFT JOIN LATERAL (... ORDER BY ... LIMIT 1)` (ou agregação prévia em CTE) para evitar duplicação de linhas (*double-counting*) em `POST /stats/*` e `/filter`.
- Views hierárquicas ou de escalas temporais paralelas podem anotar o `ResponseDTO` com `@ResourceHierarchy` (`x-ui.hierarchy`) ou `@ResourceTimelineLanes` (`x-ui.timelineLanes`) e habilitar `.hierarchy(StatsSupportMode.AUTO)` / `.flow(StatsSupportMode.AUTO)` em `getStatsSupportConfig()`.

</details>

<a id="beneficios"></a>
<details open>
<summary><strong>Beneficios</strong></summary>

- **Sem riscos de escrita**: o controller nao expoe operacoes mutaveis.
- **Analytics nativo**: `/stats/group-by`, `/stats/timeseries`, `/stats/distribution`, `/stats/comparison`, `/stats/hierarchy` e `/stats/flow` prontos para `@praxisui/charts`, dashboards declarativos e tabelas analiticas.
- **Integracao direta** com `/schemas/filtered`, `/capabilities`, `options/*` e runtime Angular.

</details>

<a id="referencias"></a>
<details>
<summary><strong>Referencias</strong></summary>

- [`AbstractReadOnlyResourceController`](../apidocs/org/praxisplatform/uischema/controller/base/AbstractReadOnlyResourceController.html)
- [`AbstractReadOnlyResourceService`](../apidocs/org/praxisplatform/uischema/service/base/AbstractReadOnlyResourceService.html)
- [`@Filterable`](../apidocs/org/praxisplatform/uischema/filter/annotation/Filterable.html)
- [Filtros e Paginacao](FILTROS-E-PAGINACAO.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Conceito: Analytics, Explicabilidade e Inteligência Epistêmica](../concepts/analytics-explainability-and-epistemic-intelligence.md)

</details>

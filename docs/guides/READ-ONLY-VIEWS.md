# Recursos Somente Leitura (Views JPA e `@Immutable`)

Este guia ensina a publicar **views SQL**, **projeções analíticas** e entidades marcadas com `@Immutable` no trilho somente leitura canônico do `praxis-metadata-starter` (`AbstractReadOnlyResourceController` + `AbstractReadOnlyResourceService`), mantendo a fronteira *query-only* desde a camada HTTP — sem improvisar bloqueios de escrita nem abrir mão de filtros, paginação, exportação, estatísticas e descoberta semântica.

O foco aqui é **modelar e publicar um recurso estritamente de consulta ponta a ponta**. Para assuntos complementares, use os guias irmãos:

- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md) — quando o recurso precisa de criação, edição ou exclusão;
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — catálogo completo das 27 operações de `@Filterable`, escopo de dados (`ResourceFilterAccessScope`) e otimização SQL;
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md) — governança de `POST /{resource}/export` em CSV, JSON e Excel;
- [Receitas Analíticas Verificadas e Inteligência Estatística](VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md) — endpoints avançados de `/stats/*`, inferência, anomalias e simulação.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender por que "bloquear escrita na mão" em um recurso mutável quebra o contrato | [1. O problema: views SQL espremidas em controllers mutáveis](#1-o-problema-views-sql-espremidas-em-controllers-mutáveis) |
| Guardar os princípios antes de escrever código | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste entre o anti-padrão e o trilho *query-only* | [3. Antes e depois: escrita bloqueada vs. trilho somente leitura](#3-antes-e-depois-escrita-bloqueada-vs-trilho-somente-leitura) |
| Copiar uma fatia vertical completa (7 classes Java que compilam de primeira) | [4. Passo a passo completo: fatia vertical compilável](#4-passo-a-passo-completo-fatia-vertical-compilável) |
| Aplicar sigilo (*k-anonymity*), isolamento por linha e consumo correto no Angular | [5. Boas práticas de produção: filtros, ordenação, sigilo e UI](#5-boas-práticas-de-produção-filtros-ordenação-sigilo-e-ui) |
| Consultar todas as rotas herdadas e as assinaturas genéricas | [6. Referência: superfície HTTP e assinaturas genéricas](#6-referência-superfície-http-e-assinaturas-genéricas) |
| Escolher entre somente leitura, escrita parcial e ciclo de vida completo | [7. Quando usar vs. quando não usar](#7-quando-usar-vs-quando-não-usar) |
| Revisar um PR e saber o que o revisor automático já confere | [8. Lista de verificação para revisão](#8-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#9-glossário).

---

## 1. O problema: views SQL espremidas em controllers mutáveis

Imagine que a diretoria comercial peça uma nova tela de **Resumo Consolidado de Vendas** baseada na view SQL `vw_vendas_resumo`, agregando faturamento por regional, categoria e data de competência. Os usuários precisam filtrar por período e regional, navegar em tabelas grandes com ordenação estável, abrir a ficha 360° de uma linha, exportar o recorte para Excel e alimentar gráficos de série temporal e distribuição.

Quando um time enfrenta esse pedido sem conhecer o trilho somente leitura do starter, costuma cair em um de dois extremos — ambos problemáticos:

1. **Extremo A — Estender `AbstractResourceController` e "bloquear a escrita na mão":** o desenvolvedor herda o controller de ciclo de vida completo e sobrescreve `create`, `update` e `delete` lançando `UnsupportedOperationException` ou retornando `405 Method Not Allowed`.
   - **O que dá errado:** o Spring MVC e o OpenAPI **continuam publicando** `POST /`, `PUT /{id}`, `DELETE /{id}` e `DELETE /batch`. O `/schemas/catalog` anuncia o recurso como editável, o assistente de IA tenta sugerir criação/alteração de registros em uma view SQL, e o frontend pode renderizar botões de escrita que só falham depois que o usuário clica.
2. **Extremo B — Escrever um `@RestController` avulso com `@GetMapping("/relatorio")`:** para evitar herdar escrita, o time cria um controller manual fora da hierarquia Praxis.
   - **O que dá errado:** perde de imediato filtragem declarativa (`@Filterable`), paginação por cursor, `locate`, `/options/filter`, exportação governada (`/export`), estatísticas (`/stats/*`), `/capabilities` e `/schemas/filtered` — obrigando o frontend a construir telas manuais desconectadas de `@praxisui/crud` e `@praxisui/charts`.

### O que muda com `AbstractReadOnlyResourceController` + `AbstractReadOnlyResourceService`

O `praxis-metadata-starter` resolve esse dilema aplicando **[CQRS (Martin Fowler)](https://martinfowler.com/bliki/CQRS.html)** na própria hierarquia de classes — separando modelos de **leitura** e **escrita** desde o contrato **[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)** / **[JSON Schema](https://json-schema.org/)** e a semântica HTTP (**[RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)**):

- **Segurança por construção:** `AbstractReadOnlyResourceController` herda diretamente de `AbstractResourceQueryController` e define `isReadOnlyResource() = true`. Nenhuma rota de mutação (`POST /`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch`) sequer é mapeada no Spring MVC, evitando bloqueios tardios (`405`).
- **Contrato coerente em toda a pilha:** os links `schema` já saem com `readOnly=true`, o `/capabilities` (HATEOAS — [Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html)) informa com honestidade que o recurso não suporta mutação, e o `@praxisui/crud` remove automaticamente os botões de escrita mantendo filtros, ordenação, exportação e ficha 360° ativos.
- **Consulta, segurança e analytics completos de graça:** sobre **[Jakarta Persistence](https://jakarta.ee/specifications/persistence/)** + `@Immutable`, a view ganha paginação *offset*/cursor, busca por IDs, *options*, escopo de dados no servidor ([OWASP API1:2023](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)), exportação CSV/JSON/XLSX e `/stats/*` com *k-anonymity* opcional.

### De onde o dado sai e para onde vai

```mermaid
flowchart LR
    VIEW["View SQL / Entidade @Immutable (vw_vendas_resumo)"] --> REPO["BaseResourceRepository"]
    REPO --> SVC["AbstractReadOnlyResourceService (Escopo de dados + @Filterable + Stats/k-anonymity + Export)"]
    SVC --> CTRL["AbstractReadOnlyResourceController (isReadOnlyResource = true)"]
    CTRL --> QRY["Rotas query-only (/filter, /filter/cursor, /locate, /all, /{id}, /options/*, /export, /stats/*)"]
    CTRL --> DISC["Descoberta (/capabilities, /{id}/capabilities, /{id}/surfaces, /schemas → /schemas/filtered?...&readOnly=true)"]
    QRY --> CONS["@praxisui/crud (interactive), @praxisui/charts, Cockpit e IA"]
    DISC --> CONS
```

Por isso a regra central deste guia é:

> **Somente leitura é fronteira de contrato HTTP desde a origem — nunca um bloqueio tardio dentro de um controller mutável.**

---

## 2. As quatro regras essenciais

Antes de montar as classes da sua view, guarde estas quatro regras:

### Regra 1: separe leitura e escrita na herança — nunca simule *read-only* com exceções

Se o recurso nasce de uma view SQL, tabela materializada ou projeção analítica sem mutação, estenda `AbstractReadOnlyResourceController` e `AbstractReadOnlyResourceService`. Não estenda `AbstractResourceController` com DTOs de criação/edição fictícios nem lance `UnsupportedOperationException` em rotas HTTP que não deveriam existir.

### Regra 2: trate a view como imutável no JPA e garanta chave e ordenação determinísticas

Anote a entidade com `@Immutable` (do Hibernate) para desativar *dirty-checking* desnecessário em memória. Além disso, toda view mapeada em JPA precisa de um `@Id` **realmente único e estável** entre consultas — sem isso, o cache de primeiro nível do Hibernate retorna linhas repetidas e a paginação por cursor perde determinismo. Declare também `@DefaultSortColumn` na entidade para garantir ordenação previsível em `/all`, `/filter` e `/filter/cursor`.

### Regra 3: aplique segurança de linha e sigilo agregacional no servidor

Uma view de relatório quase sempre atravessa várias unidades, tenants ou grupos sensíveis. Sobrescreva `resolveResourceFilterAccessScope()` no Service para impor o escopo de acesso no banco (nunca confie no filtro vindo do navegador) e, quando o recurso expuser `/stats/*` sobre populações sensíveis, configure `minBucketCount` no `StatsFieldRegistry` para suprimir coortes pequenas (*k-anonymity*).

### Regra 4: no Angular (`@praxisui/crud`), use `interactionMode: 'interactive'`

Para recursos remotos somente leitura, **não** configure `interactionMode: 'inspect-only'` sem dados locais — isso trava filtros e interações da tela. Mantenha `interactionMode: 'interactive'`: filtros, paginação, exportação e Quick View 360° funcionam normalmente, enquanto os botões de criação, edição e exclusão ficam ausentes porque o próprio `/capabilities` e o schema (`readOnly=true`) refletem a natureza somente leitura do recurso.

---

## 3. Antes e depois: escrita bloqueada vs. trilho somente leitura

Compare o jeito frágil (estender um controller mutável e tentar bloquear a escrita) com o trilho canônico somente leitura.

### Antes (anti-padrão — polui OpenAPI, IA e UI com rotas de escrita falsas)

```java
// Anti-padrão ilustrativo — não faça isso para views ou projeções somente leitura
@ApiResource(value = "/api/relatorios/vendas-resumo", resourceKey = "relatorios.vendas-resumo")
public class VendaResumoController extends AbstractResourceController<
        VendaResumoDTO, Long, VendaResumoFilterDTO, VendaResumoDTO, VendaResumoDTO> {

    @Override
    public ResponseEntity<RestApiResponse<VendaResumoDTO>> create(VendaResumoDTO dto) {
        throw new UnsupportedOperationException("View somente leitura");
    }

    @Override
    public ResponseEntity<RestApiResponse<VendaResumoDTO>> update(Long id, VendaResumoDTO dto) {
        throw new UnsupportedOperationException("View somente leitura");
    }

    @Override
    public ResponseEntity<Void> delete(Long id) {
        throw new UnsupportedOperationException("View somente leitura");
    }
}
```

### Depois (trilho *query-only* canônico)

```java
// Forma canônica — fronteira somente leitura real desde o Spring MVC
@ApiResource(value = "/api/relatorios/vendas-resumo", resourceKey = "relatorios.vendas-resumo")
public class VendaResumoController extends AbstractReadOnlyResourceController<
        VendaResumoDTO, Long, VendaResumoFilterDTO> {
    // Apenas getService(), getResponseId(...) e, quando desejado, getById com @UiSurface("detail")
}
```

### O que muda na prática

| Aspecto | Antes (escrita bloqueada na mão) | Depois (`AbstractReadOnlyResourceController`) |
|---|---|---|
| **Rotas no Spring MVC e OpenAPI** | Publica `POST /`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch` | Apenas rotas de consulta, *options*, exportação, `/stats/*` e descoberta |
| **Links de schema (`_links.schema`)** | Aponta para `readOnly=false` | Publica `readOnly=true` automaticamente (`isReadOnlyResource() = true`) |
| **Assinatura genérica do Controller** | Obriga inventar `CreateDTO` e `UpdateDTO` falsos | Apenas 3 parâmetros: `<ResponseDTO, ID, FilterDTO>` |
| **Assistente de IA e `/capabilities`** | Enxerga operações de escrita quebradas | Sabe desde a descoberta que o recurso é exclusivamente analítico/leitura |
| **Desempenho no Hibernate** | Sem `@Immutable`, mantém *snapshots* de *dirty-checking* | Com `@Immutable`, leitura limpa e sem risco de *flush* acidental |

**Exemplo do link `schema` publicado automaticamente pelo controller somente leitura:**

```text
GET /schemas/filtered?path=/api/relatorios/vendas-resumo/all&operation=get&schemaType=response&idField=id&readOnly=true
```

---

## 4. Passo a passo completo: fatia vertical compilável

Os 7 arquivos abaixo formam uma fatia vertical completa do recurso **Resumo de Vendas (`vw_vendas_resumo`)**, pronta para compilar em Java 21 e passar com **zero apontamentos** no `SemanticMetadataReviewer`. Cada etapa explica o papel real das anotações utilizadas.

### Passo 1: Entidade JPA (view marcada com `@Immutable`)

Note três detalhes essenciais nesta entidade:
- `@Immutable` informa ao Hibernate que as linhas nunca sofrem `UPDATE` nem precisam de *dirty-checking*;
- `@OptionLabel` define qual coluna vira o rótulo automático em `/options/filter` e `/options/by-ids`;
- `@DefaultSortColumn(priority = 1, ascending = false)` garante ordenação padrão decrescente por competência em `/all`, `/filter` e `/filter/cursor`.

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

### Passo 2: DTO de resposta (`VendaResumoDTO`)

Mesmo em um recurso somente leitura, o `ResponseDTO` governa a tabela, o Quick View 360° e a formatação de valores:
- `@ResourceIdentity` declara qual campo é chave, título, subtítulo e metadado complementar da ficha 360°;
- `@ResourceReference(..., previewSurfaceId = "detail")` no campo de título (`regional`) permite clicar na linha da tabela para abrir a visualização detalhada;
- `UISchemaPreset.LOCAL_DATE` e `UISchemaPreset.MONETARY_AMOUNT` publicam automaticamente `x-ui.valuePresentation` (`"date"` e `"currency"`).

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

**Principais chaves publicadas em `x-ui` para `valorTotal` (recorte didático do `CustomOpenApiResolver`):**

```json
{
  "name": "valorTotal",
  "label": "Valor total",
  "type": "number",
  "controlType": "currency",
  "numericFormat": "currency",
  "valuePresentation": {
    "type": "currency"
  },
  "quickViewVisible": true,
  "quickViewOrder": 10
}
```

### Passo 3: DTO de filtro (`VendaResumoFilterDTO`)

O mesmo `FilterDTO` alimenta simultaneamente `/filter`, `/filter/cursor`, `/locate`, `/export` e os endpoints analíticos `/stats/*` — você declara os critérios uma única vez:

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

### Passo 4: Repository (`BaseResourceRepository`)

Estender `BaseResourceRepository<VendaResumo, Long>` habilita `JpaSpecificationExecutor` (usado pelo motor `@Filterable`) sem exigir consultas manuais:

```java
package com.example.reports.sales;

import org.praxisplatform.uischema.repository.base.BaseResourceRepository;

public interface VendaResumoRepository extends BaseResourceRepository<VendaResumo, Long> {
}
```

### Passo 5: Mapper somente leitura (`ResourceMapper`)

Como não há criação nem atualização, use `Void` na 3.ª e na 4.ª posição de `ResourceMapper<E, ResponseDTO, Void, Void, ID>` e deixe `newEntity`/`applyUpdate` protegidos por `UnsupportedOperationException` como defesa em profundidade (o controller nunca invocará esses métodos):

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

### Passo 6: Service somente leitura (com `StatsFieldRegistry` e `StatsSupportConfig`)

Ao estender `AbstractReadOnlyResourceService`, filtragem, paginação, *options* e exportação já vêm prontos. Declarando `StatsFieldRegistry` e `StatsSupportConfig`, você libera também `/stats/group-by`, `/stats/timeseries`, `/stats/distribution` e `/stats/comparison` com segurança de allowlist:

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

> **Pegadinha importante no `StatsFieldRegistry.Builder`:** o builder indexa os descritores por nome de campo (`Map.put`). Nunca registre o mesmo campo duas vezes (por exemplo, `numericHistogramMeasureField("valorTotal", ...)` seguido de `numericMeasureField("valorTotal", ...)`), pois a segunda chamada sobrescreve a primeira e desabilita a elegibilidade de histograma (`/stats/distribution`). Use apenas `numericHistogramMeasureField(...)`, que já habilita tanto medidas numéricas quanto distribuição por histograma.

**Exemplo de requisição analítica atendida automaticamente após esse passo (`POST /api/relatorios/vendas-resumo/stats/group-by`):**

```json
{
  "field": "regional",
  "metric": {
    "operation": "SUM",
    "field": "valorTotal"
  },
  "filter": {
    "competenciaEntre": ["2026-01-01", "2026-03-31"]
  }
}
```

### Passo 7: Controller somente leitura (`AbstractReadOnlyResourceController`)

Repare em dois cuidados que evitam apontamentos do `SemanticMetadataReviewer`:
- Sobrescreva `getById` para declarar `@Operation` de domínio e `@UiSurface(id = "detail", kind = SurfaceKind.VIEW, scope = SurfaceScope.ITEM)` (evita `item-detail-surface-missing` e habilita o Quick View 360°);
- Em recursos com `@QuickFilter`, declare ao menos dois recortes úteis com `@FilterCriterion` tipado coerente com o `FilterDTO`.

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

## 5. Boas práticas de produção: filtros, ordenação, sigilo e UI

- **Filtros e ordenação *fail-closed*:** declare `@Filterable` no `FilterDTO`, `@DefaultSortColumn` na entidade e `@UISchema(sortPath = ...)` / `sortable = false` conforme o `ResourceSortRegistry`. Use `@OptionLabel` na entidade para projeção automática de `OptionDTO` em `/options/filter`.
- **Formatação automática (`x-ui.valuePresentation`):** o starter publica `x-ui.valuePresentation` automaticamente para `currency` (`UISchemaPreset.MONETARY_AMOUNT`, `NumericFormat.CURRENCY` ou `@UiFormat(currency = ...)`), `percentage` (`NumericFormat.FRACTION` / `PERCENT`), `date`, `datetime`, `time`, `number` e `boolean`.
- **Sigilo agregacional (*k-anonymity*):** quando uma projeção analítica puder expor indivíduos por meio de grupos muito pequenos (por exemplo, remuneração por unidade com menos de 5 pessoas), informe o limiar `minBucketCount` diretamente no `StatsFieldRegistry`:
  ```java
  // Trecho ilustrativo de configuração de k-anonymity no StatsFieldRegistry
  StatsFieldRegistry.builder()
      .categoricalGroupByBucket("regional", "regional", 5) // suprime grupos com contagem < 5
      .build();
  ```
  Veja os detalhes completos em [Declarative `k-anonymity`](../technical/READ-ONLY-K-ANONYMITY-RFC.md).
- **Isolamento por linha (escopo de dados):** `AbstractReadOnlyResourceService` herda `resolveResourceFilterAccessScope()` — sobrescreva-o sempre que a view precisar restringir linhas por tenant, unidade ou perfil autenticado (veja [Filtros e Paginação](FILTROS-E-PAGINACAO.md#escopo-de-acesso-server-side-resourcefilteraccessscope)).
- **Anti-duplicação em projeções `1:N` (`LEFT JOIN LATERAL`):** em views `@Immutable` que projetam uma linha operacional por registro combinando tabelas filhas `1:N` (por exemplo, titular vigente ou evento mais recente), prefira `LEFT JOIN LATERAL (... ORDER BY ... LIMIT 1)` ou CTE pré-agregada para evitar multiplicação de linhas (*double-counting*) em `POST /stats/*` e `/filter`.
- **Views hierárquicas e escalas temporais paralelas:** anote o `ResponseDTO` com `@ResourceHierarchy` (`x-ui.hierarchy`) ou `@ResourceTimelineLanes` (`x-ui.timelineLanes`) e habilite opt-in `.hierarchy(StatsSupportMode.AUTO)` / `.flow(StatsSupportMode.AUTO)` em `getStatsSupportConfig()` quando o recurso alimentar organogramas, raias temporais, Sunburst/Treemap ou Sankey/Chord.
- **Consumo no Angular (`@praxisui/crud`):** para telas somente leitura alimentadas por recursos remotos, mantenha `interactionMode: 'interactive'` (nunca `'inspect-only'` sem dados locais), permitindo que filtros, paginação, exportação e Quick View 360° funcionem normalmente enquanto os botões de escrita ficam ausentes pelo próprio `/capabilities`.

---

## 6. Referência: superfície HTTP e assinaturas genéricas

### Superfície HTTP herdada automaticamente

Ao estender `AbstractReadOnlyResourceController` (subclasse de `AbstractResourceQueryController`), o recurso publica automaticamente:

- **Consultas e paginação:**
  - `GET /{id}` — busca item por ID (com `_links` e `ETag` quando versionado);
  - `GET /all` — lista completa ordenada por `@DefaultSortColumn`;
  - `GET /by-ids` — múltiplos registros por IDs na ordem solicitada;
  - `POST /filter` — filtragem e paginação *offset* via `GenericSpecificationsBuilder`;
  - `POST /filter/cursor` — paginação *keyset* por cursor (`after`/`before`);
  - `POST /locate` — posição absoluta e página de um ID no conjunto filtrado.
- **Lookups e *option sources*:**
  - `POST /options/filter` e `GET /options/by-ids` — projeção `OptionDTO{id, label}` para selects e buscas;
  - `POST /option-sources/{sourceKey}/options/filter` e `GET`/`POST /option-sources/{sourceKey}/options/by-ids`.
- **Exportação:**
  - `POST /export` — exportação CSV, JSON e Excel (`.xlsx`) governada (quando `supportsCollectionExport() == true`).
- **Analytics e receitas verificadas:**
  - `POST /stats/group-by`, `POST /stats/timeseries`, `POST /stats/distribution`, `POST /stats/comparison` — ativos conforme `StatsFieldRegistry` e `getStatsSupportConfig()`;
  - `POST /stats/hierarchy` (`ADJACENCY`/`DIMENSIONS`) e `POST /stats/flow` (`PAIR`/`STAGES`) — opt-in via `.hierarchy(StatsSupportMode.AUTO)` / `.flow(StatsSupportMode.AUTO)` em `getStatsSupportConfig()`;
  - `GET /stats/capabilities`, `GET /stats/recipes`, `POST /stats/recipes/{recipeId}` e, quando habilitados, `/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual` (e respectivas rotas `/jobs`).
- **Descoberta semântica e schemas:**
  - `GET /capabilities` e `GET /{id}/capabilities`;
  - `GET /{id}/surfaces`, `GET /{id}/surfaces/{surfaceId}/summary`, `GET /actions` e `GET /{id}/actions` (as surfaces de coleção ficam no catálogo global `GET /schemas/surfaces?resource=<resourceKey>`);
  - `GET /schemas` — redireciona para `/schemas/filtered` do recurso já com `readOnly=true`.

> **Rotas propositalmente ausentes:** `POST /`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch`, `POST /{id}/duplicate-draft` e rotas `/bulk/*`.

### Assinaturas genéricas por camada

| Camada | Classe / Interface base | Ordem dos parâmetros genéricos |
|---|---|---|
| **Repository** | `BaseResourceRepository` | `<E, ID>` *(2 parâmetros)* |
| **Mapper** | `ResourceMapper` | `<E, ResponseDTO, Void, Void, ID>` *(5 parâmetros — `Void` em `CreateDTO` e `UpdateDTO`)* |
| **Service** | `AbstractReadOnlyResourceService` | `<E, ResponseDTO, ID, FilterDTO>` *(4 parâmetros — `E` é o 1.º, `ID` é o 3.º)* |
| **Controller** | `AbstractReadOnlyResourceController` | `<ResponseDTO, ID, FilterDTO>` *(3 parâmetros — **sem `E`**, `ID` é o 2.º)* |

---

## 7. Quando usar vs. quando não usar

| Necessidade do recurso | Base canônica no starter | Por quê |
|---|---|---|
| View SQL, projeção consolidada, relatório analítico ou entidade `@Immutable` sem mutação | **`AbstractReadOnlyResourceController` + `AbstractReadOnlyResourceService`** | Fronteira *query-only* real, `readOnly=true` nos links e zero rotas de escrita no OpenAPI. |
| Recurso que só aceita criação (ex.: log append-only ou protocolo) | **`AbstractCreateResourceController`** | Expõe consulta + `POST /`, sem `PUT` nem `DELETE`. |
| Recurso com criação e edição, mas sem exclusão física | **`AbstractCreateUpdateResourceController`** | Expõe consulta + `POST /` + `PUT /{id}`, sem `DELETE`. |
| Recurso com exclusão unitária aprovada, mas sem exclusão em lote | **`AbstractUnitDeleteResourceController`** | Adiciona `DELETE /{id}` sem abrir `DELETE /batch`. |
| Recurso transacional completo (consulta, manutenção e lote) | **`AbstractResourceController` + `AbstractBaseResourceService`** | Superfície completa de leitura, escrita e exclusão em lote. |
| Processo de coleção puramente orientado a comandos (sem listagem nem manutenção próprias) | **`AbstractCollectionCommandResourceController`** | Expõe apenas `/actions`, `/capabilities` e os `@WorkflowAction` declarados. |

---

## 8. Lista de verificação para revisão

Use esta lista ao revisar um PR que publique uma view ou projeção somente leitura:

1. O controller estende `AbstractReadOnlyResourceController` e o service estende `AbstractReadOnlyResourceService` (sem estender `AbstractResourceController` para bloquear escrita na mão)?
2. A entidade está anotada com `@Immutable` e possui um `@Id` único e estável em todas as linhas da view SQL?
3. Existe `@DefaultSortColumn` na entidade e `@OptionLabel` caso o recurso participe de lookups?
4. O `ResponseDTO` declara `@ResourceIdentity` completo e `@ResourceReference(..., previewSurfaceId = "detail")` no campo de título, e o controller declara `@UiSurface(id = "detail", kind = SurfaceKind.VIEW, scope = SurfaceScope.ITEM)`?
5. No `StatsFieldRegistry`, nenhum campo foi registrado duas vezes (usando apenas `numericHistogramMeasureField` para campos que precisam de medida + histograma)?
6. Se a view contiver dados multi-tenant ou restritos por unidade, `resolveResourceFilterAccessScope()` foi sobrescrito no Service?
7. Se a view expuser agregações sobre grupos sensíveis, o limiar `minBucketCount` (*k-anonymity*) foi configurado nos buckets categóricos?
8. No frontend Angular (`@praxisui/crud`), a tela remota usa `interactionMode: 'interactive'` (e não `'inspect-only'`)?
9. O `SemanticMetadataReviewer` roda na suíte de testes sobre o DTO de resposta, o `FilterDTO` e o controller com zero `ERROR`?

### O que o revisor automático já confere vs. o que depende de revisão humana

| Conferido automaticamente (`SemanticMetadataReviewer` / compilação) | Depende de revisão humana |
|---|---|
| Presença de `@UiSurface` de detalhe de item (`item-detail-surface-missing`), coerência de `@ResourceIdentity` e `@ResourceReference`, validade dos `@QuickFilter` e `@FilterCriterion`, descrições de `@Schema`, compatibilidade de `@UISchema`/`@UiFormat` e assinaturas genéricas em compilação. | Unicidade real da coluna `@Id` na view SQL, existência de índices no banco para colunas filtráveis/ordenáveis, necessidade de `resolveResourceFilterAccessScope()` (escopo de dados), definição do limiar `minBucketCount` de *k-anonymity* e escolha de `interactionMode: 'interactive'` no Angular. |

---

## 9. Glossário

| Termo | Significado neste guia |
|---|---|
| **`@Immutable`** | Anotação do Hibernate que marca uma entidade/view como somente leitura, desativando *dirty-checking* e impedindo atualizações acidentais |
| ***Query-only*** | Fronteira arquitetural em que o recurso expõe apenas operações de consulta, analytics e descoberta, sem nenhuma rota de escrita |
| **Fatia vertical** | Conjunto completo e mínimo de classes de ponta a ponta (Entidade, DTOs, Repository, Mapper, Service e Controller) que compila e funciona em conjunto |
| ***k-anonymity* (`minBucketCount`)** | Regra de sigilo agregacional que suprime grupos estatísticos com contagem menor que um limiar mínimo para impedir reidentificação de indivíduos |
| **Escopo de dados** | Isolamento obrigatório por linha aplicado no servidor (`resolveResourceFilterAccessScope()`) independentemente dos filtros enviados pelo cliente. Distinto da *Row-Level Security* (RLS) do PostgreSQL, que é aplicada pelo próprio banco e pode ser usada como camada adicional |
| **Quick View 360°** | Painel de visualização rápida de um registro no runtime Angular, alimentado por `@ResourceIdentity`, `@ResourceReference` e `@UiSurface(id = "detail")` |
| ***Keyset* / cursor** | Paginação estável baseada em marcador de posição (`POST /filter/cursor`), mais consistente e eficiente do que `OFFSET` em volumes grandes |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Exportação de Coleções (*Collection Export*)](COLLECTION-EXPORT.md)
- [Guia Prático — Anotações Tipadas de Metadados `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Declarative `k-anonymity` em Recursos Somente Leitura](../technical/READ-ONLY-K-ANONYMITY-RFC.md)
- [Conceito: Analytics, Explicabilidade e Inteligência Epistêmica](../concepts/analytics-explainability-and-epistemic-intelligence.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Arquitetura e Persistência:** [CQRS (Martin Fowler)](https://martinfowler.com/bliki/CQRS.html) · [Jakarta Persistence](https://jakarta.ee/specifications/persistence/) · [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html)
- **Contratos, HTTP e Segurança:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [OWASP API Security Top 10 — API1:2023 (BOLA)](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/)

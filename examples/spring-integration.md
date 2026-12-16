# Integração Spring Boot Ponta a Ponta

Este exemplo mostra uma integração mínima e compilável entre uma aplicação Spring Boot e o `praxis-metadata-starter` no baseline atual.

## Objetivo

Demonstrar um caminho autocontido para:

- subir a aplicação Spring Boot 3.5 + Java 21
- expor um controller read-only ou mutável no baseline canônico atual
- publicar `OpenAPI + x-ui`, `@ResourceIdentity`, `UISchemaPreset` e `@UiPresentation`
- responder `/schemas/filtered`, `/schemas/domain`, `/{resource}/capabilities`, `/filter/cursor` e `/praxis/cockpit`

## Regras

- use `@ApiResource(value = ..., resourceKey = ...)` e `@ApiGroup` (não combine `@RestController` com `@ApiResource`)
- publique DTOs separados com `@Schema`, `@UISchema` e `@ResourceIdentity`
- use o core *resource-oriented* canônico (`AbstractResourceController` ou `AbstractReadOnlyResourceController`)
- mantenha ordenação determinística na entidade com `@DefaultSortColumn` (para suporte a `/all`, `/filter` e `/filter/cursor`)
- mantenha o contrato consumível por `@praxisui/*` e pelo `/praxis/cockpit`

## Exemplo mínimo (Read-Only)

```java
@ApiResource(
    value = ApiPaths.Catalog.CATEGORIAS,
    resourceKey = "catalog.categorias",
    identity = @ResourceIdentity(
        keyField = "id",
        titleField = "nome",
        subtitleField = "codigo",
        metadataFields = {"ativo"}
    )
)
@ApiGroup("catalog")
public class CategoriaController
    extends AbstractReadOnlyResourceController<CategoriaResponseDTO, Integer, CategoriaFilterDTO> {

    private final CategoriaService service;

    public CategoriaController(CategoriaService service) {
        this.service = service;
    }

    @Override
    protected CategoriaService getService() {
        return service;
    }

    @Override
    protected Integer getResponseId(CategoriaResponseDTO dto) {
        return dto.getId();
    }
}
```

```java
@Service
public class CategoriaService
    extends AbstractReadOnlyResourceService<Categoria, CategoriaResponseDTO, Integer, CategoriaFilterDTO> {

    private final CategoriaMapper mapper;

    public CategoriaService(CategoriaRepository repository, CategoriaMapper mapper) {
        super(repository, Categoria.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<Categoria, CategoriaResponseDTO, ?, ?, Integer> getResourceMapper() {
        return mapper;
    }
}
```

## Exemplo de DTO de resposta com identidade, presets e apresentação tipada

```java
import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.annotation.PresentationAppearance;
import org.praxisplatform.uischema.annotation.PresentationPresenter;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.UiPresentation;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

@ResourceIdentity(
    keyField = "id",
    titleField = "nome",
    subtitleField = "codigo",
    metadataFields = {"ativo"}
)
public class CategoriaResponseDTO {

    @Schema(description = "Identificador único da categoria no catálogo institucional.")
    @UISchema(label = "ID", hidden = true)
    private Integer id;

    @Schema(description = "Código identificador único da categoria para integração e busca rápida.")
    @UISchema(label = "Código", preset = UISchemaPreset.ENTERPRISE_CODE, order = 10)
    private String codigo;

    @Schema(description = "Nome oficial da categoria exibido em catálogos e listagens.")
    @UISchema(label = "Nome", preset = UISchemaPreset.ENTERPRISE_NAME, order = 20)
    private String nome;

    @Schema(description = "Indica se a categoria está ativa para novos vínculos no catálogo.")
    @UISchema(label = "Situação", order = 30)
    @UiPresentation(
        presenter = PresentationPresenter.BADGE,
        appearance = PresentationAppearance.SOFT,
        labelTrue = "Ativa",
        labelFalse = "Inativa",
        toneTrue = PresentationTone.SUCCESS,
        toneFalse = PresentationTone.NEUTRAL
    )
    private Boolean ativo;

    // getters e setters
}
```

## Resultado esperado

- `GET /v3/api-docs/catalog` responde com o documento do grupo enriquecido com `x-ui`
- `GET /schemas/filtered?path=/api/catalog/categorias/all&operation=get&schemaType=response` resolve o contrato estrutural com `@ResourceIdentity` e `x-ui.presentation`
- `GET /schemas/domain?resource=catalog.categorias` publica a entrada semântica no catálogo de domínio
- `GET /api/catalog/categorias/capabilities` publica o snapshot contextual com `readOnly=true`
- `POST /api/catalog/categorias/filter/cursor` suporta paginação por cursor quando a entidade declara `@DefaultSortColumn`
- `GET /praxis/cockpit` exibe o recurso no cockpit automático do host

## Próximos passos

- [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md)
- [Ordenação Padrão e `ResourceSortRegistry`](../guides/ORDEM-PADRAO.md)

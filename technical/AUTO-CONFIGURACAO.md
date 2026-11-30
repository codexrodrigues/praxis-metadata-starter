# Auto-Configuração do Praxis Metadata Starter

Este documento descreve a auto-configuração Spring Boot do `praxis-metadata-starter`.

Para a visão arquitetural e os guias de adoção, consulte também:

- [README principal](../../README.md)
- [Índice da documentação](../index.md)
- [Visão arquitetural](../architecture-overview.md)

## Auto-configurações registradas

O starter declara seis classes em `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`:

1. **`PraxisMetadataAutoConfiguration`** (`@AutoConfiguration(before = SpringDocConfiguration.class)`):
   - Registra o component scan dos pacotes de controllers documentais/cockpit, tratamento global de exceções, serviços e filtros.
   - Inicializa `DynamicSwaggerConfig` para agrupamento automático por `@ApiResource` e `@ApiGroup`.
   - Publica o grupo de infraestrutura `praxis-metadata-infra` e, condicionalmente, o grupo catch-all `application` (`praxisMetadataApplicationOpenApi`, controlado por `praxis.openapi.application-group.enabled`).
   - Configura `ResourceVersionEtagService` (quando `praxis.resource-version.etag.secret` está definido) e `ResourceVersionScopeProvider` padrão.

2. **`OpenApiUiSchemaAutoConfiguration`**:
   - Registra o pipeline de enriquecimento OpenAPI (`CustomOpenApiResolver`, `UiAnalyticsOpenApiCustomizer`, `RelatedResourceResponseSchemaCustomizer`, `BulkResourceOperationIdCustomizer`, `PraxisExpressionValidationOpenApiCustomizer`).
   - Configura leitura e cache de documentos (`OpenApiDocumentService` / `CachedOpenApiDocumentService`, `OpenApiDocumentWarmup`), resolução de operações e schemas (`CanonicalOperationResolver`, `BatchCanonicalOperationResolver`, `SchemaReferenceResolver`), discovery (`SurfaceCatalogService`, `ActionCatalogService`, `CapabilityService`, `SemanticDomainCatalogService`), lookups (`OptionSourceRegistry`, `CompositeOptionSourceQueryExecutor`), exportação (`CollectionExportExecutor`), determinações reativas (`ReactiveDeterminationDefinitionRegistry`), fatos (`ResourceFactCatalogProvider`) e campos customizados (`CustomFieldSchemaEnricher`).

3. **`OpenApiResponseGenerationAutoConfiguration`**:
   - Registra `GenerationScopedGenericResponseService` antes do builder MVC padrão do Springdoc para isolar a geração de respostas por grupo OpenAPI sem acumular handlers ou vazar schemas entre grupos.

4. **`OpenApiWriterAutoConfiguration`**:
   - Ativa `OrderedOpenApiJsonResponse` quando `springdoc.writer-with-order-by-keys=true` para serialização ordenada dos documentos OpenAPI.

5. **`PraxisBulkWebAutoConfiguration`**:
   - Registra `PraxisBulkProtocolHttpMessageConverter` (com precedência sobre o conversor Jackson padrão para leitura estrita de payloads bulk), `BulkOperationIdentityDiscovery`, `BulkOperationStatusLookup` (condicional a `BulkExecutionInfrastructure`) e a síntese dos schemas de avaliação bulk no OpenAPI.
   - Compõe exclusivamente a camada de protocolo web: não executa migrações de banco, não altera o `ObjectMapper` global e não inicia workers automaticamente.

6. **`BulkOperationLifecycleAutoConfiguration`**:
   - Ativação condicional (controlada por `praxis.bulk.lifecycle.enabled`, ativo quando `BulkControlPlaneInfrastructure` e `BulkExecutionInfrastructure` estão registrados no contexto).
   - Registra `GovernedOpenApiPublicationFilter` alinhado à cadeia de segurança Spring Boot (com escopo configurável via `praxis.bulk.lifecycle.openapi-guard-mode` entre `GLOBAL_STRICT` e `BULK_SCOPED`), `BulkOperationLifecycle`, `BulkPublicationJobService` (incluindo convergência assíncrona no startup via `praxis.bulk.lifecycle.startup-convergence`) e o controller administrativo de publicação.

## Endpoints disponibilizados automaticamente

Ao adicionar a dependência do `praxis-metadata-starter`, a aplicação passa a publicar:

- OpenAPI 3.0 enriquecido com `x-ui` e `x-domain-governance` em `/v3/api-docs/{group}`
- `/schemas/filtered` (`ApiDocsController`)
- `/schemas/catalog` (`DomainCatalogController`)
- `/schemas/domain` (`SemanticDomainCatalogController`)
- `/schemas/surfaces` (`SurfaceCatalogController`)
- `/schemas/actions` (`ActionCatalogController`)
- `/praxis/cockpit` (`PraxisCockpitController`)

## Propriedades relevantes

As propriedades abaixo estão documentadas em `META-INF/additional-spring-configuration-metadata.json` e nos componentes de auto-configuração:

| Propriedade | Padrão | Descrição |
| --- | --- | --- |
| `praxis.openapi.application-group.enabled` | `true` | Habilita o grupo OpenAPI catch-all `application`. Defina `false` em hosts multi-grupo de grande porte para evitar capturar um documento agregado redundante (nesse modo, `GET /schemas/catalog` exige `group` ou `path` explícitos sem bean `praxisMetadataApplicationOpenApi`). |
| `praxis.openapi.prewarm.enabled` | `false` | Habilita o aquecimento assíncrono em background dos grupos OpenAPI após `ApplicationReadyEvent` (exige `app.openapi.internal-base-url`). |
| `praxis.openapi.http.connect-timeout` | `1s` | Timeout de conexão para leituras HTTP internas ao Springdoc. |
| `praxis.openapi.http.read-timeout` | `10s` | Timeout de leitura para chamadas HTTP internas ao Springdoc. |
| `praxis.openapi.bulk-composition-timeout` | `60s` | Orçamento máximo de admissão e aquisição de locks na composição OpenAPI de lifecycle bulk. |
| `praxis.openapi.bulk-identity-verification-scope` | `ALL_PUBLISHED_GROUPS` | Escopo de grupos OpenAPI inspecionados na verificação de `operationId` bulk (`ALL_PUBLISHED_GROUPS` ou `TARGET_GROUP`; sempre inspeciona todos os grupos quando o lifecycle governado está instalado). |
| `praxis.openapi.validation.api-resource-required` | `WARN` | Modo de validação no startup para controllers canônicos sem `@ApiResource` (`WARN`, `FAIL`, `IGNORE`). |
| `praxis.domain-catalog.cache.max-entries` | `512` | Limite máximo de entradas LRU mantidas em memória no cache de `SemanticDomainCatalogService`. |
| `praxis.query.by-ids.max` | `200` | Quantidade máxima de identificadores aceitos por requisição em `/{resource}/by-ids` e `options/by-ids`. |
| `praxis.pagination.max-size` | `200` | Tamanho máximo de página aceito por `/filter`, `/filter/cursor`, `/locate` e `/options/filter`. |
| `praxis.catalog.exclude-paths` | `/api/praxis/config/ui` | Lista separada por vírgula de paths excluídos do resumo de `GET /schemas/catalog`. |
| `praxis.bulk.lifecycle.enabled` | `true` | Controla se `BulkOperationLifecycleAutoConfiguration` ativa o lifecycle governado quando os beans de infraestrutura bulk estão presentes. |
| `praxis.bulk.lifecycle.auto-ready-on-startup` | `false` | Inicializador opt-in após `ContextRefreshedEvent` para publicar ou reconciliar operações de confirmação bulk para `READY`. |
| `praxis.bulk.lifecycle.openapi-guard-mode` | `GLOBAL_STRICT` | Controla o alcance do guard de publicação OpenAPI governada (`GLOBAL_STRICT` exige publicação atestada para `/v3/api-docs` e `/schemas/filtered`; `BULK_SCOPED` restringe o bloqueio *fail-closed* a capabilities, actions e execução bulk). |
| `praxis.bulk.lifecycle.startup-convergence` | `NONE` | Modo assíncrono de convergência de publicação bulk após `ApplicationReadyEvent` (`NONE`, `RECONCILE_ALL` ou `CONVERGE_ALL`). |
| `praxis.resource-version.etag.secret` | vazio | Segredo HMAC para emissão e verificação de `ETag` forte de revisão persistida via `ResourceVersionEtagService`. |
| `praxis.hateoas.enabled` | `true` | Controla a publicação de affordances `_links` em `RestApiResponse`. |
| `app.openapi.internal-base-url` | vazio | Origem interna explícita (por exemplo, `http://localhost:4003`) para consultas server-side ao Springdoc e prewarm em background. |

## Exemplo de recurso com auto-configuração ativa

```java
@ApiResource(value = ApiPaths.Workforce.PAYROLL_EVENTS, resourceKey = "workforce.payroll-events")
@ApiGroup("workforce")
public class PayrollEventController extends AbstractResourceController<
        PayrollEventResponseDTO,
        Long,
        PayrollEventFilterDTO,
        CreatePayrollEventDTO,
        UpdatePayrollEventDTO> {

    private final PayrollEventService service;

    public PayrollEventController(PayrollEventService service) {
        this.service = service;
    }

    @Override
    protected PayrollEventService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(PayrollEventResponseDTO dto) {
        return dto.getId();
    }
}
```

## Base interna do OpenAPI

Os endpoints internos que consultam o Springdoc resolvem a base nesta ordem:

1. `app.openapi.internal-base-url`
2. Contexto HTTP atual (quando executado durante uma requisição Servlet ativa)

Configure `app.openapi.internal-base-url` explicitamente sempre que a aplicação rodar atrás de proxy/gateway com porta distinta ou quando `praxis.openapi.prewarm.enabled=true`:

```properties
app.openapi.internal-base-url=http://localhost:4003
```

## Princípios de inicialização

- A ordem de registro garante que `DynamicSwaggerConfig` defina os grupos antes que o Springdoc inicialize seus builders com escopo `prototype` por grupo.
- Recursos seguem a hierarquia *resource-oriented* (`AbstractResourceController`, `AbstractReadOnlyResourceController`, etc.) com `@ApiResource` e `@ApiGroup`.
- Superfícies documentais e de discovery fazem parte do contrato público sem exigir configuração manual por recurso no host.

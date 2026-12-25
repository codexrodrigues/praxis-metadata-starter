package org.praxisplatform.uischema.capability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.analytics.UiAnalyticsAnnotationMapper;
import org.praxisplatform.uischema.annotation.AnalyticsDimensionBinding;
import org.praxisplatform.uischema.annotation.AnalyticsDrilldownLevel;
import org.praxisplatform.uischema.annotation.AnalyticsIntent;
import org.praxisplatform.uischema.annotation.AnalyticsMetricBinding;
import org.praxisplatform.uischema.annotation.AnalyticsOperation;
import org.praxisplatform.uischema.annotation.AnalyticsProjection;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.FilterBinding;
import org.praxisplatform.uischema.annotation.UiAnalytics;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.customfields.CustomFields;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.repository.base.BaseResourceRepository;
import org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver;
import org.praxisplatform.uischema.service.base.AbstractReadOnlyResourceService;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.stats.StatsCapability;
import org.praxisplatform.uischema.surface.AnnotationDrivenSurfaceDefinitionRegistry;
import org.praxisplatform.uischema.surface.DefaultSurfaceAvailabilityEvaluator;
import org.praxisplatform.uischema.surface.SurfaceCatalogItem;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.praxisplatform.uischema.surface.SurfaceDefinition;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.praxisplatform.uischema.validation.AnnotationConflictMode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomFieldsCapabilityAndSurfaceDrilldownContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void capabilityResolverPublishesCustomFieldsOnlyWhenStructurallySupported() throws Exception {
        JsonNode openApiDoc = objectMapper.readTree("""
                {
                  "paths": {
                    "/api/catalog/orders/filter": { "post": {} },
                    "/api/catalog/orders/{id}": { "get": {} }
                  }
                }
                """);
        OpenApiDocumentService docService = new OpenApiDocumentService() {
            @Override public String resolveGroupFromPath(String path) { return "catalog"; }
            @Override public JsonNode getDocumentForGroup(String group) { return openApiDoc; }
            @Override public String getOrComputeSchemaHash(String schemaId, java.util.function.Supplier<JsonNode> supplier) { return "h"; }
            @Override public void clearCaches() {}
        };

        ResourceStructuralCapabilities withCustomFields = new ResourceStructuralCapabilities(
                true, false, false, false, false, false, false, false, false, false, false, false,
                false, false, false, true, StatsCapability.empty(), null);
        OpenApiCanonicalCapabilityResolver enabledResolver = new OpenApiCanonicalCapabilityResolver(
                docService, ignored -> withCustomFields);
        Map<String, Boolean> enabledCaps = enabledResolver.resolve("/api/catalog/orders");
        assertEquals(Boolean.TRUE, enabledCaps.get("customFields"));

        // Backward compatibility: absent when resource does not support @CustomFields
        OpenApiCanonicalCapabilityResolver disabledResolver = new OpenApiCanonicalCapabilityResolver(
                docService, ignored -> ResourceStructuralCapabilities.unsupported());
        Map<String, Boolean> disabledCaps = disabledResolver.resolve("/api/catalog/orders");
        assertFalse(disabledCaps.containsKey("customFields"));

        // Service introspection auto-detects @CustomFields on Entity or ResponseDTO
        BaseResourceRepository<OrderEntityWithCustomFields, Long> repoWith = mock(BaseResourceRepository.class);
        BaseResourceRepository<PlainOrderEntity, Long> repoWithout = mock(BaseResourceRepository.class);
        ResourceMapper<OrderEntityWithCustomFields, PlainOrderDTO, PlainOrderDTO, PlainOrderDTO, Long> mapperWith = mock(ResourceMapper.class);
        ResourceMapper<PlainOrderEntity, PlainOrderDTO, PlainOrderDTO, PlainOrderDTO, Long> mapperWithout = mock(ResourceMapper.class);

        var serviceWith = new AbstractReadOnlyResourceService<OrderEntityWithCustomFields, PlainOrderDTO, Long, SimpleFilterDTO>(
                repoWith, OrderEntityWithCustomFields.class) {
            @Override
            protected ResourceMapper<OrderEntityWithCustomFields, PlainOrderDTO, ?, ?, Long> getResourceMapper() {
                return mapperWith;
            }
        };
        var serviceWithout = new AbstractReadOnlyResourceService<PlainOrderEntity, PlainOrderDTO, Long, SimpleFilterDTO>(
                repoWithout, PlainOrderEntity.class) {
            @Override
            protected ResourceMapper<PlainOrderEntity, PlainOrderDTO, ?, ?, Long> getResourceMapper() {
                return mapperWithout;
            }
        };

        assertTrue(serviceWith.getStructuralCapabilities().customFields());
        assertFalse(serviceWithout.getStructuralCapabilities().customFields());
    }

    @Test
    void uiSurfacePropagatesRelatedFilterBindingsAndPrimaryRetrocompatibly() throws Exception {
        OrdersSurfaceController controller = new OrdersSurfaceController();
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/orders/{id}/lines").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, OrdersSurfaceController.class.getMethod("orderLines", Long.class))
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/orders/{id}/history").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, OrdersSurfaceController.class.getMethod("orderHistory", Long.class))
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        CanonicalOperationResolver opResolver = new CanonicalOperationResolver() {
            @Override
            public String resolveGroup(String path) {
                return "catalog";
            }

            @Override
            public CanonicalOperationRef resolve(String path, String method) {
                return new CanonicalOperationRef("catalog", "op", path, method.toUpperCase());
            }

            @Override
            public CanonicalOperationRef resolve(HandlerMethod handlerMethod, RequestMappingInfo mappingInfo) {
                String path = mappingInfo.getPatternValues().iterator().next();
                String method = mappingInfo.getMethodsCondition().getMethods().iterator().next().name();
                return new CanonicalOperationRef("catalog", handlerMethod.getMethod().getName(), path, method);
            }

            @Override
            public java.util.Optional<CanonicalOperationRef> resolveByOperationId(String operationId) {
                return java.util.Optional.of(new CanonicalOperationRef("catalog", operationId, "/api/catalog/orders", "GET"));
            }
        };

        AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                mapping, null, opResolver, new FilteredSchemaReferenceResolver(), AnnotationConflictMode.FAIL);
        List<SurfaceDefinition> defs = registry.findByResourceKey("catalog.orders");
        assertEquals(2, defs.size());

        SurfaceCatalogService catalogService = new SurfaceCatalogService(
                registry,
                new DefaultSurfaceAvailabilityEvaluator(List.of()),
                (rk, rp, id) -> new org.praxisplatform.uischema.surface.SurfaceAvailabilityContext(
                        rk, rp, id, null, null, null, Set.of(), null)
        );
        var catalog = catalogService.findByResourceKey("catalog.orders");

        SurfaceCatalogItem linesItem = catalog.surfaces().stream()
                .filter(s -> "lines".equals(s.id())).findFirst().orElseThrow();
        assertEquals(Boolean.TRUE, linesItem.primary());
        assertNotNull(linesItem.relatedResource());
        assertEquals(2, linesItem.relatedResource().filterBindings().size());
        assertEquals("id", linesItem.relatedResource().filterBindings().get(0).sourceField());
        assertEquals("orderId", linesItem.relatedResource().filterBindings().get(0).targetFilterField());
        assertEquals("eq", linesItem.relatedResource().filterBindings().get(0).operator());
        assertEquals(Boolean.TRUE, linesItem.relatedResource().filterBindings().get(0).required());

        // Backward compatibility: non-primary surface without filterBindings omits both keys in JSON
        SurfaceCatalogItem historyItem = catalog.surfaces().stream()
                .filter(s -> "history".equals(s.id())).findFirst().orElseThrow();
        JsonNode historyJson = objectMapper.valueToTree(historyItem);
        assertFalse(historyJson.has("primary"));
        assertFalse(historyJson.path("relatedResource").has("filterBindings"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void analyticsProjectionEmitsDrilldownLevelsValidatedAgainstSpecAndRejectsBlankField() throws Exception {
        UiAnalyticsAnnotationMapper mapper = new UiAnalyticsAnnotationMapper();
        UiAnalytics annotation = DrilldownAnalyticsController.class.getAnnotation(UiAnalytics.class);
        Map<String, Object> xUiAnalytics = mapper.toXUiAnalytics(annotation, "/api/catalog/orders/stats/group-by");

        List<Map<String, Object>> projections = (List<Map<String, Object>>) xUiAnalytics.get("projections");
        assertEquals(1, projections.size());
        Map<String, Object> interactions = (Map<String, Object>) projections.get(0).get("interactions");
        assertEquals(Boolean.TRUE, interactions.get("drillDown"));
        List<Map<String, Object>> levels = (List<Map<String, Object>>) interactions.get("drilldownLevels");
        assertEquals(2, levels.size());
        assertEquals("regionCode", levels.get(0).get("field"));
        assertEquals("regionCode", levels.get(0).get("keyFilterField"));
        assertEquals("Regiao", levels.get(0).get("label"));
        assertEquals("group-by", levels.get(0).get("operation"));
        assertEquals("bar", levels.get(0).get("chartKind"));
        assertEquals("timeseries", levels.get(1).get("operation"));
        assertEquals("line", levels.get(1).get("chartKind"));

        JsonSchema analyticsSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(objectMapper.readTree(resolveProjectFile("docs/spec/x-ui-analytics.schema.json").toFile()));
        Set<ValidationMessage> errors = analyticsSchema.validate(objectMapper.valueToTree(xUiAnalytics));
        assertTrue(errors.isEmpty(), "x-ui.analytics with drilldownLevels must pass spec schema: " + errors);

        // Negative: blank field rejected fail-fast
        UiAnalytics invalid = InvalidDrilldownAnalyticsController.class.getAnnotation(UiAnalytics.class);
        assertThrows(IllegalArgumentException.class, () ->
                mapper.toXUiAnalytics(invalid, "/api/catalog/orders/stats/group-by"));
    }

    // --- Neutral Fixtures ---

    static class SimpleFilterDTO implements GenericFilterDTO {}

    static class PlainOrderDTO {
        private Long id;
        public Long getId() { return id; }
    }

    static class PlainOrderEntity {
        private Long id;
        public Long getId() { return id; }
    }

    static class OrderEntityWithCustomFields {
        private Long id;
        @CustomFields(resourceKey = "catalog.orders")
        private Map<String, Object> customFields;
        public Long getId() { return id; }
        public Map<String, Object> getCustomFields() { return customFields; }
    }

    @ApiResource(value = "/api/catalog/orders", resourceKey = "catalog.orders")
    @ApiGroup("catalog")
    static class OrdersSurfaceController extends AbstractResourceQueryController<PlainOrderDTO, Long, SimpleFilterDTO> {
        @GetMapping("/{id}/lines")
        @UiSurface(
                id = "lines",
                kind = SurfaceKind.VIEW,
                scope = SurfaceScope.ITEM,
                title = "Itens do pedido",
                primary = true,
                relatedChildResourceKey = "catalog.order-lines",
                relatedChildResourcePath = "/api/catalog/order-lines",
                relatedChildParentField = "orderId",
                relatedFilterBindings = {
                        @FilterBinding(sourceField = "id", targetFilterField = "orderId", operator = "eq", required = true),
                        @FilterBinding(sourceField = "tenantCode", targetFilterField = "tenantCode")
                },
                order = 1
        )
        public ResponseEntity<List<Object>> orderLines(@PathVariable Long id) { return null; }

        @GetMapping("/{id}/history")
        @UiSurface(
                id = "history",
                kind = SurfaceKind.VIEW,
                scope = SurfaceScope.ITEM,
                title = "Historico",
                relatedChildResourceKey = "catalog.order-history",
                relatedChildResourcePath = "/api/catalog/order-history",
                relatedChildParentField = "orderId",
                order = 2
        )
        public ResponseEntity<List<Object>> orderHistory(@PathVariable Long id) { return null; }

        @Override
        protected BaseResourceQueryService<PlainOrderDTO, Long, SimpleFilterDTO> getService() { return null; }

        @Override
        protected Long getResponseId(PlainOrderDTO dto) { return dto.getId(); }
    }

    @UiAnalytics(projections = {
            @AnalyticsProjection(
                    id = "orders-by-region",
                    intent = AnalyticsIntent.RANKING,
                    sourceOperation = AnalyticsOperation.GROUP_BY,
                    primaryDimension = @AnalyticsDimensionBinding(field = "regionCode", keyFilterField = "regionCode"),
                    primaryMetrics = {@AnalyticsMetricBinding(field = "id", aggregation = "count")},
                    drilldownLevels = {
                            @AnalyticsDrilldownLevel(field = "regionCode", keyFilterField = "regionCode", label = "Regiao", operation = AnalyticsOperation.GROUP_BY, chartKind = "bar"),
                            @AnalyticsDrilldownLevel(field = "createdAt", keyFilterField = "createdAtBetween", label = "Evolucao", operation = AnalyticsOperation.TIMESERIES, chartKind = "line")
                    }
            )
    })
    static class DrilldownAnalyticsController {}

    @UiAnalytics(projections = {
            @AnalyticsProjection(
                    id = "invalid-drilldown",
                    intent = AnalyticsIntent.RANKING,
                    sourceOperation = AnalyticsOperation.GROUP_BY,
                    primaryMetrics = {@AnalyticsMetricBinding(field = "id", aggregation = "count")},
                    drilldownLevels = {
                            @AnalyticsDrilldownLevel(field = "   ", label = "Invalido")
                    }
            )
    })
    static class InvalidDrilldownAnalyticsController {}

    private static Path resolveProjectFile(String relativePath) {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            Path direct = current.resolve(relativePath);
            if (Files.exists(direct)) {
                return direct;
            }
            Path nested = current.resolve("praxis-metadata-starter").resolve(relativePath);
            if (Files.exists(nested)) {
                return nested;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}

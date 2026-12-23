package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.praxisplatform.rules.contract.CompositionPolicy;
import org.praxisplatform.rules.contract.DecisionAggregationPolicy;
import org.praxisplatform.rules.contract.DecisionBinding;
import org.praxisplatform.rules.contract.DecisionSlot;
import org.praxisplatform.rules.contract.DecisionSource;
import org.praxisplatform.rules.contract.DecisionStage;
import org.praxisplatform.rules.contract.OverridePolicy;
import org.praxisplatform.rules.contract.RuleDecision;
import org.praxisplatform.rules.contract.RuleExecutorRef;
import org.praxisplatform.rules.contract.RuleFailPolicy;
import org.praxisplatform.rules.contract.RuleRuntimeCompatibility;
import org.praxisplatform.rules.contract.RuleSetDefinition;
import org.praxisplatform.rules.contract.RuleSetRef;
import org.praxisplatform.rules.contract.SlotCardinality;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilities;
import org.praxisplatform.uischema.capability.ResourceStructuralCapabilityResolver;
import org.praxisplatform.uischema.domain.DomainRuleSetCatalogProvider;
import org.praxisplatform.uischema.domain.DomainRuleSetDescriptor;
import org.praxisplatform.uischema.domain.DomainRuleSetIndexResponse;
import org.praxisplatform.uischema.domain.RuleDocumentationDescriptor;
import org.praxisplatform.uischema.domain.SemanticDomainCatalogService;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;
import org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver;
import org.praxisplatform.uischema.stats.StatsCapability;
import org.praxisplatform.uischema.surface.SurfaceDefinition;
import org.praxisplatform.uischema.surface.SurfaceDefinitionRegistry;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceResponseCardinality;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CatalogResourcesAndRuleSetsIndexContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void catalogResourcesPublishesCompactResourceManifestWithHasRuleSetsAndGroupVisual() throws Exception {
        DomainCatalogController controller = new DomainCatalogController();
        ReflectionTestUtils.setField(controller, "objectMapper", objectMapper);
        ReflectionTestUtils.setField(controller, "schemaReferenceResolver", new FilteredSchemaReferenceResolver());
        ReflectionTestUtils.setField(controller, "excludedPathsRaw", "");
        controller.initExcludedPaths();

        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> mappings = new LinkedHashMap<>();
        ShipmentsController shipments = new ShipmentsController();
        ShipmentViewsController shipmentViews = new ShipmentViewsController();
        InventoryItemsController inventory = new InventoryItemsController();

        mappings.put(RequestMappingInfo.paths("/api/logistics/shipments/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(shipments, ShipmentsController.class.getMethod("filter")));
        mappings.put(RequestMappingInfo.paths("/api/logistics/shipments").methods(RequestMethod.POST).build(),
                new HandlerMethod(shipments, ShipmentsController.class.getMethod("create")));
        mappings.put(RequestMappingInfo.paths("/api/logistics/shipment-views/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(shipmentViews, ShipmentViewsController.class.getMethod("filter")));
        mappings.put(RequestMappingInfo.paths("/api/inventory/items/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(inventory, InventoryItemsController.class.getMethod("filter")));
        when(handlerMapping.getHandlerMethods()).thenReturn(mappings);

        ResourceStructuralCapabilityResolver structuralResolver = path -> {
            if ("/api/logistics/shipments".equals(path)) {
                return new ResourceStructuralCapabilities(
                        true, false, false, false, false, false, false, false, false, false, false, false,
                        false, false, false, true, StatsCapability.empty(), null);
            }
            return ResourceStructuralCapabilities.unsupported();
        };

        DomainRuleSetDescriptor shipmentRuleSet = DomainRuleSetDescriptor.of(
                "logistics.shipments",
                jsonLogicRuleSet("logistics", "shipments", "logistics.shipments.create", "CREATE", OverridePolicy.PARAMETERIZABLE),
                "Validacao de expedicao",
                "Regras de criacao de expedicao.",
                List.of(),
                Map.of()
        );
        DomainRuleSetCatalogProvider ruleSetProvider = DomainRuleSetCatalogProvider.ofDescriptors(List.of(shipmentRuleSet));

        ReflectionTestUtils.setField(controller, "handlerMapping", handlerMapping);
        ReflectionTestUtils.setField(controller, "structuralCapabilityResolver", structuralResolver);
        ReflectionTestUtils.setField(controller, "domainRuleSetCatalogProvider", ruleSetProvider);

        ResponseEntity<DomainCatalogController.CatalogResponse> response = controller.getResourceCatalog(null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getHeaders().getCacheControl());
        assertTrue(response.getHeaders().getCacheControl().contains("private"));
        assertTrue(response.getHeaders().getVary().contains("X-Tenant"));
        DomainCatalogController.CatalogResponse body = response.getBody();
        assertNotNull(body);
        assertFalse(body.getEndpoints().isEmpty(), "Legacy endpoints array must remain populated");
        assertNotNull(body.getResources());
        assertEquals(3, body.getResources().size());

        DomainCatalogController.ResourceManifest shipmentsManifest = body.getResources().stream()
                .filter(r -> "logistics.shipments".equals(r.getResourceKey()))
                .findFirst().orElseThrow();
        assertEquals("/api/logistics/shipments", shipmentsManifest.getResourcePath());
        assertEquals("Expedicoes", shipmentsManifest.getVisual().getTitle());
        assertEquals("Logistica", shipmentsManifest.getGroupVisual().getTitle());
        assertEquals(Boolean.FALSE, shipmentsManifest.getReadOnly());
        assertEquals(Boolean.TRUE, shipmentsManifest.getCapabilities().get("create"));
        assertEquals(Boolean.TRUE, shipmentsManifest.getCapabilities().get("customFields"));
        assertTrue(shipmentsManifest.isHasRuleSets());

        // Resource governed by logistics.shipments inherits hasRuleSets=true and exposes governedByResourceKey
        DomainCatalogController.ResourceManifest viewsManifest = body.getResources().stream()
                .filter(r -> "logistics.shipment-views".equals(r.getResourceKey()))
                .findFirst().orElseThrow();
        assertEquals(Boolean.TRUE, viewsManifest.getReadOnly());
        assertEquals("logistics.shipments", viewsManifest.getGovernedByResourceKey());
        assertTrue(viewsManifest.isHasRuleSets());

        DomainCatalogController.ResourceManifest inventoryManifest = body.getResources().stream()
                .filter(r -> "inventory.items".equals(r.getResourceKey()))
                .findFirst().orElseThrow();
        assertFalse(inventoryManifest.isHasRuleSets());
        assertNull(inventoryManifest.getCapabilities().get("customFields"));

        // Verify JSON wire field name "hasRuleSets" and absence of resources on 3-arg CatalogResponse
        JsonNode json = objectMapper.valueToTree(body);
        assertTrue(json.path("resources").isArray());
        assertTrue(json.path("resources").get(1).has("hasRuleSets"));

        JsonNode standardCatalogJson = objectMapper.valueToTree(
                new DomainCatalogController.CatalogResponse("logistics", null, List.of()));
        assertFalse(standardCatalogJson.has("resources"));
    }

    @Test
    void domainRuleSetsEndpointReturnsGlobalIndexWithKindStudioEditableTitleAndFilters() throws Exception {
        DomainRuleSetDescriptor editableJsonLogic = DomainRuleSetDescriptor.of(
                "logistics.shipments",
                jsonLogicRuleSet("logistics", "shipments", "logistics.shipments.create", "CREATE", OverridePolicy.PARAMETERIZABLE),
                "Label fallback",
                "Descricao",
                List.of(),
                Map.of(),
                Map.of(),
                Map.of(),
                new RuleDocumentationDescriptor("Criacao de expedicao", "Resumo", null, null, List.of(), null)
        );
        DomainRuleSetDescriptor sealedJava = DomainRuleSetDescriptor.of(
                "finance.invoices",
                javaRuleSet("finance", "invoices", "finance.invoices.approve", "APPROVE", OverridePolicy.FORBIDDEN),
                "Aprovacao fiscal",
                "Regras Java seladas",
                List.of(),
                Map.of()
        );
        DomainRuleSetDescriptor hybridRuleSet = DomainRuleSetDescriptor.of(
                "logistics.shipments",
                hybridRuleSet("logistics", "shipments", "logistics.shipments.update", "UPDATE"),
                "Atualizacao hibrida",
                "Regras mistas",
                List.of(),
                Map.of()
        );

        SurfaceDefinitionRegistry surfaceRegistry = new SurfaceDefinitionRegistry() {
            @Override
            public List<SurfaceDefinition> findByResourceKey(String resourceKey) {
                if ("logistics.shipments".equals(resourceKey)) {
                    return List.of(dummySurface("logistics.shipments", "/api/logistics/shipments", "logistics"));
                }
                if ("finance.invoices".equals(resourceKey)) {
                    return List.of(dummySurface("finance.invoices", "/api/finance/invoices", "finance"));
                }
                return List.of();
            }

            @Override
            public List<SurfaceDefinition> findByGroup(String group) {
                return "logistics".equals(group) ? findByResourceKey("logistics.shipments") : List.of();
            }
        };

        ActionDefinitionRegistry actionRegistry = new ActionDefinitionRegistry() {
            @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByResourceKey(String resourceKey) { return List.of(); }
            @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByGroup(String group) { return List.of(); }
        };

        SemanticDomainCatalogService service = new SemanticDomainCatalogService(
                actionRegistry,
                surfaceRegistry,
                OptionSourceRegistry.builder().build(),
                null,
                null,
                Clock.systemUTC(),
                "demo-service",
                "Demo Service",
                "1.0.0",
                null,
                null,
                null,
                DomainRuleSetCatalogProvider.ofDescriptors(List.of(editableJsonLogic, sealedJava, hybridRuleSet)),
                null,
                null,
                null
        );
        SemanticDomainCatalogController controller = new SemanticDomainCatalogController(service);

        ResponseEntity<DomainRuleSetIndexResponse> globalResponse = controller.listRuleSets(null, null, null);
        assertEquals(HttpStatus.OK, globalResponse.getStatusCode());
        assertTrue(globalResponse.getHeaders().getVary().contains("X-Tenant"));
        DomainRuleSetIndexResponse index = globalResponse.getBody();
        assertNotNull(index);
        assertEquals(3, index.total());
        assertEquals(3, index.rulesets().size());

        // Ordered by resourceKey, ruleSetKey, operationKey
        var invoiceItem = index.rulesets().get(0);
        assertEquals("finance.invoices", invoiceItem.resourceKey());
        assertEquals("/api/finance/invoices", invoiceItem.resourcePath());
        assertEquals("finance.invoices.approve", invoiceItem.ruleSetKey());
        assertEquals("APPROVE", invoiceItem.operationKey());
        assertEquals("java", invoiceItem.kind());
        assertFalse(invoiceItem.studioEditable());
        assertEquals("Aprovacao fiscal", invoiceItem.title());
        assertEquals("finance", invoiceItem.groupKey());

        var shipmentCreate = index.rulesets().get(1);
        assertEquals("logistics.shipments", shipmentCreate.resourceKey());
        assertEquals("/api/logistics/shipments", shipmentCreate.resourcePath());
        assertEquals("json-logic", shipmentCreate.kind());
        assertTrue(shipmentCreate.studioEditable());
        assertEquals("Criacao de expedicao", shipmentCreate.title());
        assertEquals("logistics", shipmentCreate.groupKey());

        var shipmentUpdate = index.rulesets().get(2);
        assertEquals("hybrid", shipmentUpdate.kind());
        assertTrue(shipmentUpdate.studioEditable());

        // Filter by group
        DomainRuleSetIndexResponse logisticsOnly = controller.listRuleSets("logistics", null, null).getBody();
        assertNotNull(logisticsOnly);
        assertEquals(2, logisticsOnly.total());

        // Filter by resourceKey alias
        DomainRuleSetIndexResponse financeOnly = controller.listRuleSets(null, null, "finance.invoices").getBody();
        assertNotNull(financeOnly);
        assertEquals(1, financeOnly.total());
        assertEquals("finance.invoices.approve", financeOnly.rulesets().get(0).ruleSetKey());

        // Negative: conflicting resource and resourceKey params return 400
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                controller.listRuleSets(null, "logistics.shipments", "finance.invoices"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());

        // Negative: empty provider returns empty index
        SemanticDomainCatalogService emptyService = new SemanticDomainCatalogService(
                actionRegistry, surfaceRegistry, OptionSourceRegistry.builder().build(),
                null, null, Clock.systemUTC(), "demo", "Demo", "1.0.0",
                null, null, null, null, null, null, null);
        DomainRuleSetIndexResponse empty = new SemanticDomainCatalogController(emptyService).listRuleSets(null, null, null).getBody();
        assertNotNull(empty);
        assertEquals(0, empty.total());
        assertTrue(empty.rulesets().isEmpty());
    }

    @Test
    void lambdaRuleSetProviderFallbackEnumeratesGlobalRuleSetsAndIsolatesTenants() throws Exception {
        // Simulates praxis-config-starter lambda provider that implements only findRuleSets(resourceKey, tenantId)
        java.util.concurrent.atomic.AtomicReference<String> activeTenant = new java.util.concurrent.atomic.AtomicReference<>("tenant-alpha");
        DomainRuleSetDescriptor tenantAlphaRule = DomainRuleSetDescriptor.of(
                "logistics.shipments",
                jsonLogicRuleSet("logistics", "shipments", "logistics.shipments.create", "CREATE", OverridePolicy.PARAMETERIZABLE),
                "Regra Tenant Alpha",
                "Ativa apenas no tenant alpha",
                List.of(),
                Map.of()
        );
        DomainRuleSetCatalogProvider lambdaProvider = (resourceKey, tenantId) ->
                ("logistics.shipments".equals(resourceKey) && "tenant-alpha".equals(tenantId))
                        ? List.of(tenantAlphaRule)
                        : List.of();

        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> mappings = new LinkedHashMap<>();
        ShipmentsController shipments = new ShipmentsController();
        InventoryItemsController inventory = new InventoryItemsController();
        mappings.put(RequestMappingInfo.paths("/api/logistics/shipments/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(shipments, ShipmentsController.class.getMethod("filter")));
        mappings.put(RequestMappingInfo.paths("/api/inventory/items/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(inventory, InventoryItemsController.class.getMethod("filter")));
        when(handlerMapping.getHandlerMethods()).thenReturn(mappings);

        var identityResolver = new org.praxisplatform.uischema.schema.ApiResourceIdentityResolver(handlerMapping);
        var emptySurfaces = new SurfaceDefinitionRegistry() {
            @Override public List<SurfaceDefinition> findByResourceKey(String rk) { return List.of(); }
            @Override public List<SurfaceDefinition> findByGroup(String group) { return List.of(); }
        };
        var emptyActions = new ActionDefinitionRegistry() {
            @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByResourceKey(String rk) { return List.of(); }
            @Override public List<org.praxisplatform.uischema.action.ActionDefinition> findByGroup(String group) { return List.of(); }
        };

        SemanticDomainCatalogService service = new SemanticDomainCatalogService(
                emptyActions,
                emptySurfaces,
                OptionSourceRegistry.builder().build(),
                null,
                null,
                Clock.systemUTC(),
                "demo",
                "Demo",
                "1.0.0",
                null,
                null,
                () -> java.util.Optional.ofNullable(activeTenant.get()),
                lambdaProvider,
                null,
                null,
                null
        );
        service.setApiResourceIdentityResolver(identityResolver);
        SemanticDomainCatalogController domainController = new SemanticDomainCatalogController(service);

        // Tenant alpha sees the global RuleSet even via lambda provider and empty surface/action registries
        DomainRuleSetIndexResponse alphaIndex = domainController.listRuleSets(null, null, null).getBody();
        assertNotNull(alphaIndex);
        assertEquals(1, alphaIndex.total());
        assertEquals("logistics.shipments", alphaIndex.rulesets().get(0).resourceKey());
        assertEquals("/api/logistics/shipments", alphaIndex.rulesets().get(0).resourcePath());
        assertEquals("logistics", alphaIndex.rulesets().get(0).groupKey());

        // Tenant beta sees zero RuleSets (strict tenant isolation)
        activeTenant.set("tenant-beta");
        DomainRuleSetIndexResponse betaIndex = domainController.listRuleSets(null, null, null).getBody();
        assertNotNull(betaIndex);
        assertEquals(0, betaIndex.total());

        // Same tenant isolation on GET /schemas/catalog/resources with lambda fallback
        DomainCatalogController catalogController = new DomainCatalogController();
        ReflectionTestUtils.setField(catalogController, "objectMapper", objectMapper);
        ReflectionTestUtils.setField(catalogController, "schemaReferenceResolver", new FilteredSchemaReferenceResolver());
        ReflectionTestUtils.setField(catalogController, "excludedPathsRaw", "");
        ReflectionTestUtils.setField(catalogController, "handlerMapping", handlerMapping);
        ReflectionTestUtils.setField(catalogController, "domainRuleSetCatalogProvider", lambdaProvider);
        ReflectionTestUtils.setField(catalogController, "resourceTenantContextResolver",
                (org.praxisplatform.uischema.customfields.ResourceTenantContextResolver) () -> java.util.Optional.ofNullable(activeTenant.get()));
        catalogController.initExcludedPaths();

        activeTenant.set("tenant-alpha");
        var alphaCatalog = catalogController.getResourceCatalog(null);
        assertTrue(alphaCatalog.getBody().getResources().stream()
                .filter(r -> "logistics.shipments".equals(r.getResourceKey())).findFirst().orElseThrow().isHasRuleSets());

        activeTenant.set("tenant-beta");
        var betaCatalog = catalogController.getResourceCatalog(null);
        assertFalse(betaCatalog.getBody().getResources().stream()
                .filter(r -> "logistics.shipments".equals(r.getResourceKey())).findFirst().orElseThrow().isHasRuleSets());
    }

    private static SurfaceDefinition dummySurface(String resourceKey, String resourcePath, String group) {
        return new SurfaceDefinition(
                "list", resourceKey, resourcePath, group, SurfaceKind.VIEW, SurfaceScope.COLLECTION,
                "Listagem", "", "list", "response", SurfaceResponseCardinality.COLLECTION,
                new CanonicalOperationRef(group, "list", resourcePath, "GET"),
                new CanonicalSchemaRef("id", "response", "/schemas/filtered"),
                1, List.of(), List.of(), List.of()
        );
    }

    private static RuleSetDefinition jsonLogicRuleSet(
            String domain, String ctx, String key, String op, OverridePolicy policy
    ) {
        DecisionSlot slot = new DecisionSlot(
                "slot-weight", DecisionStage.DOMAIN_DECISION, SlotCardinality.SINGLE,
                policy, DecisionAggregationPolicy.SINGLE_RESULT, null, List.of());
        DecisionBinding binding = new DecisionBinding(
                "weight-positive", "slot-weight", DecisionSource.PRODUCT, CompositionPolicy.AUGMENT,
                RuleExecutorRef.jsonLogic(parseExpr("{\">\": [{\"var\": \"draft.weight\"}, 0]}")),
                List.of(), 10, true, RuleDecision.DENY, "LOG-001", List.of("draft.weight"), null);
        return new RuleSetDefinition(
                new RuleSetRef(domain, ctx, key, op, 1),
                List.of("draft"),
                List.of(slot),
                List.of(binding),
                RuleRuntimeCompatibility.current(),
                RuleFailPolicy.FAIL_CLOSED
        );
    }

    private static RuleSetDefinition javaRuleSet(
            String domain, String ctx, String key, String op, OverridePolicy policy
    ) {
        DecisionSlot slot = new DecisionSlot(
                "slot-tax", DecisionStage.PROTECTED_GUARD, SlotCardinality.SINGLE,
                policy, DecisionAggregationPolicy.SINGLE_RESULT, null, List.of());
        DecisionBinding binding = new DecisionBinding(
                "tax-guard", "slot-tax", DecisionSource.PRODUCT, CompositionPolicy.AUGMENT,
                RuleExecutorRef.java("finance:tax-guard", "1.0"),
                List.of(), 10, true, null, null, List.of("draft.total"), null);
        return new RuleSetDefinition(
                new RuleSetRef(domain, ctx, key, op, 1),
                List.of("draft"),
                List.of(slot),
                List.of(binding),
                RuleRuntimeCompatibility.current(),
                RuleFailPolicy.FAIL_CLOSED
        );
    }

    private static RuleSetDefinition hybridRuleSet(String domain, String ctx, String key, String op) {
        DecisionSlot slot = new DecisionSlot(
                "slot-mixed", DecisionStage.DOMAIN_DECISION, SlotCardinality.MULTIPLE,
                OverridePolicy.RESTRICT_ONLY, DecisionAggregationPolicy.DENY_OVERRIDES, null, List.of());
        DecisionBinding jl = new DecisionBinding(
                "jl-rule", "slot-mixed", DecisionSource.PRODUCT, CompositionPolicy.AUGMENT,
                RuleExecutorRef.jsonLogic(parseExpr("{\">\": [{\"var\": \"draft.weight\"}, 0]}")),
                List.of(), 10, true, RuleDecision.DENY, "LOG-001", List.of("draft.weight"), null);
        DecisionBinding java = new DecisionBinding(
                "java-rule", "slot-mixed", DecisionSource.PRODUCT, CompositionPolicy.AUGMENT,
                RuleExecutorRef.java("logistics:quota-check", "1.0"),
                List.of(), 20, true, null, null, List.of("draft.weight"), null);
        return new RuleSetDefinition(
                new RuleSetRef(domain, ctx, key, op, 1),
                List.of("draft"),
                List.of(slot),
                List.of(jl, java),
                RuleRuntimeCompatibility.current(),
                RuleFailPolicy.FAIL_CLOSED
        );
    }

    private static JsonNode parseExpr(String json) {
        try {
            return new ObjectMapper().readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @ApiResource(value = "/api/logistics/shipments", resourceKey = "logistics.shipments", title = "Expedicoes", icon = "local_shipping")
    @ApiGroup(value = "logistics", title = "Logistica", icon = "inventory_2")
    static class ShipmentsController {
        public void filter() {}
        public void create() {}
    }

    @ApiResource(
            value = "/api/logistics/shipment-views",
            resourceKey = "logistics.shipment-views",
            governedByResourceKey = "logistics.shipments",
            title = "Visao de expedicoes"
    )
    @ApiGroup(value = "logistics", title = "Logistica")
    static class ShipmentViewsController {
        public void filter() {}
    }

    @ApiResource(value = "/api/inventory/items", resourceKey = "inventory.items", title = "Itens")
    @ApiGroup(value = "inventory", title = "Estoque")
    static class InventoryItemsController {
        public void filter() {}
    }
}

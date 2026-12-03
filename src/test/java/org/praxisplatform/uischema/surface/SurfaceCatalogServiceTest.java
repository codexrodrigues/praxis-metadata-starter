package org.praxisplatform.uischema.surface;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.capability.AvailabilityDecision;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.CapabilityOperation;
import org.praxisplatform.uischema.capability.ResourceStateSnapshot;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfaceCatalogServiceTest {

    @Test
    void resolvesAvailabilityContextOncePerResourceCatalogInsteadOfOncePerSurface() {
        AtomicInteger resolverCalls = new AtomicInteger();
        SurfaceDefinitionRegistry registry = new StaticSurfaceDefinitionRegistry(List.of(
                definition("detail"),
                definition("edit"),
                definition("profile")
        ));
        SurfaceAvailabilityContextResolver contextResolver = (resourceKey, resourcePath, resourceId) -> {
            resolverCalls.incrementAndGet();
            return new SurfaceAvailabilityContext(
                    resourceKey,
                    resourcePath,
                    resourceId,
                    null,
                    Locale.ROOT,
                    null,
                    java.util.Set.of(),
                    ResourceStateSnapshot.of("ACTIVE")
            );
        };
        SurfaceAvailabilityEvaluator evaluator = (definition, context) ->
                AvailabilityDecision.allow(java.util.Map.of("surfaceId", definition.id()));

        SurfaceCatalogService service = new SurfaceCatalogService(registry, evaluator, contextResolver);

        SurfaceCatalogResponse response = service.findItemSurfaces("example.employees", 42L);

        assertEquals(1, resolverCalls.get());
        assertEquals(3, response.surfaces().size());
        assertNotNull(response.surfaces().get(0).availability());
    }

    @Test
    void sortsResourceCatalogByOrderAndId() {
        SurfaceDefinitionRegistry registry = new MapSurfaceDefinitionRegistry(
                Map.of(
                        "example.employees", List.of(
                                definition("edit", 30, "example.employees", "/employees", "example", SurfaceScope.ITEM),
                                definition("create", 10, "example.employees", "/employees", "example", SurfaceScope.COLLECTION),
                                definition("detail", 20, "example.employees", "/employees", "example", SurfaceScope.ITEM)
                        )
                ),
                Map.of()
        );
        SurfaceCatalogService service = new SurfaceCatalogService(registry, allowAllEvaluator(), contextualResolver());

        SurfaceCatalogResponse response = service.findByResourceKey("example.employees");

        assertEquals("example.employees", response.resourceKey());
        assertEquals("/employees", response.resourcePath());
        assertEquals("example", response.group());
        assertEquals(List.of("create", "detail", "edit"), response.surfaces().stream().map(SurfaceCatalogItem::id).toList());
    }

    @Test
    void projectsRelatedResourceMetadataIntoCatalogItems() {
        SurfaceDefinition related = new SurfaceDefinition(
                "payment-lines",
                "example.purchase-orders",
                "/purchase-orders",
                "example",
                SurfaceKind.READ_PROJECTION,
                SurfaceScope.ITEM,
                "Payment lines",
                "",
                "payment-lines",
                "response",
                SurfaceResponseCardinality.COLLECTION,
                new CanonicalOperationRef("example", "listPaymentLines", "/purchase-orders/{id}/payment-lines", "GET"),
                new CanonicalSchemaRef("payment-line-response", "response", "/schemas/filtered?path=/purchase-orders/{id}/payment-lines"),
                20,
                List.of(),
                List.of(),
                List.of("related"),
                new RelatedResourceSurface(
                        "example.purchase-orders",
                        "id",
                        "example.payment-lines",
                        "/payment-lines",
                        "purchaseOrderId",
                        true,
                        "id",
                        List.of(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.CREATE)
                )
        );
        SurfaceDefinitionRegistry registry = new MapSurfaceDefinitionRegistry(
                Map.of("example.purchase-orders", List.of(related)),
                Map.of()
        );
        SurfaceCatalogService service = new SurfaceCatalogService(registry, allowAllEvaluator(), contextualResolver());

        SurfaceCatalogItem item = service.findItemSurfaces("example.purchase-orders", 7L).surfaces().get(0);

        assertNotNull(item.relatedResource());
        assertEquals("example.payment-lines", item.relatedResource().childResourceKey());
        assertEquals("/payment-lines", item.relatedResource().childResourcePath());
        assertEquals("purchaseOrderId", item.relatedResource().childParentField());
        assertEquals(List.of(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.CREATE),
                item.relatedResource().childOperations());
    }

    @Test
    void filtersRelatedChildOperationsNotBackedByChildResourceCapabilities() {
        SurfaceDefinition related = new SurfaceDefinition(
                "payment-lines",
                "example.purchase-orders",
                "/purchase-orders",
                "example",
                SurfaceKind.READ_PROJECTION,
                SurfaceScope.ITEM,
                "Payment lines",
                "",
                "payment-lines",
                "response",
                SurfaceResponseCardinality.COLLECTION,
                new CanonicalOperationRef("example", "listPaymentLines", "/purchase-orders/{id}/payment-lines", "GET"),
                new CanonicalSchemaRef("payment-line-response", "response", "/schemas/filtered?path=/purchase-orders/{id}/payment-lines"),
                20,
                List.of(),
                List.of(),
                List.of("related"),
                new RelatedResourceSurface(
                        "example.purchase-orders",
                        "id",
                        "example.payment-lines",
                        "/payment-lines",
                        "purchaseOrderId",
                        true,
                        "id",
                        List.of(
                                RelatedResourceChildOperation.LIST,
                                RelatedResourceChildOperation.CREATE,
                                RelatedResourceChildOperation.DELETE
                        )
                )
        );
        SurfaceDefinitionRegistry registry = new MapSurfaceDefinitionRegistry(
                Map.of("example.purchase-orders", List.of(related)),
                Map.of()
        );
        AtomicInteger resolveCalls = new AtomicInteger();
        AtomicInteger crudCalls = new AtomicInteger();
        CanonicalCapabilityResolver childCapabilities = new StaticCanonicalCapabilityResolver(
                Map.of(
                        "all", true,
                        "filter", false
                ),
                Map.of(
                        "create", operation("create", false),
                        "edit", operation("edit", false),
                        "delete", operation("delete", false),
                        "duplicate-draft", operation("duplicate-draft", false)
                )
        ) {
            @Override
            public Map<String, Boolean> resolve(String resourcePath) {
                resolveCalls.incrementAndGet();
                return super.resolve(resourcePath);
            }

            @Override
            public Map<String, CapabilityOperation> resolveCrudOperations(String resourcePath) {
                crudCalls.incrementAndGet();
                return super.resolveCrudOperations(resourcePath);
            }
        };
        SurfaceCatalogService service = new SurfaceCatalogService(
                registry,
                allowAllEvaluator(),
                contextualResolver(),
                childCapabilities
        );

        SurfaceCatalogItem item = service.findItemSurfaces("example.purchase-orders", 7L).surfaces().get(0);

        assertEquals(List.of(RelatedResourceChildOperation.LIST), item.relatedResource().childOperations());
        assertEquals(1, resolveCalls.get());
        assertEquals(1, crudCalls.get());
    }

    @Test
    void rejectsPartialRelatedResourceMetadata() {
        assertThrows(IllegalArgumentException.class, () -> new RelatedResourceSurface(
                "example.purchase-orders",
                "id",
                "example.payment-lines",
                null,
                "purchaseOrderId",
                true,
                "id",
                List.of(RelatedResourceChildOperation.LIST)
        ));
        assertThrows(IllegalArgumentException.class, () -> new RelatedResourceSurface(
                "example.purchase-orders",
                "id",
                "example.payment-lines",
                null,
                "departmentCode",
                true,
                "id",
                List.of(RelatedResourceChildOperation.LIST),
                "departmentCode"
        ));
    }

    @Test
    void preservesRelatedParentValueFieldAcrossCapabilityFiltering() {
        SurfaceDefinition related = new SurfaceDefinition(
                "department-payments",
                "example.purchase-orders",
                "/purchase-orders",
                "example",
                SurfaceKind.READ_PROJECTION,
                SurfaceScope.ITEM,
                "Department payment lines",
                "",
                "department-payments",
                "response",
                SurfaceResponseCardinality.COLLECTION,
                new CanonicalOperationRef("example", "listDepartmentPayments", "/purchase-orders/{id}/department-payments", "GET"),
                new CanonicalSchemaRef("payment-line-response", "response", "/schemas/filtered?path=/payment-lines"),
                20,
                List.of(),
                List.of(),
                List.of("related"),
                new RelatedResourceSurface(
                        "example.purchase-orders",
                        "id",
                        "example.payment-lines",
                        "/payment-lines",
                        "departmentCode",
                        true,
                        "paymentId",
                        List.of(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.DELETE),
                        "departmentCode"
                )
        );
        SurfaceDefinitionRegistry registry = new MapSurfaceDefinitionRegistry(
                Map.of("example.purchase-orders", List.of(related)),
                Map.of()
        );
        CanonicalCapabilityResolver childCapabilities = new StaticCanonicalCapabilityResolver(
                Map.of("all", true, "filter", false),
                Map.of(
                        "create", operation("create", false),
                        "edit", operation("edit", false),
                        "delete", operation("delete", false),
                        "duplicate-draft", operation("duplicate-draft", false)
                )
        );
        SurfaceCatalogService service = new SurfaceCatalogService(
                registry,
                allowAllEvaluator(),
                contextualResolver(),
                childCapabilities
        );

        SurfaceCatalogItem item = service.findItemSurfaces("example.purchase-orders", 7L).surfaces().get(0);

        assertNotNull(item.relatedResource());
        assertEquals("departmentCode", item.relatedResource().parentValueField());
        assertEquals("departmentCode", item.relatedResource().childParentField());
        assertEquals("paymentId", item.relatedResource().selectionKeyField());
        assertEquals(List.of(RelatedResourceChildOperation.LIST), item.relatedResource().childOperations());
    }

    @Test
    void serializesAndDeserializesRelatedResourceSurfaceParentValueField() throws Exception {
        ObjectMapper mapper = new ObjectMapper();

        RelatedResourceSurface withoutParentValueField = new RelatedResourceSurface(
                "example.purchase-orders",
                "id",
                "example.payment-lines",
                "/payment-lines",
                "purchaseOrderId",
                true,
                "id",
                List.of(RelatedResourceChildOperation.LIST)
        );
        String omittedJson = mapper.writeValueAsString(withoutParentValueField);
        assertFalse(omittedJson.contains("parentValueField"), () -> "Unexpected null parentValueField in JSON: " + omittedJson);
        RelatedResourceSurface restoredWithout = mapper.readValue(omittedJson, RelatedResourceSurface.class);
        assertNull(restoredWithout.parentValueField());
        assertEquals("id", restoredWithout.selectionKeyField());

        RelatedResourceSurface withParentValueField = new RelatedResourceSurface(
                "example.purchase-orders",
                "id",
                "example.payment-lines",
                "/payment-lines",
                "departmentCode",
                true,
                "paymentId",
                List.of(RelatedResourceChildOperation.LIST),
                "departmentCode"
        );
        String fullJson = mapper.writeValueAsString(withParentValueField);
        assertTrue(fullJson.contains("\"parentValueField\":\"departmentCode\""), () -> "Missing parentValueField in JSON: " + fullJson);
        assertTrue(fullJson.contains("\"selectionKeyField\":\"paymentId\""), () -> "Missing selectionKeyField in JSON: " + fullJson);
        RelatedResourceSurface restoredWith = mapper.readValue(fullJson, RelatedResourceSurface.class);
        assertEquals("departmentCode", restoredWith.parentValueField());
        assertEquals("paymentId", restoredWith.selectionKeyField());

        String legacyJson = """
                {
                  "parentResourceKey": "example.purchase-orders",
                  "parentIdPathVariable": "id",
                  "childResourceKey": "example.payment-lines",
                  "childResourcePath": "/payment-lines",
                  "childParentField": "purchaseOrderId",
                  "selectable": false,
                  "selectionKeyField": "id",
                  "childOperations": ["FILTER"]
                }
                """;
        RelatedResourceSurface restoredLegacy = mapper.readValue(legacyJson, RelatedResourceSurface.class);
        assertNull(restoredLegacy.parentValueField());
        assertEquals("purchaseOrderId", restoredLegacy.childParentField());
    }

    @Test
    void resolvesAvailabilityContextOncePerDistinctResourceInGroupCatalog() {
        AtomicInteger resolverCalls = new AtomicInteger();
        SurfaceDefinitionRegistry registry = new MapSurfaceDefinitionRegistry(
                Map.of(),
                Map.of(
                        "example", List.of(
                                definition("list", 10, "example.departments", "/departments", "example", SurfaceScope.COLLECTION),
                                definition("detail", 20, "example.departments", "/departments", "example", SurfaceScope.ITEM),
                                definition("list", 10, "example.employees", "/employees", "example", SurfaceScope.COLLECTION),
                                definition("detail", 20, "example.employees", "/employees", "example", SurfaceScope.ITEM)
                        )
                )
        );
        SurfaceAvailabilityContextResolver contextResolver = (resourceKey, resourcePath, resourceId) -> {
            resolverCalls.incrementAndGet();
            return new SurfaceAvailabilityContext(resourceKey, resourcePath, resourceId, null, Locale.ROOT, null, java.util.Set.of(), null);
        };
        SurfaceCatalogService service = new SurfaceCatalogService(registry, allowAllEvaluator(), contextResolver);

        SurfaceCatalogResponse response = service.findByGroup("example");

        assertEquals(2, resolverCalls.get());
        assertEquals(4, response.surfaces().size());
    }

    @Test
    void rejectsUnknownResourceKeyAndMissingItemSurfaces() {
        SurfaceDefinitionRegistry emptyRegistry = new MapSurfaceDefinitionRegistry(Map.of(), Map.of());
        SurfaceCatalogService emptyService = new SurfaceCatalogService(emptyRegistry, allowAllEvaluator(), contextualResolver());

        assertThrows(SurfaceCatalogNotFoundException.class, () -> emptyService.findByResourceKey("unknown.resource"));
        assertThrows(SurfaceCatalogNotFoundException.class, () -> emptyService.findByGroup("unknown-group"));

        SurfaceDefinitionRegistry collectionOnlyRegistry = new MapSurfaceDefinitionRegistry(
                Map.of(
                        "example.employees", List.of(
                                definition("create", 10, "example.employees", "/employees", "example", SurfaceScope.COLLECTION)
                        )
                ),
                Map.of()
        );
        SurfaceCatalogService collectionOnlyService = new SurfaceCatalogService(collectionOnlyRegistry, allowAllEvaluator(), contextualResolver());

        assertThrows(SurfaceCatalogNotFoundException.class, () -> collectionOnlyService.findItemSurfaces("example.employees", 42L));
    }

    @Test
    void rejectsResourceCatalogWithConflictingCanonicalResourcePath() {
        SurfaceDefinitionRegistry registry = new MapSurfaceDefinitionRegistry(
                Map.of(
                        "example.employees", List.of(
                                definition("detail", 10, "example.employees", "/employees", "example", SurfaceScope.ITEM),
                                definition("edit", 20, "example.employees", "/people", "example", SurfaceScope.ITEM)
                        )
                ),
                Map.of()
        );
        SurfaceCatalogService service = new SurfaceCatalogService(registry, allowAllEvaluator(), contextualResolver());

        assertThrows(IllegalStateException.class, () -> service.findByResourceKey("example.employees"));
    }

    @Test
    void cachesChildCapabilitiesAcrossCallsWhenDocumentTokenIsStableAndInvalidatesOnTokenChange() {
        SurfaceDefinition related = new SurfaceDefinition(
                "payment-lines",
                "example.purchase-orders",
                "/purchase-orders",
                "example",
                SurfaceKind.READ_PROJECTION,
                SurfaceScope.ITEM,
                "Payment lines",
                "",
                "payment-lines",
                "response",
                SurfaceResponseCardinality.COLLECTION,
                new CanonicalOperationRef("example", "listPaymentLines", "/purchase-orders/{id}/payment-lines", "GET"),
                new CanonicalSchemaRef("payment-line-response", "response", "/schemas/filtered?path=/purchase-orders/{id}/payment-lines"),
                20,
                List.of(),
                List.of(),
                List.of("related"),
                new RelatedResourceSurface(
                        "example.purchase-orders",
                        "id",
                        "example.payment-lines",
                        "/payment-lines",
                        "purchaseOrderId",
                        true,
                        "id",
                        List.of(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.CREATE)
                )
        );
        SurfaceDefinitionRegistry registry = new MapSurfaceDefinitionRegistry(
                Map.of("example.purchase-orders", List.of(related)),
                Map.of()
        );
        AtomicInteger resolveCalls = new AtomicInteger();
        AtomicInteger crudCalls = new AtomicInteger();
        CanonicalCapabilityResolver childCapabilities = new StaticCanonicalCapabilityResolver(
                Map.of("all", true, "filter", true),
                Map.of("create", operation("create", true))
        ) {
            @Override
            public Map<String, Boolean> resolve(String resourcePath) {
                resolveCalls.incrementAndGet();
                return super.resolve(resourcePath);
            }

            @Override
            public Map<String, CapabilityOperation> resolveCrudOperations(String resourcePath) {
                crudCalls.incrementAndGet();
                return super.resolveCrudOperations(resourcePath);
            }
        };
        java.util.concurrent.atomic.AtomicReference<Object> currentToken =
                new java.util.concurrent.atomic.AtomicReference<>("token-v1");
        org.praxisplatform.uischema.openapi.OpenApiDocumentService documents =
                new org.praxisplatform.uischema.openapi.OpenApiDocumentService() {
                    @Override
                    public String resolveGroupFromPath(String path) {
                        return "example";
                    }

                    @Override
                    public JsonNode getDocumentForGroup(String groupName) {
                        return null;
                    }

                    @Override
                    public Object groupDocumentCacheToken(String groupName) {
                        return currentToken.get();
                    }

                    @Override
                    public String getOrComputeSchemaHash(String schemaId, java.util.function.Supplier<JsonNode> payloadSupplier) {
                        return "unused";
                    }

                    @Override
                    public void clearCaches() {
                        currentToken.set("token-v2");
                    }
                };
        SurfaceCatalogService service = new SurfaceCatalogService(
                registry,
                allowAllEvaluator(),
                contextualResolver(),
                childCapabilities,
                documents
        );

        service.findItemSurfaces("example.purchase-orders", 7L);
        service.findItemSurfaces("example.purchase-orders", 8L);
        assertEquals(1, resolveCalls.get());
        assertEquals(1, crudCalls.get());

        documents.clearCaches();
        service.findItemSurfaces("example.purchase-orders", 9L);
        assertEquals(2, resolveCalls.get());
        assertEquals(2, crudCalls.get());
    }

    // End of cache invalidation test
    private SurfaceAvailabilityEvaluator allowAllEvaluator() {
        return (definition, context) -> AvailabilityDecision.allow(java.util.Map.of("surfaceId", definition.id()));
    }

    private SurfaceAvailabilityContextResolver contextualResolver() {
        return (resourceKey, resourcePath, resourceId) -> new SurfaceAvailabilityContext(
                resourceKey,
                resourcePath,
                resourceId,
                null,
                Locale.ROOT,
                null,
                java.util.Set.of(),
                ResourceStateSnapshot.of("ACTIVE")
        );
    }

    private CapabilityOperation operation(String id, boolean supported) {
        return new CapabilityOperation(id, supported, "ITEM", supported ? "GET" : null, id, AvailabilityDecision.allowAll());
    }

    private SurfaceDefinition definition(String id) {
        return definition(id, 10, "example.employees", "/employees", "example", SurfaceScope.ITEM);
    }

    private SurfaceDefinition definition(
            String id,
            int order,
            String resourceKey,
            String resourcePath,
            String group,
            SurfaceScope scope
    ) {
        return new SurfaceDefinition(
                id,
                resourceKey,
                resourcePath,
                group,
                scope == SurfaceScope.COLLECTION ? SurfaceKind.FORM : SurfaceKind.PARTIAL_FORM,
                scope,
                id,
                "",
                id,
                "request",
                SurfaceResponseCardinality.VOID,
                new CanonicalOperationRef(group, id, resourcePath + (scope == SurfaceScope.COLLECTION ? "" : "/{id}/" + id), scope == SurfaceScope.COLLECTION ? "POST" : "PATCH"),
                new CanonicalSchemaRef("schema-id-" + id, "request", "/schemas/filtered?path=" + resourcePath),
                order,
                List.of(),
                List.of(),
                List.of()
        );
    }

    private record StaticSurfaceDefinitionRegistry(List<SurfaceDefinition> definitions) implements SurfaceDefinitionRegistry {

        @Override
        public List<SurfaceDefinition> findByResourceKey(String resourceKey) {
            return definitions;
        }

        @Override
        public List<SurfaceDefinition> findByGroup(String group) {
            return definitions;
        }
    }

    private record MapSurfaceDefinitionRegistry(
            Map<String, List<SurfaceDefinition>> byResource,
            Map<String, List<SurfaceDefinition>> byGroup
    ) implements SurfaceDefinitionRegistry {

        @Override
        public List<SurfaceDefinition> findByResourceKey(String resourceKey) {
            return byResource.getOrDefault(resourceKey, List.of());
        }

        @Override
        public List<SurfaceDefinition> findByGroup(String group) {
            return byGroup.getOrDefault(group, List.of());
        }
    }

    private static class StaticCanonicalCapabilityResolver implements CanonicalCapabilityResolver {

        private final Map<String, Boolean> capabilities;
        private final Map<String, CapabilityOperation> operations;

        private StaticCanonicalCapabilityResolver(
                Map<String, Boolean> capabilities,
                Map<String, CapabilityOperation> operations
        ) {
            this.capabilities = capabilities;
            this.operations = operations;
        }

        @Override
        public Map<String, Boolean> resolve(String resourcePath) {
            return capabilities;
        }

        @Override
        public Map<String, Boolean> resolve(JsonNode openApiDocument, String resourcePath) {
            return capabilities;
        }

        @Override
        public Map<String, CapabilityOperation> resolveCrudOperations(String resourcePath) {
            return operations;
        }

        @Override
        public Map<String, CapabilityOperation> resolveCrudOperations(JsonNode openApiDocument, String resourcePath) {
            return operations;
        }
    }
}

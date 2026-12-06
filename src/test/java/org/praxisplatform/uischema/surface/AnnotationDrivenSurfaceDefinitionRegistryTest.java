package org.praxisplatform.uischema.surface;

import io.swagger.v3.oas.annotations.Operation;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController;
import org.praxisplatform.uischema.controller.base.AbstractResourceController;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;
import org.praxisplatform.uischema.schema.SchemaReferenceResolver;
import org.praxisplatform.uischema.service.base.BaseResourceService;
import org.praxisplatform.uischema.validation.AnnotationConflictMode;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.method.HandlerMethod;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnnotationDrivenSurfaceDefinitionRegistryTest {

    @Test
    void itemProjectionUsesThePublishedDtoIdentityForTheSchemaReference() throws Exception {
        var mapping = mock(RequestMappingHandlerMapping.class);
        var context = mock(ApplicationContext.class);
        var operations = mock(CanonicalOperationResolver.class);
        var controller = new RegistryTestController();
        var route = "/registry-resources/{id}/public-profile";
        var info = RequestMappingInfo.paths(route).methods(org.springframework.web.bind.annotation.RequestMethod.GET).build();
        var handler = new HandlerMethod(controller, RegistryTestController.class.getDeclaredMethod("publicProfile", Long.class));
        var compact = RequestMappingInfo.paths(route + "/summary").methods(RequestMethod.GET).build();
        var compactHandler = new HandlerMethod(controller,
                RegistryTestController.class.getDeclaredMethod("publicProfileSummary", Long.class));
        when(mapping.getHandlerMethods()).thenReturn(Map.of(info, handler, compact, compactHandler));
        when(operations.resolve(handler, info)).thenReturn(new CanonicalOperationRef("registry-group", "publicProfile", route, "GET"));

        var registry = new AnnotationDrivenSurfaceDefinitionRegistry(mapping, context, operations,
                new org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver(), AnnotationConflictMode.FAIL);
        var definition = registry.findByResourceKey("registry.resources").stream()
                .filter(surface -> surface.id().equals("public-profile")).findFirst().orElseThrow();
        assertTrue(definition.schema().url().contains("idField=publicId"));
        assertEquals(route + "/summary", definition.contextualReadPath());

        var catalog = new SurfaceCatalogService(registry, (candidate, current) ->
                org.praxisplatform.uischema.capability.AvailabilityDecision.allowAll(), (key, path, id) -> null);
        var response = catalog.readContextualSurface("registry.resources", 41L, "public-profile",
                () -> Map.of("publicId", 41L));
        assertEquals(41L, response.data().get("publicId"));
        assertEquals(41L, response.destinations().resourceId());

        var deniedCatalog = new SurfaceCatalogService(registry, (candidate, current) ->
                org.praxisplatform.uischema.capability.AvailabilityDecision.deny("fixture-denied", Map.of()),
                (key, path, id) -> null);
        var denial = org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> deniedCatalog.readContextualSurface("registry.resources", 41L, "public-profile",
                        () -> Map.of("publicId", 41L)));
        assertEquals(403, denial.getStatusCode().value());
    }

    @Test
    void cachesDiscoveredDefinitionsAndIgnoresWorkflowLikeMappings() throws Exception {
        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        CanonicalOperationResolver operationResolver = mock(CanonicalOperationResolver.class);
        SchemaReferenceResolver schemaResolver = mock(SchemaReferenceResolver.class);

        RegistryTestController controller = new RegistryTestController();
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = new LinkedHashMap<>();
        handlerMethods.put(
                RequestMappingInfo.paths("/registry-resources/all").build(),
                new HandlerMethod(controller, AbstractResourceQueryController.class.getMethod("getAll"))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/registry-resources/{id}/actions/approve").build(),
                new HandlerMethod(controller, RegistryTestController.class.getDeclaredMethod("approve", Long.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/registry-resources/{id}/profile").methods(org.springframework.web.bind.annotation.RequestMethod.PATCH).build(),
                new HandlerMethod(controller, RegistryTestController.class.getDeclaredMethod("updateProfile", Long.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/registry-resources/{id}/payments").methods(org.springframework.web.bind.annotation.RequestMethod.GET).build(),
                new HandlerMethod(controller, RegistryTestController.class.getDeclaredMethod("payments", Long.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/registry-resources/stats/timeseries").methods(org.springframework.web.bind.annotation.RequestMethod.POST).build(),
                new HandlerMethod(controller, RegistryTestController.class.getDeclaredMethod("incidentTrend"))
        );
        when(handlerMapping.getHandlerMethods()).thenReturn(handlerMethods);
        when(operationResolver.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                .thenAnswer(invocation -> {
                    RequestMappingInfo mappingInfo = invocation.getArgument(1);
                    String path = mappingInfo.getPatternValues().iterator().next();
                    String operationId = path.contains("/actions/")
                            ? "approveResource"
                            : path.contains("/stats/timeseries")
                            ? "incidentTrend"
                            : path.contains("/payments")
                            ? "employeePayments"
                            : path.contains("/profile")
                            ? "updateProfile"
                            : "listResources";
                    String method = path.contains("/actions/")
                            ? "POST"
                            : path.contains("/stats/timeseries")
                            ? "POST"
                            : path.contains("/payments")
                            ? "GET"
                            : path.contains("/profile")
                            ? "PATCH"
                            : "GET";
                    return new CanonicalOperationRef("registry-group", operationId, path, method);
                });
        when(schemaResolver.resolve(any(), any(), any(), any(Boolean.class), any(), any(), any(), any()))
                .thenAnswer(invocation -> new CanonicalSchemaRef(
                        "schema-" + invocation.getArgument(2, String.class),
                        invocation.getArgument(2, String.class),
                        "/schemas/filtered?path=" + invocation.getArgument(0, String.class)
                                + "&idField=" + invocation.getArgument(6, String.class)
                ));

        AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                handlerMapping,
                applicationContext,
                operationResolver,
                schemaResolver,
                AnnotationConflictMode.WARN
        );

        List<SurfaceDefinition> firstLookup = registry.findByResourceKey("registry.resources");
        List<SurfaceDefinition> secondLookup = registry.findByResourceKey("registry.resources");

        verify(handlerMapping, times(1)).getHandlerMethods();
        assertEquals(firstLookup, secondLookup);
        assertEquals(4, firstLookup.size());
        SurfaceDefinition listSurface = firstLookup.stream()
                .filter(surface -> "list".equals(surface.id()))
                .findFirst()
                .orElseThrow();
        assertEquals("list", listSurface.id());
        assertEquals(SurfaceResponseCardinality.COLLECTION, listSurface.responseCardinality());
        SurfaceDefinition profileSurface = firstLookup.stream()
                .filter(surface -> "profile".equals(surface.id()))
                .findFirst()
                .orElseThrow();
        assertEquals(List.of("employee:profile:update"), profileSurface.requiredAuthorities());
        assertEquals(List.of("ACTIVE"), profileSurface.allowedStates());
        assertEquals(SurfaceResponseCardinality.VOID, profileSurface.responseCardinality());
        SurfaceDefinition paymentsSurface = firstLookup.stream()
                .filter(surface -> "payments".equals(surface.id()))
                .findFirst()
                .orElseThrow();
        assertEquals(SurfaceResponseCardinality.COLLECTION, paymentsSurface.responseCardinality());
        assertNotNull(paymentsSurface.relatedResource());
        assertEquals("registry.resources", paymentsSurface.relatedResource().parentResourceKey());
        assertEquals("id", paymentsSurface.relatedResource().parentIdPathVariable());
        assertEquals("registry.payments", paymentsSurface.relatedResource().childResourceKey());
        assertEquals("/registry-payments", paymentsSurface.relatedResource().childResourcePath());
        assertEquals("resourceId", paymentsSurface.relatedResource().childParentField());
        assertTrue(paymentsSurface.relatedResource().selectable());
        assertEquals("paymentId", paymentsSurface.relatedResource().selectionKeyField());
        assertEquals(
                List.of(RelatedResourceChildOperation.LIST, RelatedResourceChildOperation.CREATE, RelatedResourceChildOperation.DELETE),
                paymentsSurface.relatedResource().childOperations()
        );
        assertTrue(paymentsSurface.schema().url().contains("idField=paymentId"));
        SurfaceDefinition chartSurface = firstLookup.stream()
                .filter(surface -> "incident-trend-chart".equals(surface.id()))
                .findFirst()
                .orElseThrow();
        assertEquals(SurfaceKind.CHART, chartSurface.kind());
        assertEquals("response", chartSurface.schemaType());
        assertEquals(SurfaceResponseCardinality.OBJECT, chartSurface.responseCardinality());
        assertNull(firstLookup.stream().filter(surface -> "approve".equals(surface.id())).findFirst().orElse(null));

        List<SurfaceDefinition> byGroup = registry.findByGroup("registry-group");
        assertEquals(4, byGroup.size());
        assertNotNull(byGroup.stream().filter(surface -> "list".equals(surface.id())).findFirst().orElse(null));
        assertNotNull(byGroup.stream().filter(surface -> "profile".equals(surface.id())).findFirst().orElse(null));
        assertNotNull(byGroup.stream().filter(surface -> "payments".equals(surface.id())).findFirst().orElse(null));
        assertNotNull(byGroup.stream().filter(surface -> "incident-trend-chart".equals(surface.id())).findFirst().orElse(null));
    }

    @Test
    void publishesAutomaticSurfacesForMutableAndReadOnlyControllersWithCanonicalSchemaTypes() throws Exception {
        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        CanonicalOperationResolver operationResolver = mock(CanonicalOperationResolver.class);
        SchemaReferenceResolver schemaResolver = mock(SchemaReferenceResolver.class);

        MutableRegistryController mutableController = new MutableRegistryController();
        ReadOnlyRegistryController readOnlyController = new ReadOnlyRegistryController();
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = new LinkedHashMap<>();
        handlerMethods.put(
                RequestMappingInfo.paths("/mutable-resources/all").methods(RequestMethod.GET).build(),
                new HandlerMethod(mutableController, AbstractResourceQueryController.class.getMethod("getAll"))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/mutable-resources/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(mutableController, AbstractResourceQueryController.class.getMethod("getById", Object.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/mutable-resources").methods(RequestMethod.POST).build(),
                new HandlerMethod(mutableController, AbstractResourceController.class.getMethod("create", Object.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/mutable-resources/{id}").methods(RequestMethod.PUT).build(),
                new HandlerMethod(mutableController, AbstractResourceController.class.getMethod("update", Object.class, Object.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/read-only-resources/all").methods(RequestMethod.GET).build(),
                new HandlerMethod(readOnlyController, AbstractResourceQueryController.class.getMethod("getAll"))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/read-only-resources/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(readOnlyController, AbstractResourceQueryController.class.getMethod("getById", Object.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/read-only-resources/{id}:approve").methods(RequestMethod.POST).build(),
                new HandlerMethod(readOnlyController, ReadOnlyRegistryController.class.getDeclaredMethod("approveAlias", Long.class))
        );
        when(handlerMapping.getHandlerMethods()).thenReturn(handlerMethods);
        when(operationResolver.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                .thenAnswer(invocation -> {
                    RequestMappingInfo mappingInfo = invocation.getArgument(1);
                    String path = mappingInfo.getPatternValues().iterator().next();
                    String method = mappingInfo.getMethodsCondition().getMethods().stream().findFirst().map(Enum::name).orElse("GET");
                    String operationId = switch (path) {
                        case "/mutable-resources/all" -> "listMutableResources";
                        case "/mutable-resources/{id}" -> "GET".equals(method) ? "getMutableResource" : "updateMutableResource";
                        case "/mutable-resources" -> "createMutableResource";
                        case "/read-only-resources/all" -> "listReadOnlyResources";
                        case "/read-only-resources/{id}" -> "getReadOnlyResource";
                        default -> "ignored";
                    };
                    return new CanonicalOperationRef("registry-group", operationId, path, method);
                });
        when(schemaResolver.resolve(any(), any(), any(), any(Boolean.class), any(), any(), any(), any()))
                .thenAnswer(invocation -> new CanonicalSchemaRef(
                        "schema-" + invocation.getArgument(2, String.class) + "-" + invocation.getArgument(1, String.class).toString().toLowerCase(),
                        invocation.getArgument(2, String.class),
                        "/schemas/filtered?path=" + invocation.getArgument(0, String.class)
                ));

        AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                handlerMapping,
                applicationContext,
                operationResolver,
                schemaResolver,
                AnnotationConflictMode.WARN
        );

        List<SurfaceDefinition> mutableSurfaces = registry.findByResourceKey("registry.mutable");
        List<SurfaceDefinition> readOnlySurfaces = registry.findByResourceKey("registry.read-only");

        assertEquals(List.of("create", "list", "detail", "edit"), mutableSurfaces.stream().map(SurfaceDefinition::id).toList());
        assertEquals("request", mutableSurfaces.stream().filter(surface -> "create".equals(surface.id())).findFirst().orElseThrow().schemaType());
        assertEquals("request", mutableSurfaces.stream().filter(surface -> "edit".equals(surface.id())).findFirst().orElseThrow().schemaType());
        assertEquals("response", mutableSurfaces.stream().filter(surface -> "list".equals(surface.id())).findFirst().orElseThrow().schemaType());
        assertEquals("response", mutableSurfaces.stream().filter(surface -> "detail".equals(surface.id())).findFirst().orElseThrow().schemaType());

        assertEquals(List.of("list", "detail"), readOnlySurfaces.stream().map(SurfaceDefinition::id).toList());
        assertTrue(readOnlySurfaces.stream().noneMatch(surface -> "create".equals(surface.id()) || "edit".equals(surface.id()) || "approve".equals(surface.id())));
    }

    @Test
    void buildsCachedSnapshotOnlyOnceUnderConcurrentLookupLoad() throws Exception {
        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        CanonicalOperationResolver operationResolver = mock(CanonicalOperationResolver.class);
        SchemaReferenceResolver schemaResolver = mock(SchemaReferenceResolver.class);

        MutableRegistryController mutableController = new MutableRegistryController();
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = new LinkedHashMap<>();
        handlerMethods.put(
                RequestMappingInfo.paths("/mutable-resources/all").methods(RequestMethod.GET).build(),
                new HandlerMethod(mutableController, AbstractResourceQueryController.class.getMethod("getAll"))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/mutable-resources/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(mutableController, AbstractResourceQueryController.class.getMethod("getById", Object.class))
        );
        when(handlerMapping.getHandlerMethods()).thenReturn(handlerMethods);
        when(operationResolver.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                .thenAnswer(invocation -> {
                    RequestMappingInfo mappingInfo = invocation.getArgument(1);
                    String path = mappingInfo.getPatternValues().iterator().next();
                    return new CanonicalOperationRef("registry-group", path.contains("/all") ? "listMutableResources" : "getMutableResource", path, "GET");
                });
        when(schemaResolver.resolve(any(), any(), any(), any(Boolean.class), any(), any(), any(), any()))
                .thenAnswer(invocation -> new CanonicalSchemaRef(
                        "schema-" + invocation.getArgument(2, String.class),
                        invocation.getArgument(2, String.class),
                        "/schemas/filtered?path=" + invocation.getArgument(0, String.class)
                ));

        AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                handlerMapping,
                applicationContext,
                operationResolver,
                schemaResolver,
                AnnotationConflictMode.WARN
        );

        ExecutorService executor = Executors.newFixedThreadPool(6);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Callable<List<SurfaceDefinition>>> tasks = List.of(
                    () -> awaitAndLookup(start, () -> registry.findByResourceKey("registry.mutable")),
                    () -> awaitAndLookup(start, () -> registry.findByGroup("registry-group")),
                    () -> awaitAndLookup(start, () -> registry.findByResourceKey("registry.mutable")),
                    () -> awaitAndLookup(start, () -> registry.findByGroup("registry-group")),
                    () -> awaitAndLookup(start, () -> registry.findByResourceKey("registry.mutable")),
                    () -> awaitAndLookup(start, () -> registry.findByGroup("registry-group"))
            );
            List<Future<List<SurfaceDefinition>>> futures = tasks.stream().map(executor::submit).toList();
            start.countDown();

            for (Future<List<SurfaceDefinition>> future : futures) {
                assertEquals(List.of("list", "detail"), future.get(5, TimeUnit.SECONDS).stream().map(SurfaceDefinition::id).toList());
            }
        } finally {
            executor.shutdownNow();
        }

        verify(handlerMapping, times(1)).getHandlerMethods();
    }

    private List<SurfaceDefinition> awaitAndLookup(CountDownLatch start, CheckedLookup<List<SurfaceDefinition>> lookup) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        return lookup.run();
    }

    @FunctionalInterface
    private interface CheckedLookup<T> {
        T run() throws Exception;
    }

    @Test
    void automaticallyPublishesCanonicalSummaryPathForResponseDtoSurfaces() throws Exception {
        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        CanonicalOperationResolver operationResolver = mock(CanonicalOperationResolver.class);

        CanonicalSummaryRegistryController controller = new CanonicalSummaryRegistryController();
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = new LinkedHashMap<>();
        handlerMethods.put(
                RequestMappingInfo.paths("/summary-resources/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, AbstractResourceQueryController.class.getMethod("getById", Object.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/summary-resources/{id}/ficha-cadastral").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, CanonicalSummaryRegistryController.class.getDeclaredMethod("fichaCadastral", Long.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/summary-resources/{id}/public-profile").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, CanonicalSummaryRegistryController.class.getDeclaredMethod("publicProfile", Long.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/summary-resources/{id}/surfaces/{surfaceId}/summary")
                        .methods(RequestMethod.GET)
                        .build(),
                new HandlerMethod(
                        controller,
                        AbstractResourceQueryController.class.getMethod("getContextualSurfaceSummary", Object.class, String.class)
                )
        );
        when(handlerMapping.getHandlerMethods()).thenReturn(handlerMethods);
        when(operationResolver.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                .thenAnswer(invocation -> {
                    HandlerMethod hm = invocation.getArgument(0);
                    RequestMappingInfo mappingInfo = invocation.getArgument(1);
                    String path = mappingInfo.getPatternValues().iterator().next();
                    String method = mappingInfo.getMethodsCondition().getMethods().iterator().next().name();
                    return new CanonicalOperationRef("registry-group", hm.getMethod().getName(), path, method);
                });

        AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                handlerMapping,
                applicationContext,
                operationResolver,
                new org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver(),
                AnnotationConflictMode.WARN
        );

        List<SurfaceDefinition> surfaces = registry.findByResourceKey("summary.resources");
        SurfaceDefinition detail = surfaces.stream()
                .filter(s -> s.id().equals("detail"))
                .findFirst()
                .orElseThrow();
        SurfaceDefinition ficha = surfaces.stream()
                .filter(s -> s.id().equals("ficha-cadastral"))
                .findFirst()
                .orElseThrow();
        SurfaceDefinition profile = surfaces.stream()
                .filter(s -> s.id().equals("public-profile"))
                .findFirst()
                .orElseThrow();

        assertEquals("/summary-resources/{id}/surfaces/detail/summary", detail.contextualReadPath());
        assertEquals("/summary-resources/{id}/surfaces/ficha-cadastral/summary", ficha.contextualReadPath());
        assertNull(profile.contextualReadPath());
    }

    @Test
    void relatedChildSurfaceFallsBackToResponseDtoIdentityKeyFieldBeforeControllerIdField() throws Exception {
        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        CanonicalOperationResolver operationResolver = mock(CanonicalOperationResolver.class);
        SchemaReferenceResolver schemaResolver = mock(SchemaReferenceResolver.class);

        ParentOfDtoIdentityChildController parentController = new ParentOfDtoIdentityChildController();
        DtoIdentityChildController childController = new DtoIdentityChildController();
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = new LinkedHashMap<>();
        handlerMethods.put(
                RequestMappingInfo.paths("/parent-resources/{id}/children").methods(RequestMethod.GET).build(),
                new HandlerMethod(parentController, ParentOfDtoIdentityChildController.class.getDeclaredMethod("children", Long.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/dto-identity-children/all").methods(RequestMethod.GET).build(),
                new HandlerMethod(childController, AbstractResourceQueryController.class.getMethod("getAll"))
        );
        when(handlerMapping.getHandlerMethods()).thenReturn(handlerMethods);
        when(operationResolver.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                .thenAnswer(invocation -> {
                    RequestMappingInfo mappingInfo = invocation.getArgument(1);
                    String path = mappingInfo.getPatternValues().iterator().next();
                    return new CanonicalOperationRef(
                            "registry-group",
                            path.contains("/children") ? "listParentChildren" : "listDtoIdentityChildren",
                            path,
                            "GET"
                    );
                });
        when(schemaResolver.resolve(any(), any(), any(), any(Boolean.class), any(), any(), any(), any()))
                .thenAnswer(invocation -> new CanonicalSchemaRef(
                        "schema-" + invocation.getArgument(2, String.class),
                        invocation.getArgument(2, String.class),
                        "/schemas/filtered?path=" + invocation.getArgument(0, String.class)
                                + "&idField=" + invocation.getArgument(6, String.class)
                ));

        AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                handlerMapping,
                applicationContext,
                operationResolver,
                schemaResolver,
                AnnotationConflictMode.WARN
        );

        SurfaceDefinition childSurface = registry.findByResourceKey("registry.parent-dto-child").stream()
                .filter(surface -> "children".equals(surface.id()))
                .findFirst()
                .orElseThrow();
        assertTrue(childSurface.schema().url().contains("idField=childDtoKey"));
        verify(handlerMapping, times(1)).getHandlerMethods();
    }

    @Test
    void relatedChildSurfacePrefersAuthoritativeQueryControllerOverAuxiliaryControllerRegardlessOfOrder() throws Exception {
        for (boolean auxiliaryFirst : new boolean[]{true, false}) {
            RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
            ApplicationContext applicationContext = mock(ApplicationContext.class);
            CanonicalOperationResolver operationResolver = mock(CanonicalOperationResolver.class);
            SchemaReferenceResolver schemaResolver = mock(SchemaReferenceResolver.class);

            AuxiliarySharedChildController auxiliaryController = new AuxiliarySharedChildController();
            AuthoritativeSharedChildController authoritativeController = new AuthoritativeSharedChildController();
            ParentOfSharedChildController parentController = new ParentOfSharedChildController();

            Map<RequestMappingInfo, HandlerMethod> handlerMethods = new LinkedHashMap<>();
            if (auxiliaryFirst) {
                handlerMethods.put(
                        RequestMappingInfo.paths("/shared-child/catalog").methods(RequestMethod.GET).build(),
                        new HandlerMethod(auxiliaryController, AuxiliarySharedChildController.class.getDeclaredMethod("catalog"))
                );
            }
            handlerMethods.put(
                    RequestMappingInfo.paths("/shared-parent/{id}/shared-children").methods(RequestMethod.GET).build(),
                    new HandlerMethod(parentController, ParentOfSharedChildController.class.getDeclaredMethod("sharedChildren", Long.class))
            );
            handlerMethods.put(
                    RequestMappingInfo.paths("/shared-child/all").methods(RequestMethod.GET).build(),
                    new HandlerMethod(authoritativeController, AbstractResourceQueryController.class.getMethod("getAll"))
            );
            if (!auxiliaryFirst) {
                handlerMethods.put(
                        RequestMappingInfo.paths("/shared-child/catalog").methods(RequestMethod.GET).build(),
                        new HandlerMethod(auxiliaryController, AuxiliarySharedChildController.class.getDeclaredMethod("catalog"))
                );
            }

            when(handlerMapping.getHandlerMethods()).thenReturn(handlerMethods);
            when(operationResolver.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                    .thenAnswer(invocation -> {
                        HandlerMethod hm = invocation.getArgument(0);
                        RequestMappingInfo mappingInfo = invocation.getArgument(1);
                        String path = mappingInfo.getPatternValues().iterator().next();
                        return new CanonicalOperationRef("registry-group", hm.getMethod().getName(), path, "GET");
                    });
            when(schemaResolver.resolve(any(), any(), any(), any(Boolean.class), any(), any(), any(), any()))
                    .thenAnswer(invocation -> new CanonicalSchemaRef(
                            "schema-" + invocation.getArgument(2, String.class),
                            invocation.getArgument(2, String.class),
                            "/schemas/filtered?path=" + invocation.getArgument(0, String.class)
                                    + "&idField=" + invocation.getArgument(6, String.class)
                    ));

            AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                    handlerMapping,
                    applicationContext,
                    operationResolver,
                    schemaResolver,
                    AnnotationConflictMode.WARN
            );

            SurfaceDefinition sharedSurface = registry.findByResourceKey("registry.shared-parent").stream()
                    .filter(surface -> "shared-children".equals(surface.id()))
                    .findFirst()
                    .orElseThrow();
            assertTrue(
                    sharedSurface.schema().url().contains("idField=customChildCode"),
                    "Expected authoritative idField=customChildCode when auxiliaryFirst=" + auxiliaryFirst
                            + ", got " + sharedSurface.schema().url()
            );
        }
    }

    @Test
    void surfaceWithAuxiliaryOnlyRelatedChildControllerFallsBackToId() throws Exception {
        RequestMappingHandlerMapping handlerMapping = mock(RequestMappingHandlerMapping.class);
        ApplicationContext applicationContext = mock(ApplicationContext.class);
        CanonicalOperationResolver operationResolver = mock(CanonicalOperationResolver.class);
        SchemaReferenceResolver schemaResolver = mock(SchemaReferenceResolver.class);

        AuxiliaryChildParentController ownerController = new AuxiliaryChildParentController();
        PlainOnlyChildController childController = new PlainOnlyChildController();
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = new LinkedHashMap<>();
        handlerMethods.put(
                RequestMappingInfo.paths("/plain-surface-owner/{id}/plain-children").methods(RequestMethod.GET).build(),
                new HandlerMethod(ownerController, AuxiliaryChildParentController.class.getDeclaredMethod("plainChildren", Long.class))
        );
        handlerMethods.put(
                RequestMappingInfo.paths("/plain-child-only/items").methods(RequestMethod.GET).build(),
                new HandlerMethod(childController, PlainOnlyChildController.class.getDeclaredMethod("items"))
        );

        when(handlerMapping.getHandlerMethods()).thenReturn(handlerMethods);
        when(operationResolver.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                .thenAnswer(invocation -> {
                    HandlerMethod hm = invocation.getArgument(0);
                    RequestMappingInfo mappingInfo = invocation.getArgument(1);
                    String path = mappingInfo.getPatternValues().iterator().next();
                    return new CanonicalOperationRef("plain-group", hm.getMethod().getName(), path, "GET");
                });
        when(schemaResolver.resolve(any(), any(), any(), any(Boolean.class), any(), any(), any(), any()))
                .thenAnswer(invocation -> new CanonicalSchemaRef(
                        "schema-" + invocation.getArgument(2, String.class),
                        invocation.getArgument(2, String.class),
                        "/schemas/filtered?path=" + invocation.getArgument(0, String.class)
                                + "&idField=" + invocation.getArgument(6, String.class)
                ));

        AnnotationDrivenSurfaceDefinitionRegistry registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                handlerMapping,
                applicationContext,
                operationResolver,
                schemaResolver,
                AnnotationConflictMode.WARN
        );

        SurfaceDefinition plainSurface = registry.findByResourceKey("plain.surface.owner").stream()
                .filter(surface -> "plain-children".equals(surface.id()))
                .findFirst()
                .orElseThrow();
        assertTrue(plainSurface.schema().url().contains("idField=id"));
    }

    @RequestMapping("/shared-child")
    static class AuxiliarySharedChildController {
        @GetMapping("/catalog")
        public ResponseEntity<List<String>> catalog() {
            return ResponseEntity.ok(List.of());
        }
    }

    @ApiResource(value = "/shared-child", resourceKey = "registry.shared-child")
    @ApiGroup("registry-group")
    static class AuthoritativeSharedChildController
            extends AbstractReadOnlyResourceController<TestDto, Long, TestFilterDTO> {
        @Override
        protected BaseResourceQueryService<TestDto, Long, TestFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto == null ? null : dto.id();
        }

        @Override
        protected String getIdFieldName() {
            return "customChildCode";
        }
    }

    @ApiResource(value = "/shared-parent", resourceKey = "registry.shared-parent")
    @ApiGroup("registry-group")
    static class ParentOfSharedChildController
            extends AbstractReadOnlyResourceController<TestDto, Long, TestFilterDTO> {
        @Override
        protected BaseResourceQueryService<TestDto, Long, TestFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto == null ? null : dto.id();
        }

        @GetMapping("/{id}/shared-children")
        @UiSurface(
                id = "shared-children",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Shared",
                relatedChildResourceKey = "registry.shared-child",
                relatedChildResourcePath = "/shared-child",
                relatedChildParentField = "parentId"
        )
        public ResponseEntity<RestApiResponse<List<TestDto>>> sharedChildren(@PathVariable Long id) {
            return null;
        }
    }

    @ApiResource(value = "/plain-surface-owner", resourceKey = "plain.surface.owner")
    @ApiGroup("plain-group")
    static class AuxiliaryChildParentController
            extends AbstractReadOnlyResourceController<TestDto, Long, TestFilterDTO> {
        @Override
        protected BaseResourceQueryService<TestDto, Long, TestFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto == null ? null : dto.id();
        }

        @GetMapping("/{id}/plain-children")
        @UiSurface(
                id = "plain-children",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Plain",
                relatedChildResourceKey = "plain.child",
                relatedChildResourcePath = "/plain-child-only",
                relatedChildParentField = "ownerId"
        )
        public ResponseEntity<RestApiResponse<List<TestDto>>> plainChildren(@PathVariable Long id) {
            return null;
        }
    }

    @RequestMapping("/plain-child-only")
    static class PlainOnlyChildController {
        @GetMapping("/items")
        public ResponseEntity<List<String>> items() {
            return ResponseEntity.ok(List.of());
        }
    }

    @ApiResource(value = "/parent-resources", resourceKey = "registry.parent-dto-child")
    @ApiGroup("registry-group")
    static class ParentOfDtoIdentityChildController
            extends AbstractReadOnlyResourceController<TestDto, Long, TestFilterDTO> {
        @Override
        protected BaseResourceQueryService<TestDto, Long, TestFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto == null ? null : dto.id();
        }

        @GetMapping("/{id}/children")
        @UiSurface(
                id = "children",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Filhos",
                relatedChildResourceKey = "registry.dto-identity-children",
                relatedChildResourcePath = "/dto-identity-children",
                relatedChildParentField = "parentId"
        )
        public ResponseEntity<RestApiResponse<List<DtoIdentityChildDto>>> children(@PathVariable Long id) {
            return null;
        }
    }

    @ApiResource(value = "/dto-identity-children", resourceKey = "registry.dto-identity-children")
    @ApiGroup("registry-group")
    static class DtoIdentityChildController
            extends AbstractReadOnlyResourceController<DtoIdentityChildDto, Long, TestFilterDTO> {
        @Override
        protected BaseResourceQueryService<DtoIdentityChildDto, Long, TestFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(DtoIdentityChildDto dto) {
            return dto == null ? null : dto.childDtoKey();
        }

        @Override
        protected String getIdFieldName() {
            return "fallbackControllerId";
        }
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(keyField = "childDtoKey", titleField = "name")
    record DtoIdentityChildDto(Long childDtoKey, String name) {}

    @ApiResource(value = "/summary-resources", resourceKey = "summary.resources")
    @ApiGroup("registry-group")
    static class CanonicalSummaryRegistryController
            extends AbstractResourceController<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> {
        @Override
        protected BaseResourceService<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto.id();
        }

        @Override
        protected String getIdFieldName() {
            return "id";
        }

        @GetMapping("/{id}/ficha-cadastral")
        @UiSurface(
                id = "ficha-cadastral",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Ficha"
        )
        public ResponseEntity<TestDto> fichaCadastral(@PathVariable Long id) {
            return ResponseEntity.ok(new TestDto(id));
        }

        @GetMapping("/{id}/public-profile")
        @UiSurface(
                id = "public-profile",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Perfil"
        )
        public ResponseEntity<RestApiResponse<PublicProfile>> publicProfile(@PathVariable Long id) {
            return ResponseEntity.ok(RestApiResponse.success(new PublicProfile(id, "custom"), null));
        }
    }

    @ApiResource(value = "/registry-resources", resourceKey = "registry.resources")
    @ApiGroup("registry-group")
    static class RegistryTestController extends AbstractResourceController<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> {

        @Override
        protected BaseResourceService<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto.id();
        }

        @Override
        protected String getIdFieldName() {
            return "id";
        }

        @PostMapping("/{id}/actions/approve")
        @Operation(summary = "Aprovar recurso")
        @UiSurface(
                id = "approve",
                kind = SurfaceKind.PARTIAL_FORM,
                scope = SurfaceScope.ITEM,
                title = "Aprovar"
        )
        public void approve(@PathVariable Long id) {
        }

        @PatchMapping("/{id}/profile")
        @Operation(summary = "Atualizar perfil")
        @UiSurface(
                id = "profile",
                kind = SurfaceKind.PARTIAL_FORM,
                scope = SurfaceScope.ITEM,
                title = "Perfil",
                requiredAuthorities = {"employee:profile:update"},
                allowedStates = {"ACTIVE"}
        )
        public void updateProfile(@PathVariable Long id) {
        }

        @GetMapping("/{id}/public-profile")
        @UiSurface(contextualReadPath = "/registry-resources/{id}/public-profile/summary", id = "public-profile", kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM,
                title = "Perfil público")
        public ResponseEntity<RestApiResponse<PublicProfile>> publicProfile(@PathVariable Long id) {
            return null;
        }

        @GetMapping("/{id}/public-profile/summary")
        public ContextualSurfaceRead publicProfileSummary(@PathVariable Long id) {
            throw new UnsupportedOperationException("Registry fixture");
        }

        @GetMapping("/{id}/payments")
        @Operation(summary = "Consultar pagamentos")
        @UiSurface(
                id = "payments",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Pagamentos",
                relatedChildResourceKey = "registry.payments",
                relatedChildResourcePath = "/registry-payments",
                relatedChildParentField = "resourceId",
                relatedSelectable = true,
                relatedSelectionKeyField = "paymentId",
                relatedChildOperations = {
                        RelatedResourceChildOperation.LIST,
                        RelatedResourceChildOperation.CREATE,
                        RelatedResourceChildOperation.DELETE
                }
        )
        public ResponseEntity<RestApiResponse<List<TestDto>>> payments(@PathVariable Long id) {
            return null;
        }

        @PostMapping("/stats/timeseries")
        @Operation(summary = "Projetar serie temporal")
        @UiSurface(
                id = "incident-trend-chart",
                kind = SurfaceKind.CHART,
                scope = SurfaceScope.COLLECTION,
                title = "Evolucao de incidentes"
        )
        public ResponseEntity<RestApiResponse<TestDto>> incidentTrend() {
            return null;
        }
    }

    @ApiResource(value = "/mutable-resources", resourceKey = "registry.mutable")
    @ApiGroup("registry-group")
    static class MutableRegistryController extends AbstractResourceController<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> {

        @Override
        protected BaseResourceService<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto.id();
        }

        @Override
        protected String getIdFieldName() {
            return "id";
        }
    }

    @ApiResource(value = "/read-only-resources", resourceKey = "registry.read-only")
    @ApiGroup("registry-group")
    static class ReadOnlyRegistryController extends AbstractReadOnlyResourceController<TestDto, Long, TestFilterDTO> {

        @Override
        protected BaseResourceQueryService<TestDto, Long, TestFilterDTO> getService() {
            return null;
        }

        @Override
        protected Long getResponseId(TestDto dto) {
            return dto.id();
        }

        @Override
        protected String getIdFieldName() {
            return "id";
        }

        @PostMapping("/{id}:approve")
        @Operation(summary = "Aprovar via alias")
        @UiSurface(
                id = "approve",
                kind = SurfaceKind.PARTIAL_FORM,
                scope = SurfaceScope.ITEM,
                title = "Aprovar"
        )
        public void approveAlias(@PathVariable Long id) {
        }
    }

    @Test
    void resolvesSurfaceIconsFromExplicitRelatedResourceAndSurfaceKindFallbacks() throws Exception {
        var mapping = mock(RequestMappingHandlerMapping.class);
        var context = mock(ApplicationContext.class);
        var operations = mock(CanonicalOperationResolver.class);

        var parentCtrl = new IconParentController();
        var childCtrl = new IconChildController();
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        var detailInfo = RequestMappingInfo.paths("/icon-parents/{id}").methods(RequestMethod.GET).build();
        var detailHandler = new HandlerMethod(parentCtrl, AbstractResourceQueryController.class.getMethod("getById", Object.class));
        var editInfo = RequestMappingInfo.paths("/icon-parents/{id}").methods(RequestMethod.PUT).build();
        var editHandler = new HandlerMethod(parentCtrl, AbstractResourceController.class.getMethod("update", Object.class, Object.class));
        var partialInfo = RequestMappingInfo.paths("/icon-parents/{id}/prefs").methods(RequestMethod.PATCH).build();
        var partialHandler = new HandlerMethod(parentCtrl, IconParentController.class.getDeclaredMethod("updatePrefs", Long.class));
        var explicitInfo = RequestMappingInfo.paths("/icon-parents/{id}/audit").methods(RequestMethod.GET).build();
        var explicitHandler = new HandlerMethod(parentCtrl, IconParentController.class.getDeclaredMethod("auditView", Long.class));
        var childLinkInfo = RequestMappingInfo.paths("/icon-parents/{id}/children").methods(RequestMethod.GET).build();
        var childLinkHandler = new HandlerMethod(parentCtrl, IconParentController.class.getDeclaredMethod("children", Long.class));
        var childListInfo = RequestMappingInfo.paths("/icon-children/all").methods(RequestMethod.GET).build();
        var childListHandler = new HandlerMethod(childCtrl, AbstractResourceQueryController.class.getMethod("getAll"));

        handlers.put(detailInfo, detailHandler);
        handlers.put(editInfo, editHandler);
        handlers.put(partialInfo, partialHandler);
        handlers.put(explicitInfo, explicitHandler);
        handlers.put(childLinkInfo, childLinkHandler);
        handlers.put(childListInfo, childListHandler);
        when(mapping.getHandlerMethods()).thenReturn(handlers);
        when(operations.resolve(any(HandlerMethod.class), any(RequestMappingInfo.class)))
                .thenAnswer(inv -> {
                    RequestMappingInfo info = inv.getArgument(1);
                    String path = info.getPatternValues().iterator().next();
                    String method = info.getMethodsCondition().getMethods().isEmpty()
                            ? "GET"
                            : info.getMethodsCondition().getMethods().iterator().next().name();
                    return new CanonicalOperationRef("icon-group", method + ":" + path, path, method);
                });

        var registry = new AnnotationDrivenSurfaceDefinitionRegistry(
                mapping, context, operations, new org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver(), AnnotationConflictMode.FAIL);
        var byId = new LinkedHashMap<String, SurfaceDefinition>();
        for (SurfaceDefinition def : registry.findByResourceKey("icon.parents")) {
            byId.put(def.id(), def);
        }

        assertEquals("badge", byId.get("detail").icon());
        assertEquals("edit", byId.get("edit").icon());
        assertEquals("tune", byId.get("prefs").icon());
        assertEquals("gavel", byId.get("audit").icon());
        assertEquals("family_restroom", byId.get("children").icon());
    }

    @ApiResource(value = "/icon-parents", resourceKey = "icon.parents", icon = "badge")
    @ApiGroup("icon-group")
    static class IconParentController extends AbstractResourceController<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> {
        @Override protected BaseResourceService<TestDto, Long, TestFilterDTO, TestCreateDTO, TestUpdateDTO> getService() { return null; }
        @Override protected Long getResponseId(TestDto dto) { return dto.id(); }
        @Override protected String getIdFieldName() { return "id"; }

        @PatchMapping("/{id}/prefs")
        @UiSurface(id = "prefs", kind = SurfaceKind.PARTIAL_FORM, scope = SurfaceScope.ITEM, title = "Preferências")
        public void updatePrefs(@PathVariable Long id) {}

        @GetMapping("/{id}/audit")
        @UiSurface(id = "audit", kind = SurfaceKind.READ_PROJECTION, scope = SurfaceScope.ITEM, title = "Auditoria", icon = "gavel")
        public ResponseEntity<RestApiResponse<TestDto>> auditView(@PathVariable Long id) { return null; }

        @GetMapping("/{id}/children")
        @UiSurface(
                id = "children",
                kind = SurfaceKind.READ_PROJECTION,
                scope = SurfaceScope.ITEM,
                title = "Dependentes",
                relatedChildResourceKey = "icon.children",
                relatedChildResourcePath = "/icon-children",
                relatedChildParentField = "parentId"
        )
        public ResponseEntity<RestApiResponse<List<TestDto>>> children(@PathVariable Long id) { return null; }
    }

    @ApiResource(value = "/icon-children", resourceKey = "icon.children", icon = "family_restroom")
    @ApiGroup("icon-group")
    static class IconChildController extends AbstractReadOnlyResourceController<TestDto, Long, TestFilterDTO> {
        @Override protected BaseResourceQueryService<TestDto, Long, TestFilterDTO> getService() { return null; }
        @Override protected Long getResponseId(TestDto dto) { return dto.id(); }
        @Override protected String getIdFieldName() { return "id"; }
    }

    record TestDto(Long id) {
    }

    @org.praxisplatform.uischema.annotation.ResourceIdentity(keyField = "publicId", titleField = "name")
    record PublicProfile(Long publicId, String name) {}

    static final class TestCreateDTO {
    }

    static final class TestUpdateDTO {
    }

    static final class TestFilterDTO implements GenericFilterDTO {
    }
}

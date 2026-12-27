package org.praxisplatform.uischema.capability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.capability.hiddenpkg.PackageHiddenController;
import org.praxisplatform.uischema.configuration.OpenApiUiSchemaAutoConfiguration;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.stats.StatsCapability;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MvcCanonicalCapabilityResolverTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void mutableResourceMatchesOpenApiParityWithoutTouchingOpenApiDocumentService() throws Exception {
        Map<String, Set<String>> mappings = new LinkedHashMap<>();
        mappings.put("/api/workforce/assignments", Set.of("POST"));
        mappings.put("/api/workforce/assignments/{id}", Set.of("GET", "DELETE"));
        mappings.put("/api/workforce/assignments/all", Set.of("GET"));
        mappings.put("/api/workforce/assignments/filter", Set.of("POST"));
        mappings.put("/api/workforce/assignments/filter/cursor", Set.of("POST"));
        mappings.put("/api/workforce/assignments/export", Set.of("POST"));
        mappings.put("/api/workforce/assignments/options/filter", Set.of("POST"));
        mappings.put("/api/workforce/assignments/options/by-ids", Set.of("GET"));
        mappings.put("/api/workforce/assignments/option-sources/{sourceKey}/options/filter", Set.of("POST"));
        mappings.put("/api/workforce/assignments/option-sources/{sourceKey}/options/by-ids", Set.of("GET"));
        mappings.put("/api/workforce/assignments/stats/group-by", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/timeseries", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/distribution", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/comparison", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/inference", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/anomalies", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/simulation", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/counterfactual", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/hierarchy", Set.of("POST"));
        mappings.put("/api/workforce/assignments/stats/flow", Set.of("POST"));
        mappings.put("/api/workforce/assignments/batch", Set.of("DELETE"));
        mappings.put("/api/workforce/assignments/{id}/assignment-profile", Set.of("PATCH"));
        mappings.put("/api/workforce/assignments/{id}/duplicate-draft", Set.of("POST"));

        JsonNode openApiDoc = buildOpenApiDocument(mappings);
        ResourceStructuralCapabilities structural = new ResourceStructuralCapabilities(
                true, true, true, true, true, true, true, true, true, true, true, true, false, true, true,
                StatsCapability.empty(), null
        );
        ResourceStructuralCapabilityResolver structuralResolver = ignored -> structural;

        OpenApiDocumentService untouchedOpenApi = mock(OpenApiDocumentService.class);
        OpenApiDocumentService referenceOpenApi = staticOpenApi("workforce", openApiDoc);

        CanonicalCapabilityResolver mvcResolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mappings),
                untouchedOpenApi,
                structuralResolver
        );
        CanonicalCapabilityResolver openApiResolver = new OpenApiCanonicalCapabilityResolver(
                referenceOpenApi,
                structuralResolver
        );

        String path = "/api/workforce/assignments/";
        assertEquals(openApiResolver.resolve(path), mvcResolver.resolve(path));
        assertEquals(openApiResolver.resolveCrudOperations(path), mvcResolver.resolveCrudOperations(path));
        assertEquals(openApiResolver.resolveOperations(path), mvcResolver.resolveOperations(path));
        assertFalse(mvcResolver.resolve(path).get("export"));
        assertTrue(mvcResolver.resolve(path).get("duplicate-draft"));
        assertTrue(mvcResolver.resolve(path).get("statsCounterfactual"));
        assertTrue(mvcResolver.resolve(path).get("statsHierarchy"));
        assertTrue(mvcResolver.resolve(path).get("statsFlow"));
        verifyNoInteractions(untouchedOpenApi);
    }

    @Test
    void readOnlyResourceMatchesOpenApiParity() throws Exception {
        Map<String, Set<String>> mappings = Map.of(
                "/api/workforce/directory/{id}", Set.of("GET"),
                "/api/workforce/directory/all", Set.of("GET"),
                "/api/workforce/directory/filter", Set.of("POST")
        );
        JsonNode openApiDoc = buildOpenApiDocument(mappings);
        OpenApiDocumentService untouchedOpenApi = mock(OpenApiDocumentService.class);
        OpenApiDocumentService referenceOpenApi = staticOpenApi("workforce", openApiDoc);

        CanonicalCapabilityResolver mvcResolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mappings),
                untouchedOpenApi,
                null
        );
        CanonicalCapabilityResolver openApiResolver = new OpenApiCanonicalCapabilityResolver(referenceOpenApi);

        assertEquals(
                openApiResolver.resolve("/api/workforce/directory"),
                mvcResolver.resolve("/api/workforce/directory")
        );
        assertEquals(
                openApiResolver.resolveCrudOperations("/api/workforce/directory"),
                mvcResolver.resolveCrudOperations("/api/workforce/directory")
        );
        assertEquals(
                openApiResolver.resolveOperations("/api/workforce/directory"),
                mvcResolver.resolveOperations("/api/workforce/directory")
        );
        assertFalse(mvcResolver.resolve("/api/workforce/directory").get("create"));
        assertFalse(mvcResolver.resolve("/api/workforce/directory").get("update"));
        assertFalse(mvcResolver.resolve("/api/workforce/directory").get("delete"));
        assertFalse(mvcResolver.resolve("/api/workforce/directory").get("duplicate-draft"));
        verifyNoInteractions(untouchedOpenApi);
    }

    @Test
    void jsonNodeOverloadsDelegateToOpenApiDocumentForGovernedPublicationParity() throws Exception {
        Map<String, Set<String>> mvcMappings = Map.of(
                "/employees", Set.of("POST"),
                "/employees/{id}", Set.of("GET", "DELETE")
        );
        JsonNode snapshotDocument = objectMapper.readTree("""
                {
                  "paths": {
                    "/employees/{id}": { "get": {} },
                    "/employees/filter": { "post": {} }
                  }
                }
                """);
        OpenApiDocumentService openApiService = mock(OpenApiDocumentService.class);
        CanonicalCapabilityResolver mvcResolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mvcMappings),
                openApiService,
                null
        );

        assertFalse(mvcResolver.resolve(snapshotDocument, "/employees").get("create"));
        assertFalse(mvcResolver.resolve(snapshotDocument, "/employees").get("delete"));
        assertTrue(mvcResolver.resolve(snapshotDocument, "/employees").get("filter"));
        assertFalse(mvcResolver.resolveCrudOperations(snapshotDocument, "/employees").get("create").supported());
        assertTrue(mvcResolver.resolveOperations(snapshotDocument, "/employees").get("filter").supported());
        verifyNoInteractions(openApiService);
    }

    @Test
    void batchDeleteAndSubresourcePatchVsWorkflowPathsMatchOpenApiResolver() throws Exception {
        Map<String, Set<String>> batchAndWorkflowOnly = Map.of(
                "/employees/{id}", Set.of("GET"),
                "/employees/batch", Set.of("DELETE"),
                "/employees/{id}/actions/approve", Set.of("PATCH"),
                "/employees/{id}:approve", Set.of("PATCH")
        );
        CanonicalCapabilityResolver mvcWorkflow = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(batchAndWorkflowOnly),
                mock(OpenApiDocumentService.class),
                null
        );
        CanonicalCapabilityResolver openApiWorkflow = new OpenApiCanonicalCapabilityResolver(
                staticOpenApi("workforce", buildOpenApiDocument(batchAndWorkflowOnly))
        );

        assertEquals(openApiWorkflow.resolve("/employees"), mvcWorkflow.resolve("/employees"));
        assertEquals(
                openApiWorkflow.resolveCrudOperations("/employees"),
                mvcWorkflow.resolveCrudOperations("/employees")
        );
        assertEquals(
                openApiWorkflow.resolveOperations("/employees"),
                mvcWorkflow.resolveOperations("/employees")
        );
        assertTrue(mvcWorkflow.resolve("/employees").get("delete"));
        assertFalse(mvcWorkflow.resolveCrudOperations("/employees").get("delete").supported());
        assertFalse(mvcWorkflow.resolve("/employees").get("update"));
        assertNull(mvcWorkflow.resolveCrudOperations("/employees").get("edit").preferredMethod());

        Map<String, Set<String>> subresourcePatch = Map.of(
                "/employees/{id}", Set.of("GET"),
                "/employees/{id}/assignment-profile", Set.of("PATCH")
        );
        CanonicalCapabilityResolver mvcPatch = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(subresourcePatch),
                mock(OpenApiDocumentService.class),
                null
        );
        CanonicalCapabilityResolver openApiPatch = new OpenApiCanonicalCapabilityResolver(
                staticOpenApi("workforce", buildOpenApiDocument(subresourcePatch))
        );

        assertEquals(openApiPatch.resolve("/employees"), mvcPatch.resolve("/employees"));
        assertEquals(
                openApiPatch.resolveCrudOperations("/employees"),
                mvcPatch.resolveCrudOperations("/employees")
        );
        assertTrue(mvcPatch.resolve("/employees").get("update"));
        assertEquals("PATCH", mvcPatch.resolveCrudOperations("/employees").get("edit").preferredMethod());
    }

    @Test
    void excludesHiddenMethodsAndHiddenControllerClassesFromMvcSnapshot() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();

        Method visibleGet = VisibleController.class.getDeclaredMethod("getById");
        Method hiddenDelete = VisibleController.class.getDeclaredMethod("hiddenDelete");
        Method classHiddenPost = HiddenController.class.getDeclaredMethod("hiddenCreate");

        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(new VisibleController(), visibleGet)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.DELETE).build(),
                new HandlerMethod(new VisibleController(), hiddenDelete)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees").methods(RequestMethod.POST).build(),
                new HandlerMethod(new HiddenController(), classHiddenPost)
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                mock(OpenApiDocumentService.class),
                null
        );

        Map<String, Boolean> indicators = resolver.resolve("/employees");
        assertTrue(indicators.get("byId"));
        assertFalse(indicators.get("delete"));
        assertFalse(indicators.get("create"));
    }

    @Test
    void emptyHandlerMappingFallsBackToOpenApiWithoutCachingEmptyResult() throws Exception {
        RequestMappingHandlerMapping emptyMapping = mock(RequestMappingHandlerMapping.class);
        when(emptyMapping.getHandlerMethods()).thenReturn(Map.of());

        JsonNode openApiDoc = buildOpenApiDocument(Map.of(
                "/employees/{id}", Set.of("GET"),
                "/employees/filter", Set.of("POST")
        ));
        OpenApiDocumentService openApiService = mock(OpenApiDocumentService.class);
        when(openApiService.resolveGroupFromPath("/employees")).thenReturn("workforce");
        when(openApiService.getDocumentForGroup("workforce")).thenReturn(openApiDoc);

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                emptyMapping,
                openApiService,
                null
        );

        assertTrue(resolver.resolve("/employees").get("byId"));
        assertTrue(resolver.resolve("/employees").get("filter"));
        verify(openApiService, times(2)).getDocumentForGroup("workforce");
    }

    @Test
    void invalidatesCachedEntryWhenStructuralCapabilitiesChange() {
        Map<String, Set<String>> mappings = Map.of(
                "/employees/export", Set.of("POST")
        );
        AtomicReference<ResourceStructuralCapabilities> structuralRef =
                new AtomicReference<>(ResourceStructuralCapabilities.unsupported());

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mappings),
                mock(OpenApiDocumentService.class),
                ignored -> structuralRef.get()
        );

        assertFalse(resolver.resolve("/employees").get("export"));
        assertFalse(resolver.resolveOperations("/employees").get("export").supported());

        structuralRef.set(new ResourceStructuralCapabilities(
                false, false, false, false, false, false, true, false,
                StatsCapability.empty(), null
        ));

        assertTrue(resolver.resolve("/employees").get("export"));
        assertTrue(resolver.resolveOperations("/employees").get("export").supported());
    }

    @Test
    void autoConfigurationWiresMvcResolverWithPrimaryHandlerMappingEvenWhenSecondaryExists() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class))
                .withBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new)
                .withBean("secondaryHandlerMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new)
                .withBean(OpenApiDocumentService.class, () -> mock(OpenApiDocumentService.class))
                .run(context -> {
                    CanonicalCapabilityResolver resolver = context.getBean(CanonicalCapabilityResolver.class);
                    assertInstanceOf(MvcCanonicalCapabilityResolver.class, resolver);
                });
    }

    @Test
    void autoConfigurationFallsBackToOpenApiResolverWhenHandlerMappingAbsent() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class))
                .withBean(OpenApiDocumentService.class, () -> mock(OpenApiDocumentService.class))
                .run(context -> {
                    CanonicalCapabilityResolver resolver = context.getBean(CanonicalCapabilityResolver.class);
                    assertInstanceOf(OpenApiCanonicalCapabilityResolver.class, resolver);
                });
    }

    @Test
    void autoConfigurationHonorsCustomCanonicalCapabilityResolverBean() {
        CanonicalCapabilityResolver custom = mock(CanonicalCapabilityResolver.class);
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class))
                .withBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class,
                        RequestMappingHandlerMapping::new)
                .withBean(OpenApiDocumentService.class, () -> mock(OpenApiDocumentService.class))
                .withBean(CanonicalCapabilityResolver.class, () -> custom)
                .run(context -> assertSame(custom, context.getBean(CanonicalCapabilityResolver.class)));
    }

    @Test
    void excludesOperationHiddenAndInheritedHiddenMethodsFromMvcSnapshot() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();

        Method visibleGet = SubVisibleController.class.getMethod("getById");
        Method inheritedHiddenDelete = SubVisibleController.class.getMethod("inheritedHiddenDelete");
        Method opHiddenPatch = SubVisibleController.class.getDeclaredMethod("operationHiddenPatch");

        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(new SubVisibleController(), visibleGet)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.DELETE).build(),
                new HandlerMethod(new SubVisibleController(), inheritedHiddenDelete)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.PATCH).build(),
                new HandlerMethod(new SubVisibleController(), opHiddenPatch)
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                mock(OpenApiDocumentService.class),
                null
        );

        Map<String, Boolean> indicators = resolver.resolve("/employees");
        assertTrue(indicators.get("byId"));
        assertFalse(indicators.get("delete"));
        assertFalse(indicators.get("update"));
    }

    @Test
    void normalizesMvcRegexPathVariablesToMatchOpenApiParity() {
        Map<String, Set<String>> mvcMappings = new LinkedHashMap<>();
        mvcMappings.put("/api/items/{id:[0-9]+}", Set.of("GET", "DELETE"));
        mvcMappings.put("/api/items/{id:[0-9]{1,6}}/duplicate-draft", Set.of("POST"));
        mvcMappings.put("/api/items/{id:\\d+}/profile", Set.of("PATCH"));

        assertEquals("/api/items/{id}", MvcCanonicalCapabilityResolver.normalizeMvcPattern("/api/items/{id:[0-9]+}"));
        assertEquals(
                "/api/items/{id}/duplicate-draft",
                MvcCanonicalCapabilityResolver.normalizeMvcPattern("/api/items/{id:[0-9]{1,6}}/duplicate-draft")
        );
        assertEquals(
                "/api/items/{id}/profile",
                MvcCanonicalCapabilityResolver.normalizeMvcPattern("/api/items/{id:\\d+}/profile")
        );

        ResourceStructuralCapabilities structural = new ResourceStructuralCapabilities(
                true, true, true, true, true, true, true, true, true, true, true, true, false, true, true,
                StatsCapability.empty(), null
        );
        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mvcMappings),
                mock(OpenApiDocumentService.class),
                ignored -> structural
        );

        Map<String, Boolean> indicators = resolver.resolve("/api/items");
        assertTrue(indicators.get("byId"));
        assertTrue(indicators.get("delete"));
        assertTrue(indicators.get("update"));
        assertTrue(indicators.get("duplicate-draft"));
    }

    @Test
    void refreshesSnapshotAndClearsPathCacheWhenHandlerMappingSizeChanges() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Method stubMethod = VisibleController.class.getDeclaredMethod("getById");
        HandlerMethod handlerMethod = new HandlerMethod(new VisibleController(), stubMethod);

        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                handlerMethod
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                mock(OpenApiDocumentService.class),
                null
        );

        assertTrue(resolver.resolve("/employees").get("byId"));
        assertFalse(resolver.resolve("/employees").get("create"));

        handlers.put(
                RequestMappingInfo.paths("/employees").methods(RequestMethod.POST).build(),
                handlerMethod
        );

        assertTrue(resolver.resolve("/employees").get("create"));
    }

    @Test
    void honorsExcludedPathsInFourArgConstructor() {
        Map<String, Set<String>> mappings = new LinkedHashMap<>();
        mappings.put("/employees/{id}", Set.of("GET", "DELETE"));
        mappings.put("/internal/health/{id}", Set.of("GET"));

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mappings),
                mock(OpenApiDocumentService.class),
                null,
                Set.of("/internal")
        );

        assertTrue(resolver.resolve("/employees").get("byId"));
        assertFalse(resolver.resolve("/internal/health").get("byId"));
    }

    @Test
    void refreshesSnapshotOnSameSizeMappingReplacement() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Method stubMethod = VisibleController.class.getDeclaredMethod("getById");
        HandlerMethod handlerMethod = new HandlerMethod(new VisibleController(), stubMethod);

        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                handlerMethod
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                mock(OpenApiDocumentService.class),
                null
        );

        assertTrue(resolver.resolve("/employees").get("byId"));
        assertFalse(resolver.resolve("/employees").get("create"));

        handlers.clear();
        handlers.put(
                RequestMappingInfo.paths("/employees").methods(RequestMethod.POST).build(),
                handlerMethod
        );

        Map<String, Boolean> updated = resolver.resolve("/employees");
        assertFalse(updated.get("byId"));
        assertTrue(updated.get("create"));
    }

    @Test
    void clearsSnapshotWhenMappingsBecomeEmptyAndRebuildsOnSameSizeReRegistration() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Method stubMethod = VisibleController.class.getDeclaredMethod("getById");
        HandlerMethod handlerMethod = new HandlerMethod(new VisibleController(), stubMethod);

        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                handlerMethod
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        JsonNode openApiFallbackDoc = buildOpenApiDocument(Map.of(
                "/employees/filter", Set.of("POST")
        ));
        OpenApiDocumentService openApiService = staticOpenApi("workforce", openApiFallbackDoc);

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                openApiService,
                null
        );

        assertTrue(resolver.resolve("/employees").get("byId"));
        assertFalse(resolver.resolve("/employees").get("create"));
        assertFalse(resolver.resolve("/employees").get("filter"));

        handlers.clear();
        Map<String, Boolean> fallbackIndicators = resolver.resolve("/employees");
        assertFalse(fallbackIndicators.get("byId"));
        assertTrue(fallbackIndicators.get("filter"));

        handlers.put(
                RequestMappingInfo.paths("/employees").methods(RequestMethod.POST).build(),
                handlerMethod
        );

        Map<String, Boolean> rebuiltIndicators = resolver.resolve("/employees");
        assertFalse(rebuiltIndicators.get("byId"));
        assertFalse(rebuiltIndicators.get("filter"));
        assertTrue(rebuiltIndicators.get("create"));
    }

    @Test
    void normalizesEscapedBracesWhitespaceAndActionSuffixesInMvcRegexPatterns() {
        assertEquals(
                "/api/items/{id}",
                MvcCanonicalCapabilityResolver.normalizeMvcPattern("/api/items/{id:foo\\{bar}")
        );
        assertEquals(
                "/api/items/{id}",
                MvcCanonicalCapabilityResolver.normalizeMvcPattern("/api/items/{ id : [0-9]+ }")
        );
        assertEquals(
                "/api/items/{employeeId}",
                MvcCanonicalCapabilityResolver.normalizeMvcPattern("/api/items/{employeeId:[0-9]+}")
        );
        assertEquals(
                "/api/items/{id}:approve",
                MvcCanonicalCapabilityResolver.normalizeMvcPattern("/api/items/{id:[0-9]+}:approve")
        );

        Map<String, Set<String>> mvcMappings = new LinkedHashMap<>();
        mvcMappings.put("/api/items/{employeeId:[0-9]+}", Set.of("GET", "DELETE"));
        mvcMappings.put("/api/items/{id:[0-9]+}:approve", Set.of("PATCH"));

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mvcMappings),
                mock(OpenApiDocumentService.class),
                null
        );

        Map<String, Boolean> indicators = resolver.resolve("/api/items");
        assertFalse(indicators.get("byId"));
        assertTrue(indicators.get("delete"));
        assertFalse(indicators.get("update"));
    }

    @Test
    void excludesInterfaceMetaAnnotatedAndGenericBridgedHiddenMethods() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();

        Method visibleGet = VisibleController.class.getDeclaredMethod("getById");
        Method interfaceHiddenMethod = InterfaceHiddenImpl.class.getMethod("deleteViaInterface");
        Method interfaceHiddenTypeMethod = HiddenInterfaceImpl.class.getMethod("createViaHiddenInterface");
        Method metaHiddenMethod = MetaHiddenController.class.getDeclaredMethod("metaHiddenPatch");
        Method genericBridgeMethod = GenericSubController.class.getMethod("updateEntity", Object.class);

        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(new VisibleController(), visibleGet)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.DELETE).build(),
                new HandlerMethod(new InterfaceHiddenImpl(), interfaceHiddenMethod)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees").methods(RequestMethod.POST).build(),
                new HandlerMethod(new HiddenInterfaceImpl(), interfaceHiddenTypeMethod)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.PATCH).build(),
                new HandlerMethod(new MetaHiddenController(), metaHiddenMethod)
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.PUT).build(),
                new HandlerMethod(new GenericSubController(), genericBridgeMethod)
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                mock(OpenApiDocumentService.class),
                null
        );

        Map<String, Boolean> indicators = resolver.resolve("/employees");
        assertTrue(indicators.get("byId"));
        assertFalse(indicators.get("delete"));
        assertFalse(indicators.get("create"));
        assertFalse(indicators.get("update"));
    }

    @Test
    void honorsWildcardExcludedPathsAndRootPrefix() {
        Map<String, Set<String>> mappings = new LinkedHashMap<>();
        mappings.put("/employees/{id}", Set.of("GET"));
        mappings.put("/internal", Set.of("POST"));
        mappings.put("/internal/health/{id}", Set.of("GET"));

        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mappings),
                mock(OpenApiDocumentService.class),
                null,
                Set.of("/internal/**")
        );

        assertTrue(resolver.resolve("/employees").get("byId"));
        assertFalse(resolver.resolve("/internal").get("create"));
        assertFalse(resolver.resolve("/internal/health").get("byId"));
    }

    @Test
    void allHiddenMappingsDoNotLeakThroughOpenApiFallback() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();

        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(new HiddenController(), HiddenController.class.getDeclaredMethod("hiddenCreate"))
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.DELETE).build(),
                new HandlerMethod(new VisibleController(), VisibleController.class.getDeclaredMethod("hiddenDelete"))
        );
        handlers.put(
                RequestMappingInfo.paths("/employees").methods(RequestMethod.POST).build(),
                new HandlerMethod(new SubVisibleController(), SubVisibleController.class.getDeclaredMethod("operationHiddenPatch"))
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.PUT).build(),
                new HandlerMethod(new GenericSubController(), GenericSubController.class.getDeclaredMethod("updateEntity", String.class))
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        OpenApiDocumentService openApiService = mock(OpenApiDocumentService.class);
        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                openApiService,
                null
        );

        Map<String, Boolean> capabilities = resolver.resolve("/employees");
        assertFalse(capabilities.get("byId"));
        assertFalse(capabilities.get("delete"));
        assertFalse(capabilities.get("create"));
        assertFalse(capabilities.get("update"));
        verifyNoInteractions(openApiService);
    }

    @Test
    void rootExcludedPathDoesNotLeakThroughOpenApiFallback() {
        Map<String, Set<String>> mappings = new LinkedHashMap<>();
        mappings.put("/employees/{id}", Set.of("GET"));

        OpenApiDocumentService openApiService = mock(OpenApiDocumentService.class);
        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mockHandlerMapping(mappings),
                openApiService,
                null,
                Set.of("/")
        );

        assertFalse(resolver.resolve("/employees").get("byId"));
        verifyNoInteractions(openApiService);
    }

    @Test
    void excludesControllersInHiddenPackage() throws Exception {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();

        handlers.put(
                RequestMappingInfo.paths("/employees").methods(RequestMethod.POST).build(),
                new HandlerMethod(new VisibleController(), VisibleController.class.getDeclaredMethod("getById"))
        );
        handlers.put(
                RequestMappingInfo.paths("/employees/{id}").methods(RequestMethod.GET).build(),
                new HandlerMethod(new PackageHiddenController(), PackageHiddenController.class.getDeclaredMethod("getById"))
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        OpenApiDocumentService openApiService = mock(OpenApiDocumentService.class);
        CanonicalCapabilityResolver resolver = new MvcCanonicalCapabilityResolver(
                mapping,
                openApiService,
                null
        );

        Map<String, Boolean> capabilities = resolver.resolve("/employees");
        assertTrue(capabilities.get("create"));
        assertFalse(capabilities.get("byId"));
        verifyNoInteractions(openApiService);
    }

    @Test
    @SuppressWarnings("unchecked")
    // Unit-tests the factory method's lazy ObjectProvider fallback in isolation,
    // not full Spring context startup with multiple RequestMappingHandlerMapping beans.
    void canonicalCapabilityResolverFactoryFallsBackToOpenApiWhenProvidersReturnNull() {
        ObjectProvider<RequestMappingHandlerMapping> primaryProvider = mock(ObjectProvider.class);
        ObjectProvider<RequestMappingHandlerMapping> allProvider = mock(ObjectProvider.class);
        when(primaryProvider.getIfAvailable()).thenReturn(null);
        when(allProvider.getIfUnique()).thenReturn(null);

        CanonicalCapabilityResolver resolver = new OpenApiUiSchemaAutoConfiguration()
                .canonicalCapabilityResolver(
                        primaryProvider,
                        allProvider,
                        mock(OpenApiDocumentService.class),
                        null
                );

        assertInstanceOf(OpenApiCanonicalCapabilityResolver.class, resolver);
        verify(allProvider, times(1)).getIfUnique();
    }

    private RequestMappingHandlerMapping mockHandlerMapping(Map<String, Set<String>> methodsByPath) {
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        try {
            Method stubMethod = VisibleController.class.getDeclaredMethod("getById");
            HandlerMethod handlerMethod = new HandlerMethod(new VisibleController(), stubMethod);
            for (Map.Entry<String, Set<String>> entry : methodsByPath.entrySet()) {
                RequestMethod[] requestMethods = entry.getValue().stream()
                        .map(String::toUpperCase)
                        .map(RequestMethod::valueOf)
                        .toArray(RequestMethod[]::new);
                RequestMappingInfo info = RequestMappingInfo.paths(entry.getKey())
                        .methods(requestMethods)
                        .build();
                handlers.put(info, handlerMethod);
            }
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException(ex);
        }
        when(mapping.getHandlerMethods()).thenReturn(handlers);
        return mapping;
    }

    private JsonNode buildOpenApiDocument(Map<String, Set<String>> methodsByPath) {
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode paths = root.putObject("paths");
        for (Map.Entry<String, Set<String>> entry : methodsByPath.entrySet()) {
            ObjectNode pathNode = paths.putObject(entry.getKey());
            for (String method : entry.getValue()) {
                pathNode.putObject(method.toLowerCase());
            }
        }
        return root;
    }

    private OpenApiDocumentService staticOpenApi(String group, JsonNode document) {
        return new OpenApiDocumentService() {
            @Override
            public String resolveGroupFromPath(String path) {
                return group;
            }

            @Override
            public JsonNode getDocumentForGroup(String groupName) {
                return document;
            }

            @Override
            public String getOrComputeSchemaHash(String schemaId, java.util.function.Supplier<JsonNode> payloadSupplier) {
                return "unused";
            }

            @Override
            public void clearCaches() {
            }
        };
    }

    static class VisibleController {
        void getById() {}

        @Hidden
        void hiddenDelete() {}
    }

    @Hidden
    static class HiddenController {
        void hiddenCreate() {}
    }

    static class BaseHiddenMethodController {
        public void getById() {}

        @Hidden
        public void inheritedHiddenDelete() {}
    }

    static class SubVisibleController extends BaseHiddenMethodController {
        @Override
        public void inheritedHiddenDelete() {}

        @Operation(hidden = true)
        void operationHiddenPatch() {}
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Hidden
    @interface MetaHidden {}

    interface HiddenMethodApi {
        @Hidden
        void deleteViaInterface();
    }

    static class InterfaceHiddenImpl implements HiddenMethodApi {
        @Override
        public void deleteViaInterface() {}
    }

    @Hidden
    interface HiddenTypeApi {
        void createViaHiddenInterface();
    }

    static class HiddenInterfaceImpl implements HiddenTypeApi {
        @Override
        public void createViaHiddenInterface() {}
    }

    static class MetaHiddenController {
        @MetaHidden
        void metaHiddenPatch() {}
    }

    static abstract class GenericBaseController<T> {
        public abstract void updateEntity(T payload);
    }

    static class GenericSubController extends GenericBaseController<String> {
        @Override
        @Operation(hidden = true)
        public void updateEntity(String payload) {}
    }
}

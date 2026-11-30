package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.oas.annotations.Operation;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.praxisplatform.uischema.action.ActionCollectionAtomicity;
import org.praxisplatform.uischema.annotation.BulkOperation;

class BulkResourceOperationBindingsTest {

    private static OpenApiDocumentService documentService() {
        var documents = mock(OpenApiDocumentService.class);
        when(documents.withSchemaCacheReadLock(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(call -> ((java.util.function.Supplier<?>) call.getArgument(0)).get());
        return documents;
    }

    @Test
    void multiGroupIdentityIsValidatedInsideOneCoherentDocumentFence() {
        try (var context = context(CompleteBulkController.class)) {
            var documents = documentService();
            var held = new java.util.concurrent.atomic.AtomicBoolean();
            var fences = new java.util.concurrent.atomic.AtomicInteger();
            org.mockito.Mockito.doAnswer(call -> {
                assertTrue(held.compareAndSet(false, true));
                fences.incrementAndGet();
                try { return ((java.util.function.Supplier<?>) call.getArgument(0)).get(); }
                finally { held.set(false); }
            }).when(documents).withSchemaCacheReadLock(org.mockito.ArgumentMatchers.any());
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict(anyString())).thenAnswer(call -> {
                assertTrue(held.get(), "All groups must belong to the same protected publication");
                return openApiDocument("items.bulk.proposal", false);
            });
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc,
                    BulkResourceOperationBindings.from(mvc), List.of("inventory", "other"));
            assertEquals("items.bulk.proposal", resolver.requireResourceOperation(
                    "inventory.items", "items.bulk.proposal", "GET").operationId());
            assertEquals(1, fences.get());
            assertFalse(held.get());
        }
    }

    @Test
    void publicationInvalidatedAtTheFinalFenceCannotReturnAValidatedIdentity() {
        try (var context = context(CompleteBulkController.class)) {
            var documents = documentService();
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict(anyString()))
                    .thenReturn(openApiDocument("items.bulk.proposal", false));
            org.mockito.Mockito.doAnswer(call -> {
                ((java.util.function.Supplier<?>) call.getArgument(0)).get();
                throw new IllegalStateException("publication changed after the last group read");
            }).when(documents).withSchemaCacheReadLock(org.mockito.ArgumentMatchers.any());
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc,
                    BulkResourceOperationBindings.from(mvc), List.of("inventory", "other"));
            var failure = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET"));
            assertEquals("publication changed after the last group read", failure.getMessage());
        }
    }

    @Test
    void fourUpdateBindingsShareOnlyTheFiveBodylessLifecycleHandlers() {
        try (var context = BulkCrudStructuralCompilerTest.context(BulkCrudStructuralCompilerTest.AtomicCrudController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            assertTrue(bindings.diagnostics().isEmpty(), bindings.diagnostics().toString());
            assertEquals(4, bindings.bulkOperations().size());
            assertEquals(java.util.Set.of("crud.uniform", "crud.items", "crud.uniform-atomic", "crud.items-atomic"),
                    bindings.bulkOperations().stream().map(BulkOperationBinding::confirmationOperationId)
                            .collect(java.util.stream.Collectors.toSet()));
            assertEquals(2, bindings.bulkOperations().stream()
                    .filter(binding -> binding.atomicity() == ActionCollectionAtomicity.ATOMIC).count());
            for (String role : List.of("crud.proposal", "crud.proposal-results", "crud.execution", "crud.results", "crud.cancel")) {
                assertTrue(bindings.requiresBodylessLifecycle(role));
                assertTrue(bindings.handlerFor(role).isPresent());
            }
            for (var binding : bindings.bulkOperations()) {
                assertFalse(bindings.requiresBodylessLifecycle(binding.confirmationOperationId()));
                assertTrue(bindings.handlerFor(binding.evaluationOperationId()).isPresent());
                assertTrue(bindings.handlerFor(binding.confirmationOperationId()).isPresent());
            }
        }
    }

    @Test
    void sameBindingDrivesStrictResolverAndOpenApiOperationIdentity() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            RequestMappingHandlerMapping mvc = context.getBean(RequestMappingHandlerMapping.class);
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(mvc);
            assertTrue(bindings.diagnostics().isEmpty(), bindings.diagnostics().toString());

            OpenApiDocumentService documents = documentService();
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict("inventory")).thenReturn(openApiDocument("items.bulk.proposal", false));
            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc, bindings);
            var proposal = resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET");
            assertEquals("/api/items/bulk/proposals/{proposalId}", proposal.path());

            HandlerMethod proposalHandler = mvc.getHandlerMethods().entrySet().stream()
                    .filter(entry -> entry.getValue().getMethod().getName().equals("readProposal"))
                    .map(java.util.Map.Entry::getValue).findFirst().orElseThrow();
            io.swagger.v3.oas.models.Operation openApi = new io.swagger.v3.oas.models.Operation()
                    .operationId("readProposal");
            new BulkResourceOperationIdCustomizer(bindings).customize(openApi, proposalHandler);

            assertEquals("items.bulk.proposal", openApi.getOperationId());
            assertEquals("items.bulk.cancel", bindings.operationIdFor(handler(mvc, "cancelExecution")).orElseThrow());
            var confirmation = handler(mvc, "confirmBulkAction");
            var bulk = bindings.bulkOperationFor(confirmation).orElseThrow();
            assertEquals("inventory.items", bulk.resourceKey());
            assertEquals("items.bulk-approve", bulk.confirmationOperationId());
            assertEquals("items.bulk-approve.evaluation", bulk.evaluationOperationId());
            assertEquals(BulkMode.DOMAIN_COMMAND, bulk.mode());
            assertEquals(ActionCollectionAtomicity.PER_ITEM, bulk.atomicity());
            assertEquals("items.bulk-approve.evaluation", bindings.operationIdFor(bulk.evaluationHandler()).orElseThrow());
            assertEquals(bulk.evaluationHandler(), bindings.handlerFor("items.bulk-approve.evaluation").orElseThrow());
            var confirmationOperation = new io.swagger.v3.oas.models.Operation().operationId("rewritten.confirmation");
            var evaluationOperation = new io.swagger.v3.oas.models.Operation().operationId("rewritten.evaluation");
            var customizer = new BulkResourceOperationIdCustomizer(bindings);
            customizer.customize(confirmationOperation, bulk.confirmationHandler());
            customizer.customize(evaluationOperation, bulk.evaluationHandler());
            assertEquals("items.bulk-approve", confirmationOperation.getOperationId());
            assertEquals("items.bulk-approve.evaluation", evaluationOperation.getOperationId());
            assertTrue(bindings.requiresBodylessLifecycle("items.bulk.proposal"));
            assertFalse(bindings.requiresBodylessLifecycle("items.bulk-approve"));

            OpenApiDocumentService actionDocuments = documentService();
            when(actionDocuments.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(actionDocuments.getDocumentForGroupStrict("inventory")).thenReturn(openApiDocumentWithBulkAction());
            var actionResolver = new OpenApiCanonicalOperationResolver(actionDocuments, mvc, bindings);
            assertEquals("/api/items/actions/bulk-approve",
                    actionResolver.requireResourceOperation("inventory.items", "items.bulk-approve", "POST").path());
        }
    }

    @Test
    void missingEvaluationHandlerKeepsWholeOptInResourceUnavailable() {
        try (AnnotationConfigWebApplicationContext context = context(MissingEvaluationController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("exactly one handler")));
            assertTrue(bindings.declares("missing.bulk-approve"));
            assertTrue(bindings.handlerFor("missing.bulk-approve").isEmpty());
            assertTrue(bindings.handlerFor("missing.bulk.proposal").isEmpty());
        }
    }

    @Test
    void workflowActionAtomicityMustMatchBulkContract() {
        try (AnnotationConfigWebApplicationContext context = context(AtomicityMismatchController.class)) {
            var bindings = BulkResourceOperationBindings.from(context.getBean(RequestMappingHandlerMapping.class));

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("atomicity must match")));
            assertTrue(bindings.bulkOperationFor(handler(
                    context.getBean(RequestMappingHandlerMapping.class), "confirmBulkAction")).isEmpty());
            assertTrue(bindings.handlerFor("mismatch.bulk.proposal").isEmpty());
        }
    }

    @Test
    void orphanBulkOperationReservesBothIdentitiesAndReportsTheMissingResourceDeclaration() {
        try (AnnotationConfigWebApplicationContext context = context(OrphanBulkOperationController.class)) {
            var bindings = BulkResourceOperationBindings.from(context.getBean(RequestMappingHandlerMapping.class));

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains(
                    "@BulkOperation requires @BulkResourceOperations")));
            assertTrue(bindings.declares("orphan.confirm"));
            assertTrue(bindings.declares("orphan.evaluate"));
            assertTrue(bindings.handlerFor("orphan.confirm").isEmpty());
            assertTrue(bindings.handlerFor("orphan.evaluate").isEmpty());
        }
    }

    @Test
    void nonCanonicalResourceAndActionIdentitiesAreDiagnosticInsteadOfBootstrapFailures() {
        try (AnnotationConfigWebApplicationContext context = context(NonCanonicalBulkOperationController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains(
                    "resourceKey must be canonical nonblank text")));
            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains(
                    "confirmation handler requires a canonical explicit")));
            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains(
                    "evaluationOperationId must be canonical nonblank text")));
            assertTrue(bindings.bulkOperationFor(handler(mvc, "confirm")).isEmpty());
            assertTrue(bindings.handlerFor(" confirmation ").isEmpty());
            assertTrue(bindings.handlerFor("evaluation ").isEmpty());
        }
    }

    @Test
    void incompleteOptInIsRecordedAndExcludedWithoutFailingTheMvcApplication() {
        try (AnnotationConfigWebApplicationContext context = context(IncompleteBulkController.class)) {
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(
                    context.getBean(RequestMappingHandlerMapping.class));

            assertFalse(bindings.diagnostics().isEmpty());
            assertTrue(bindings.handlerFor("items.bulk.cancel").isEmpty());
            assertTrue(bindings.operationIdFor(handler(context.getBean(RequestMappingHandlerMapping.class), "readProposal"))
                    .isEmpty());

            OpenApiDocumentService documents = documentService();
            CanonicalOperationResolver resolver = new OpenApiCanonicalOperationResolver(documents,
                    context.getBean(RequestMappingHandlerMapping.class), bindings);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET"));
        }
    }

    @Test
    void duplicateGlobalIdWithAnotherMvcOperationExcludesTheBulkResource() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class, CollisionController.class)) {
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(
                    context.getBean(RequestMappingHandlerMapping.class));

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("collides")));
            assertTrue(bindings.handlerFor("items.bulk.proposal").isEmpty());
            assertTrue(bindings.handlerFor("items.bulk.proposal-results").isEmpty());
        }
    }

    @Test
    void indexedResolutionReadsHandlerMethodsOnceAndDetectsCollisionsAcrossManyRoutes() throws Exception {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            RequestMappingHandlerMapping realMvc = context.getBean(RequestMappingHandlerMapping.class);
            java.util.Map<org.springframework.web.servlet.mvc.method.RequestMappingInfo, HandlerMethod> mappings =
                    new java.util.LinkedHashMap<>(realMvc.getHandlerMethods());
            CollisionController syntheticController = new CollisionController();
            java.lang.reflect.Method noopMethod = UnrelatedLargeSurfaceController.class.getDeclaredMethod("ping");
            UnrelatedLargeSurfaceController unrelatedController = new UnrelatedLargeSurfaceController();
            HandlerMethod unrelatedHandler = new HandlerMethod(unrelatedController, noopMethod);
            for (int i = 0; i < 600; i++) {
                mappings.put(
                        org.springframework.web.servlet.mvc.method.RequestMappingInfo
                                .paths("/api/synthetic/" + i)
                                .methods(org.springframework.web.bind.annotation.RequestMethod.GET)
                                .build(),
                        unrelatedHandler);
            }

            RequestMappingHandlerMapping spyMvc = mock(RequestMappingHandlerMapping.class);
            when(spyMvc.getHandlerMethods()).thenReturn(mappings);

            BulkResourceOperationBindings validBindings = BulkResourceOperationBindings.from(spyMvc);
            org.mockito.Mockito.verify(spyMvc, org.mockito.Mockito.times(1)).getHandlerMethods();
            assertTrue(validBindings.diagnostics().isEmpty(), validBindings.diagnostics().toString());
            assertEquals("items.bulk-approve",
                    validBindings.bulkOperationFor(handler(realMvc, "confirmBulkAction"))
                            .orElseThrow().confirmationOperationId());

            // Inject a route sharing the POST action path without being the same handler
            java.util.Map<org.springframework.web.servlet.mvc.method.RequestMappingInfo, HandlerMethod> sharedPathMappings =
                    new java.util.LinkedHashMap<>(mappings);
            sharedPathMappings.put(
                    org.springframework.web.servlet.mvc.method.RequestMappingInfo
                            .paths("/api/items/actions/bulk-approve")
                            .methods(org.springframework.web.bind.annotation.RequestMethod.POST)
                            .build(),
                    new HandlerMethod(syntheticController, CollisionController.class.getDeclaredMethod("collision")));
            RequestMappingHandlerMapping sharedPathMvc = mock(RequestMappingHandlerMapping.class);
            when(sharedPathMvc.getHandlerMethods()).thenReturn(sharedPathMappings);

            BulkResourceOperationBindings conflictBindings = BulkResourceOperationBindings.from(sharedPathMvc);
            org.mockito.Mockito.verify(sharedPathMvc, org.mockito.Mockito.times(1)).getHandlerMethods();
            assertTrue(conflictBindings.diagnostics().stream()
                    .anyMatch(msg -> msg.contains("unconditional canonical POST path")));
            assertTrue(conflictBindings.handlerFor("items.bulk.proposal").isEmpty());
        }
    }

    static class UnrelatedLargeSurfaceController {
        public void ping() { }
    }

    @Test
    void duplicateResourceKeyExcludesEveryBulkDeclarationForThatResource() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class,
                DuplicateResourceKeyController.class)) {
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(
                    context.getBean(RequestMappingHandlerMapping.class));

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("exactly one bulk operation declaration")));
            assertTrue(bindings.handlerFor("items.bulk.proposal").isEmpty());
            assertTrue(bindings.handlerFor("items.alternate.bulk.proposal").isEmpty());
        }
    }

    @Test
    void sharedLifecycleRejectsConsumesAndHttpEntityRequestBodies() {
        try (AnnotationConfigWebApplicationContext context = context(BodyLifecycleController.class,
                MediaConstrainedLifecycleController.class)) {
            var bindings = BulkResourceOperationBindings.from(context.getBean(RequestMappingHandlerMapping.class));

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("HTTP entity parameters")));
            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("consumes constraints")));
            assertTrue(bindings.handlerFor("body.bulk.cancel").isEmpty());
            assertTrue(bindings.handlerFor("media.bulk.cancel").isEmpty());
        }
    }

    @Test
    void strictBulkBindingRejectsTheFinalServedDocumentWhenAnotherCustomizerChangedItsIdentity() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            OpenApiDocumentService documents = documentService();
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict("inventory")).thenReturn(openApiDocument("rewritten.by.host", false));

            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc, bindings);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET"));
        }
    }

    @Test
    void strictBulkBindingRejectsDuplicateIdentityInTheFinalServedDocument() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            OpenApiDocumentService documents = documentService();
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict("inventory")).thenReturn(openApiDocument("items.bulk.proposal", true));

            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc, bindings);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET"));
        }
    }

    @Test
    void strictBulkBindingRejectsCustomizerCollisionInAnotherPublishedGroup() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            OpenApiDocumentService documents = documentService();
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict("inventory")).thenReturn(openApiDocument("items.bulk.proposal", false));
            when(documents.getDocumentForGroupStrict("other")).thenReturn(openApiDocument("items.bulk.proposal", true));

            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc, bindings, List.of("inventory", "other"));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET"));
        }
    }

    @Test
    void strictBulkBindingTreatsRenamedTemplateVariablesForTheSameRouteAsOneIdentity() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            OpenApiDocumentService documents = documentService();
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict("inventory"))
                    .thenReturn(openApiDocument("items.bulk.proposal", false));
            when(documents.getDocumentForGroupStrict("other"))
                    .thenReturn(openApiDocumentAtPath("/api/items/bulk/proposals/{id}",
                            "items.bulk.proposal"));
            when(documents.resolveDocumentPath(org.mockito.ArgumentMatchers.any(
                    com.fasterxml.jackson.databind.JsonNode.class),
                    eq("/api/items/bulk/proposals/{proposalId}"), eq("GET")))
                    .thenReturn("/api/items/bulk/proposals/{id}");

            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc, bindings,
                    List.of("inventory", "other"));

            assertEquals("items.bulk.proposal",
                    resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET").operationId());
        }
    }

    @Test
    void strictBulkBindingObservesOpenApiGroupsRegisteredAfterResolverConstruction() {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            OpenApiDocumentService documents = documentService();
            when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
            when(documents.getDocumentForGroupStrict("inventory"))
                    .thenReturn(openApiDocument("items.bulk.proposal", false));
            when(documents.getDocumentForGroupStrict("late-group"))
                    .thenReturn(openApiDocument("items.bulk.proposal", true));

            List<String> publishedGroups = new java.util.ArrayList<>(List.of("inventory"));
            var resolver = new OpenApiCanonicalOperationResolver(documents, mvc, bindings, () -> publishedGroups);
            publishedGroups.add("late-group");

            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET"));
        }
    }

    @Test
    void strictBulkBindingChecksCallbacksAndWebhooksForIdentityCollisions() throws Exception {
        try (AnnotationConfigWebApplicationContext context = context(CompleteBulkController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            for (boolean webhook : List.of(false, true)) {
                OpenApiDocumentService documents = documentService();
                when(documents.resolveGroupFromPath(anyString())).thenReturn("inventory");
                when(documents.getDocumentForGroupStrict("inventory")).thenReturn(openApiDocumentWithNonPathCollision(webhook));
                var resolver = new OpenApiCanonicalOperationResolver(documents, mvc, bindings);
                org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                        () -> resolver.requireResourceOperation("inventory.items", "items.bulk.proposal", "GET"));
            }
        }
    }

    private com.fasterxml.jackson.databind.JsonNode openApiDocumentWithNonPathCollision(boolean webhook) throws Exception {
        ObjectNode document = (ObjectNode) openApiDocument("items.bulk.proposal", false);
        ObjectNode operation = (ObjectNode) document.path("paths").path("/api/items/bulk/proposals/{proposalId}").path("get");
        if (webhook) {
            ((ObjectNode) document).putObject("webhooks").putObject("inventory-event").putObject("post")
                    .put("operationId", "items.bulk.proposal");
        } else {
            operation.putObject("callbacks").putObject("itemChanged")
                    .putObject("{$request.body#/callbackUrl}").putObject("post")
                    .put("operationId", "items.bulk.proposal");
        }
        return document;
    }

    private com.fasterxml.jackson.databind.JsonNode openApiDocument(String proposalId, boolean duplicate) {
        try {
            String duplicatePath = duplicate
                    ? ",\"/unrelated\":{\"get\":{\"operationId\":\"items.bulk.proposal\"}}" : "";
            return new ObjectMapper().readTree("{\"paths\":{\"/api/items/bulk/proposals/{proposalId}\":{\"get\":{\"operationId\":\""
                    + proposalId + "\"}}" + duplicatePath + "}}");
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private com.fasterxml.jackson.databind.JsonNode openApiDocumentAtPath(String path, String operationId) {
        ObjectNode document = new ObjectMapper().createObjectNode();
        document.putObject("paths").putObject(path).putObject("get").put("operationId", operationId);
        return document;
    }

    private com.fasterxml.jackson.databind.JsonNode openApiDocumentWithBulkAction() {
        ObjectNode document = new ObjectMapper().createObjectNode();
        var paths = document.putObject("paths");
        paths.putObject("/api/items/actions/bulk-approve").putObject("post").put("operationId", "items.bulk-approve");
        paths.putObject("/api/items/actions/bulk-approve/evaluation").putObject("post")
                .put("operationId", "items.bulk-approve.evaluation");
        return document;
    }

    @Test
    void wrongHttpMethodOrConflictingExplicitOperationIdExcludesTheWholeDeclaration() {
        try (AnnotationConfigWebApplicationContext context = context(ConflictingBulkController.class)) {
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(
                    context.getBean(RequestMappingHandlerMapping.class));

            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("requires one canonical path")));
            assertTrue(bindings.diagnostics().stream().anyMatch(message -> message.contains("conflicts with the declared identity")),
                    bindings.diagnostics().toString());
            assertTrue(bindings.handlerFor("items.bulk.proposal").isEmpty());
        }
    }

    @Test
    void unitUpdateSourceIsSharedByModesAndNeverBodyless() {
        try (var context = context(BulkCrudStructuralCompilerTest.CrudController.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            assertTrue(bindings.diagnostics().isEmpty(), bindings.diagnostics().toString());
            assertEquals(2, bindings.bulkOperations().size());
            var source = bindings.handlerFor("crud.update").orElseThrow();
            assertFalse(bindings.requiresBodylessLifecycle("crud.update"));
            for (var operation : bindings.bulkOperations()) {
                assertEquals(source, operation.updateSourceHandler().orElseThrow());
                assertEquals(java.util.Set.of("identity", "revision"), operation.protectedUpdateFields());
            }
            var documentOperation = new io.swagger.v3.oas.models.Operation().operationId("implicitUpdate");
            new BulkResourceOperationIdCustomizer(bindings).customize(documentOperation, source);
            assertEquals("crud.update", documentOperation.getOperationId());
        }
    }

    @Test
    void commandOnlyResourceCannotOptIntoAnUnusedUpdateSource() {
        try (var context = context(UnusedUpdateSource.class)) {
            var mvc = context.getBean(RequestMappingHandlerMapping.class);
            var bindings = BulkResourceOperationBindings.from(mvc);
            assertTrue(bindings.diagnostics().stream().anyMatch(message ->
                    message.contains("requires at least one declared bulk update mode")));
            assertTrue(bindings.bulkOperations().isEmpty());
            var source = handler(mvc, "ordinaryUpdate");
            assertTrue(bindings.operationIdFor(source).isEmpty());
            var operation = new io.swagger.v3.oas.models.Operation().operationId("ordinaryUpdate");
            new BulkResourceOperationIdCustomizer(bindings).customize(operation, source);
            assertEquals("ordinaryUpdate", operation.getOperationId());
        }
    }

    @BulkResourceOperations(proposalOperationId = "items.bulk.proposal", proposalResultsOperationId = "items.bulk.proposal-results",
            executionOperationId = "items.bulk.execution", executionResultsOperationId = "items.bulk.execution-results",
            cancelOperationId = "items.bulk.cancel", updateSourceOperationId = "items.update", protectedUpdateFields = {"identity"})
    static class UnusedUpdateSource extends CompleteBulkController {
        @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
        @org.springframework.web.bind.annotation.PutMapping("/{id}")
        public String ordinaryUpdate(@org.springframework.web.bind.annotation.RequestBody String body) { return body; }
    }

    @Test
    void incompleteOrAmbiguousUpdateSourceRejectsTheWholeResource() {
        for (var controller : List.of(MissingUpdateSource.class, HiddenUpdateSource.class,
                ConflictingUpdateSource.class, DuplicateUpdateSource.class, WrongVerbUpdateSource.class)) {
            try (var context = context(controller)) {
                var bindings = BulkResourceOperationBindings.from(context.getBean(RequestMappingHandlerMapping.class));
                assertFalse(bindings.diagnostics().isEmpty(), controller.getName());
                assertTrue(bindings.bulkOperations().isEmpty(), controller.getName());
                assertTrue(bindings.handlerFor("crud.uniform").isEmpty());
            }
        }
        try (var context = context(BulkCrudStructuralCompilerTest.CrudController.class, ForeignUpdateCollision.class)) {
            var bindings = BulkResourceOperationBindings.from(context.getBean(RequestMappingHandlerMapping.class));
            assertFalse(bindings.diagnostics().isEmpty());
            assertTrue(bindings.handlerFor("crud.update").isEmpty());
        }
    }

    @BulkResourceOperations(proposalOperationId = "crud.proposal", proposalResultsOperationId = "crud.proposal-results",
            executionOperationId = "crud.execution", executionResultsOperationId = "crud.results", cancelOperationId = "crud.cancel")
    static class MissingUpdateSource extends BulkCrudStructuralCompilerTest.CrudController { }
    static class HiddenUpdateSource extends BulkCrudStructuralCompilerTest.CrudController {
        @Override @io.swagger.v3.oas.annotations.Hidden
        public BulkCrudStructuralCompilerTest.Update update(@org.springframework.web.bind.annotation.RequestBody BulkCrudStructuralCompilerTest.Update body) { return body; }
    }
    static class ConflictingUpdateSource extends BulkCrudStructuralCompilerTest.CrudController {
        @Override @Operation(operationId = "different.update")
        public BulkCrudStructuralCompilerTest.Update update(@org.springframework.web.bind.annotation.RequestBody BulkCrudStructuralCompilerTest.Update body) { return body; }
    }
    static class DuplicateUpdateSource extends BulkCrudStructuralCompilerTest.CrudController {
        @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
        @org.springframework.web.bind.annotation.PutMapping("/other")
        public BulkCrudStructuralCompilerTest.Update other(@org.springframework.web.bind.annotation.RequestBody BulkCrudStructuralCompilerTest.Update body) { return body; }
    }
    static class WrongVerbUpdateSource extends BulkCrudStructuralCompilerTest.CrudController {
        @Override @org.springframework.web.bind.annotation.PatchMapping("/{id}")
        public BulkCrudStructuralCompilerTest.Update update(@org.springframework.web.bind.annotation.RequestBody BulkCrudStructuralCompilerTest.Update body) { return body; }
    }
    @ApiResource(value = "/foreign-update", resourceKey = "foreign.update")
    static class ForeignUpdateCollision {
        @Operation(operationId = "crud.update") @org.springframework.web.bind.annotation.PutMapping("/{id}")
        public String update(@org.springframework.web.bind.annotation.RequestBody String value) { return value; }
    }

    private AnnotationConfigWebApplicationContext context(Class<?>... controllers) {
        AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(MvcConfiguration.class);
        context.register(controllers);
        context.refresh();
        return context;
    }

    private HandlerMethod handler(RequestMappingHandlerMapping mapping, String name) {
        return mapping.getHandlerMethods().values().stream()
                .filter(handler -> handler.getMethod().getName().equals(name)).findFirst().orElseThrow();
    }

    @Configuration
    @EnableWebMvc
    static class MvcConfiguration { }

    @ApiResource(value = "/api/items", resourceKey = "inventory.items")
    @BulkResourceOperations(
            proposalOperationId = "items.bulk.proposal",
            proposalResultsOperationId = "items.bulk.proposal-results",
            executionOperationId = "items.bulk.execution",
            executionResultsOperationId = "items.bulk.execution-results",
            cancelOperationId = "items.bulk.cancel")
    static class CompleteBulkController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/bulk/proposals/{proposalId}")
        @Operation(summary = "Read retained bulk proposal")
        public void readProposal() { }

        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/bulk/proposals/{proposalId}/results")
        public void readProposalResults() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/bulk/executions/{executionId}")
        public void readExecution() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/bulk/executions/{executionId}/results")
        public void readExecutionResults() { }

        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping("/bulk/executions/{executionId}/cancel")
        public void cancelExecution() { }

        @BulkOperation(mode = BulkMode.DOMAIN_COMMAND,
                evaluationOperationId = "items.bulk-approve.evaluation",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @org.praxisplatform.uischema.annotation.WorkflowAction(id = "bulk-approve", title = "Aprovar em lote",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @Operation(operationId = "items.bulk-approve")
        @PostMapping("/actions/bulk-approve")
        public void confirmBulkAction(@org.springframework.web.bind.annotation.RequestBody String request) { }

        @Operation(operationId = "items.bulk-approve.evaluation")
        @PostMapping("/actions/bulk-approve/evaluation")
        public void evaluateBulkAction(@org.springframework.web.bind.annotation.RequestBody String request) { }
    }

    @ApiResource(value = "/api/missing", resourceKey = "inventory.missing")
    @BulkResourceOperations(proposalOperationId = "missing.bulk.proposal",
            proposalResultsOperationId = "missing.bulk.proposal-results",
            executionOperationId = "missing.bulk.execution",
            executionResultsOperationId = "missing.bulk.execution-results",
            cancelOperationId = "missing.bulk.cancel")
    static class MissingEvaluationController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/missing/proposals/{proposalId}") public void proposal() { }
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/missing/proposals/{proposalId}/results") public void proposalResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/missing/executions/{executionId}") public void execution() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/missing/executions/{executionId}/results") public void executionResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping("/missing/executions/{executionId}/cancel") public void cancel() { }
        @BulkOperation(mode = BulkMode.DOMAIN_COMMAND, evaluationOperationId = "missing.bulk-approve.evaluation",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @org.praxisplatform.uischema.annotation.WorkflowAction(id = "bulk-approve", title = "Aprovar",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @Operation(operationId = "missing.bulk-approve")
        @PostMapping("/actions/approve")
        public void confirm(@org.springframework.web.bind.annotation.RequestBody String request) { }
    }

    @ApiResource(value = "/api/mismatch", resourceKey = "inventory.mismatch")
    @BulkResourceOperations(proposalOperationId = "mismatch.bulk.proposal",
            proposalResultsOperationId = "mismatch.bulk.proposal-results",
            executionOperationId = "mismatch.bulk.execution",
            executionResultsOperationId = "mismatch.bulk.execution-results",
            cancelOperationId = "mismatch.bulk.cancel")
    static class AtomicityMismatchController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/mismatch/proposals/{proposalId}") public void proposal() { }
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/mismatch/proposals/{proposalId}/results") public void proposalResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/mismatch/executions/{executionId}") public void execution() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/mismatch/executions/{executionId}/results") public void executionResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping("/mismatch/executions/{executionId}/cancel") public void cancel() { }
        @BulkOperation(mode = BulkMode.DOMAIN_COMMAND, evaluationOperationId = "mismatch.bulk-approve.evaluation",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @org.praxisplatform.uischema.annotation.WorkflowAction(id = "bulk-approve", title = "Aprovar",
                atomicity = ActionCollectionAtomicity.ATOMIC)
        @Operation(operationId = "mismatch.bulk-approve")
        @PostMapping("/actions/approve")
        public void confirmBulkAction(@org.springframework.web.bind.annotation.RequestBody String request) { }
        @Operation(operationId = "mismatch.bulk-approve.evaluation")
        @PostMapping("/actions/approve/evaluation")
        public void evaluate(@org.springframework.web.bind.annotation.RequestBody String request) { }
    }

    @ApiResource(value = "/api/orphan", resourceKey = "inventory.orphan")
    static class OrphanBulkOperationController {
        @BulkOperation(mode = BulkMode.DOMAIN_COMMAND, evaluationOperationId = "orphan.evaluate",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @org.praxisplatform.uischema.annotation.WorkflowAction(id = "approve", title = "Aprovar",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @Operation(operationId = "orphan.confirm")
        @PostMapping("/orphan/confirm")
        public void confirm(@org.springframework.web.bind.annotation.RequestBody String request) { }

        @Operation(operationId = "orphan.evaluate")
        @PostMapping("/orphan/evaluate")
        public void evaluate(@org.springframework.web.bind.annotation.RequestBody String request) { }
    }

    @ApiResource(value = "/api/non-canonical", resourceKey = " inventory.invalid ")
    @BulkResourceOperations(proposalOperationId = "invalid.proposal",
            proposalResultsOperationId = "invalid.proposal-results",
            executionOperationId = "invalid.execution",
            executionResultsOperationId = "invalid.execution-results",
            cancelOperationId = "invalid.cancel")
    static class NonCanonicalBulkOperationController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/invalid/proposals/{proposalId}") public void proposal() { }
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/invalid/proposals/{proposalId}/results") public void proposalResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/invalid/executions/{executionId}") public void execution() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/invalid/executions/{executionId}/results") public void executionResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping("/invalid/executions/{executionId}/cancel") public void cancel() { }
        @BulkOperation(mode = BulkMode.DOMAIN_COMMAND, evaluationOperationId = "evaluation ",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @org.praxisplatform.uischema.annotation.WorkflowAction(id = "approve", title = "Aprovar",
                atomicity = ActionCollectionAtomicity.PER_ITEM)
        @Operation(operationId = " confirmation ")
        @PostMapping("/invalid/confirm")
        public void confirm(@org.springframework.web.bind.annotation.RequestBody String request) { }
        @Operation(operationId = "evaluation ")
        @PostMapping("/invalid/evaluate")
        public void evaluate(@org.springframework.web.bind.annotation.RequestBody String request) { }
    }

    @ApiResource(value = "/api/collision", resourceKey = "inventory.collision")
    static class CollisionController {
        @GetMapping("/bulk")
        @Operation(operationId = "items.bulk.proposal")
        public void collision() { }
    }

    @ApiResource(value = "/api/items-alternate", resourceKey = "inventory.items")
    @BulkResourceOperations(
            proposalOperationId = "items.alternate.bulk.proposal",
            proposalResultsOperationId = "items.alternate.bulk.proposal-results",
            executionOperationId = "items.alternate.bulk.execution",
            executionResultsOperationId = "items.alternate.bulk.execution-results",
            cancelOperationId = "items.alternate.bulk.cancel")
    static class DuplicateResourceKeyController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/alternate/proposals/{proposalId}") public void proposal() { }
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/alternate/proposals/{proposalId}/results") public void proposalResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/alternate/executions/{executionId}") public void execution() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/alternate/executions/{executionId}/results") public void executionResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping("/alternate/executions/{executionId}/cancel") public void cancel() { }
    }

    @ApiResource(value = "/api/incomplete", resourceKey = "inventory.items")
    @BulkResourceOperations(
            proposalOperationId = "items.bulk.proposal",
            proposalResultsOperationId = "items.bulk.proposal-results",
            executionOperationId = "items.bulk.execution",
            executionResultsOperationId = "items.bulk.execution-results",
            cancelOperationId = "items.bulk.cancel")
    static class IncompleteBulkController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/bulk/proposals/{proposalId}")
        public void readProposal() { }

        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/bulk/proposals/{proposalId}/results")
        public void readProposalResults() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/bulk/executions/{executionId}")
        public void readExecution() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/bulk/executions/{executionId}/results")
        public void readExecutionResults() { }
    }

    @ApiResource(value = "/api/conflicting", resourceKey = "inventory.items")
    @BulkResourceOperations(
            proposalOperationId = "items.bulk.proposal",
            proposalResultsOperationId = "items.bulk.proposal-results",
            executionOperationId = "items.bulk.execution",
            executionResultsOperationId = "items.bulk.execution-results",
            cancelOperationId = "items.bulk.cancel")
    static class ConflictingBulkController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/bulk/proposals/{proposalId}")
        @Operation(operationId = "different.operation")
        public void readProposal() { }

        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/bulk/proposals/{proposalId}/results")
        public void readProposalResults() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/bulk/executions/{executionId}")
        public void readExecution() { }

        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/bulk/executions/{executionId}/results")
        public void readExecutionResults() { }

        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @GetMapping("/bulk/executions/{executionId}/cancel")
        public void cancelExecution(@org.springframework.web.bind.annotation.RequestBody String body) { }
    }

    @ApiResource(value = "/api/body", resourceKey = "inventory.body")
    @BulkResourceOperations(
            proposalOperationId = "body.bulk.proposal",
            proposalResultsOperationId = "body.bulk.proposal-results",
            executionOperationId = "body.bulk.execution",
            executionResultsOperationId = "body.bulk.execution-results",
            cancelOperationId = "body.bulk.cancel")
    static class BodyLifecycleController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/body/proposals/{proposalId}") public void proposal() { }
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/body/proposals/{proposalId}/results") public void proposalResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/body/executions/{executionId}") public void execution() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/body/executions/{executionId}/results") public void executionResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping("/body/executions/{executionId}/cancel")
        public void cancel(org.springframework.http.HttpEntity<String> body) { }
    }

    @ApiResource(value = "/api/media", resourceKey = "inventory.media")
    @BulkResourceOperations(
            proposalOperationId = "media.bulk.proposal",
            proposalResultsOperationId = "media.bulk.proposal-results",
            executionOperationId = "media.bulk.execution",
            executionResultsOperationId = "media.bulk.execution-results",
            cancelOperationId = "media.bulk.cancel")
    static class MediaConstrainedLifecycleController {
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        @GetMapping("/media/proposals/{proposalId}") public void proposal() { }
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        @GetMapping("/media/proposals/{proposalId}/results") public void proposalResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        @GetMapping("/media/executions/{executionId}") public void execution() { }
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        @GetMapping("/media/executions/{executionId}/results") public void executionResults() { }
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        @PostMapping(value = "/media/executions/{executionId}/cancel", consumes = "application/json")
        public void cancel() { }
    }
}

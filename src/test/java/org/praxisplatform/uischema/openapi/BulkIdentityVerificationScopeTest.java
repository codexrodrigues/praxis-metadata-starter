package org.praxisplatform.uischema.openapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.action.ActionCollectionAtomicity;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.BulkOperation;
import org.praxisplatform.uischema.bulk.BulkMode;
import org.praxisplatform.uischema.bulk.BulkResourceOperation;
import org.praxisplatform.uischema.bulk.BulkResourceOperationBindings;
import org.praxisplatform.uischema.bulk.BulkResourceOperations;
import org.praxisplatform.uischema.configuration.OpenApiUiSchemaAutoConfiguration;
import org.praxisplatform.uischema.controller.docs.OpenApiDocsSupport;
import org.slf4j.Logger;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BulkIdentityVerificationScopeTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    record UpdatePayload(String descricao) { }

    @RestController
    @ApiResource(value = "/api/ergon/rubricas", resourceKey = "administracao-pessoal.rubricas")
    @BulkResourceOperations(
            proposalOperationId = "ergon.rubricas.bulk.proposal",
            proposalResultsOperationId = "ergon.rubricas.bulk.proposal-results",
            executionOperationId = "ergon.rubricas.bulk.execution",
            executionResultsOperationId = "ergon.rubricas.bulk.results",
            cancelOperationId = "ergon.rubricas.bulk.cancel",
            updateSourceOperationId = "updateErgonRubricaFolha"
    )
    static class RubricasController {

        @PutMapping("/{id}")
        @Operation(operationId = "updateErgonRubricaFolha")
        @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
        public void update(@PathVariable Long id, @RequestBody UpdatePayload body) { }

        @GetMapping("/bulk/proposals/{proposalId}")
        @Operation(operationId = "ergon.rubricas.bulk.proposal")
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        public void proposal(@PathVariable String proposalId) { }

        @GetMapping("/bulk/proposals/{proposalId}/results")
        @Operation(operationId = "ergon.rubricas.bulk.proposal-results")
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        public void proposalResults(@PathVariable String proposalId) { }

        @GetMapping("/bulk/executions/{executionId}")
        @Operation(operationId = "ergon.rubricas.bulk.execution")
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        public void execution(@PathVariable String executionId) { }

        @GetMapping("/bulk/executions/{executionId}/results")
        @Operation(operationId = "ergon.rubricas.bulk.results")
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        public void executionResults(@PathVariable String executionId) { }

        @PostMapping("/bulk/executions/{executionId}/cancel")
        @Operation(operationId = "ergon.rubricas.bulk.cancel")
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        public void cancel(@PathVariable String executionId) { }

        @PostMapping("/bulk/uniform/evaluation")
        @Operation(operationId = "ergon.rubricas.bulk.uniform.eval")
        public void uniformEval(@RequestBody UpdatePayload body) { }

        @PostMapping("/bulk/uniform")
        @Operation(operationId = "ergon.rubricas.bulk.uniform")
        @BulkOperation(
                mode = BulkMode.UNIFORM_UPDATE,
                evaluationOperationId = "ergon.rubricas.bulk.uniform.eval",
                atomicity = ActionCollectionAtomicity.PER_ITEM
        )
        public void uniformConfirm(@RequestBody UpdatePayload body) { }
    }

    @Test
    void propertyParsingNormalizesValuesAndRejectsUnknownOptions() {
        assertThat(BulkIdentityVerificationScope.fromProperty(null))
                .isEqualTo(BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS);
        assertThat(BulkIdentityVerificationScope.fromProperty("  "))
                .isEqualTo(BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS);
        assertThat(BulkIdentityVerificationScope.fromProperty("all-published-groups"))
                .isEqualTo(BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS);
        assertThat(BulkIdentityVerificationScope.fromProperty("target-group"))
                .isEqualTo(BulkIdentityVerificationScope.TARGET_GROUP);
        assertThat(BulkIdentityVerificationScope.fromProperty("TARGET_GROUP"))
                .isEqualTo(BulkIdentityVerificationScope.TARGET_GROUP);
        assertThrows(IllegalArgumentException.class,
                () -> BulkIdentityVerificationScope.fromProperty("invalid-scope"));
    }

    @Test
    void targetGroupScopeSkipsUnrelatedGroupsWhenUnpublishedYetStillValidatesTargetGroup() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.registerBean(RubricasController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);
            assertThat(bindings.diagnostics()).isEmpty();

            var documents = mockOpenApiDocuments("updateErgonRubricaFolha", null);
            var resolver = new OpenApiCanonicalOperationResolver(
                    documents,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "governanca", "tempo", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            CanonicalRequestBodyBinding binding = resolver.requireResourceRequestBody(
                    "administracao-pessoal.rubricas",
                    "updateErgonRubricaFolha",
                    "PUT",
                    JSON.getTypeFactory());

            assertThat(binding.operation().group()).isEqualTo("api-ergon-rubricas");
            verify(documents).getDocumentForGroupStrict("api-ergon-rubricas");
            verify(documents, never()).getDocumentForGroupStrict("folha");
            verify(documents, never()).getDocumentForGroupStrict("governanca");
            verify(documents, never()).getDocumentForGroupStrict("tempo");

            var tamperedDocs = mockOpenApiDocuments("tamperedId", null);
            var tamperedResolver = new OpenApiCanonicalOperationResolver(
                    tamperedDocs,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);
            assertThrows(IllegalStateException.class, () -> tamperedResolver.requireResourceRequestBody(
                    "administracao-pessoal.rubricas",
                    "updateErgonRubricaFolha",
                    "PUT",
                    JSON.getTypeFactory()));
        }
    }

    @Test
    void targetGroupScopeStillVerifiesAllGroupsWhenGovernedPublicationIsActive() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.registerBean(RubricasController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var documents = mockOpenApiDocuments("updateErgonRubricaFolha", new Object());
            var resolver = new OpenApiCanonicalOperationResolver(
                    documents,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "governanca", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            resolver.requireResourceRequestBody(
                    "administracao-pessoal.rubricas",
                    "updateErgonRubricaFolha",
                    "PUT",
                    JSON.getTypeFactory());

            verify(documents).getDocumentForGroupStrict("api-ergon-rubricas");
            verify(documents).getDocumentForGroupStrict("folha");
            verify(documents).getDocumentForGroupStrict("governanca");
        }
    }

    @Test
    void allPublishedGroupsDefaultContinuesVerifyingAllGroups() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.registerBean(RubricasController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var documents = mockOpenApiDocuments("updateErgonRubricaFolha", null);
            var resolver = new OpenApiCanonicalOperationResolver(
                    documents,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS);

            resolver.requireResourceRequestBody(
                    "administracao-pessoal.rubricas",
                    "updateErgonRubricaFolha",
                    "PUT",
                    JSON.getTypeFactory());

            verify(documents).getDocumentForGroupStrict("api-ergon-rubricas");
            verify(documents).getDocumentForGroupStrict("folha");
        }
    }

    @Test
    void targetGroupScopeStillVerifiesAllGroupsWhenBulkScopedLifecycleIsSuspended() throws Exception {
        try (var context = new GenericWebApplicationContext();
             var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(10))) {
            context.registerBean(RubricasController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var recordingSource = new RecordingGroupSource("updateErgonRubricaFolha");
            var service = new CachedOpenApiDocumentService(
                    client, JSON, recordingSource, true, Duration.ofSeconds(10), BulkOpenApiGuardMode.BULK_SCOPED);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");
            // Install publication guard with no publishedSnapshot (suspended/uncomposed state).
            service.installBulkLifecyclePublicationGuard((gen, digest) -> {
                throw new IllegalStateException("Suspended governed publication");
            });

            assertThat(service.localPublishedBulkOpenApiPublicationToken()).isNull();
            assertThat(service.isGovernedBulkOpenApiLifecycleInstalled()).isTrue();

            var resolver = new OpenApiCanonicalOperationResolver(
                    service,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "governanca", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            resolver.requireResourceRequestBody(
                    "administracao-pessoal.rubricas",
                    "updateErgonRubricaFolha",
                    "PUT",
                    JSON.getTypeFactory());

            assertThat(recordingSource.strictFetchedGroups)
                    .containsExactlyInAnyOrder("api-ergon-rubricas", "folha", "governanca");
        }
    }

    @Test
    void targetGroupScopeStillVerifiesAllGroupsInsideFreshBulkLifecycleDocuments() throws Exception {
        try (var context = new GenericWebApplicationContext();
             var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(10))) {
            context.registerBean(RubricasController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var recordingSource = new RecordingGroupSource("updateErgonRubricaFolha");
            var service = new CachedOpenApiDocumentService(
                    client, JSON, recordingSource, true, Duration.ofSeconds(10), BulkOpenApiGuardMode.GLOBAL_STRICT);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

            var resolver = new OpenApiCanonicalOperationResolver(
                    service,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            service.withFreshBulkLifecycleDocuments(Set.of("api-ergon-rubricas", "folha"), () -> {
                assertThat(service.isGovernedBulkOpenApiLifecycleInstalled()).isTrue();
                CanonicalRequestBodyBinding binding = resolver.requireResourceRequestBody(
                        "administracao-pessoal.rubricas",
                        "updateErgonRubricaFolha",
                        "PUT",
                        JSON.getTypeFactory());
                assertThat(binding.operation().group()).isEqualTo("api-ergon-rubricas");
                return null;
            });

            // Inside fresh lifecycle snapshot, both groups must be inspected (no cross-group omission).
            // Verify collision rejection inside fresh snapshot when an unrelated group duplicates the ID.
            var collidingSource = new RecordingGroupSource("updateErgonRubricaFolha", "updateErgonRubricaFolha");
            var collidingService = new CachedOpenApiDocumentService(
                    client, JSON, collidingSource, true, Duration.ofSeconds(10), BulkOpenApiGuardMode.GLOBAL_STRICT);
            ReflectionTestUtils.setField(collidingService, "openApiBasePath", "/v3/api-docs");
            var collidingResolver = new OpenApiCanonicalOperationResolver(
                    collidingService,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            assertThrows(IllegalStateException.class, () -> collidingService.withFreshBulkLifecycleDocuments(
                    Set.of("api-ergon-rubricas", "folha"),
                    () -> collidingResolver.requireResourceRequestBody(
                            "administracao-pessoal.rubricas",
                            "updateErgonRubricaFolha",
                            "PUT",
                            JSON.getTypeFactory())));
        }
    }

    @Test
    void requireResourceOperationsRespectsScopeWhenUnpublishedYetVerifiesAllGroupsWhenLifecycleInstalled() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.registerBean(RubricasController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var targetOp = new CanonicalOperationRef(
                    "api-ergon-rubricas", "updateErgonRubricaFolha", "/api/ergon/rubricas/{id}", "PUT");

            var unpublishedDocs = mockOpenApiDocuments("updateErgonRubricaFolha", null);
            var unpublishedSnapshot = CanonicalOpenApiGroupSnapshot.capture(unpublishedDocs, "api-ergon-rubricas");
            var unpublishedResolver = new OpenApiCanonicalOperationResolver(
                    unpublishedDocs,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "governanca", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            assertThat(unpublishedResolver.requireResourceOperations(
                    "administracao-pessoal.rubricas", List.of(targetOp), unpublishedSnapshot))
                    .containsExactly(targetOp);
            verify(unpublishedDocs, never()).getDocumentForGroupStrict("folha");
            verify(unpublishedDocs, never()).getDocumentForGroupStrict("governanca");

            var governedDocs = mockOpenApiDocuments("updateErgonRubricaFolha", null);
            when(governedDocs.isGovernedBulkOpenApiLifecycleInstalled()).thenReturn(true);
            var governedSnapshot = CanonicalOpenApiGroupSnapshot.capture(governedDocs, "api-ergon-rubricas");
            var governedResolver = new OpenApiCanonicalOperationResolver(
                    governedDocs,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "governanca", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            assertThat(governedResolver.requireResourceOperations(
                    "administracao-pessoal.rubricas", List.of(targetOp), governedSnapshot))
                    .containsExactly(targetOp);
            verify(governedDocs).getDocumentForGroupStrict("folha");
            verify(governedDocs).getDocumentForGroupStrict("governanca");
        }
    }

    @Test
    void autoConfigurationBindsBulkIdentityVerificationScopeAndRejectsInvalidValues() {
        var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(10));
        var openApiSupport = new OpenApiDocsSupport();
        var runner = new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class))
                .withBean(RestTemplate.class, () -> client)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(OpenApiDocsSupport.class, () -> openApiSupport);

        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var resolver = context.getBean(OpenApiCanonicalOperationResolver.class);
            assertThat(ReflectionTestUtils.getField(resolver, "bulkIdentityVerificationScope"))
                    .isEqualTo(BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS);
        });

        runner.withPropertyValues("praxis.openapi.bulk-identity-verification-scope=target-group")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var resolver = context.getBean(OpenApiCanonicalOperationResolver.class);
                    assertThat(ReflectionTestUtils.getField(resolver, "bulkIdentityVerificationScope"))
                            .isEqualTo(BulkIdentityVerificationScope.TARGET_GROUP);
                });

        runner.withPropertyValues("praxis.openapi.bulk-identity-verification-scope=invalid-scope")
                .run(context -> assertThat(context).hasFailed());

        runner.withPropertyValues(
                        "praxis.bulk.lifecycle.openapi-guard-mode=BULK_SCOPED",
                        "praxis.openapi.bulk-identity-verification-scope=TARGET_GROUP")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(OpenApiDocumentService.class);
                    assertThat(context).hasSingleBean(CanonicalOperationResolver.class);
                    var docService = context.getBean(OpenApiDocumentService.class);
                    var resolver = context.getBean(OpenApiCanonicalOperationResolver.class);
                    assertThat(ReflectionTestUtils.getField(docService, "bulkOpenApiGuardMode"))
                            .isEqualTo(BulkOpenApiGuardMode.BULK_SCOPED);
                    assertThat(ReflectionTestUtils.getField(resolver, "bulkIdentityVerificationScope"))
                            .isEqualTo(BulkIdentityVerificationScope.TARGET_GROUP);
                });
    }

    @Test
    void legacyDirectAutoConfigurationOverloadsPreserveDefaultModes() {
        var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(10));
        var openApiSupport = new OpenApiDocsSupport();
        var autoConfig = new OpenApiUiSchemaAutoConfiguration();

        OpenApiDocumentService docService = autoConfig.openApiDocumentService(
                client, JSON, openApiSupport, true, "15s");
        assertThat(ReflectionTestUtils.getField(docService, "bulkOpenApiGuardMode"))
                .isEqualTo(BulkOpenApiGuardMode.GLOBAL_STRICT);

        ObjectProvider<GroupedOpenApi> emptyGroups = mock(ObjectProvider.class);
        when(emptyGroups.orderedStream()).thenAnswer(inv -> Stream.empty());
        var bindings = BulkResourceOperationBindings.from(null);

        CanonicalOperationResolver resolver = autoConfig.canonicalOperationResolver(
                docService, null, bindings, emptyGroups);
        assertThat(ReflectionTestUtils.getField(resolver, "bulkIdentityVerificationScope"))
                .isEqualTo(BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS);
    }

    @Test
    void targetGroupScopeStillVerifiesAllGroupsWhenGovernedServingIsInstalledBeforeGuard() throws Exception {
        try (var context = new GenericWebApplicationContext();
             var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(10))) {
            context.registerBean(RubricasController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var recordingSource = new RecordingGroupSource("updateErgonRubricaFolha");
            var service = new CachedOpenApiDocumentService(
                    client, JSON, recordingSource, true, Duration.ofSeconds(10), BulkOpenApiGuardMode.GLOBAL_STRICT);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");
            // Simulate filter registration before publicationGuard/publishedSnapshot is attached.
            service.markBulkOpenApiServingInstalled("");

            assertThat(service.localPublishedBulkOpenApiPublicationToken()).isNull();
            assertThat(service.isGovernedBulkOpenApiLifecycleInstalled()).isTrue();

            var resolver = new OpenApiCanonicalOperationResolver(
                    service,
                    handlerMapping,
                    bindings,
                    () -> List.of("folha", "governanca", "api-ergon-rubricas"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            resolver.requireResourceRequestBody(
                    "administracao-pessoal.rubricas",
                    "updateErgonRubricaFolha",
                    "PUT",
                    JSON.getTypeFactory());

            assertThat(recordingSource.strictFetchedGroups)
                    .containsExactlyInAnyOrder("api-ergon-rubricas", "folha", "governanca");
        }
    }

    @Test
    void defaultIsGovernedBulkOpenApiLifecycleInstalledRemainsLockFreeWithoutCallingHasLocalPublished() {
        OpenApiDocumentService unposted = mock(OpenApiDocumentService.class);
        when(unposted.localPublishedBulkOpenApiPublicationToken()).thenReturn(null);
        when(unposted.isGovernedBulkOpenApiLifecycleInstalled()).thenCallRealMethod();

        assertThat(unposted.isGovernedBulkOpenApiLifecycleInstalled()).isFalse();
        verify(unposted, never()).hasLocalPublishedBulkOpenApiPublication();

        OpenApiDocumentService posted = mock(OpenApiDocumentService.class);
        when(posted.localPublishedBulkOpenApiPublicationToken()).thenReturn(new Object());
        when(posted.isGovernedBulkOpenApiLifecycleInstalled()).thenCallRealMethod();

        assertThat(posted.isGovernedBulkOpenApiLifecycleInstalled()).isTrue();
        verify(posted, never()).hasLocalPublishedBulkOpenApiPublication();
    }

    private static final class RecordingGroupSource extends OpenApiDocsSupport {
        private final String rubricasOperationId;
        private final String extraOperationIdInFolha;
        private final List<String> strictFetchedGroups = new ArrayList<>();

        private RecordingGroupSource(String rubricasOperationId) {
            this(rubricasOperationId, null);
        }

        private RecordingGroupSource(String rubricasOperationId, String extraOperationIdInFolha) {
            this.rubricasOperationId = rubricasOperationId;
            this.extraOperationIdInFolha = extraOperationIdInFolha;
        }

        @Override
        public String resolveGroupFromPath(String path) {
            return "api-ergon-rubricas";
        }

        @Override
        public JsonNode fetchOpenApiDocument(RestTemplate restTemplate, String openApiBasePath, String group, Logger logger) {
            return docForGroup(group);
        }

        @Override
        public JsonNode fetchOpenApiGroupDocument(RestTemplate restTemplate, String openApiBasePath, String group, Logger logger) {
            strictFetchedGroups.add(group);
            return docForGroup(group);
        }

        @Override
        public JsonNode fetchFreshOpenApiGroupDocument(RestTemplate restTemplate, String openApiBasePath, String group, Logger logger) {
            return docForGroup(group);
        }

        private JsonNode docForGroup(String group) {
            try {
                if ("api-ergon-rubricas".equals(group)) {
                    return JSON.readTree("""
                            {
                              "openapi": "3.0.1",
                              "paths": {
                                "/api/ergon/rubricas/{id}": {
                                  "put": { "operationId": "%s" }
                                }
                              }
                            }
                            """.formatted(rubricasOperationId));
                }
                if ("folha".equals(group) && extraOperationIdInFolha != null) {
                    return JSON.readTree("""
                            {
                              "openapi": "3.0.1",
                              "paths": {
                                "/api/ergon/outro/{id}": {
                                  "put": { "operationId": "%s" }
                                }
                              }
                            }
                            """.formatted(extraOperationIdInFolha));
                }
                return JSON.readTree("{\"openapi\":\"3.0.1\",\"paths\":{}}");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static OpenApiDocumentService mockOpenApiDocuments(String operationIdInDoc, Object publicationToken)
            throws Exception {
        OpenApiDocumentService documents = mock(OpenApiDocumentService.class);
        when(documents.localPublishedBulkOpenApiPublicationToken()).thenReturn(publicationToken);
        when(documents.isGovernedBulkOpenApiLifecycleInstalled()).thenCallRealMethod();
        when(documents.withSchemaCacheReadLock(any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        when(documents.resolveGroupFromPath(anyString())).thenReturn("api-ergon-rubricas");
        when(documents.resolveDocumentPath(any(JsonNode.class), anyString(), anyString()))
                .thenAnswer(inv -> {
                    JsonNode paths = inv.getArgument(0);
                    String path = inv.getArgument(1);
                    return paths.has(path) ? path : null;
                });
        JsonNode rubricasDoc = JSON.readTree("""
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/api/ergon/rubricas/{id}": {
                      "put": {
                        "operationId": "%s"
                      }
                    }
                  }
                }
                """.formatted(operationIdInDoc));
        JsonNode emptyDoc = JSON.readTree("{\"openapi\":\"3.0.1\",\"paths\":{}}");
        when(documents.getDocumentForGroupStrict("api-ergon-rubricas")).thenReturn(rubricasDoc);
        when(documents.getDocumentForGroupStrict("folha")).thenReturn(emptyDoc);
        when(documents.getDocumentForGroupStrict("governanca")).thenReturn(emptyDoc);
        when(documents.getDocumentForGroupStrict("tempo")).thenReturn(emptyDoc);
        return documents;
    }
}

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
    @ApiResource(value = "/api/payroll/items", resourceKey = "workforce.payroll-items")
    @BulkResourceOperations(
            proposalOperationId = "payroll.items.bulk.proposal",
            proposalResultsOperationId = "payroll.items.bulk.proposal-results",
            executionOperationId = "payroll.items.bulk.execution",
            executionResultsOperationId = "payroll.items.bulk.results",
            cancelOperationId = "payroll.items.bulk.cancel",
            updateSourceOperationId = "updatePayrollItem"
    )
    static class PayrollItemsController {

        @PutMapping("/{id}")
        @Operation(operationId = "updatePayrollItem")
        @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
        public void update(@PathVariable Long id, @RequestBody UpdatePayload body) { }

        @GetMapping("/bulk/proposals/{proposalId}")
        @Operation(operationId = "payroll.items.bulk.proposal")
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        public void proposal(@PathVariable String proposalId) { }

        @GetMapping("/bulk/proposals/{proposalId}/results")
        @Operation(operationId = "payroll.items.bulk.proposal-results")
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        public void proposalResults(@PathVariable String proposalId) { }

        @GetMapping("/bulk/executions/{executionId}")
        @Operation(operationId = "payroll.items.bulk.execution")
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        public void execution(@PathVariable String executionId) { }

        @GetMapping("/bulk/executions/{executionId}/results")
        @Operation(operationId = "payroll.items.bulk.results")
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        public void executionResults(@PathVariable String executionId) { }

        @PostMapping("/bulk/executions/{executionId}/cancel")
        @Operation(operationId = "payroll.items.bulk.cancel")
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        public void cancel(@PathVariable String executionId) { }

        @PostMapping("/bulk/uniform/evaluation")
        @Operation(operationId = "payroll.items.bulk.uniform.eval")
        public void uniformEval(@RequestBody UpdatePayload body) { }

        @PostMapping("/bulk/uniform")
        @Operation(operationId = "payroll.items.bulk.uniform")
        @BulkOperation(
                mode = BulkMode.UNIFORM_UPDATE,
                evaluationOperationId = "payroll.items.bulk.uniform.eval",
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
            context.registerBean(PayrollItemsController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);
            assertThat(bindings.diagnostics()).isEmpty();

            var documents = mockOpenApiDocuments("updatePayrollItem", null);
            var resolver = new OpenApiCanonicalOperationResolver(
                    documents,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "governance", "timekeeping", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            CanonicalRequestBodyBinding binding = resolver.requireResourceRequestBody(
                    "workforce.payroll-items",
                    "updatePayrollItem",
                    "PUT",
                    JSON.getTypeFactory());

            assertThat(binding.operation().group()).isEqualTo("api-payroll-items");
            verify(documents).getDocumentForGroupStrict("api-payroll-items");
            verify(documents, never()).getDocumentForGroupStrict("billing");
            verify(documents, never()).getDocumentForGroupStrict("governance");
            verify(documents, never()).getDocumentForGroupStrict("timekeeping");

            var tamperedDocs = mockOpenApiDocuments("tamperedId", null);
            var tamperedResolver = new OpenApiCanonicalOperationResolver(
                    tamperedDocs,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);
            assertThrows(IllegalStateException.class, () -> tamperedResolver.requireResourceRequestBody(
                    "workforce.payroll-items",
                    "updatePayrollItem",
                    "PUT",
                    JSON.getTypeFactory()));
        }
    }

    @Test
    void targetGroupScopeStillVerifiesAllGroupsWhenGovernedPublicationIsActive() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.registerBean(PayrollItemsController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var documents = mockOpenApiDocuments("updatePayrollItem", new Object());
            var resolver = new OpenApiCanonicalOperationResolver(
                    documents,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "governance", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            resolver.requireResourceRequestBody(
                    "workforce.payroll-items",
                    "updatePayrollItem",
                    "PUT",
                    JSON.getTypeFactory());

            verify(documents).getDocumentForGroupStrict("api-payroll-items");
            verify(documents).getDocumentForGroupStrict("billing");
            verify(documents).getDocumentForGroupStrict("governance");
        }
    }

    @Test
    void allPublishedGroupsDefaultContinuesVerifyingAllGroups() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.registerBean(PayrollItemsController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var documents = mockOpenApiDocuments("updatePayrollItem", null);
            var resolver = new OpenApiCanonicalOperationResolver(
                    documents,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "api-payroll-items"),
                    BulkIdentityVerificationScope.ALL_PUBLISHED_GROUPS);

            resolver.requireResourceRequestBody(
                    "workforce.payroll-items",
                    "updatePayrollItem",
                    "PUT",
                    JSON.getTypeFactory());

            verify(documents).getDocumentForGroupStrict("api-payroll-items");
            verify(documents).getDocumentForGroupStrict("billing");
        }
    }

    @Test
    void targetGroupScopeStillVerifiesAllGroupsWhenBulkScopedLifecycleIsSuspended() throws Exception {
        try (var context = new GenericWebApplicationContext();
             var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(10))) {
            context.registerBean(PayrollItemsController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var recordingSource = new RecordingGroupSource("updatePayrollItem");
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
                    () -> List.of("billing", "governance", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            resolver.requireResourceRequestBody(
                    "workforce.payroll-items",
                    "updatePayrollItem",
                    "PUT",
                    JSON.getTypeFactory());

            assertThat(recordingSource.strictFetchedGroups)
                    .containsExactlyInAnyOrder("api-payroll-items", "billing", "governance");
        }
    }

    @Test
    void targetGroupScopeStillVerifiesAllGroupsInsideFreshBulkLifecycleDocuments() throws Exception {
        try (var context = new GenericWebApplicationContext();
             var client = new OpenApiInternalRestTemplate(Duration.ofSeconds(1), Duration.ofSeconds(10))) {
            context.registerBean(PayrollItemsController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var recordingSource = new RecordingGroupSource("updatePayrollItem");
            var service = new CachedOpenApiDocumentService(
                    client, JSON, recordingSource, true, Duration.ofSeconds(10), BulkOpenApiGuardMode.GLOBAL_STRICT);
            ReflectionTestUtils.setField(service, "openApiBasePath", "/v3/api-docs");

            var resolver = new OpenApiCanonicalOperationResolver(
                    service,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            service.withFreshBulkLifecycleDocuments(Set.of("api-payroll-items", "billing"), () -> {
                assertThat(service.isGovernedBulkOpenApiLifecycleInstalled()).isTrue();
                CanonicalRequestBodyBinding binding = resolver.requireResourceRequestBody(
                        "workforce.payroll-items",
                        "updatePayrollItem",
                        "PUT",
                        JSON.getTypeFactory());
                assertThat(binding.operation().group()).isEqualTo("api-payroll-items");
                return null;
            });

            // Inside fresh lifecycle snapshot, both groups must be inspected (no cross-group omission).
            // Verify collision rejection inside fresh snapshot when an unrelated group duplicates the ID.
            var collidingSource = new RecordingGroupSource("updatePayrollItem", "updatePayrollItem");
            var collidingService = new CachedOpenApiDocumentService(
                    client, JSON, collidingSource, true, Duration.ofSeconds(10), BulkOpenApiGuardMode.GLOBAL_STRICT);
            ReflectionTestUtils.setField(collidingService, "openApiBasePath", "/v3/api-docs");
            var collidingResolver = new OpenApiCanonicalOperationResolver(
                    collidingService,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            assertThrows(IllegalStateException.class, () -> collidingService.withFreshBulkLifecycleDocuments(
                    Set.of("api-payroll-items", "billing"),
                    () -> collidingResolver.requireResourceRequestBody(
                            "workforce.payroll-items",
                            "updatePayrollItem",
                            "PUT",
                            JSON.getTypeFactory())));
        }
    }

    @Test
    void requireResourceOperationsRespectsScopeWhenUnpublishedYetVerifiesAllGroupsWhenLifecycleInstalled() throws Exception {
        try (var context = new GenericWebApplicationContext()) {
            context.registerBean(PayrollItemsController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var targetOp = new CanonicalOperationRef(
                    "api-payroll-items", "updatePayrollItem", "/api/payroll/items/{id}", "PUT");

            var unpublishedDocs = mockOpenApiDocuments("updatePayrollItem", null);
            var unpublishedSnapshot = CanonicalOpenApiGroupSnapshot.capture(unpublishedDocs, "api-payroll-items");
            var unpublishedResolver = new OpenApiCanonicalOperationResolver(
                    unpublishedDocs,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "governance", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            assertThat(unpublishedResolver.requireResourceOperations(
                    "workforce.payroll-items", List.of(targetOp), unpublishedSnapshot))
                    .containsExactly(targetOp);
            verify(unpublishedDocs, never()).getDocumentForGroupStrict("billing");
            verify(unpublishedDocs, never()).getDocumentForGroupStrict("governance");

            var governedDocs = mockOpenApiDocuments("updatePayrollItem", null);
            when(governedDocs.isGovernedBulkOpenApiLifecycleInstalled()).thenReturn(true);
            var governedSnapshot = CanonicalOpenApiGroupSnapshot.capture(governedDocs, "api-payroll-items");
            var governedResolver = new OpenApiCanonicalOperationResolver(
                    governedDocs,
                    handlerMapping,
                    bindings,
                    () -> List.of("billing", "governance", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            assertThat(governedResolver.requireResourceOperations(
                    "workforce.payroll-items", List.of(targetOp), governedSnapshot))
                    .containsExactly(targetOp);
            verify(governedDocs).getDocumentForGroupStrict("billing");
            verify(governedDocs).getDocumentForGroupStrict("governance");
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
            context.registerBean(PayrollItemsController.class);
            context.refresh();
            var handlerMapping = new RequestMappingHandlerMapping();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();
            var bindings = BulkResourceOperationBindings.from(handlerMapping);

            var recordingSource = new RecordingGroupSource("updatePayrollItem");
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
                    () -> List.of("billing", "governance", "api-payroll-items"),
                    BulkIdentityVerificationScope.TARGET_GROUP);

            resolver.requireResourceRequestBody(
                    "workforce.payroll-items",
                    "updatePayrollItem",
                    "PUT",
                    JSON.getTypeFactory());

            assertThat(recordingSource.strictFetchedGroups)
                    .containsExactlyInAnyOrder("api-payroll-items", "billing", "governance");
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
        private final String payrollOperationId;
        private final String extraOperationIdInBilling;
        private final List<String> strictFetchedGroups = new ArrayList<>();

        private RecordingGroupSource(String payrollOperationId) {
            this(payrollOperationId, null);
        }

        private RecordingGroupSource(String payrollOperationId, String extraOperationIdInBilling) {
            this.payrollOperationId = payrollOperationId;
            this.extraOperationIdInBilling = extraOperationIdInBilling;
        }

        @Override
        public String resolveGroupFromPath(String path) {
            return "api-payroll-items";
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
                if ("api-payroll-items".equals(group)) {
                    return JSON.readTree("""
                            {
                              "openapi": "3.0.1",
                              "paths": {
                                "/api/payroll/items/{id}": {
                                  "put": { "operationId": "%s" }
                                }
                              }
                            }
                            """.formatted(payrollOperationId));
                }
                if ("billing".equals(group) && extraOperationIdInBilling != null) {
                    return JSON.readTree("""
                            {
                              "openapi": "3.0.1",
                              "paths": {
                                "/api/billing/entries/{id}": {
                                  "put": { "operationId": "%s" }
                                }
                              }
                            }
                            """.formatted(extraOperationIdInBilling));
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
        when(documents.resolveGroupFromPath(anyString())).thenReturn("api-payroll-items");
        when(documents.resolveDocumentPath(any(JsonNode.class), anyString(), anyString()))
                .thenAnswer(inv -> {
                    JsonNode paths = inv.getArgument(0);
                    String path = inv.getArgument(1);
                    return paths.has(path) ? path : null;
                });
        JsonNode payrollDoc = JSON.readTree("""
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/api/payroll/items/{id}": {
                      "put": {
                        "operationId": "%s"
                      }
                    }
                  }
                }
                """.formatted(operationIdInDoc));
        JsonNode emptyDoc = JSON.readTree("{\"openapi\":\"3.0.1\",\"paths\":{}}");
        when(documents.getDocumentForGroupStrict("api-payroll-items")).thenReturn(payrollDoc);
        when(documents.getDocumentForGroupStrict("billing")).thenReturn(emptyDoc);
        when(documents.getDocumentForGroupStrict("governance")).thenReturn(emptyDoc);
        when(documents.getDocumentForGroupStrict("timekeeping")).thenReturn(emptyDoc);
        return documents;
    }
}

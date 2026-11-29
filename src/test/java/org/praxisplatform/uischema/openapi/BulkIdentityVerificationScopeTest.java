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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.function.Supplier;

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

    @SuppressWarnings("unchecked")
    private static OpenApiDocumentService mockOpenApiDocuments(String operationIdInDoc, Object publicationToken)
            throws Exception {
        OpenApiDocumentService documents = mock(OpenApiDocumentService.class);
        when(documents.localPublishedBulkOpenApiPublicationToken()).thenReturn(publicationToken);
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

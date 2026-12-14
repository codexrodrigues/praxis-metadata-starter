package org.praxisplatform.uischema.controller.base;

import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.annotation.BulkOperation;
import org.praxisplatform.uischema.action.ActionCollectionAtomicity;
import org.praxisplatform.uischema.bulk.*;
import org.praxisplatform.uischema.dto.CursorPage;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.Links;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

/**
 * Nine canonical two-phase bulk endpoints over an explicitly composed resource engine.
 * Subclasses declare @BulkResourceOperations, their unit UPDATE_SOURCE, and host security.
 * The four inherited update IDs are resourceKey + .bulk.update[.evaluate] / .bulk.update-items[.evaluate].
 */
public abstract class AbstractBulkGovernedResourceController<R, ID, F extends GenericFilterDTO, C, U>
        extends AbstractResourceController<R, ID, F, C, U>
        implements BulkResourceController {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.praxisplatform.uischema.action.ActionDefinitionRegistry bulkActions;
    @org.springframework.beans.factory.annotation.Autowired
    private CanonicalOperationResolver bulkOperations;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.praxisplatform.uischema.openapi.OpenApiDocumentService bulkOpenApiDocuments;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BulkOperationStatusLookup bulkStatusLookup;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.beans.factory.ObjectProvider<BulkAuthorizationGuard> bulkAuthorizationGuards;
    protected abstract JpaResourceBulkEngine<ID, F> getBulkEngine();

    private JpaResourceBulkEngine<ID, F> bulkEngine() {
        JpaResourceBulkEngine<ID, F> engine = getBulkEngine();
        if (engine != null && bulkAuthorizationGuards != null) {
            engine.attachDefaultAuthorizationGuards(bulkAuthorizationGuards);
        }
        return engine;
    }

    /** Trusted resource-specific routing of retained proposals/executions to their confirmation operation. */
    protected String bulkProposalOperationId(UUID proposalId) {
        return bulkEngine().resolveProposalOperationId(requireBulkStatusLookup(), bulkResourceKey(), proposalId);
    }
    protected String bulkExecutionOperationId(UUID executionId) {
        return bulkEngine().resolveExecutionOperationId(requireBulkStatusLookup(), bulkResourceKey(), executionId);
    }

    private BulkOperationStatusLookup requireBulkStatusLookup() {
        if (bulkStatusLookup == null) throw new IllegalStateException("Bulk operation status lookup is required");
        return bulkStatusLookup;
    }

    private String bulkResourceKey() {
        var resource = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                org.springframework.util.ClassUtils.getUserClass(this), org.praxisplatform.uischema.annotation.ApiResource.class);
        if (resource == null || resource.resourceKey().isBlank()) throw new IllegalStateException("Bulk @ApiResource is required");
        return resource.resourceKey();
    }

    private String updateOperation(boolean items) {
        return BulkControllerOperationIds.updateConfirmationId(org.springframework.util.ClassUtils.getUserClass(this), items);
    }

    @PostMapping("/bulk/update/evaluation")
    @BulkResourceOperation(BulkResourceOperation.Role.UNIFORM_EVALUATION)
    @Operation(summary = "Evaluate uniform bulk changes without updating resources")
    public ResponseEntity<RestApiResponse<BulkProposal>> evaluateBulkUpdate(@RequestBody BulkUniformEvaluationRequest<?, F> request) {
        return proposalResponse(bulkEngine().evaluateUniform(updateOperation(false), request));
    }

    @PostMapping("/bulk/update")
    @BulkResourceOperation(BulkResourceOperation.Role.UNIFORM_CONFIRMATION)
    @BulkOperation(mode = BulkMode.UNIFORM_UPDATE, evaluationOperationId = "", atomicity = ActionCollectionAtomicity.PER_ITEM)
    @Operation(summary = "Confirm a retained uniform bulk proposal")
    public ResponseEntity<RestApiResponse<BulkExecution>> confirmBulkUpdate(@RequestBody BulkConfirmationRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return executionResponse(bulkEngine().confirm(updateOperation(false), request, idempotencyKey));
    }

    @PostMapping("/bulk/update-items/evaluation")
    @BulkResourceOperation(BulkResourceOperation.Role.ITEM_EVALUATION)
    @Operation(summary = "Evaluate distinct changes for each selected resource")
    public ResponseEntity<RestApiResponse<BulkProposal>> evaluateBulkUpdateItems(@RequestBody BulkItemEvaluationRequest<?> request) {
        return proposalResponse(bulkEngine().evaluateItems(updateOperation(true), request));
    }

    @PostMapping("/bulk/update-items")
    @BulkResourceOperation(BulkResourceOperation.Role.ITEM_CONFIRMATION)
    @BulkOperation(mode = BulkMode.PER_ITEM_UPDATE, evaluationOperationId = "", atomicity = ActionCollectionAtomicity.PER_ITEM)
    @Operation(summary = "Confirm a retained per-item bulk proposal")
    public ResponseEntity<RestApiResponse<BulkExecution>> confirmBulkUpdateItems(@RequestBody BulkConfirmationRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return executionResponse(bulkEngine().confirm(updateOperation(true), request, idempotencyKey));
    }

    @GetMapping("/bulk/proposals/{proposalId}")
    @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
    @Operation(summary = "Read an authorized public bulk proposal")
    public ResponseEntity<RestApiResponse<BulkProposal>> bulkProposal(@PathVariable UUID proposalId) {
        return proposalResponse(bulkEngine().proposal(bulkProposalOperationId(proposalId), proposalId));
    }

    @GetMapping("/bulk/proposals/{proposalId}/results")
    @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
    @Operation(summary = "Read authorized bulk evaluation results")
    public ResponseEntity<RestApiResponse<CursorPage<BulkProposalItemResult<Object>>>> bulkProposalResults(@PathVariable UUID proposalId,
            @RequestParam(defaultValue = "50") int size, @RequestParam(required = false) String after) {
        return resultsResponse(bulkEngine().proposalResults(bulkProposalOperationId(proposalId), proposalId, size, after),
                lifecycleOperationId(BulkResourceOperation.Role.PROPOSAL_RESULTS), Map.of("proposalId", proposalId), after);
    }

    @GetMapping("/bulk/executions/{executionId}")
    @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
    @Operation(summary = "Read an authorized bulk execution")
    public ResponseEntity<RestApiResponse<BulkExecution>> bulkExecution(@PathVariable UUID executionId) {
        return executionResponse(bulkEngine().execution(bulkExecutionOperationId(executionId), executionId));
    }

    @GetMapping("/bulk/executions/{executionId}/results")
    @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
    @Operation(summary = "Read authorized durable item receipts")
    public ResponseEntity<RestApiResponse<CursorPage<BulkItemResult<Object>>>> bulkExecutionResults(@PathVariable UUID executionId,
            @RequestParam(defaultValue = "50") int size, @RequestParam(required = false) String after) {
        return resultsResponse(bulkEngine().executionResults(bulkExecutionOperationId(executionId), executionId, size, after),
                lifecycleOperationId(BulkResourceOperation.Role.EXECUTION_RESULTS), Map.of("executionId", executionId), after);
    }

    @PostMapping("/bulk/executions/{executionId}/cancel")
    @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
    @Operation(summary = "Request cancellation after current target authorization")
    public ResponseEntity<RestApiResponse<BulkExecution>> cancelBulkExecution(@PathVariable UUID executionId) {
        return executionResponse(bulkEngine().cancel(bulkExecutionOperationId(executionId), executionId));
    }

    protected final <P> ResponseEntity<RestApiResponse<BulkProposal>> evaluateBulkDomainCommand(String actionId, BulkCommandEvaluationRequest<P, ?, F> request) {
        return proposalResponse(bulkEngine().evaluateDomainCommand(commandOperation(actionId), request));
    }
    protected final ResponseEntity<RestApiResponse<BulkExecution>> confirmBulkDomainCommand(String actionId, BulkConfirmationRequest request, String idempotencyKey) {
        return executionResponse(bulkEngine().confirm(commandOperation(actionId), request, idempotencyKey));
    }

    private ResponseEntity<RestApiResponse<BulkProposal>> proposalResponse(BulkProposal proposal) {
        var variables = Map.<String, Object>of("proposalId", proposal.proposalId());
        return successEnvelope(ResponseEntity.ok(), proposal, withBulkLinkScope(() -> {
            String proposalOpId = lifecycleOperationId(BulkResourceOperation.Role.PROPOSAL);
            String resultsOpId = lifecycleOperationId(BulkResourceOperation.Role.PROPOSAL_RESULTS);
            var operations = resolveBulkReadOperations(java.util.List.of(proposalOpId, resultsOpId));
            return Links.of(
                    readLink(operations.get(proposalOpId), variables, "self", null, null),
                    readLink(operations.get(resultsOpId), variables, "results", null, null));
        }));
    }

    private ResponseEntity<RestApiResponse<BulkExecution>> executionResponse(BulkExecution execution) {
        var variables = Map.<String, Object>of("executionId", execution.executionId());
        return successEnvelope(ResponseEntity.ok(), execution, withBulkLinkScope(() -> {
            String executionOpId = lifecycleOperationId(BulkResourceOperation.Role.EXECUTION);
            String resultsOpId = lifecycleOperationId(BulkResourceOperation.Role.EXECUTION_RESULTS);
            String proposalOpId = lifecycleOperationId(BulkResourceOperation.Role.PROPOSAL);
            var operations = resolveBulkReadOperations(java.util.List.of(executionOpId, resultsOpId, proposalOpId));
            return Links.of(
                    readLink(operations.get(executionOpId), variables, "self", null, null),
                    readLink(operations.get(resultsOpId), variables, "results", null, null),
                    readLink(operations.get(proposalOpId), Map.of("proposalId", execution.proposalId()), "proposal", null, null));
        }));
    }

    private <T> ResponseEntity<RestApiResponse<CursorPage<T>>> resultsResponse(CursorPage<T> page, String operationId,
            Map<String, ?> variables, String after) {
        return successEnvelope(ResponseEntity.ok(), page, withBulkLinkScope(() -> {
            var operation = resolveBulkReadOperations(java.util.List.of(operationId)).get(operationId);
            var links = new ArrayList<Link>();
            links.add(readLink(operation, variables, "self", page.size(), after));
            if (page.next() != null) links.add(readLink(operation, variables, "next", page.size(), page.next()));
            if (page.prev() != null) links.add(readLink(operation, variables, "prev", page.size(), page.prev()));
            return Links.of(links);
        }));
    }

    private <T> T withBulkLinkScope(java.util.function.Supplier<T> links) {
        return bulkOpenApiDocuments != null ? bulkOpenApiDocuments.withSchemaCacheReadLock(links) : links.get();
    }

    private Map<String, org.praxisplatform.uischema.openapi.CanonicalOperationRef> resolveBulkReadOperations(
            java.util.List<String> operationIds) {
        java.util.Set<String> uniqueIds = new java.util.LinkedHashSet<>(operationIds);
        Map<String, org.praxisplatform.uischema.openapi.CanonicalOperationRef> resolved;
        if (bulkOperations instanceof org.praxisplatform.uischema.openapi.BatchCanonicalOperationResolver batchResolver) {
            resolved = batchResolver.resolveByOperationIdsForScope(uniqueIds, null);
        } else {
            resolved = new java.util.LinkedHashMap<>();
            for (String operationId : uniqueIds) {
                bulkOperations.resolveByOperationId(operationId).ifPresent(ref -> resolved.put(operationId, ref));
            }
        }
        for (String operationId : uniqueIds) {
            var operation = resolved.get(operationId);
            if (operation == null) {
                throw new IllegalStateException("Bulk read operation is not mapped");
            }
            if (!"GET".equals(operation.method())) {
                throw new IllegalStateException("Bulk read link requires a GET operation");
            }
        }
        return resolved;
    }

    /** Links identify authorized reads only; executable command affordances remain governed by capabilities. */
    private Link readLink(
            org.praxisplatform.uischema.openapi.CanonicalOperationRef operation,
            Map<String, ?> variables,
            String rel,
            Integer size,
            String after
    ) {
        var uri = ServletUriComponentsBuilder.fromCurrentContextPath().path(operation.path());
        if (size != null) uri.queryParam("size", size);
        if (after != null) uri.queryParam("after", after);
        return Link.of(uri.buildAndExpand(variables).encode().toUriString(), rel);
    }

    private String lifecycleOperationId(BulkResourceOperation.Role role) {
        return BulkControllerOperationIds.lifecycleOperationId(
                org.springframework.util.ClassUtils.getUserClass(this),
                declaration(),
                role
        );
    }

    private BulkResourceOperations declaration() {
        var declaration = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                org.springframework.util.ClassUtils.getUserClass(this), BulkResourceOperations.class);
        if (declaration == null) throw new IllegalStateException("Bulk resource lifecycle declaration is required");
        return declaration;
    }

    private String commandOperation(String actionId) {
        if (bulkActions == null) throw new IllegalStateException("Bulk command action registry is required");
        var resource = org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                org.springframework.util.ClassUtils.getUserClass(this), org.praxisplatform.uischema.annotation.ApiResource.class);
        if (resource == null) throw new IllegalStateException("Bulk @ApiResource is required");
        var actions = bulkActions.findByResourceKey(resource.resourceKey()).stream()
                .filter(action -> action.id().equals(actionId) && action.scope() == org.praxisplatform.uischema.action.ActionScope.COLLECTION)
                .toList();
        if (actions.size() != 1 || actions.getFirst().operation() == null)
            throw new IllegalStateException("Bulk command must identify one declared collection action");
        return actions.getFirst().operation().operationId();
    }
}

package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.action.ActionDefinition;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.action.ActionExecutionContract;
import org.praxisplatform.uischema.action.ActionInteractionPolicy;
import org.praxisplatform.uischema.action.ActionOutcomePolicy;
import org.praxisplatform.uischema.action.ActionPreconditionPolicy;
import org.praxisplatform.uischema.action.ActionRefreshPolicy;
import org.praxisplatform.uischema.action.ActionSelectionPolicy;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.BulkOperation;
import org.praxisplatform.uischema.annotation.WorkflowAction;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CanonicalOpenApiGroupSnapshot;
import org.praxisplatform.uischema.openapi.CanonicalRequestBodyBinding;
import org.praxisplatform.uischema.openapi.CanonicalRequestSchema;
import org.praxisplatform.uischema.openapi.CanonicalResponseSchema;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.schema.SchemaReferenceResolver;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.util.UriUtils;

import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Composes the already-governed bulk bindings, action catalog and one strict OpenAPI snapshot.
 *
 * <p>The result is structural evidence only. This compiler has no provider, quota, persistence,
 * generation, CAS or lifecycle dependency, and cannot publish an action or readiness state. A
 * caller must construct and fingerprint the complete operational descriptor, then pass through
 * the durable fence, before any execution surface may use it.</p>
 */
final class BulkOperationStructuralCompiler {
    private final BulkResourceOperationBindings bindings;
    private final CanonicalOperationResolver operationResolver;
    private final OpenApiDocumentService documents;
    private final ActionDefinitionRegistry actionDefinitions;
    private final ObjectMapper mapper;
    private final SchemaReferenceResolver schemaReferences;
    private final org.praxisplatform.uischema.capability.CanonicalCapabilityResolver capabilities;
    private final Object publishedCompilationMonitor = new Object();
    private Object cachedPublicationToken;
    private Map<String, Object> cachedGroupTokens;
    private Map<String, List<ActionDefinition>> cachedActionsByResource;
    private Runnable cachedMappingValidation;
    private List<BulkOperationStructuralDescriptor> cachedCompiledDescriptors;

    BulkOperationStructuralCompiler(BulkResourceOperationBindings bindings,
            CanonicalOperationResolver operationResolver,
            OpenApiDocumentService documents,
            ActionDefinitionRegistry actionDefinitions, ObjectMapper mapper,
            SchemaReferenceResolver schemaReferences) {
        this(bindings, operationResolver, documents, actionDefinitions, mapper, schemaReferences,
                new org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver(documents));
    }

    BulkOperationStructuralCompiler(BulkResourceOperationBindings bindings,
            CanonicalOperationResolver operationResolver, OpenApiDocumentService documents,
            ActionDefinitionRegistry actionDefinitions, ObjectMapper mapper,
            SchemaReferenceResolver schemaReferences,
            org.praxisplatform.uischema.capability.CanonicalCapabilityResolver capabilities) {
        this.capabilities = Objects.requireNonNull(capabilities, "capabilities");
        this.bindings = Objects.requireNonNull(bindings, "bindings");
        this.operationResolver = Objects.requireNonNull(operationResolver, "operationResolver");
        this.documents = Objects.requireNonNull(documents, "documents");
        this.actionDefinitions = Objects.requireNonNull(actionDefinitions, "actionDefinitions");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.schemaReferences = Objects.requireNonNull(schemaReferences, "schemaReferences");
    }

    /** Compile every valid bulk action, failing closed if any declared binding is incomplete. */
    List<BulkOperationStructuralDescriptor> compileAll() {
        return compileAll(false);
    }

    List<BulkOperationStructuralDescriptor> compileAll(boolean refreshOpenApi) {
        if (!bindings.diagnostics().isEmpty()) {
            throw invalid("Bulk MVC declarations contain diagnostics: " + String.join("; ", bindings.diagnostics()));
        }
        List<BulkOperationBinding> declared = bindings.bulkOperations();
        if (declared.isEmpty()) return List.of();
        Object publication = refreshOpenApi ? null : documents.localPublishedBulkOpenApiPublicationToken();
        if (publication != null) {
            synchronized (publishedCompilationMonitor) {
                if (cachedCompiledDescriptors != null && publication == cachedPublicationToken
                        && cachedGroupTokens != null && cachedActionsByResource != null
                        && cachedMappingValidation != null) {
                    Map<String, Object> groupTokens = groupTokens(cachedGroupTokens.keySet());
                    if (groupTokens != null && groupTokens.equals(cachedGroupTokens)
                            && actionsByResource(declared).equals(cachedActionsByResource)) {
                        cachedMappingValidation.run();
                        if (publication == documents.localPublishedBulkOpenApiPublicationToken()
                                && groupTokens.equals(groupTokens(cachedGroupTokens.keySet()))) {
                            return cachedCompiledDescriptors;
                        }
                    }
                }
            }
        }
        var snapshots = new CanonicalOpenApiGroupSnapshot.CaptureScope(documents, refreshOpenApi);
        List<BulkOperationStructuralDescriptor> compiled = snapshots.compose(() -> compileDeclaredBindings(declared, snapshots));
        if (publication != null && publication == documents.localPublishedBulkOpenApiPublicationToken()) {
            java.util.Set<String> groups = new java.util.LinkedHashSet<>();
            for (BulkOperationStructuralDescriptor descriptor : compiled) groups.add(descriptor.openApiGroup());
            Map<String, Object> groupTokens = groupTokens(groups);
            if (groupTokens != null) {
                Map<String, List<ActionDefinition>> actions = actionsByResource(declared);
                synchronized (publishedCompilationMonitor) {
                    if (publication == documents.localPublishedBulkOpenApiPublicationToken()
                            && groupTokens.equals(groupTokens(groups))) {
                        cachedPublicationToken = publication;
                        cachedGroupTokens = groupTokens;
                        cachedActionsByResource = actions;
                        cachedMappingValidation = snapshots.mappingValidator();
                        cachedCompiledDescriptors = compiled;
                    }
                }
            }
        }
        return compiled;
    }

    private List<BulkOperationStructuralDescriptor> compileDeclaredBindings(
            List<BulkOperationBinding> declared,
            CanonicalOpenApiGroupSnapshot.CaptureScope snapshots) {
        Map<String, List<Integer>> indicesByGroup = new LinkedHashMap<>();
        boolean allMapped = true;
        for (int i = 0; i < declared.size(); i++) {
            BulkOperationBinding binding = declared.get(i);
            var mapping = bindings.mappingFor(binding.confirmationHandler());
            if (mapping.isEmpty()) {
                allMapped = false;
                break;
            }
            String group = operationResolver.resolve(binding.confirmationHandler(), mapping.get()).group();
            indicesByGroup.computeIfAbsent(group, ignored -> new ArrayList<>()).add(i);
        }
        if (!allMapped) {
            List<BulkOperationStructuralDescriptor> result = new ArrayList<>(declared.size());
            for (BulkOperationBinding binding : declared) {
                result.add(compileBinding(binding, snapshots));
            }
            return List.copyOf(result);
        }
        BulkOperationStructuralDescriptor[] results = new BulkOperationStructuralDescriptor[declared.size()];
        for (var entry : indicesByGroup.entrySet()) {
            String group = entry.getKey();
            try {
                for (int index : entry.getValue()) {
                    results[index] = compileBinding(declared.get(index), snapshots);
                }
            } finally {
                snapshots.evict(group);
            }
        }
        return List.of(results);
    }

    private Map<String, Object> groupTokens(java.util.Set<String> groups) {
        Map<String, Object> tokens = new LinkedHashMap<>();
        for (String group : groups) {
            Object token = documents.groupDocumentCacheToken(group);
            if (token == null) return null;
            tokens.put(group, token);
        }
        return Map.copyOf(tokens);
    }

    private Map<String, List<ActionDefinition>> actionsByResource(List<BulkOperationBinding> declared) {
        Map<String, List<ActionDefinition>> result = new LinkedHashMap<>();
        for (BulkOperationBinding binding : declared) {
            if (binding.mode() == BulkMode.DOMAIN_COMMAND && !result.containsKey(binding.resourceKey())) {
                result.put(binding.resourceKey(), List.copyOf(actionDefinitions.findByResourceKey(binding.resourceKey())));
            }
        }
        return Map.copyOf(result);
    }

    private BulkOperationStructuralDescriptor compileBinding(BulkOperationBinding binding,
            CanonicalOpenApiGroupSnapshot.CaptureScope snapshots) {
        Objects.requireNonNull(binding, "binding");
        if (bindings.bulkOperationFor(binding.confirmationHandler()).orElse(null) != binding) {
            throw invalid("Bulk operation binding was not produced by this validated MVC binding set");
        }
        ApiResource resource = AnnotatedElementUtils.findMergedAnnotation(
                binding.confirmationHandler().getBeanType(), ApiResource.class);
        BulkResourceOperations lifecycle = AnnotatedElementUtils.findMergedAnnotation(
                binding.confirmationHandler().getBeanType(), BulkResourceOperations.class);
        BulkOperation declaration = AnnotatedElementUtils.findMergedAnnotation(
                binding.confirmationHandler().getMethod(), BulkOperation.class);
        WorkflowAction workflow = AnnotatedElementUtils.findMergedAnnotation(
                binding.confirmationHandler().getMethod(), WorkflowAction.class);
        if (resource == null || lifecycle == null || declaration == null
                || (binding.mode() == BulkMode.DOMAIN_COMMAND ? workflow == null : workflow != null)
                || !binding.resourceKey().equals(resource.resourceKey())
                || !binding.mode().equals(declaration.mode()) || binding.atomicity() != declaration.atomicity()
                || binding.approvalPolicy() != declaration.approvalPolicy()
                || !binding.evaluationOperationId().equals(BulkControllerOperationIds.evaluationId(binding.confirmationHandler(), declaration))) {
            throw invalid("Bulk binding no longer matches its canonical controller annotations");
        }
        if (!binding.confirmationOperationId().equals(operationId(binding.confirmationHandler()))
                || !binding.evaluationOperationId().equals(operationId(binding.evaluationHandler()))) {
            throw invalid("Bulk confirmation/evaluation operation IDs changed after binding");
        }

        if (!Objects.equals(binding.updateSourceOperationId().orElse(""), lifecycle.updateSourceOperationId())
                || !binding.protectedUpdateFields().equals(java.util.Set.of(lifecycle.protectedUpdateFields())))
            throw invalid("Unit update declaration changed after MVC binding");
        Map<BulkResourceOperation.Role, String> lifecycleIds = lifecycleIds(
                binding.confirmationHandler().getBeanType(), lifecycle);
        List<PendingOperation> pending = new ArrayList<>(BulkOperationStructuralDescriptor.Role.values().length);
        for (BulkResourceOperation.Role role : lifecycleIds.keySet()) {
            String operationId = lifecycleIds.get(role);
            HandlerMethod actual = bindings.handlerFor(operationId).orElseThrow(() ->
                    invalid("Validated lifecycle role " + role + " has no real MVC handler"));
            BulkResourceOperation declaredRole = AnnotatedElementUtils.findMergedAnnotation(
                    actual.getMethod(), BulkResourceOperation.class);
            if (declaredRole == null || declaredRole.value() != role
                    || !actual.getBeanType().equals(binding.confirmationHandler().getBeanType())
                    || !bindings.requiresBodylessLifecycle(operationId)) {
                throw invalid("Lifecycle identity does not match the validated bodyless handler for " + role);
            }
            RequestMappingInfo mapping = bindings.mappingFor(actual).orElseThrow(() ->
                    invalid("Lifecycle role " + role + " does not have exactly one MVC mapping"));
            CanonicalOperationRef reference = operationResolver.resolve(actual, mapping);
            if (!operationId.equals(reference.operationId()) || !role.httpMethod().equals(reference.method())) {
                throw invalid("Lifecycle role " + role + " no longer matches its declared operation identity and method");
            }
            pending.add(new PendingOperation(map(role), reference, actual, null));
        }
        pending.add(bodyOperation(BulkOperationStructuralDescriptor.Role.EVALUATION,
                binding.evaluationOperationId(), binding.evaluationHandler()));
        pending.add(bodyOperation(BulkOperationStructuralDescriptor.Role.CONFIRMATION,
                binding.confirmationOperationId(), binding.confirmationHandler()));

        String group = pending.getFirst().reference().group();
        if (pending.stream().anyMatch(operation -> !group.equals(operation.reference().group()))) {
            throw invalid("All seven bulk operations must belong to one exact OpenAPI group");
        }
        CanonicalOperationRef updateReference = null;
        if (binding.mode().requiresUpdateSource()) {
            HandlerMethod source = binding.updateSourceHandler().orElseThrow(() -> invalid("Unit update source is required"));
            String sourceId = binding.updateSourceOperationId().orElseThrow();
            if (!source.getBeanType().equals(binding.confirmationHandler().getBeanType())
                    || !bindings.handlerFor(sourceId).filter(source::equals).isPresent())
                throw invalid("Unit update source differs from the bound resource controller");
            var mapping = bindings.mappingFor(source).orElseThrow(() -> invalid("Unit update mapping is ambiguous"));
            var reference = operationResolver.resolve(source, mapping);
            if (!sourceId.equals(reference.operationId()) || !"PUT".equals(reference.method()) || !group.equals(reference.group()))
                throw invalid("Unit update source must be the declared PUT in the same exact group");
            updateReference = reference;
        }
        CanonicalOpenApiGroupSnapshot snapshot = snapshots.capture(group);
        List<CanonicalOperationRef> bodyReferences = new ArrayList<>(pending.stream()
                .filter(operation -> operation.role() == BulkOperationStructuralDescriptor.Role.EVALUATION
                        || operation.role() == BulkOperationStructuralDescriptor.Role.CONFIRMATION)
                .map(PendingOperation::reference).toList());
        if (updateReference != null) bodyReferences.add(updateReference);
        var bodies = operationResolver.requireResourceRequestBodies(binding.resourceKey(), bodyReferences,
                mapper.getTypeFactory(), snapshot);
        if (!bodies.stream().map(CanonicalRequestBodyBinding::operation).toList().equals(bodyReferences))
            throw invalid("Batch DTO resolver changed operation ordering or identity");
        pending.replaceAll(operation -> {
            int index = bodyReferences.indexOf(operation.reference());
            return index < 0 ? operation : new PendingOperation(operation.role(), operation.reference(),
                    operation.handler(), bodies.get(index));
        });
        CanonicalRequestBodyBinding updateBody = updateReference == null ? null : bodies.getLast();
        List<CanonicalOperationRef> requested = new ArrayList<>(pending.stream().map(PendingOperation::reference).toList());
        if (updateBody != null) requested.add(updateBody.operation());
        List<CanonicalOperationRef> resolved = operationResolver.requireResourceOperations(binding.resourceKey(), requested, snapshot);
        if (!resolved.equals(requested)) {
            throw invalid("Batch strict resolver returned a different operation ordering or identity");
        }
        ActionDefinition action = binding.mode() == BulkMode.DOMAIN_COMMAND
                ? requireAction(binding, workflow, resource, pending.getLast().reference()) : null;
        BulkOperationStructuralDescriptor.Update update = null;
        if (updateBody != null) {
            var request = snapshot.requireRequestSchema(updateBody.operation());
            var requestSchema = request.schema();
            var projection = snapshot.resolveFilteredProjection(updateBody.operation(), "request", schemaReferences,
                    capabilities, null, null);
            var dto = mapper.getDeserializationConfig().introspect(updateBody.bodyType());
            var dtoFields = dto.findProperties().stream()
                    .filter(property -> BulkEditableFields.acceptsInput(mapper, dto, property))
                    .map(com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition::getName)
                    .collect(java.util.stream.Collectors.toSet());
            for (String protectedField : binding.protectedUpdateFields()) {
                if (!dtoFields.contains(protectedField) || !requestSchema.path("properties").has(protectedField))
                    throw invalid("Protected update wire name is absent from the actual DTO or request schema: " + protectedField);
            }
            var fields = BulkEditableFields.compile(mapper, updateBody.bodyType(), requestSchema, request.specVersion(),
                    binding.protectedUpdateFields());
            if (fields.writableFields(binding.mode()).isEmpty())
                throw invalid("Declared bulk update mode has no structurally editable fields");
            update = new BulkOperationStructuralDescriptor.Update(updateBody.operation(), updateBody.bodyType().toCanonical(),
                    request, projection, binding.protectedUpdateFields(), fields);
        }

        List<BulkOperationStructuralDescriptor.Operation> operations = new ArrayList<>(pending.size());
        for (PendingOperation operation : pending) {
            CanonicalResponseSchema response;
            try {
                response = snapshot.requireResponseSchema(operation.reference());
            } catch (RuntimeException invalidResponseSchema) {
                throw invalid("Response schema composition failed for " + operation.role() + " operation "
                        + operation.reference().operationId(), invalidResponseSchema);
            }
            CanonicalRequestSchema request = operation.requestBody() == null
                    ? null : snapshot.requireRequestSchema(operation.reference());
            if (operation.requestBody() == null) snapshot.requireNoRequestBody(operation.reference());
            if (request != null && !request.operation().equals(operation.reference())) {
                throw invalid("Request schema reader returned a different operation identity");
            }
            if (!response.operation().equals(operation.reference())) {
                throw invalid("Response schema reader returned a different operation identity");
            }
            String requestJavaType = operation.requestBody() == null ? null
                    : operation.requestBody().bodyType().toCanonical();
            String responseJavaType = returnJavaType(operation.handler());
            // UI projection failure never weakens strict raw-schema validation above. It makes
            // this structural evidence unprojectable; operational composition rejects it before READY.
            String idField = action != null && operation.role() == BulkOperationStructuralDescriptor.Role.CONFIRMATION
                    ? queryParameters(URI.create(action.responseSchema().url()).getRawQuery()).get("idField") : null;
            Boolean readOnly = action != null && operation.role() == BulkOperationStructuralDescriptor.Role.CONFIRMATION ? false : null;
            var filteredResponse = filteredProjection(snapshot, operation.reference(), "response", idField, readOnly);
            String requestIdField = action != null && operation.role() == BulkOperationStructuralDescriptor.Role.CONFIRMATION
                    ? queryParameters(URI.create(action.requestSchema().url()).getRawQuery()).get("idField") : null;
            var filteredRequest = request == null ? null
                    : filteredProjection(snapshot, operation.reference(), "request", requestIdField, readOnly);
            if (action != null && operation.role() == BulkOperationStructuralDescriptor.Role.CONFIRMATION) {
                if (filteredResponse != null && !filteredResponse.reference().equals(action.responseSchema()))
                    throw invalid("Confirmation filtered response differs from the captured action reference");
                if (filteredRequest != null && !filteredRequest.reference().equals(action.requestSchema()))
                    throw invalid("Confirmation filtered request differs from the captured action reference");
            }
            operations.add(new BulkOperationStructuralDescriptor.Operation(
                    operation.role(), operation.reference(), requestJavaType, responseJavaType, request, response,
                    filteredRequest, filteredResponse));
        }
        return new BulkOperationStructuralDescriptor(binding.resourceKey(), group, binding.mode(),
                binding.atomicity(), binding.approvalPolicy(),
                action == null ? null : BulkOperationStructuralDescriptor.Action.from(action), update, operations);
    }

    private org.praxisplatform.uischema.schema.FilteredSchemaProjection.Resolved filteredProjection(
            CanonicalOpenApiGroupSnapshot snapshot, CanonicalOperationRef operation, String type,
            String idField, Boolean readOnly) {
        try {
            return snapshot.resolveFilteredProjection(operation, type, schemaReferences, capabilities, idField, readOnly);
        } catch (RuntimeException unavailableProjection) {
            return null;
        }
    }

    private PendingOperation bodyOperation(BulkOperationStructuralDescriptor.Role role, String operationId,
            HandlerMethod handler) {
        if (!bindings.handlerFor(operationId).filter(handler::equals).isPresent()) {
            throw invalid("Body operation does not resolve to its validated MVC handler: " + operationId);
        }
        RequestMappingInfo mapping = bindings.mappingFor(handler).orElseThrow(() ->
                invalid("Body operation does not have exactly one MVC mapping: " + operationId));
        CanonicalOperationRef reference = operationResolver.resolve(handler, mapping);
        if (!operationId.equals(reference.operationId()) || !"POST".equals(reference.method())) {
            throw invalid("Bulk body operation is not the declared POST handler: " + operationId);
        }
        return new PendingOperation(role, reference, handler, null);
    }

    private ActionDefinition requireAction(BulkOperationBinding binding, WorkflowAction workflow, ApiResource resource,
            CanonicalOperationRef confirmation) {
        List<ActionDefinition> matches = actionDefinitions.findByResourceKey(binding.resourceKey()).stream()
                .filter(Objects::nonNull)
                .filter(action -> Objects.equals(action.id(), workflow.id()))
                .filter(action -> Objects.equals(action.resourceKey(), binding.resourceKey()))
                .filter(action -> Objects.equals(action.operation(), confirmation))
                .toList();
        if (matches.size() != 1) {
            throw invalid("Bulk confirmation must resolve to exactly one canonical workflow action definition");
        }
        ActionDefinition action = matches.getFirst();
        String[] resourcePaths = resource.value().length > 0 ? resource.value() : resource.path();
        if (!hasCanonicalActionSchemaReference(action.requestSchema(), confirmation, "request")
                || !hasCanonicalActionSchemaReference(action.responseSchema(), confirmation, "response")) {
            throw invalid("Canonical workflow action schema references do not resolve to its operation");
        }
        if (!binding.resourceKey().equals(action.resourceKey())
                || resourcePaths.length == 0 || !normalizePath(resourcePaths[0]).equals(action.resourcePath()))
            throw invalid("Canonical workflow action resource identity/path differs from @ApiResource/OpenAPI");
        if (!workflowMatches(action, workflow))
            throw invalid("Canonical workflow action semantics differ from @WorkflowAction");
        return action;
    }

    private static boolean hasSchemaReference(org.praxisplatform.uischema.schema.CanonicalSchemaRef reference,
            String expectedType) {
        return reference != null && expectedType.equals(reference.schemaType())
                && reference.schemaId() != null && !reference.schemaId().isBlank()
                && reference.url() != null && !reference.url().isBlank();
    }

    /**
     * Action catalog references intentionally include the resource's {@code idField} and
     * {@code readOnly=false} schema projections. They must be the canonical resolver output for
     * the same action operation, not byte-for-byte equal to the generic operation references.
     */
    private boolean hasCanonicalActionSchemaReference(
            org.praxisplatform.uischema.schema.CanonicalSchemaRef reference,
            CanonicalOperationRef operation,
            String expectedType) {
        if (!hasSchemaReference(reference, expectedType)) return false;
        try {
            Map<String, String> query = queryParameters(URI.create(reference.url()).getRawQuery());
            String idField = query.get("idField");
            if (!operation.path().equals(query.get("path"))
                    || !operation.method().equalsIgnoreCase(query.get("operation"))
                    || !expectedType.equalsIgnoreCase(query.get("schemaType"))
                    || idField == null || idField.isBlank()
                    || !"false".equals(query.get("readOnly"))
                    || query.containsKey("includeInternalSchemas")) {
                return false;
            }
            var expected = schemaReferences.resolve(operation.path(), operation.method(), expectedType,
                    false, null, null, idField, false);
            return reference.equals(expected);
        } catch (IllegalArgumentException invalidReference) {
            return false;
        }
    }

    private static Map<String, String> queryParameters(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) throw new IllegalArgumentException("Missing schema query");
        Map<String, String> result = new HashMap<>();
        for (String pair : rawQuery.split("&")) {
            int separator = pair.indexOf('=');
            if (separator <= 0) throw new IllegalArgumentException("Malformed schema query");
            // These are URI query components, not form-urlencoded values: '+' is literal data.
            String name = UriUtils.decode(pair.substring(0, separator), StandardCharsets.UTF_8);
            String value = UriUtils.decode(pair.substring(separator + 1), StandardCharsets.UTF_8);
            if (result.putIfAbsent(name, value) != null) throw new IllegalArgumentException("Duplicate schema query parameter");
        }
        return result;
    }

    static boolean workflowMatches(ActionDefinition action, WorkflowAction workflow) {
        ActionExecutionContract execution = new ActionExecutionContract(
                new ActionInteractionPolicy(workflow.interactionMode(), workflow.riskLevel(),
                        workflow.confirmationRequired(), workflow.reversible()),
                new ActionPreconditionPolicy(workflow.idempotencyKey(), workflow.correlationId(),
                        workflow.resourceVersion(), workflow.resourceVersionTransport(),
                        workflow.resourceVersionField(), workflow.resourceVersionTargetResourceKey(),
                        workflow.resourceVersionTargetIdField()),
                new ActionSelectionPolicy(workflow.selectionIdsField(), workflow.selectionVersionsField(),
                        workflow.maxSelection()),
                new ActionOutcomePolicy(workflow.outcomeMode(), workflow.atomicity()),
                new ActionRefreshPolicy(workflow.refreshItem(), workflow.refreshCollection(),
                        workflow.refreshActions(), workflow.refreshCapabilities(), List.of(workflow.invalidatesResourceKeys())));
        try {
            execution.validateFor(workflow.scope());
        } catch (IllegalArgumentException ex) {
            return false;
        }
        return action.id().equals(workflow.id())
                && action.scope() == workflow.scope()
                && Objects.equals(action.title(), workflow.title())
                && Objects.equals(action.description(), workflow.description())
                && action.order() == workflow.order()
                && Objects.equals(action.successMessage(), workflow.successMessage())
                && Objects.equals(action.requiredAuthorities(), List.of(workflow.requiredAuthorities()))
                && Objects.equals(action.allowedStates(), List.of(workflow.allowedStates()))
                && Objects.equals(action.tags(), List.of(workflow.tags()))
                && Objects.equals(action.execution(), execution);
    }

    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) return "/";
        String normalized = path.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) normalized = "/" + normalized;
        if (normalized.length() > 1 && normalized.endsWith("/")) normalized = normalized.substring(0, normalized.length() - 1);
        return normalized;
    }

    private static Map<BulkResourceOperation.Role, String> lifecycleIds(
            Class<?> controllerType,
            BulkResourceOperations declaration
    ) {
        Map<BulkResourceOperation.Role, String> result = new EnumMap<>(BulkResourceOperation.Role.class);
        result.put(BulkResourceOperation.Role.PROPOSAL,
                BulkControllerOperationIds.lifecycleOperationId(controllerType, declaration, BulkResourceOperation.Role.PROPOSAL));
        result.put(BulkResourceOperation.Role.PROPOSAL_RESULTS,
                BulkControllerOperationIds.lifecycleOperationId(controllerType, declaration, BulkResourceOperation.Role.PROPOSAL_RESULTS));
        result.put(BulkResourceOperation.Role.EXECUTION,
                BulkControllerOperationIds.lifecycleOperationId(controllerType, declaration, BulkResourceOperation.Role.EXECUTION));
        result.put(BulkResourceOperation.Role.EXECUTION_RESULTS,
                BulkControllerOperationIds.lifecycleOperationId(controllerType, declaration, BulkResourceOperation.Role.EXECUTION_RESULTS));
        result.put(BulkResourceOperation.Role.CANCEL,
                BulkControllerOperationIds.lifecycleOperationId(controllerType, declaration, BulkResourceOperation.Role.CANCEL));
        return result;
    }

    private static BulkOperationStructuralDescriptor.Role map(BulkResourceOperation.Role role) {
        return switch (role) {
            case PROPOSAL -> BulkOperationStructuralDescriptor.Role.PROPOSAL;
            case PROPOSAL_RESULTS -> BulkOperationStructuralDescriptor.Role.PROPOSAL_RESULTS;
            case EXECUTION -> BulkOperationStructuralDescriptor.Role.EXECUTION;
            case EXECUTION_RESULTS -> BulkOperationStructuralDescriptor.Role.EXECUTION_RESULTS;
            case CANCEL -> BulkOperationStructuralDescriptor.Role.CANCEL;
            default -> throw invalid("Unit update source or evaluation marker is not a lifecycle role");
        };
    }

    private static String operationId(HandlerMethod handler) {
        Operation operation = AnnotatedElementUtils.findMergedAnnotation(handler.getMethod(), Operation.class);
        return BulkControllerOperationIds.operationId(handler);
    }

    private String returnJavaType(HandlerMethod handler) {
        Type responseType = handler.getMethod().getGenericReturnType();
        return mapper.getTypeFactory().constructType(responseType, handler.getBeanType()).toCanonical();
    }

    private static IllegalStateException invalid(String message) {
        return new IllegalStateException("Bulk structural composition is unavailable: " + message);
    }

    private static IllegalStateException invalid(String message, RuntimeException cause) {
        return new IllegalStateException("Bulk structural composition is unavailable: " + message, cause);
    }

    private record PendingOperation(BulkOperationStructuralDescriptor.Role role,
            CanonicalOperationRef reference, HandlerMethod handler, CanonicalRequestBodyBinding requestBody) { }
}

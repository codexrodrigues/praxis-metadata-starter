package org.praxisplatform.uischema.rest.exceptionhandler;

import com.fasterxml.jackson.databind.exc.ValueInstantiationException;
import lombok.extern.slf4j.Slf4j;
import org.praxisplatform.intelligence.contracts.error.IntelligenceErrorCode;
import org.praxisplatform.intelligence.contracts.error.IntelligenceExecutionException;
import org.praxisplatform.uischema.bulk.BulkProtocolPayloadException;
import org.praxisplatform.uischema.command.InvalidIdempotencyKeyException;
import org.praxisplatform.uischema.openapi.GovernedOpenApiPublicationUnavailableException;
import org.praxisplatform.uischema.rest.exceptionhandler.exception.BusinessException;
import org.praxisplatform.uischema.rest.exceptionhandler.exception.InvalidFilterPayloadException;
import org.praxisplatform.uischema.rest.exceptionhandler.exception.InvalidSortParameterException;
import org.praxisplatform.uischema.rest.failure.ResourceOperationFailure;
import org.praxisplatform.uischema.rest.failure.ResourceOperationFailureException;
import org.praxisplatform.uischema.concurrency.ResourceVersionPreconditionException;
import org.praxisplatform.uischema.rest.response.CustomProblemDetail;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.rest.response.RestApiResponseStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.server.ResponseStatusException;
import org.springdoc.api.OpenApiResourceNotFoundException;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.praxisplatform.rules.violation.PraxisRuleViolationException;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Tratamento global e consistente de excecoes REST.
 *
 * <p>
 * Este advice converte excecoes tecnicas e de negocio em respostas HTTP padronizadas, usando
 * {@link org.praxisplatform.uischema.rest.response.RestApiResponse} e
 * {@link org.praxisplatform.uischema.rest.response.CustomProblemDetail}. Com isso, a plataforma
 * mantem semantica uniforme para validacao, nao encontrado, conflito, erro interno e outros casos
 * relevantes ao consumo metadata-driven e operacional.
 * </p>
 *
 * @since 1.0.0
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    private static final String RESPONSE_STATUS_DEFAULT_TYPE = "https://example.com/probs/request-error";
    private static final String RESPONSE_STATUS_VALIDATION_TYPE = "https://example.com/probs/validation-error";
    private static final String RESPONSE_STATUS_SECURITY_TYPE = "https://example.com/probs/security";
    private static final String RESPONSE_STATUS_NOT_FOUND_TYPE = "https://example.com/probs/resource-not-found";
    private static final String RESPONSE_STATUS_METHOD_NOT_ALLOWED_TYPE = "https://example.com/probs/method-not-allowed";
    private static final String RESPONSE_STATUS_CONFLICT_TYPE = "https://example.com/probs/conflict";
    private static final String RESPONSE_STATUS_GONE_TYPE = "https://example.com/probs/resource-gone";
    private static final String RESPONSE_STATUS_THROTTLE_TYPE = "https://example.com/probs/rate-limit";
    private static final String RESPONSE_STATUS_UNAVAILABLE_TYPE = "https://example.com/probs/service-unavailable";
    private static final String RESPONSE_STATUS_INTERNAL_TYPE = "https://example.com/probs/internal-server-error";
    private static final String ERROR_CODE_FILTER_PAYLOAD_INVALID = "FILTER_PAYLOAD_INVALID";
    private static final String ERROR_CODE_INVALID_SORT_FIELD = "INVALID_SORT_FIELD";
    private static final String ERROR_CODE_BULK_PROTOCOL_PAYLOAD_INVALID = "BULK_PROTOCOL_PAYLOAD_INVALID";
    private static final String ERROR_CODE_REQUEST_PAYLOAD_INVALID = "REQUEST_PAYLOAD_INVALID";
    private static final String ERROR_CODE_INVALID_PARAMETER = "INVALID_PARAMETER";
    private static final String ERROR_CODE_METHOD_NOT_ALLOWED = "METHOD_NOT_ALLOWED";
    private static final String ERROR_CODE_DATA_ACCESS_ERROR = "DATA_ACCESS_ERROR";
    private static final String ERROR_CODE_DATA_INTEGRITY_VIOLATION = "DATA_INTEGRITY_VIOLATION";
    private static final String ERROR_CODE_INTERNAL_SERVER_ERROR = "INTERNAL_SERVER_ERROR";
    private static final String ERROR_CODE_ENTITY_NOT_FOUND = "RESOURCE_NOT_FOUND";
    private static final String ERROR_CODE_AUTHZ_OBLIGATION_REQUIRED = "AUTHZ_OBLIGATION_REQUIRED";
    private static final String ERROR_CODE_AUTHZ_BULK_OBLIGATION_REQUIRED = "AUTHZ_BULK_OBLIGATION_REQUIRED";

    /** Preserves the five-state outcome and public slot provenance in the canonical RFC 7807 envelope. */
    @ExceptionHandler(PraxisRuleViolationException.class)
    public ResponseEntity<RestApiResponse<Object>> handleRuleViolation(PraxisRuleViolationException ex, WebRequest request) {
        HttpStatus status = HttpStatus.valueOf(ex.getHttpStatus());
        List<CustomProblemDetail> errors = new java.util.ArrayList<>();
        for (var violation : ex.getViolations()) {
            CustomProblemDetail problem = new CustomProblemDetail(violation.messagePtBr());
            problem.setDetail(violation.messagePtBr());
            problem.setStatus(status);
            problem.setTitle("Rule evaluation rejected the operation");
            problem.setType(URI.create("https://example.com/probs/rule-violation"));
            problem.setInstance(instanceUri(request));
            problem.setCategory(ex.getHttpStatus() == 409 ? ErrorCategory.CONFLICT : ErrorCategory.BUSINESS_LOGIC);
            problem.setCode(violation.code());
            problem.setTarget(violation.targetField());
            // Publish the aggregate once. Repeating it for every field would amplify N reasons to N².
            if (errors.isEmpty()) ex.toDiagnosticProperties().forEach(problem::setProperty);
            else problem.setProperty("decision", ex.getDecision().name());
            if (violation.targetField() != null) problem.setProperty("targetField", violation.targetField());
            enrichErrorDetails(problem, request, null);
            errors.add(problem);
        }
        return ResponseEntity.status(status)
                .body(RestApiResponse.failure(ex.getMessage(), errors));
    }

    @ExceptionHandler(org.praxisplatform.uischema.customfields.CustomFieldValidationException.class)
    public ResponseEntity<RestApiResponse<Object>> handleCustomFieldValidation(
            org.praxisplatform.uischema.customfields.CustomFieldValidationException ex, WebRequest request) {
        List<CustomProblemDetail> details = ex.getFieldErrors().stream().map(error -> {
            CustomProblemDetail detail = new CustomProblemDetail(error.getDefaultMessage());
            detail.setStatus(HttpStatus.BAD_REQUEST);
            detail.setTitle(error.getField());
            detail.setType(URI.create("https://example.com/probs/validation-error"));
            detail.setInstance(instanceUri(request));
            detail.setCategory(ErrorCategory.VALIDATION);
            detail.setTarget(error.getField());
            enrichErrorDetails(detail, request, ERROR_CODE_INVALID_PARAMETER);
            return detail;
        }).toList();
        return ResponseEntity.badRequest().body(RestApiResponse.builder().status(RestApiResponseStatus.FAILURE)
                .message("Validation error.").errors(details).build());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<RestApiResponse<Object>> handleValidationExceptions(MethodArgumentNotValidException ex, WebRequest request) {
        List<CustomProblemDetail> customProblemDetails = ex.getBindingResult().getFieldErrors()
                .stream()
                .map(error -> {
                    CustomProblemDetail customProblemDetail = new CustomProblemDetail(error.getDefaultMessage());
                    customProblemDetail.setStatus(HttpStatus.BAD_REQUEST);
                    customProblemDetail.setTitle(error.getField());
                    customProblemDetail.setType(URI.create("https://example.com/probs/validation-error"));
                    customProblemDetail.setInstance(instanceUri(request));
                    customProblemDetail.setCategory(ErrorCategory.VALIDATION);
                    customProblemDetail.setTarget(error.getField());
                    enrichErrorDetails(customProblemDetail, request, ERROR_CODE_INVALID_PARAMETER);

                    return customProblemDetail;
                })
                .toList();


        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message("Validation error.")
                .errors(customProblemDetails)
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<RestApiResponse<Object>> handleBusinessException(BusinessException ex, WebRequest request) {
        return buildResourceOperationFailureResponse(ex, request, "Business rule violation.");
    }

    @ExceptionHandler(ResourceOperationFailureException.class)
    public ResponseEntity<RestApiResponse<Object>> handleResourceOperationFailureException(
            ResourceOperationFailureException ex,
            WebRequest request
    ) {
        return buildResourceOperationFailureResponse(ex, request, ex.failure().safeMessage());
    }

    private ResponseEntity<RestApiResponse<Object>> buildResourceOperationFailureResponse(
            ResourceOperationFailureException ex,
            WebRequest request,
            String responseMessage
    ) {
        ResourceOperationFailure failure = ex.failure();
        if (ex.getCause() != null) {
            log.warn(
                    "[GlobalExceptionHandler] Governed resource operation failure kind={} code={} target={}",
                    failure.kind(),
                    failure.code(),
                    failure.target()
            );
        }

        CustomProblemDetail problem = new CustomProblemDetail(failure.safeMessage());
        problem.setStatus(failure.kind().status());
        problem.setTitle(failure.kind().title());
        problem.setType(URI.create("https://example.com/probs/" + failure.kind().problemSlug()));
        problem.setInstance(instanceUri(request));
        problem.setCategory(failure.kind().category());
        problem.setCode(failure.code());
        problem.setTarget(failure.target());
        enrichErrorDetails(problem, request, null);

        return ResponseEntity.status(failure.kind().status()).body(RestApiResponse.failure(
                responseMessage,
                List.of(problem)
        ));
    }


    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<RestApiResponse<Object>> handleEntityNotFoundException(EntityNotFoundException ex, WebRequest request) {
        CustomProblemDetail customProblemDetail = new CustomProblemDetail(ex.getMessage());
        customProblemDetail.setStatus(HttpStatus.NOT_FOUND);
        customProblemDetail.setTitle("Entity Not Found");
        customProblemDetail.setType(URI.create("https://example.com/probs/resource-not-found"));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.BUSINESS_LOGIC);
        enrichErrorDetails(customProblemDetail, request, ERROR_CODE_ENTITY_NOT_FOUND);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message("Resource not found.")
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
    }

    @ExceptionHandler(ResourceVersionPreconditionException.class)
    public ResponseEntity<RestApiResponse<Object>> handleResourceVersionPrecondition(
            ResourceVersionPreconditionException ex,
            WebRequest request
    ) {
        return buildStatusResponse(ex.status(), ex.getMessage(), request, ex.code());
    }

    /**
     * Maps a collision detected by the persistence provider after the explicit If-Match check to
     * the same safe stale-write contract. This closes the race between validation and commit.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<RestApiResponse<Object>> handleOptimisticLockingFailure(
            ObjectOptimisticLockingFailureException ex,
            WebRequest request
    ) {
        log.info("[GlobalExceptionHandler] Concurrent resource update rejected by optimistic locking");
        return buildStatusResponse(
                HttpStatus.PRECONDITION_FAILED,
                "The resource changed after it was read. Reload it before deciding whether to retry.",
                request,
                "STALE_RESOURCE_VERSION"
        );
    }

    @ExceptionHandler(GovernedOpenApiPublicationUnavailableException.class)
    public ResponseEntity<RestApiResponse<Object>> handleGovernedOpenApiPublicationUnavailable(
            GovernedOpenApiPublicationUnavailableException ex, WebRequest request) {
        return buildStatusResponse(HttpStatus.SERVICE_UNAVAILABLE,
                "Governed OpenAPI publication is temporarily unavailable.", request,
                "GOVERNED_OPENAPI_PUBLICATION_UNAVAILABLE");
    }

    /** Public status mapping for typed kernel refusals; protected storage details stay private. */
    @ExceptionHandler(org.praxisplatform.uischema.bulk.BulkDurableExecutionException.class)
    public ResponseEntity<RestApiResponse<Object>> handleBulkExecution(
            org.praxisplatform.uischema.bulk.BulkDurableExecutionException ex, WebRequest request) {
        HttpStatus status = switch (ex.reason()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case CAPACITY -> HttpStatus.TOO_MANY_REQUESTS;
            case EXPIRED, RESULT_PURGED -> HttpStatus.GONE;
            case NOT_EXECUTABLE -> HttpStatus.UNPROCESSABLE_ENTITY;
            case FENCED, DEADLINE_EXCEEDED, RECONCILIATION_REQUIRED, CORRUPT, UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return buildStatusResponse(status, "Bulk execution cannot proceed in its current state.", request,
                "BULK_EXECUTION_" + ex.reason().name());
    }

    /** Proposal selection/storage refusals use the same standard resource failure envelope. */
    @ExceptionHandler(org.praxisplatform.uischema.bulk.BulkProposalStorageException.class)
    public ResponseEntity<RestApiResponse<Object>> handleBulkProposal(
            org.praxisplatform.uischema.bulk.BulkProposalStorageException ex, WebRequest request) {
        HttpStatus status = switch (ex.reason()) {
            case CONFLICT -> HttpStatus.CONFLICT;
            case CAPACITY -> HttpStatus.TOO_MANY_REQUESTS;
            case INVALID_SELECTION -> HttpStatus.UNPROCESSABLE_ENTITY;
            case CORRUPT, UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return buildStatusResponse(status, "Bulk proposal cannot be accepted in its current state.", request,
                "BULK_PROPOSAL_" + ex.reason().name());
    }

    /** Discovery lost its live operational proof; no infrastructure cause is public. */
    @ExceptionHandler(org.praxisplatform.uischema.bulk.BulkDiscoveryUnavailableException.class)
    public ResponseEntity<RestApiResponse<Object>> handleBulkDiscovery(
            org.praxisplatform.uischema.bulk.BulkDiscoveryUnavailableException ex, WebRequest request) {
        return buildStatusResponse(HttpStatus.SERVICE_UNAVAILABLE,
                "Bulk discovery is temporarily unavailable. Refresh availability before continuing.",
                request, "BULK_DISCOVERY_UNAVAILABLE");
    }

    /** Server-side bulk authorization guard refusal (403 denied / 503 unavailable, fail-closed). */
    @ExceptionHandler(org.praxisplatform.uischema.bulk.BulkAuthorizationDeniedException.class)
    public ResponseEntity<RestApiResponse<Object>> handleBulkAuthorizationDenied(
            org.praxisplatform.uischema.bulk.BulkAuthorizationDeniedException ex, WebRequest request) {
        HttpStatus status = ex.httpStatus();
        String responseMessage = normalize(ex.getMessage());
        if (responseMessage == null) {
            responseMessage = defaultResponseMessage(status);
        }

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(responseMessage);
        customProblemDetail.setStatus(status);
        customProblemDetail.setTitle(defaultProblemTitle(status));
        customProblemDetail.setType(URI.create(defaultProblemType(status)));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(resolveCategory(status));

        Map<String, Object> metadata = ex.metadata() != null ? ex.metadata() : Map.of();
        List<Object> requiredObligations = copyNonEmptyList(metadata.get("requiredObligations"));
        boolean obligationChallenge = status == HttpStatus.FORBIDDEN && (!requiredObligations.isEmpty()
                || ERROR_CODE_AUTHZ_BULK_OBLIGATION_REQUIRED.equals(ex.reasonCode())
                || ERROR_CODE_AUTHZ_OBLIGATION_REQUIRED.equals(ex.reasonCode()));
        String effectiveCode = obligationChallenge
                ? ERROR_CODE_AUTHZ_OBLIGATION_REQUIRED
                : ex.reasonCode();
        enrichErrorDetails(customProblemDetail, request, effectiveCode);

        copyScalarExtensionIfPresent(customProblemDetail, "decisionPointKey", metadata.get("decisionPointKey"));
        copyScalarExtensionIfPresent(customProblemDetail, "barrier", metadata.get("barrier"));
        copyScalarExtensionIfPresent(customProblemDetail, "serviceKey", metadata.get("serviceKey"));
        copyScalarExtensionIfPresent(customProblemDetail, "resourceKey", metadata.get("resourceKey"));
        copyScalarExtensionIfPresent(customProblemDetail, "targetIdentity", metadata.get("targetIdentity"));
        copyScalarExtensionIfPresent(customProblemDetail, "targetRecordId", metadata.get("targetRecordId"));
        copyScalarExtensionIfPresent(customProblemDetail, "phase", ex.phase());

        if (!requiredObligations.isEmpty()) {
            customProblemDetail.setProperty("requiredObligations", requiredObligations);
        }

        List<String> failureCodes = extractFailureCodes(metadata.get("failureCodes"), metadata.get("failureCode"));
        if (obligationChallenge && ERROR_CODE_AUTHZ_BULK_OBLIGATION_REQUIRED.equals(ex.reasonCode())
                && !failureCodes.contains(ERROR_CODE_AUTHZ_BULK_OBLIGATION_REQUIRED)) {
            List<String> augmented = new ArrayList<>(failureCodes.size() + 1);
            augmented.addAll(failureCodes);
            augmented.add(ERROR_CODE_AUTHZ_BULK_OBLIGATION_REQUIRED);
            failureCodes = List.copyOf(augmented);
        }
        if (!failureCodes.isEmpty()) {
            customProblemDetail.setProperty("failureCodes", failureCodes);
            customProblemDetail.setProperty("failureCode", failureCodes.getFirst());
        }
        if (obligationChallenge && normalize(ex.reasonCode()) != null) {
            customProblemDetail.setProperty("reasonCode", ex.reasonCode());
        }

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message(responseMessage)
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(status).body(response);
    }

    /** Fallback envelope translation when analytical runtime exceptions escape without starter advice. */
    @ExceptionHandler(IntelligenceExecutionException.class)
    public ResponseEntity<RestApiResponse<Object>> handleIntelligenceExecution(
            IntelligenceExecutionException ex,
            WebRequest request
    ) {
        HttpStatus status = HttpStatus.resolve(ex.errorCode().httpStatus());
        if (status == null) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
        }
        String detailMessage = normalize(ex.detail());
        if (detailMessage == null) {
            detailMessage = normalize(ex.getMessage());
        }
        if (detailMessage == null) {
            detailMessage = defaultResponseMessage(status);
        }
        CustomProblemDetail problem = new CustomProblemDetail(detailMessage);
        problem.setStatus(status);
        problem.setTitle(intelligenceProblemTitle(ex.errorCode(), status));
        problem.setType(URI.create(defaultProblemType(status)));
        problem.setInstance(instanceUri(request));
        problem.setCategory(resolveCategory(status));
        problem.setProperty("errorCode", ex.errorCode().name());
        String correlationId = normalize(ex.correlationId());
        if (correlationId == null && request instanceof ServletWebRequest servletWebRequest) {
            correlationId = normalize(servletWebRequest.getRequest().getHeader("X-Correlation-ID"));
        }
        if (correlationId != null) {
            problem.setProperty("correlationId", correlationId);
        }
        enrichErrorDetails(problem, request, ex.errorCode().name());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status);
        if (correlationId != null) {
            builder = builder.header("X-Correlation-ID", correlationId);
        }
        return builder.body(RestApiResponse.failure(detailMessage, List.of(problem)));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<RestApiResponse<Object>> handleResponseStatusException(ResponseStatusException ex, WebRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String reason = normalize(ex.getReason());
        return buildStatusResponse(status, reason, request, null);
    }

    /** A timeout does not authorize replay of a write; inspect the current operation state. */
    @ExceptionHandler(org.springframework.transaction.TransactionTimedOutException.class)
    public ResponseEntity<RestApiResponse<Object>> handleTransactionTimeout(
            org.springframework.transaction.TransactionTimedOutException ex, WebRequest request) {
        return buildStatusResponse(HttpStatus.SERVICE_UNAVAILABLE,
                "The operation exceeded its transaction deadline. Check its current state before retrying.",
                request, "TRANSACTION_TIMEOUT");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<RestApiResponse<Object>> handleIllegalArgumentException(IllegalArgumentException ex, WebRequest request) {
        InvalidSortParameterException sortException = findCause(ex, InvalidSortParameterException.class);
        if (sortException != null) {
            return handleInvalidSortParameterException(sortException, request);
        }
        org.springframework.data.mapping.PropertyReferenceException propertyReferenceException =
                findCause(ex, org.springframework.data.mapping.PropertyReferenceException.class);
        if (propertyReferenceException != null) {
            return handlePropertyReferenceException(propertyReferenceException, request);
        }
        // MantÃ©m 400 para invalidaÃ§Ãµes explÃ­citas em endpoints de schema.
        // ValidaÃ§Ã£o de payload de filtro deve usar InvalidFilterPayloadException.
        if (isSchemaRequest(request)) {
            String reason = normalize(ex.getMessage());
            String detailMessage = reason != null ? reason : "Invalid parameter.";
            return buildValidationErrorResponse(detailMessage, "Invalid parameter", request, ERROR_CODE_INVALID_PARAMETER);
        }

        log.error("[GlobalExceptionHandler] IllegalArgumentException fora do fluxo de validaÃ§Ã£o explÃ­cita", ex);
        return buildInternalServerErrorResponse(request);
    }

    @ExceptionHandler(InvalidIdempotencyKeyException.class)
    public ResponseEntity<RestApiResponse<Object>> handleInvalidIdempotencyKey(
            InvalidIdempotencyKeyException ex,
            WebRequest request
    ) {
        return buildValidationErrorResponse(ex.getMessage(), "Invalid request header", request,
                InvalidIdempotencyKeyException.CODE);
    }

    @ExceptionHandler(InvalidFilterPayloadException.class)
    public ResponseEntity<RestApiResponse<Object>> handleInvalidFilterPayloadException(
            InvalidFilterPayloadException ex,
            WebRequest request
    ) {
        String reason = normalize(ex.getMessage());
        String detailMessage = reason != null ? reason : "Invalid parameter.";
        return buildValidationErrorResponse(detailMessage, "Invalid parameter", request, ERROR_CODE_FILTER_PAYLOAD_INVALID);
    }

    @ExceptionHandler(InvalidSortParameterException.class)
    public ResponseEntity<RestApiResponse<Object>> handleInvalidSortParameterException(
            InvalidSortParameterException ex,
            WebRequest request
    ) {
        String safeTarget = InvalidSortParameterException.sanitizePropertyName(ex.getPropertyName());
        String reason = normalize(ex.getMessage());
        String detailMessage = reason != null ? reason : "Sort property is not supported for this resource.";
        log.warn("[GlobalExceptionHandler] Rejected unsupported sort property '{}' at {}",
                safeTarget != null ? safeTarget : "<sanitized>", request != null ? request.getDescription(false) : "");
        return buildInvalidSortFieldResponse(detailMessage, safeTarget, request);
    }

    @ExceptionHandler(org.springframework.data.mapping.PropertyReferenceException.class)
    public ResponseEntity<RestApiResponse<Object>> handlePropertyReferenceException(
            org.springframework.data.mapping.PropertyReferenceException ex,
            WebRequest request
    ) {
        String safeProp = InvalidSortParameterException.sanitizePropertyName(ex.getPropertyName());
        String detailMessage = safeProp != null
                ? "Sort property '" + safeProp + "' is not supported for this resource."
                : "Sort property is not supported for this resource.";
        log.warn("[GlobalExceptionHandler] Rejected unresolved property reference '{}' at {}",
                safeProp != null ? safeProp : "<sanitized>", request != null ? request.getDescription(false) : "");
        return buildInvalidSortFieldResponse(detailMessage, safeProp, request);
    }

    private ResponseEntity<RestApiResponse<Object>> buildInvalidSortFieldResponse(
            String detailMessage,
            String safeTarget,
            WebRequest request
    ) {
        ResponseEntity<RestApiResponse<Object>> response = buildValidationErrorResponse(
                detailMessage,
                "Invalid sort parameter",
                request,
                ERROR_CODE_INVALID_SORT_FIELD
        );
        RestApiResponse<Object> body = response.getBody();
        if (body != null && body.getErrors() != null && !body.getErrors().isEmpty() && safeTarget != null) {
            body.getErrors().get(0).setTarget(safeTarget);
        }
        return response;
    }

    @ExceptionHandler(InvalidDataAccessApiUsageException.class)
    public ResponseEntity<RestApiResponse<Object>> handleInvalidDataAccessApiUsageException(
            InvalidDataAccessApiUsageException ex,
            WebRequest request
    ) {
        Throwable root = rootCause(ex);
        if (root instanceof InvalidFilterPayloadException invalidFilterPayloadException) {
            String reason = normalize(invalidFilterPayloadException.getMessage());
            String detailMessage = reason != null ? reason : "Invalid filter payload.";
            return buildValidationErrorResponse(detailMessage, "Invalid payload", request, ERROR_CODE_FILTER_PAYLOAD_INVALID);
        }
        InvalidSortParameterException sortException = findCause(ex, InvalidSortParameterException.class);
        if (sortException != null) {
            return handleInvalidSortParameterException(sortException, request);
        }
        org.springframework.data.mapping.PropertyReferenceException propertyReferenceException =
                findCause(ex, org.springframework.data.mapping.PropertyReferenceException.class);
        if (propertyReferenceException != null) {
            return handlePropertyReferenceException(propertyReferenceException, request);
        }

        log.error("[GlobalExceptionHandler] InvalidDataAccessApiUsageException", ex);
        return buildInternalServerErrorResponse(request, ERROR_CODE_DATA_ACCESS_ERROR);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<RestApiResponse<Object>> handleDataIntegrityViolationException(
            DataIntegrityViolationException ex,
            WebRequest request
    ) {
        log.error("[GlobalExceptionHandler] DataIntegrityViolationException", ex);
        return buildStatusResponse(
                HttpStatus.CONFLICT,
                "Request conflicts with existing data constraints.",
                request,
                ERROR_CODE_DATA_INTEGRITY_VIOLATION
        );
    }

    /** Flushes outside Spring repositories can expose the native constraint exception directly. */
    @ExceptionHandler(org.hibernate.exception.ConstraintViolationException.class)
    public ResponseEntity<RestApiResponse<Object>> handlePersistenceConstraintViolation(
            org.hibernate.exception.ConstraintViolationException ex, WebRequest request) {
        log.warn("[GlobalExceptionHandler] Persistence constraint conflict at {}", extractUri(request));
        return buildStatusResponse(
                HttpStatus.CONFLICT,
                "Request conflicts with existing data constraints.",
                request,
                ERROR_CODE_DATA_INTEGRITY_VIOLATION
        );
    }

    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public ResponseEntity<Void> handleAsyncRequestNotUsableException(
            AsyncRequestNotUsableException ex,
            WebRequest request
    ) {
        log.debug(
                "[GlobalExceptionHandler] Client connection closed before the response could be written: {}",
                extractUri(request)
        );
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<RestApiResponse<Object>> buildValidationErrorResponse(
            String detailMessage,
            String title,
            WebRequest request,
            String errorCode
    ) {
        CustomProblemDetail customProblemDetail = new CustomProblemDetail(detailMessage);
        customProblemDetail.setStatus(HttpStatus.BAD_REQUEST);
        customProblemDetail.setTitle(title);
        customProblemDetail.setType(URI.create(RESPONSE_STATUS_VALIDATION_TYPE));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.VALIDATION);
        enrichErrorDetails(customProblemDetail, request, errorCode);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message(detailMessage)
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<RestApiResponse<Object>> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex,
            WebRequest request
    ) {
        Throwable root = rootCause(ex);
        String rootMessage = normalize(root != null ? root.getMessage() : null);
        boolean filterPayloadViolation = root instanceof InvalidFilterPayloadException;
        boolean bulkProtocolPayloadViolation = ex instanceof BulkProtocolPayloadException;
        ValueInstantiationException valueInstantiation = findCause(ex, ValueInstantiationException.class);
        String intelligenceMessage = null;
        if (valueInstantiation != null
                && valueInstantiation.getType() != null
                && valueInstantiation.getType().getRawClass() != null
                && valueInstantiation.getType().getRawClass().getName()
                        .startsWith("org.praxisplatform.intelligence.contracts.")) {
            Throwable cause = rootCause(valueInstantiation);
            if (cause instanceof IllegalArgumentException) {
                intelligenceMessage = normalize(cause.getMessage());
            }
        }

        String detailMessage;
        String errorCode;
        if (filterPayloadViolation) {
            detailMessage = rootMessage != null
                    ? rootMessage
                    : "Invalid JSON payload or payload incompatible with the filter contract.";
            errorCode = ERROR_CODE_FILTER_PAYLOAD_INVALID;
        } else if (bulkProtocolPayloadViolation) {
            detailMessage = BulkProtocolPayloadException.PUBLIC_MESSAGE;
            errorCode = ERROR_CODE_BULK_PROTOCOL_PAYLOAD_INVALID;
        } else {
            detailMessage = intelligenceMessage != null
                    ? intelligenceMessage
                    : "Invalid JSON payload or payload incompatible with the filter contract.";
            errorCode = ERROR_CODE_REQUEST_PAYLOAD_INVALID;
        }

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(detailMessage);
        customProblemDetail.setStatus(HttpStatus.BAD_REQUEST);
        customProblemDetail.setTitle("Invalid payload");
        customProblemDetail.setType(URI.create(RESPONSE_STATUS_VALIDATION_TYPE));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.VALIDATION);
        enrichErrorDetails(customProblemDetail, request, errorCode);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message(detailMessage)
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<RestApiResponse<Object>> handleMissingRequestHeader(
            MissingRequestHeaderException ex,
            WebRequest request
    ) {
        String detailMessage = "Required header is missing: " + ex.getHeaderName() + ".";
        return buildValidationErrorResponse(
                detailMessage,
                "Missing required header",
                request,
                "MISSING_REQUEST_HEADER"
        );
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<RestApiResponse<Object>> handleMissingServletRequestParameter(
            MissingServletRequestParameterException ex,
            WebRequest request
    ) {
        String detailMessage = "Required parameter is missing: " + ex.getParameterName() + ".";
        return buildValidationErrorResponse(
                detailMessage,
                "Missing required parameter",
                request,
                "MISSING_REQUEST_PARAMETER"
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<RestApiResponse<Object>> handleHttpRequestMethodNotSupported(
            HttpRequestMethodNotSupportedException ex,
            WebRequest request
    ) {
        String method = normalize(ex.getMethod());
        String detailMessage = method != null
                ? "Method '" + method + "' is not supported for this endpoint."
                : "HTTP method is not supported for this endpoint.";

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(detailMessage);
        customProblemDetail.setStatus(HttpStatus.METHOD_NOT_ALLOWED);
        customProblemDetail.setTitle("Method not allowed");
        customProblemDetail.setType(URI.create(RESPONSE_STATUS_METHOD_NOT_ALLOWED_TYPE));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.VALIDATION);
        enrichErrorDetails(customProblemDetail, request, ERROR_CODE_METHOD_NOT_ALLOWED);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message(detailMessage)
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<RestApiResponse<Object>> handleGenericException(Exception ex, WebRequest request) {
        if (isClientAbortException(ex)) {
            log.debug(
                    "[GlobalExceptionHandler] Client connection closed before the response could be written: {}",
                    extractUri(request)
            );
            return ResponseEntity.noContent().build();
        }

        ResponseStatus responseStatus = AnnotatedElementUtils.findMergedAnnotation(ex.getClass(), ResponseStatus.class);
        if (responseStatus != null) {
            HttpStatus status = responseStatus.code() != HttpStatus.INTERNAL_SERVER_ERROR
                    ? responseStatus.code()
                    : responseStatus.value();
            if (status == HttpStatus.INTERNAL_SERVER_ERROR) {
                status = HttpStatus.resolve(responseStatus.value().value());
            }
            if (status != null) {
                String reason = normalize(responseStatus.reason());
                String message = reason != null ? reason : normalize(ex.getMessage());
                return buildStatusResponse(status, message, request, null);
            }
        }
        HttpStatus frameworkStatus = resolveFrameworkStatus(ex);
        if (frameworkStatus != null) {
            return buildStatusResponse(frameworkStatus, normalize(ex.getMessage()), request, null);
        }
        log.error("[GlobalExceptionHandler] Unhandled exception", ex);
        return buildInternalServerErrorResponse(request);
    }

    private ResponseEntity<RestApiResponse<Object>> buildInternalServerErrorResponse(WebRequest request) {
        return buildInternalServerErrorResponse(request, ERROR_CODE_INTERNAL_SERVER_ERROR);
    }

    private ResponseEntity<RestApiResponse<Object>> buildInternalServerErrorResponse(
            WebRequest request,
            String errorCode
    ) {
        String errorMessage = "Internal server error. Please try again or contact support.";

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(errorMessage);
        customProblemDetail.setStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        customProblemDetail.setTitle("Internal server error");
        customProblemDetail.setType(URI.create(RESPONSE_STATUS_INTERNAL_TYPE));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.SYSTEM);
        enrichErrorDetails(customProblemDetail, request, errorCode);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message("Internal server error while processing the request.")
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }

    private ResponseEntity<RestApiResponse<Object>> buildStatusResponse(
            HttpStatus status,
            String reason,
            WebRequest request,
            String errorCode
    ) {
        String responseMessage = reason != null ? reason : defaultResponseMessage(status);
        String detailMessage = reason != null ? reason : responseMessage;

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(detailMessage);
        customProblemDetail.setStatus(status);
        customProblemDetail.setTitle(defaultProblemTitle(status));
        customProblemDetail.setType(URI.create(defaultProblemType(status)));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(resolveCategory(status));
        enrichErrorDetails(customProblemDetail, request, errorCode);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message(responseMessage)
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(status).body(response);
    }


    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<RestApiResponse<Object>> handleNoHandlerFoundException(NoHandlerFoundException ex, WebRequest request) {
        String errorMessage = String.format("Endpoint '%s' does not exist or was not found.", ex.getRequestURL());

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(errorMessage);
        customProblemDetail.setStatus(HttpStatus.NOT_FOUND);
        customProblemDetail.setTitle("Endpoint not found");
        customProblemDetail.setType(URI.create("https://example.com/probs/resource-not-found"));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.SYSTEM);
        enrichErrorDetails(customProblemDetail, request, ERROR_CODE_ENTITY_NOT_FOUND);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message("Endpoint not found")
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<RestApiResponse<Object>> handleNoResourceFoundException(NoResourceFoundException ex, WebRequest request) {
        String resourcePath = ex.getResourcePath() != null ? ex.getResourcePath() : "unknown";
        String errorMessage = String.format("Endpoint '%s' does not exist or was not found.", resourcePath);

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(errorMessage);
        customProblemDetail.setStatus(HttpStatus.NOT_FOUND);
        customProblemDetail.setTitle("Endpoint not found");
        customProblemDetail.setType(URI.create(RESPONSE_STATUS_NOT_FOUND_TYPE));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.SYSTEM);
        enrichErrorDetails(customProblemDetail, request, ERROR_CODE_ENTITY_NOT_FOUND);

        RestApiResponse<Object> response = RestApiResponse.failure(
                errorMessage,
                List.of(customProblemDetail)
        );

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
    }

    @ExceptionHandler(OpenApiResourceNotFoundException.class)
    public ResponseEntity<RestApiResponse<Object>> handleOpenApiResourceNotFoundException(
            OpenApiResourceNotFoundException ex,
            WebRequest request
    ) {
        String errorMessage = "OpenAPI resource was not found.";

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(errorMessage);
        customProblemDetail.setStatus(HttpStatus.NOT_FOUND);
        customProblemDetail.setTitle("OpenAPI resource not found");
        customProblemDetail.setType(URI.create(RESPONSE_STATUS_NOT_FOUND_TYPE));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.SYSTEM);
        enrichErrorDetails(customProblemDetail, request, ERROR_CODE_ENTITY_NOT_FOUND);

        RestApiResponse<Object> response = RestApiResponse.failure(
                errorMessage,
                List.of(customProblemDetail)
        );

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<RestApiResponse<Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex, WebRequest request) {
        String expectedType = ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "unknown";
        String errorMessage = String.format("Value '%s' is invalid for parameter '%s'. Expected type: %s.",
                ex.getValue(), ex.getName(), expectedType);

        CustomProblemDetail customProblemDetail = new CustomProblemDetail(errorMessage);
        customProblemDetail.setStatus(HttpStatus.BAD_REQUEST);
        customProblemDetail.setTitle("Invalid parameter");
        customProblemDetail.setType(URI.create("https://example.com/probs/invalid-parameter"));
        customProblemDetail.setInstance(instanceUri(request));
        customProblemDetail.setCategory(ErrorCategory.VALIDATION);
        enrichErrorDetails(customProblemDetail, request, ERROR_CODE_INVALID_PARAMETER);

        RestApiResponse<Object> response = RestApiResponse
                .builder()
                .status(RestApiResponseStatus.FAILURE)
                .message("Invalid parameter.")
                .errors(List.of(customProblemDetail))
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }


    private ErrorCategory resolveCategory(HttpStatus status) {
        if (status == null) {
            return ErrorCategory.UNKNOWN;
        }
        return switch (status) {
            case BAD_REQUEST, METHOD_NOT_ALLOWED, PAYLOAD_TOO_LARGE, UNPROCESSABLE_ENTITY -> ErrorCategory.VALIDATION;
            case UNAUTHORIZED, FORBIDDEN -> ErrorCategory.SECURITY;
            case NOT_FOUND, CONFLICT, PRECONDITION_FAILED, PRECONDITION_REQUIRED, GONE -> ErrorCategory.BUSINESS_LOGIC;
            case TOO_MANY_REQUESTS, SERVICE_UNAVAILABLE, GATEWAY_TIMEOUT, INTERNAL_SERVER_ERROR -> ErrorCategory.SYSTEM;
            default -> status.is5xxServerError() ? ErrorCategory.SYSTEM : ErrorCategory.UNKNOWN;
        };
    }

    private String defaultResponseMessage(HttpStatus status) {
        if (status == null) {
            return "Failed to process the request.";
        }
        return switch (status) {
            case BAD_REQUEST -> "Validation error.";
            case METHOD_NOT_ALLOWED -> "Method not allowed.";
            case UNAUTHORIZED -> "Authentication required.";
            case FORBIDDEN -> "Access denied.";
            case NOT_FOUND -> "Resource not found.";
            case CONFLICT -> "Request conflict.";
            case PAYLOAD_TOO_LARGE -> "Payload exceeds maximum allowed size.";
            case PRECONDITION_FAILED -> "Resource version is stale.";
            case PRECONDITION_REQUIRED -> "Resource version is required.";
            case GONE -> "Resource is no longer available.";
            case UNPROCESSABLE_ENTITY -> "Invalid entity.";
            case TOO_MANY_REQUESTS -> "Too many requests.";
            case SERVICE_UNAVAILABLE -> "Service temporarily unavailable.";
            case GATEWAY_TIMEOUT -> "Gateway timeout.";
            default -> status.is5xxServerError()
                    ? "Internal server error while processing the request."
                    : "Failed to process the request.";
        };
    }

    private String defaultProblemTitle(HttpStatus status) {
        if (status == null) {
            return "Request error";
        }
        return switch (status) {
            case BAD_REQUEST -> "Invalid request";
            case METHOD_NOT_ALLOWED -> "Method not allowed";
            case UNAUTHORIZED -> "Unauthenticated";
            case FORBIDDEN -> "Access denied";
            case NOT_FOUND -> "Resource not found";
            case CONFLICT -> "Conflict";
            case PAYLOAD_TOO_LARGE -> "Payload too large";
            case PRECONDITION_FAILED -> "Stale resource version";
            case PRECONDITION_REQUIRED -> "Resource version required";
            case GONE -> "Resource is no longer available";
            case UNPROCESSABLE_ENTITY -> "Invalid entity";
            case TOO_MANY_REQUESTS -> "Too many requests";
            case SERVICE_UNAVAILABLE -> "Service unavailable";
            case GATEWAY_TIMEOUT -> "Gateway timeout";
            default -> status.is5xxServerError() ? "Internal server error" : "Request error";
        };
    }

    private String defaultProblemType(HttpStatus status) {
        if (status == null) {
            return RESPONSE_STATUS_DEFAULT_TYPE;
        }
        return switch (status) {
            case BAD_REQUEST, PAYLOAD_TOO_LARGE, UNPROCESSABLE_ENTITY -> RESPONSE_STATUS_VALIDATION_TYPE;
            case METHOD_NOT_ALLOWED -> RESPONSE_STATUS_METHOD_NOT_ALLOWED_TYPE;
            case UNAUTHORIZED, FORBIDDEN -> RESPONSE_STATUS_SECURITY_TYPE;
            case NOT_FOUND -> RESPONSE_STATUS_NOT_FOUND_TYPE;
            case CONFLICT -> RESPONSE_STATUS_CONFLICT_TYPE;
            case PRECONDITION_FAILED, PRECONDITION_REQUIRED -> RESPONSE_STATUS_CONFLICT_TYPE;
            case GONE -> RESPONSE_STATUS_GONE_TYPE;
            case TOO_MANY_REQUESTS -> RESPONSE_STATUS_THROTTLE_TYPE;
            case SERVICE_UNAVAILABLE, GATEWAY_TIMEOUT -> RESPONSE_STATUS_UNAVAILABLE_TYPE;
            case INTERNAL_SERVER_ERROR -> RESPONSE_STATUS_INTERNAL_TYPE;
            default -> RESPONSE_STATUS_DEFAULT_TYPE;
        };
    }

    private String intelligenceProblemTitle(IntelligenceErrorCode errorCode, HttpStatus status) {
        if (errorCode == null) {
            return defaultProblemTitle(status);
        }
        return switch (errorCode) {
            case DRIFT_CIRCUIT_OPEN -> "Anchor drift circuit open";
            case NON_CONVERGENT_OPTIMIZER -> "Counterfactual optimizer did not converge";
            case INSUFFICIENT_SAMPLE_SIZE -> "Insufficient sample size";
            case K_ANONYMITY_SUPPRESSED -> "Result suppressed by k-anonymity";
            case PAYLOAD_TOO_LARGE -> "Payload too large";
            case JOB_TIMEOUT -> "Analytical job timeout";
            case CONTRACT_VERSION_MISMATCH -> "Analytical contract mismatch";
            case INTELLIGENCE_ENGINE_UNAVAILABLE -> "Intelligence engine unavailable";
            default -> defaultProblemTitle(status);
        };
    }

    private boolean isSchemaRequest(WebRequest request) {
        String uri = extractUri(request);
        return uri.contains("/schemas/filtered")
                || uri.matches(".*/schemas(?:\\?.*)?$");
    }

    private String extractUri(WebRequest request) {
        String description = request.getDescription(false);
        if (description == null || description.isBlank()) {
            return "";
        }
        String prefix = "uri=";
        int index = description.indexOf(prefix);
        if (index < 0) {
            return description;
        }
        return description.substring(index + prefix.length());
    }

    private void copyScalarExtensionIfPresent(CustomProblemDetail detail, String propertyName, Object rawValue) {
        if (detail == null || propertyName == null || rawValue == null) {
            return;
        }
        if (!(rawValue instanceof CharSequence
                || rawValue instanceof Number
                || rawValue instanceof Boolean
                || rawValue instanceof UUID
                || rawValue instanceof Enum<?>)) {
            return;
        }
        String normalized = normalize(String.valueOf(rawValue));
        if (normalized != null) {
            detail.setProperty(propertyName, normalized);
        }
    }

    private List<Object> copyNonEmptyList(Object rawValue) {
        if (!(rawValue instanceof Collection<?> collection) || collection.isEmpty()) {
            return List.of();
        }
        List<Object> copied = new ArrayList<>(collection.size());
        for (Object item : collection) {
            if (item != null) {
                copied.add(item);
            }
        }
        return copied.isEmpty() ? List.of() : List.copyOf(copied);
    }

    private List<String> extractFailureCodes(Object rawFailureCodes, Object rawFailureCode) {
        Set<String> ordered = new LinkedHashSet<>();
        if (rawFailureCodes instanceof Collection<?> collection) {
            for (Object item : collection) {
                if (item != null) {
                    String normalized = normalize(String.valueOf(item));
                    if (normalized != null) {
                        ordered.add(normalized);
                    }
                }
            }
        } else if (rawFailureCodes instanceof CharSequence cs) {
            String normalized = normalize(cs.toString());
            if (normalized != null) {
                ordered.add(normalized);
            }
        }
        if (rawFailureCode instanceof CharSequence cs) {
            String normalized = normalize(cs.toString());
            if (normalized != null) {
                ordered.add(normalized);
            }
        }
        return ordered.isEmpty() ? List.of() : List.copyOf(ordered);
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private URI instanceUri(WebRequest request) {
        String uri = normalize(extractUri(request));
        if (uri == null) {
            uri = "/";
        }
        return URI.create(uri);
    }

    private void enrichErrorDetails(CustomProblemDetail customProblemDetail, WebRequest request, String errorCode) {
        if (customProblemDetail == null) {
            return;
        }
        String normalizedCode = normalize(errorCode);
        if (normalizedCode != null) {
            customProblemDetail.setCode(normalizedCode);
        }
        String traceId = resolveTraceId(request);
        if (traceId != null) {
            customProblemDetail.setProperty("traceId", traceId);
        }
    }

    private String resolveTraceId(WebRequest request) {
        if (request instanceof ServletWebRequest servletWebRequest) {
            HttpServletRequest servletRequest = servletWebRequest.getRequest();
            if (servletRequest != null) {
                String[] headerCandidates = {"X-Request-ID", "X-Correlation-ID", "X-Trace-ID", "traceparent"};
                for (String header : headerCandidates) {
                    String value = normalize(servletRequest.getHeader(header));
                    if (value != null) {
                        return value;
                    }
                }
            }
        }

        String mdcTraceId = normalize(MDC.get("traceId"));
        if (mdcTraceId != null) {
            return mdcTraceId;
        }
        return normalize(MDC.get("X-B3-TraceId"));
    }

    private boolean isClientAbortException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String className = current.getClass().getName();
            if ("org.apache.catalina.connector.ClientAbortException".equals(className)
                    || "org.eclipse.jetty.io.EofException".equals(className)
                    || "java.io.EOFException".equals(className)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private Throwable rootCause(Throwable throwable) {
        if (throwable == null) {
            return null;
        }
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private <T extends Throwable> T findCause(Throwable throwable, Class<T> type) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth++ < 32) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            if (current.getCause() == current) {
                break;
            }
            current = current.getCause();
        }
        return null;
    }

    private HttpStatus resolveFrameworkStatus(Throwable throwable) {
        if (throwable == null) {
            return null;
        }

        Class<?> current = throwable.getClass();
        while (current != null) {
            String name = current.getName();
            if ("org.springframework.security.access.AccessDeniedException".equals(name)
                    || "org.springframework.security.authorization.AuthorizationDeniedException".equals(name)) {
                return HttpStatus.FORBIDDEN;
            }
            if ("org.springframework.security.core.AuthenticationException".equals(name)) {
                return HttpStatus.UNAUTHORIZED;
            }
            current = current.getSuperclass();
        }
        return null;
    }

}

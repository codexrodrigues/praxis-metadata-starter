package org.praxisplatform.uischema.rest.exceptionhandler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.EOFException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.bulk.BulkAuthorizationDeniedException;
import org.praxisplatform.uischema.bulk.BulkGuardDecision;
import org.praxisplatform.uischema.bulk.BulkProtocolPayloadException;
import org.praxisplatform.uischema.concurrency.ResourceVersionPreconditionException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.praxisplatform.uischema.rest.exceptionhandler.exception.InvalidFilterPayloadException;
import org.praxisplatform.uischema.rest.failure.ResourceOperationFailure;
import org.praxisplatform.uischema.rest.failure.ResourceOperationFailureException;
import org.praxisplatform.uischema.rest.failure.ResourceOperationFailureKind;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.surface.SurfaceCatalogNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.server.ResponseStatusException;
import org.springdoc.api.OpenApiResourceNotFoundException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void shouldPreserveStatusAndReasonForResponseStatusException() {
        WebRequest request = webRequest("/api/praxis/config/ai/patch/stream/start");
        ResponseStatusException exception = new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prompt vazio.");

        var response = handler.handleResponseStatusException(exception, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Prompt vazio.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(1, body.getErrors().size());
        assertEquals(HttpStatus.BAD_REQUEST.value(), body.getErrors().get(0).getStatus());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("Prompt vazio.", body.getErrors().get(0).getMessage());
        assertEquals("/api/praxis/config/ai/patch/stream/start", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldMapForbiddenToSecurityCategory() {
        WebRequest request = webRequest("/api/praxis/config/ai/patch/stream/123");
        ResponseStatusException exception = new ResponseStatusException(HttpStatus.FORBIDDEN, "Stream access denied.");

        var response = handler.handleResponseStatusException(exception, request);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("Stream access denied.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.SECURITY, body.getErrors().get(0).getCategory());
    }

    @Test
    void shouldReturnEnglishTopLevelMessageForValidationException() {
        WebRequest request = webRequest("/simple/filter");
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "payload");
        bindingResult.addError(new FieldError("payload", "name", "Name is required."));
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(null, bindingResult);

        var response = handler.handleValidationExceptions(exception, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("Validation error.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals("Name is required.", body.getErrors().get(0).getMessage());
        assertEquals("name", body.getErrors().get(0).getTarget());
    }

    @Test
    void shouldReturnEnglishTopLevelMessageForBusinessException() {
        WebRequest request = webRequest("/simple/filter");

        var response = handler.handleBusinessException(
                new org.praxisplatform.uischema.rest.exceptionhandler.exception.BusinessException("Rule violated."),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("Business rule violation.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals("Rule violated.", body.getErrors().get(0).getMessage());
        assertEquals("BUSINESS_RULE_VIOLATION", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldMaterializeGovernedDuplicateFailureWithoutLeakingPrivateCause() {
        WebRequest request = webRequest("/api/calendarios");
        ResourceOperationFailureException exception = new ResourceOperationFailureException(
                new ResourceOperationFailure(
                        ResourceOperationFailureKind.CONFLICT_DUPLICATE,
                        "CALENDARIO_DUPLICATE",
                        "A calendar event already exists for the informed key.",
                        "evento"
                ),
                new IllegalStateException("ORA-00001: PRIVATE_CONSTRAINT")
        );

        var response = handler.handleResourceOperationFailureException(exception, request);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("A calendar event already exists for the informed key.", body.getMessage());
        assertEquals("CALENDARIO_DUPLICATE", body.getErrors().getFirst().getCode());
        assertEquals("evento", body.getErrors().getFirst().getTarget());
        assertEquals(ErrorCategory.BUSINESS_LOGIC, body.getErrors().getFirst().getCategory());
        assertFalse(body.getErrors().getFirst().getProperties().containsKey("code"));
        assertFalse(body.getErrors().getFirst().getProperties().containsKey("target"));
        assertFalse(body.getErrors().getFirst().getProperties().toString().contains("PRIVATE_CONSTRAINT"));
    }

    @Test
    void shouldRejectUnexpectedFailureAsPublicFunctionalException() {
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> new ResourceOperationFailureException(ResourceOperationFailure.of(
                        ResourceOperationFailureKind.UNEXPECTED_SANITIZED,
                        "PRIVATE_FAILURE",
                        "Do not publish this."
                ))
        );
    }

    @Test
    void shouldReturnEnglishTopLevelMessageForEntityNotFound() {
        WebRequest request = webRequest("/simple/filter");

        var response = handler.handleEntityNotFoundException(
                new jakarta.persistence.EntityNotFoundException("Entity 1 was not found."),
                request
        );

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("Resource not found.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals("Entity 1 was not found.", body.getErrors().get(0).getMessage());
    }

    @Test
    void shouldKeepGenericExceptionAsInternalServerError() {
        WebRequest request = webRequest("/api/praxis/config/ai/patch/stream/start");

        var response = handler.handleGenericException(new IllegalStateException("boom"), request);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Internal server error while processing the request.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.SYSTEM, body.getErrors().get(0).getCategory());
        assertEquals("INTERNAL_SERVER_ERROR", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldPublishCanonicalResourceVersionPrecondition() {
        WebRequest request = webRequest("/api/human-resources/funcionarios/42/actions/deactivate");

        var response = handler.handleResourceVersionPrecondition(
                ResourceVersionPreconditionException.stale(),
                request
        );

        assertEquals(HttpStatus.PRECONDITION_FAILED, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("The resource has changed since it was read.", body.getMessage());
        assertEquals("STALE_RESOURCE_VERSION", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldKeepDistinctMissingAndMalformedResourceVersionContracts() {
        WebRequest request = webRequest("/api/operations/agreements/42/actions/suspend");

        var required = handler.handleResourceVersionPrecondition(
                ResourceVersionPreconditionException.required(),
                request
        );
        var invalid = handler.handleResourceVersionPrecondition(
                ResourceVersionPreconditionException.invalid(),
                request
        );

        assertEquals(HttpStatus.PRECONDITION_REQUIRED, required.getStatusCode());
        assertNotNull(required.getBody());
        assertEquals("RESOURCE_VERSION_REQUIRED", required.getBody().getErrors().getFirst().getCode());
        assertEquals(HttpStatus.BAD_REQUEST, invalid.getStatusCode());
        assertNotNull(invalid.getBody());
        assertEquals("INVALID_RESOURCE_VERSION", invalid.getBody().getErrors().getFirst().getCode());
    }

    @Test
    void shouldPublishOptimisticCollisionAsStaleResourceVersionWithoutPersistenceDetails() {
        WebRequest request = webRequest("/api/human-resources/funcionarios/42");
        var response = handler.handleOptimisticLockingFailure(
                new ObjectOptimisticLockingFailureException("SecretEntity", 42L),
                request
        );

        assertEquals(HttpStatus.PRECONDITION_FAILED, response.getStatusCode());
        var body = response.getBody();
        assertNotNull(body);
        assertEquals("STALE_RESOURCE_VERSION", body.getErrors().get(0).getCode());
        assertFalse(body.getMessage().contains("SecretEntity"));
        assertFalse(String.valueOf(body.getErrors().get(0).getDetail()).contains("SecretEntity"));
    }

    @Test
    void shouldTreatAsyncRequestNotUsableAsClientAbort() {
        WebRequest request = webRequest("/schemas/filtered");

        var response = handler.handleAsyncRequestNotUsableException(
                new AsyncRequestNotUsableException("ServletOutputStream failed to flush", new EOFException("closed")),
                request
        );

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertNull(response.getBody());
    }

    @Test
    void shouldTreatNestedClientAbortAsNoContentInGenericHandler() {
        WebRequest request = webRequest("/schemas/filtered");

        var response = handler.handleGenericException(
                new IllegalStateException("write failed", new EOFException("closed")),
                request
        );

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertNull(response.getBody());
    }

    @Test
    void shouldRespectResponseStatusAnnotationInsideGenericHandler() {
        WebRequest request = webRequest("/schemas/surfaces?resource=unknown.resource");

        var response = handler.handleGenericException(
                SurfaceCatalogNotFoundException.unknownResourceKey("unknown.resource"),
                request
        );

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Unknown surface resource key: unknown.resource", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.BUSINESS_LOGIC, body.getErrors().get(0).getCategory());
        assertEquals("/schemas/surfaces?resource=unknown.resource", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldMapIllegalArgumentExceptionToBadRequest() {
        WebRequest request = webRequest("/simple/filter");

        var response = handler.handleInvalidFilterPayloadException(
                new InvalidFilterPayloadException("BETWEEN requires at least one bound."),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("BETWEEN requires at least one bound.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("FILTER_PAYLOAD_INVALID", body.getErrors().get(0).getCode());
        assertEquals("/simple/filter", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldMapGenericIllegalArgumentExceptionToInternalServerError() {
        WebRequest request = webRequest("/simple/filter");

        var response = handler.handleIllegalArgumentException(
                new IllegalArgumentException("Erro de programação"),
                request
        );

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Internal server error while processing the request.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.SYSTEM, body.getErrors().get(0).getCategory());
        assertEquals("INTERNAL_SERVER_ERROR", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldMapSchemaIllegalArgumentExceptionWithPrefixedPathToBadRequest() {
        WebRequest request = webRequest("/api/human-resources/funcionarios/schemas");

        var response = handler.handleIllegalArgumentException(
                new IllegalArgumentException("schema inválido"),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("schema inválido", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("INVALID_PARAMETER", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldMapHttpMessageNotReadableToBadRequest() {
        WebRequest request = webRequest("/simple/filter");

        var response = handler.handleHttpMessageNotReadable(
                new HttpMessageNotReadableException("bad payload"),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Invalid JSON payload or payload incompatible with the filter contract.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("REQUEST_PAYLOAD_INVALID", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldMapMissingRequestHeaderToBadRequest() {
        WebRequest request = webRequest("/api/praxis/config/ui");

        var response = handler.handleMissingRequestHeader(
                new MissingRequestHeaderException("X-Tenant-ID", null),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Required header is missing: X-Tenant-ID.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("MISSING_REQUEST_HEADER", body.getErrors().get(0).getCode());
        assertEquals("/api/praxis/config/ui", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldMapMissingRequestParameterToBadRequest() {
        WebRequest request = webRequest("/api/praxis/config/ui");

        var response = handler.handleMissingServletRequestParameter(
                new MissingServletRequestParameterException("componentId", "String"),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Required parameter is missing: componentId.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("MISSING_REQUEST_PARAMETER", body.getErrors().get(0).getCode());
        assertEquals("/api/praxis/config/ui", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldMapHttpRequestMethodNotSupportedToMethodNotAllowed() {
        WebRequest request = webRequest("/payroll-view/1");

        var response = handler.handleHttpRequestMethodNotSupported(
                new HttpRequestMethodNotSupportedException("PUT"),
                request
        );

        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Method 'PUT' is not supported for this endpoint.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("METHOD_NOT_ALLOWED", body.getErrors().get(0).getCode());
        assertEquals("/payroll-view/1", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldMapOpenApiResourceNotFoundToNotFound() {
        WebRequest request = webRequest("/v3/api-docs/does-not-exist");

        var response = handler.handleOpenApiResourceNotFoundException(
                new OpenApiResourceNotFoundException("does-not-exist"),
                request
        );

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("OpenAPI resource was not found.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.SYSTEM, body.getErrors().get(0).getCategory());
        assertEquals("RESOURCE_NOT_FOUND", body.getErrors().get(0).getCode());
        assertEquals("/v3/api-docs/does-not-exist", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldExposeFilterPayloadRootCauseInHttpMessageNotReadable() {
        WebRequest request = webRequest("/simple/filter");

        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "bad payload",
                new InvalidFilterPayloadException("BETWEEN requires at least one bound.")
        );

        var response = handler.handleHttpMessageNotReadable(ex, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("BETWEEN requires at least one bound.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals(
                "FILTER_PAYLOAD_INVALID",
                body.getErrors().get(0).getCode()
        );
        assertEquals("/simple/filter", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldKeepGenericIllegalArgumentInHttpMessageNotReadableAsRequestPayloadInvalid() {
        WebRequest request = webRequest("/simple/filter");

        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "bad payload",
                new IllegalArgumentException("invalid enum value")
        );

        var response = handler.handleHttpMessageNotReadable(ex, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Invalid JSON payload or payload incompatible with the filter contract.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("REQUEST_PAYLOAD_INVALID", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldMapBulkProtocolPayloadExceptionToBulkProtocolPayloadInvalid() {
        WebRequest request = webRequest("/api/workforce/items/bulk/update/evaluation");

        BulkProtocolPayloadException ex =
                new BulkProtocolPayloadException(new MockHttpInputMessage(new byte[0]));

        assertNull(ex.getCause());

        var response = handler.handleHttpMessageNotReadable(ex, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals(BulkProtocolPayloadException.PUBLIC_MESSAGE, body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("BULK_PROTOCOL_PAYLOAD_INVALID", body.getErrors().get(0).getCode());
        assertEquals("/api/workforce/items/bulk/update/evaluation", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldMapInvalidDataAccessUsageWithFilterPayloadCauseToBadRequest() {
        WebRequest request = webRequest("/simple/filter");
        InvalidDataAccessApiUsageException exception = new InvalidDataAccessApiUsageException(
                "wrapped",
                new InvalidFilterPayloadException("BETWEEN requires at least one bound.")
        );

        var response = handler.handleInvalidDataAccessApiUsageException(exception, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("BETWEEN requires at least one bound.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.VALIDATION, body.getErrors().get(0).getCategory());
        assertEquals("FILTER_PAYLOAD_INVALID", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldMapInvalidDataAccessUsageWithoutFilterCauseToInternalServerError() {
        WebRequest request = webRequest("/simple/filter");
        InvalidDataAccessApiUsageException exception = new InvalidDataAccessApiUsageException("wrapped");

        var response = handler.handleInvalidDataAccessApiUsageException(exception, request);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Internal server error while processing the request.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.SYSTEM, body.getErrors().get(0).getCategory());
        assertEquals("DATA_ACCESS_ERROR", body.getErrors().get(0).getCode());
    }

    @Test
    void shouldMapDataIntegrityViolationToConflict() {
        WebRequest request = webRequest("/api/helpdesk/chamados/42");
        DataIntegrityViolationException exception = new DataIntegrityViolationException("fk violation");

        var response = handler.handleDataIntegrityViolationException(exception, request);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Request conflicts with existing data constraints.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.BUSINESS_LOGIC, body.getErrors().get(0).getCategory());
        assertEquals("DATA_INTEGRITY_VIOLATION", body.getErrors().get(0).getCode());
        assertEquals("/api/helpdesk/chamados/42", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldPropagateRequestTraceIdWhenPresent() {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest("GET", "/simple/filter");
        servletRequest.addHeader("X-Request-ID", "req-123");
        WebRequest request = new ServletWebRequest(servletRequest);

        var response = handler.handleInvalidFilterPayloadException(
                new InvalidFilterPayloadException("BETWEEN requires at least one bound."),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertNotNull(body.getErrors());
        assertEquals("req-123", body.getErrors().get(0).getProperties().get("traceId"));
    }

    @Test
    void shouldMapNoResourceFoundToNotFound() {
        WebRequest request = webRequest("/payroll-view");

        var response = handler.handleNoResourceFoundException(
                new NoResourceFoundException(HttpMethod.POST, "/payroll-view"),
                request
        );

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals("Endpoint '/payroll-view' does not exist or was not found.", body.getMessage());
        assertNotNull(body.getErrors());
        assertEquals(ErrorCategory.SYSTEM, body.getErrors().get(0).getCategory());
        assertEquals("RESOURCE_NOT_FOUND", body.getErrors().get(0).getCode());
        assertEquals("/payroll-view", body.getErrors().get(0).getInstance().toString());
    }

    @Test
    void shouldNormalizeBulkObligationChallengeAndFlattenAuthorizationMetadata() {
        WebRequest request = webRequest("/api/workforce/employees/bulk/update/confirm");
        Map<String, Object> metadata = Map.of(
                "decisionPointKey", "workforce.employees.bulk",
                "barrier", "CONFIRMATION",
                "serviceKey", "workforce-api",
                "resourceKey", "workforce.employees",
                "targetIdentity", "101",
                "failureCodes", List.of("AUTHZ_OBLIGATION_REQUIRE_APPROVAL"),
                "requiredObligations", List.of(Map.of(
                        "type", "REQUIRE_APPROVAL",
                        "parameters", Map.of(
                                "schemaVersion", "praxis.authz.require-approval/v1",
                                "approverRoles", List.of("ROLE_HR_APPROVER"),
                                "minApprovers", 1,
                                "maxReceiptAgeSeconds", 900,
                                "distinctFromCaller", true
                        )
                ))
        );
        BulkAuthorizationDeniedException ex = BulkAuthorizationDeniedException.fromDecision(
                BulkGuardDecision.denied("AUTHZ_BULK_OBLIGATION_REQUIRED", metadata),
                "CONFIRMATION"
        );

        var response = handler.handleBulkAuthorizationDenied(ex, request);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("failure", body.getStatus());
        assertEquals(1, body.getErrors().size());

        var problem = body.getErrors().getFirst();
        assertEquals(HttpStatus.FORBIDDEN.value(), problem.getStatus());
        assertEquals(ErrorCategory.SECURITY, problem.getCategory());
        assertEquals("AUTHZ_OBLIGATION_REQUIRED", problem.getCode());

        Map<String, Object> props = problem.getProperties();
        assertEquals("workforce.employees.bulk", props.get("decisionPointKey"));
        assertEquals("CONFIRMATION", props.get("barrier"));
        assertEquals("workforce-api", props.get("serviceKey"));
        assertEquals("workforce.employees", props.get("resourceKey"));
        assertEquals("101", props.get("targetIdentity"));
        assertEquals("CONFIRMATION", props.get("phase"));
        assertEquals("AUTHZ_BULK_OBLIGATION_REQUIRED", props.get("reasonCode"));
        assertEquals("AUTHZ_OBLIGATION_REQUIRE_APPROVAL", props.get("failureCode"));
        assertEquals(
                List.of("AUTHZ_OBLIGATION_REQUIRE_APPROVAL", "AUTHZ_BULK_OBLIGATION_REQUIRED"),
                props.get("failureCodes")
        );
        assertNotNull(props.get("requiredObligations"));
        assertFalse(props.containsKey("details"));
    }

    @Test
    void shouldNormalizeCodeWhenRequiredObligationsPresentEvenWithCustomBulkReasonCode() {
        WebRequest request = webRequest("/api/workforce/employees/bulk/update/evaluation");
        BulkAuthorizationDeniedException ex = BulkAuthorizationDeniedException.fromDecision(
                BulkGuardDecision.denied(
                        "AUTHZ_CUSTOM_BULK_CHALLENGE",
                        Map.of(
                                "decisionPointKey", "workforce.employees.bulk",
                                "requiredObligations", List.of(Map.of("type", "REQUIRE_JUSTIFICATION"))
                        )
                ),
                "PROPOSAL_ADMISSION"
        );

        var response = handler.handleBulkAuthorizationDenied(ex, request);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        var problem = body.getErrors().getFirst();
        assertEquals("AUTHZ_OBLIGATION_REQUIRED", problem.getCode());
        assertEquals("AUTHZ_CUSTOM_BULK_CHALLENGE", problem.getProperties().get("reasonCode"));
        assertEquals("PROPOSAL_ADMISSION", problem.getProperties().get("phase"));
    }

    @Test
    void shouldKeepOriginalCodeForNonObligationBulkDenialAndFilterUnallowlistedMetadata() {
        WebRequest request = webRequest("/api/workforce/employees/bulk/update/confirm");
        BulkAuthorizationDeniedException ex = BulkAuthorizationDeniedException.fromDecision(
                BulkGuardDecision.denied(
                        "AUTHZ_BULK_POLICY_DENIED",
                        Map.of(
                                "decisionPointKey", "workforce.employees.bulk",
                                "serviceKey", "workforce-api",
                                "resourceKey", "workforce.employees",
                                "internalRule", "secret-policy-clause"
                        )
                ),
                "CONFIRMATION"
        );

        var response = handler.handleBulkAuthorizationDenied(ex, request);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        RestApiResponse<Object> body = response.getBody();
        assertNotNull(body);
        var problem = body.getErrors().getFirst();
        assertEquals(ErrorCategory.SECURITY, problem.getCategory());
        assertEquals("AUTHZ_BULK_POLICY_DENIED", problem.getCode());
        assertEquals("workforce.employees.bulk", problem.getProperties().get("decisionPointKey"));
        assertEquals("workforce-api", problem.getProperties().get("serviceKey"));
        assertEquals("workforce.employees", problem.getProperties().get("resourceKey"));
        assertEquals("CONFIRMATION", problem.getProperties().get("phase"));
        assertFalse(problem.getProperties().containsKey("internalRule"));
        assertFalse(problem.getProperties().containsKey("requiredObligations"));
        assertFalse(problem.getProperties().containsKey("reasonCode"));
        assertFalse(problem.getProperties().toString().contains("secret-policy-clause"));
    }

    private WebRequest webRequest(String uri) {
        return new ServletWebRequest(new MockHttpServletRequest("GET", uri));
    }
}

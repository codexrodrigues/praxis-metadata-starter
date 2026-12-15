package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.annotation.JsonIgnoreType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.praxisplatform.uischema.action.ActionCollectionAtomicity;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.configuration.PraxisBulkWebAutoConfiguration;
import org.praxisplatform.uischema.controller.base.AbstractBulkGovernedResourceController;
import org.praxisplatform.uischema.extension.CustomOpenApiResolver;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.rest.exceptionhandler.ErrorCategory;
import org.praxisplatform.uischema.rest.exceptionhandler.GlobalExceptionHandler;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.service.base.BaseResourceService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.ServletWebRequest;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class BulkAuthorizationGuardTest {

    private static final String OP_UNIFORM = "employees.bulk.update";
    private static final String OP_ITEMS = "employees.bulk.update-items";
    private static final String OP_COMMAND = "employees.bulk.promote";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void contextAndDecisionRecordsAreImmutableNonLeakingAndJsonIgnored() throws Exception {
        assertThat(BulkGuardContext.class.isAnnotationPresent(JsonIgnoreType.class)).isTrue();
        assertThat(BulkGuardDecision.class.isAnnotationPresent(JsonIgnoreType.class)).isTrue();

        Set<String> mutableFields = new java.util.LinkedHashSet<>(List.of("salary", "  ", "departmentId"));
        BulkGuardContext ctx = new BulkGuardContext(
                "workforce.employees",
                OP_UNIFORM,
                BulkMode.UNIFORM_UPDATE,
                "proposal-secret-123",
                mutableFields,
                3
        );
        mutableFields.add("tampered");
        assertThat(ctx.targetFields()).containsExactly("salary", "departmentId");
        assertThatThrownBy(() -> ctx.targetFields().add("another"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(ctx.toString())
                .doesNotContain("proposal-secret-123")
                .doesNotContain("salary")
                .doesNotContain("departmentId");

        assertThatThrownBy(() -> new BulkGuardContext(" ", OP_UNIFORM, BulkMode.UNIFORM_UPDATE, null, Set.of(), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BulkGuardContext("workforce.employees", OP_UNIFORM, BulkMode.UNIFORM_UPDATE, null, Set.of(), -1))
                .isInstanceOf(IllegalArgumentException.class);

        BulkGuardDecision allowed = BulkGuardDecision.allowed();
        assertThat(allowed.isAllowed()).isTrue();
        assertThat(allowed.state()).isEqualTo(BulkGuardDecision.State.ALLOWED);
        assertThat(allowed.reasonCode()).isNull();
        assertThat(allowed.metadata()).isEmpty();

        BulkGuardDecision denied = BulkGuardDecision.denied("AUTHZ_BULK_DENIED", Map.of("secretPolicy", "rule-42"));
        assertThat(denied.isAllowed()).isFalse();
        assertThat(denied.state()).isEqualTo(BulkGuardDecision.State.DENIED);
        assertThat(denied.reasonCode()).isEqualTo("AUTHZ_BULK_DENIED");
        assertThat(denied.toString()).doesNotContain("rule-42").doesNotContain("secretPolicy");

        BulkGuardDecision unavailable = BulkGuardDecision.unavailable("AUTHZ_OPA_UNREACHABLE");
        assertThat(unavailable.isAllowed()).isFalse();
        assertThat(unavailable.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
        assertThat(unavailable.reasonCode()).isEqualTo("AUTHZ_OPA_UNREACHABLE");

        assertThatThrownBy(() -> BulkGuardDecision.denied("  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BulkGuardDecision.unavailable(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(BulkAuthorizationGuard.NOOP.authorizeProposalAdmission(ctx)).isEqualTo(BulkGuardDecision.allowed());
        assertThat(BulkAuthorizationGuard.NOOP.authorizeCohortSelection(ctx)).isEqualTo(BulkGuardDecision.allowed());
        assertThat(BulkAuthorizationGuard.NOOP.authorizeConfirmation(ctx)).isEqualTo(BulkGuardDecision.allowed());
        assertThat(BulkAuthorizationGuard.NOOP.authorizeItemExecution(ctx, "101")).isEqualTo(BulkGuardDecision.allowed());
        assertThat(ctx.targetIdentities()).isEmpty();
        assertThat(ctx.proposalGuardAttributes()).isEmpty();
        assertThat(BulkGuardDecision.allowed(null)).isSameAs(BulkGuardDecision.allowed());
        assertThat(BulkGuardDecision.allowed(Map.of())).isSameAs(BulkGuardDecision.allowed());

        // Jackson @JsonIgnoreType runtime proof: neither BulkGuardContext nor BulkGuardDecision serializes into JSON
        record Wrapper(String label, BulkGuardContext context, BulkGuardDecision decision) { }
        String json = MAPPER.writeValueAsString(new Wrapper("ok", ctx, denied));
        assertThat(json)
                .isEqualTo("{\"label\":\"ok\"}")
                .doesNotContain("proposal-secret-123")
                .doesNotContain("AUTHZ_BULK_DENIED")
                .doesNotContain("secretPolicy");

        // BulkAuthorizationDeniedException invariants & fallback defaults
        assertThatThrownBy(() -> BulkAuthorizationDeniedException.fromDecision(BulkGuardDecision.allowed(), "PROPOSAL_ADMISSION"))
                .isInstanceOf(IllegalArgumentException.class);
        BulkAuthorizationDeniedException fallbackDenied = new BulkAuthorizationDeniedException(
                BulkGuardDecision.State.DENIED, "  ", "  "
        );
        assertThat(fallbackDenied.reasonCode()).isEqualTo(BulkAuthorizationDeniedException.DEFAULT_DENIED_REASON_CODE);
        assertThat(fallbackDenied.phase()).isEqualTo("UNKNOWN");
        assertThat(fallbackDenied.httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void engineWithoutGuardRemainsRetrocompatibleAcrossAllThreePhases() {
        try (Harness harness = createHarness(null, false)) {
            BulkUniformEvaluationRequest<String, Object> request = uniformExplicitRequest("101", "102");

            BulkProposal proposal = harness.engine.evaluateUniform(OP_UNIFORM, request);
            assertThat(proposal.proposalId()).isNotBlank();

            BulkExecution execution = harness.engine.confirm(
                    OP_UNIFORM,
                    new BulkConfirmationRequest(proposal.proposalId()),
                    "idem-no-guard-1"
            );
            assertThat(execution.executionId()).isNotBlank();
            assertThat(harness.updateCalls.get()).isEqualTo(2);
        }
    }

    @Test
    void emptyObjectProviderRemainsRetrocompatibleAcrossAllThreePhases() {
        try (AnnotationConfigApplicationContext appCtx = new AnnotationConfigApplicationContext()) {
            appCtx.refresh();
            ObjectProvider<BulkAuthorizationGuard> emptyProvider = appCtx.getBeanProvider(BulkAuthorizationGuard.class);
            try (Harness harness = createHarness(emptyProvider, true)) {
                BulkProposal proposal = harness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101"));
                BulkExecution execution = harness.engine.confirm(
                        OP_UNIFORM,
                        new BulkConfirmationRequest(proposal.proposalId()),
                        "idem-empty-provider"
                );
                assertThat(execution.status()).isEqualTo(BulkExecutionStatus.COMPLETED);
                assertThat(harness.updateCalls.get()).isEqualTo(1);
            }
        }
    }

    @Test
    void allowedGuardReceivesAccurateContextAcrossUniformQueryItemsAndCommandModes() {
        List<String> phases = new ArrayList<>();
        List<BulkGuardContext> observed = new ArrayList<>();
        BulkAuthorizationGuard recordingGuard = new BulkAuthorizationGuard() {
            @Override
            public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                phases.add("ADMISSION");
                observed.add(context);
                return BulkGuardDecision.allowed();
            }

            @Override
            public BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
                phases.add("COHORT");
                observed.add(context);
                return BulkGuardDecision.allowed();
            }

            @Override
            public BulkGuardDecision authorizeConfirmation(BulkGuardContext context) {
                phases.add("CONFIRMATION");
                observed.add(context);
                return BulkGuardDecision.allowed();
            }
        };

        // 1. UNIFORM_UPDATE (EXPLICIT)
        try (Harness explicitHarness = createHarness(null, false)) {
            explicitHarness.engine.setAuthorizationGuard(recordingGuard);
            BulkProposal explicitProposal = explicitHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101", "102"));
            explicitHarness.engine.confirm(OP_UNIFORM, new BulkConfirmationRequest(explicitProposal.proposalId()), "idem-1");

            assertThat(phases).containsExactly("ADMISSION", "COHORT", "CONFIRMATION");
            assertThat(observed.get(0)).satisfies(ctx -> {
                assertThat(ctx.resourceKey()).isEqualTo("employees");
                assertThat(ctx.operationId()).isEqualTo(OP_UNIFORM);
                assertThat(ctx.mode()).isEqualTo(BulkMode.UNIFORM_UPDATE);
                assertThat(ctx.proposalId()).isNull();
                assertThat(ctx.targetFields()).containsExactly("departmentId", "salary");
                assertThat(ctx.targetCount()).isEqualTo(2);
                assertThat(ctx.targetIdentities()).containsExactly("101", "102");
            });
            assertThat(observed.get(1)).satisfies(ctx -> {
                assertThat(ctx.proposalId()).isNotBlank();
                assertThat(ctx.targetFields()).containsExactly("departmentId", "salary");
                assertThat(ctx.targetCount()).isEqualTo(2);
                assertThat(ctx.targetIdentities()).containsExactly("101", "102");
            });
            assertThat(observed.get(2)).satisfies(ctx -> {
                assertThat(ctx.proposalId()).isEqualTo(explicitProposal.proposalId());
                assertThat(ctx.targetFields()).containsExactly("departmentId", "salary");
                assertThat(ctx.targetCount()).isEqualTo(2);
                assertThat(ctx.targetIdentities()).containsExactly("101", "102");
            });
        }

        // 2. UNIFORM_UPDATE (QUERY)
        phases.clear();
        observed.clear();
        try (Harness queryHarness = createHarness(null, false)) {
            queryHarness.engine.setAuthorizationGuard(recordingGuard);
            BulkUniformEvaluationRequest<String, Object> queryRequest = new BulkUniformEvaluationRequest<>(
                    BulkExecutionMode.SYNC,
                    new BulkSelection<>(BulkSelectionMode.QUERY, null, Map.of("status", "ACTIVE"), List.of()),
                    List.of(new BulkFieldChange("departmentId", BulkChangeOperator.SET, JsonNodeFactory.instance.textNode("D2")))
            );
            BulkProposal queryProposal = queryHarness.engine.evaluateUniform(OP_UNIFORM, queryRequest);
            queryHarness.engine.confirm(OP_UNIFORM, new BulkConfirmationRequest(queryProposal.proposalId()), "idem-query");
            assertThat(phases).containsExactly("ADMISSION", "COHORT", "CONFIRMATION");
            assertThat(observed.get(0).targetCount()).isZero();
            assertThat(observed.get(0).targetIdentities()).isEmpty();
            assertThat(observed.get(1).targetCount()).isEqualTo(2);
            assertThat(observed.get(1).targetIdentities()).containsExactly("101", "102");
            assertThat(observed.get(2).targetCount()).isEqualTo(2);
            assertThat(observed.get(2).targetIdentities()).containsExactly("101", "102");
        }

        // 3. PER_ITEM_UPDATE
        phases.clear();
        observed.clear();
        try (Harness itemsHarness = createHarness(null, false)) {
            itemsHarness.engine.setAuthorizationGuard(recordingGuard);
            BulkItemEvaluationRequest<String> itemsRequest = new BulkItemEvaluationRequest<>(
                    BulkExecutionMode.SYNC,
                    List.of(
                            new BulkItemChange<>("101", "v1", List.of(
                                    new BulkFieldChange("salary", BulkChangeOperator.SET, JsonNodeFactory.instance.numberNode(5000)))),
                            new BulkItemChange<>("102", "v1", List.of(
                                    new BulkFieldChange("title", BulkChangeOperator.CLEAR, null)))
                    )
            );
            BulkProposal itemsProposal = itemsHarness.engine.evaluateItems(OP_ITEMS, itemsRequest);
            itemsHarness.engine.confirm(OP_ITEMS, new BulkConfirmationRequest(itemsProposal.proposalId()), "idem-items");
            assertThat(phases).containsExactly("ADMISSION", "COHORT", "CONFIRMATION");
            assertThat(observed.get(0).mode()).isEqualTo(BulkMode.PER_ITEM_UPDATE);
            assertThat(observed.get(0).targetFields()).containsExactlyInAnyOrder("salary", "title");
            assertThat(observed.get(0).targetCount()).isEqualTo(2);
            assertThat(observed.get(0).targetIdentities()).containsExactly("101", "102");
            assertThat(observed.get(1).targetIdentities()).containsExactly("101", "102");
            assertThat(observed.get(2).targetIdentities()).containsExactly("101", "102");
        }

        // 4. DOMAIN_COMMAND
        phases.clear();
        observed.clear();
        try (Harness cmdHarness = createHarness(null, false)) {
            cmdHarness.engine.setAuthorizationGuard(recordingGuard);
            BulkCommandEvaluationRequest<Map<String, Object>, String, Object> cmdRequest = new BulkCommandEvaluationRequest<>(
                    BulkExecutionMode.SYNC,
                    new BulkSelection<>(BulkSelectionMode.EXPLICIT, List.of(new BulkTarget<>("101", "v1")), null, null),
                    Map.of("grade", "SENIOR")
            );
            BulkProposal cmdProposal = cmdHarness.engine.evaluateDomainCommand(OP_COMMAND, cmdRequest);
            cmdHarness.engine.confirm(OP_COMMAND, new BulkConfirmationRequest(cmdProposal.proposalId()), "idem-cmd");
            assertThat(phases).containsExactly("ADMISSION", "COHORT", "CONFIRMATION");
            assertThat(observed.get(0).mode()).isEqualTo(BulkMode.DOMAIN_COMMAND);
            assertThat(observed.get(0).targetFields()).isEmpty();
            assertThat(observed.get(0).targetIdentities()).containsExactly("101");
            assertThat(observed.get(1).targetCount()).isEqualTo(1);
            assertThat(observed.get(1).targetIdentities()).containsExactly("101");
            assertThat(observed.get(2).targetIdentities()).containsExactly("101");
        }
    }

    @Test
    void deniedGuardBlocksBeforeMutationAtAdmissionCohortAndConfirmation() {
        // 1. Denied at PROPOSAL_ADMISSION: lifecycle, domain & proposal store are never touched
        try (Harness admissionHarness = createHarness(null, false)) {
            admissionHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    return BulkGuardDecision.denied("AUTHZ_BULK_ADMISSION_DENIED");
                }
            });
            assertThatThrownBy(() -> admissionHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101")))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException denied = (BulkAuthorizationDeniedException) ex;
                        assertThat(denied.state()).isEqualTo(BulkGuardDecision.State.DENIED);
                        assertThat(denied.reasonCode()).isEqualTo("AUTHZ_BULK_ADMISSION_DENIED");
                        assertThat(denied.phase()).isEqualTo("PROPOSAL_ADMISSION");
                        assertThat(denied.httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    });
            verify(admissionHarness.lifecycle, never()).requireReady(any(), any(), any());
            verifyNoInteractions(admissionHarness.domain);
            assertThat(admissionHarness.persistedProposals).isEmpty();
        }

        // 2. Denied at COHORT_SELECTION: domain.evaluate and proposal persistence never happen
        try (Harness cohortHarness = createHarness(null, false)) {
            cohortHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
                    return BulkGuardDecision.denied("AUTHZ_BULK_COHORT_DENIED");
                }
            });
            assertThatThrownBy(() -> cohortHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101")))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException denied = (BulkAuthorizationDeniedException) ex;
                        assertThat(denied.state()).isEqualTo(BulkGuardDecision.State.DENIED);
                        assertThat(denied.reasonCode()).isEqualTo("AUTHZ_BULK_COHORT_DENIED");
                        assertThat(denied.phase()).isEqualTo("COHORT_SELECTION");
                        assertThat(denied.httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    });
            verify(cohortHarness.domain, never()).evaluate(any(), any(), anyList(), any(), any());
            assertThat(cohortHarness.persistedProposals).isEmpty();
        }

        // 2b. Denied at COHORT_SELECTION in QUERY mode: domain.currentVersion and domain.evaluate are never called
        try (Harness queryCohortHarness = createHarness(null, false)) {
            queryCohortHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
                    return BulkGuardDecision.denied("AUTHZ_QUERY_COHORT_DENIED");
                }
            });
            BulkUniformEvaluationRequest<String, Object> queryRequest = new BulkUniformEvaluationRequest<>(
                    BulkExecutionMode.SYNC,
                    new BulkSelection<>(BulkSelectionMode.QUERY, null, Map.of("status", "ACTIVE"), List.of()),
                    List.of(new BulkFieldChange("departmentId", BulkChangeOperator.SET, JsonNodeFactory.instance.textNode("D2")))
            );
            assertThatThrownBy(() -> queryCohortHarness.engine.evaluateUniform(OP_UNIFORM, queryRequest))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> assertThat(((BulkAuthorizationDeniedException) ex).reasonCode())
                            .isEqualTo("AUTHZ_QUERY_COHORT_DENIED"));
            verify(queryCohortHarness.domain, never()).currentVersion(any());
            verify(queryCohortHarness.domain, never()).evaluate(any(), any(), anyList(), any(), any());
            assertThat(queryCohortHarness.persistedProposals).isEmpty();
        }

        // 3. Denied at CONFIRMATION: reserve and domain.update are never executed
        try (Harness confirmHarness = createHarness(null, false)) {
            AtomicInteger confirmAttempts = new AtomicInteger();
            confirmHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeConfirmation(BulkGuardContext context) {
                    confirmAttempts.incrementAndGet();
                    return BulkGuardDecision.denied("AUTHZ_BULK_CONFIRM_DENIED");
                }
            });
            BulkProposal proposal = confirmHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101"));
            assertThatThrownBy(() -> confirmHarness.engine.confirm(
                    OP_UNIFORM,
                    new BulkConfirmationRequest(proposal.proposalId()),
                    "idem-denied-confirm"
            ))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException denied = (BulkAuthorizationDeniedException) ex;
                        assertThat(denied.state()).isEqualTo(BulkGuardDecision.State.DENIED);
                        assertThat(denied.reasonCode()).isEqualTo("AUTHZ_BULK_CONFIRM_DENIED");
                        assertThat(denied.phase()).isEqualTo("CONFIRMATION");
                        assertThat(denied.httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    });
            assertThat(confirmAttempts.get()).isEqualTo(1);
            assertThat(confirmHarness.reserveCalls.get()).isZero();
            assertThat(confirmHarness.updateCalls.get()).isZero();
        }
    }

    @Test
    void unavailableNullAndThrowingGuardsFailClosedAndOrderedGuardsStopOnFirstRefusal() {
        // 1. Explicit UNAVAILABLE
        try (Harness unavailableHarness = createHarness(null, false)) {
            unavailableHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    return BulkGuardDecision.unavailable("AUTHZ_SIDECAR_DOWN");
                }
            });
            assertThatThrownBy(() -> unavailableHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101")))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException refused = (BulkAuthorizationDeniedException) ex;
                        assertThat(refused.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
                        assertThat(refused.reasonCode()).isEqualTo("AUTHZ_SIDECAR_DOWN");
                        assertThat(refused.httpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    });
            verifyNoInteractions(unavailableHarness.domain);
        }

        // 2. Null return fails closed as UNAVAILABLE
        try (Harness nullHarness = createHarness(null, false)) {
            nullHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
                    return null;
                }
            });
            assertThatThrownBy(() -> nullHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101")))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException refused = (BulkAuthorizationDeniedException) ex;
                        assertThat(refused.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
                        assertThat(refused.reasonCode()).isEqualTo(BulkAuthorizationDeniedException.DEFAULT_UNAVAILABLE_REASON_CODE);
                        assertThat(refused.phase()).isEqualTo("COHORT_SELECTION");
                        assertThat(refused.httpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    });
        }

        // 3. RuntimeException inside guard fails closed as UNAVAILABLE without leaking internal message
        try (Harness throwingHarness = createHarness(null, false)) {
            throwingHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeConfirmation(BulkGuardContext context) {
                    throw new IllegalStateException("internal opa socket timeout 10.0.0.99");
                }
            });
            BulkProposal proposal = throwingHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101"));
            assertThatThrownBy(() -> throwingHarness.engine.confirm(
                    OP_UNIFORM,
                    new BulkConfirmationRequest(proposal.proposalId()),
                    "idem-throw"
            ))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException refused = (BulkAuthorizationDeniedException) ex;
                        assertThat(refused.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
                        assertThat(refused.httpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                        assertThat(refused.getMessage()).doesNotContain("10.0.0.99");
                    });
            assertThat(throwingHarness.updateCalls.get()).isZero();
        }

        // 4. Ordered guards via Spring ObjectProvider stop on first refusal
        List<String> callOrder = new ArrayList<>();
        try (AnnotationConfigApplicationContext appCtx = new AnnotationConfigApplicationContext()) {
            appCtx.registerBean("secondGuard", BulkAuthorizationGuard.class, () -> new OrderedGuard(20, () -> {
                callOrder.add("second");
                return BulkGuardDecision.allowed();
            }));
            appCtx.registerBean("firstGuard", BulkAuthorizationGuard.class, () -> new OrderedGuard(10, () -> {
                callOrder.add("first");
                return BulkGuardDecision.denied("FIRST_DENIED");
            }));
            appCtx.refresh();

            try (Harness orderedHarness = createHarness(appCtx.getBeanProvider(BulkAuthorizationGuard.class), true)) {
                assertThatThrownBy(() -> orderedHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101")))
                        .isInstanceOf(BulkAuthorizationDeniedException.class)
                        .satisfies(ex -> assertThat(((BulkAuthorizationDeniedException) ex).reasonCode())
                                .isEqualTo("FIRST_DENIED"));
                assertThat(callOrder).containsExactly("first");
            }
        }
    }

    @Test
    void globalExceptionHandlerMapsDeniedTo403AndUnavailableTo503WithoutLeaks() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest("POST", "/employees/bulk/update"));

        ResponseEntity<RestApiResponse<Object>> deniedResponse = handler.handleBulkAuthorizationDenied(
                BulkAuthorizationDeniedException.fromDecision(
                        BulkGuardDecision.denied("AUTHZ_BULK_POLICY_DENIED", Map.of("internalRule", "secret")),
                        "CONFIRMATION"
                ),
                request
        );
        assertThat(deniedResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(deniedResponse.getBody()).isNotNull();
        assertThat(deniedResponse.getBody().getErrors()).singleElement().satisfies(error -> {
            assertThat(error.getCategory()).isEqualTo(ErrorCategory.SECURITY);
            assertThat(error.getCode()).isEqualTo("AUTHZ_BULK_POLICY_DENIED");
            assertThat(error.getMessage()).doesNotContain("secret");
        });

        ResponseEntity<RestApiResponse<Object>> unavailableResponse = handler.handleBulkAuthorizationDenied(
                BulkAuthorizationDeniedException.unavailable(
                        "PROPOSAL_ADMISSION",
                        new IllegalStateException("internal stack detail")
                ),
                request
        );
        assertThat(unavailableResponse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(unavailableResponse.getBody()).isNotNull();
        assertThat(unavailableResponse.getBody().getErrors()).singleElement().satisfies(error -> {
            assertThat(error.getCategory()).isEqualTo(ErrorCategory.SYSTEM);
            assertThat(error.getCode()).isEqualTo(BulkAuthorizationDeniedException.DEFAULT_UNAVAILABLE_REASON_CODE);
            assertThat(error.getMessage()).doesNotContain("internal stack detail");
        });
    }

    @Test
    void autoConfigurationBindsGuardBeanOntoNineArgEngineWithoutRegisteringNoopBean() {
        try (Harness baseHarness = createHarness(null, false)) {
            new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(PraxisBulkWebAutoConfiguration.class))
                    .withBean(ObjectMapper.class, ObjectMapper::new)
                    .withBean(BulkResourceOperationBindings.class, () -> mock(BulkResourceOperationBindings.class,
                            withSettings().mockMaker(org.mockito.MockMakers.INLINE)))
                    .withBean(CanonicalOperationResolver.class, () -> mock(CanonicalOperationResolver.class))
                    .withBean(CustomOpenApiResolver.class, () -> mock(CustomOpenApiResolver.class,
                            withSettings().mockMaker(org.mockito.MockMakers.INLINE)))
                    .withBean("testBulkGuard", BulkAuthorizationGuard.class, () -> new BulkAuthorizationGuard() {
                        @Override
                        public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                            return BulkGuardDecision.denied("AUTO_CONFIG_GUARD_DENIED");
                        }
                    })
                    .withBean("testEngine", JpaResourceBulkEngine.class, () -> baseHarness.engine)
                    .run(context -> {
                        assertThat(context).hasSingleBean(BulkAuthorizationGuard.class);
                        @SuppressWarnings("unchecked")
                        JpaResourceBulkEngine<String, Object> engine = context.getBean(JpaResourceBulkEngine.class);
                        assertThatThrownBy(() -> engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101")))
                                .isInstanceOf(BulkAuthorizationDeniedException.class)
                                .satisfies(ex -> assertThat(((BulkAuthorizationDeniedException) ex).reasonCode())
                                        .isEqualTo("AUTO_CONFIG_GUARD_DENIED"));
                    });
        }

        // Without any BulkAuthorizationGuard bean, auto-configuration must not register a competing NOOP bean
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PraxisBulkWebAutoConfiguration.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(BulkResourceOperationBindings.class, () -> mock(BulkResourceOperationBindings.class,
                        withSettings().mockMaker(org.mockito.MockMakers.INLINE)))
                .withBean(CanonicalOperationResolver.class, () -> mock(CanonicalOperationResolver.class))
                .withBean(CustomOpenApiResolver.class, () -> mock(CustomOpenApiResolver.class,
                        withSettings().mockMaker(org.mockito.MockMakers.INLINE)))
                .run(context -> assertThat(context).doesNotHaveBean(BulkAuthorizationGuard.class));
    }

    @Test
    void confirmationGuardMetadataPropagatesToItemExecutionAndCanonicalLineageMapPopulates() throws Exception {
        BulkEditableFields compiled = BulkEditableFields.compile(
                MAPPER,
                MAPPER.constructType(LineageBulkUpdateDto.class),
                MAPPER.readTree("{\"type\":\"object\",\"properties\":{\"salary\":{\"type\":\"number\"}}}"),
                io.swagger.v3.oas.models.SpecVersion.V30,
                Set.of()
        );
        assertThat(compiled.canonicalAttributeId("salary")).isEqualTo("workforce.employee.salary");

        try (Harness harness = createHarness(null, false)) {
            BulkEditableFields harnessFields = (BulkEditableFields) ReflectionTestUtils.getField(harness.engine, "fields");
            when(harnessFields.canonicalAttributeIdsByWireField())
                    .thenReturn(Map.of("salary", "workforce.employee.salary"));

            List<BulkGuardContext> observedContexts = new ArrayList<>();
            harness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    observedContexts.add(context);
                    return BulkGuardDecision.allowed();
                }

                @Override
                public BulkGuardDecision authorizeConfirmation(BulkGuardContext context) {
                    observedContexts.add(context);
                    return BulkGuardDecision.allowed(Map.of("praxis.bulk.receiptVerified", true));
                }

                @Override
                public BulkGuardDecision authorizeItemExecution(BulkGuardContext context, Object targetIdentity) {
                    observedContexts.add(context);
                    return BulkGuardDecision.allowed();
                }
            });

            BulkProposal proposal = harness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101"));
            harness.engine.confirm(OP_UNIFORM, new BulkConfirmationRequest(proposal.proposalId()), "idem-m31-prop");

            assertThat(observedContexts).hasSize(3);
            assertThat(observedContexts.get(0).proposalGuardAttributes().get("praxis.bulk.fieldMap.0"))
                    .isEqualTo("salary=workforce.employee.salary");
            assertThat(observedContexts.get(2).proposalGuardAttributes().get("praxis.bulk.receiptVerified"))
                    .isEqualTo(Boolean.TRUE);
            assertThat(observedContexts.get(2).proposalGuardAttributes().get("praxis.bulk.fieldMap.0"))
                    .isEqualTo("salary=workforce.employee.salary");
        }
    }

    static class LineageBulkUpdateDto {
        @org.praxisplatform.uischema.annotation.BulkEditable(modes = {BulkMode.UNIFORM_UPDATE, BulkMode.PER_ITEM_UPDATE})
        @org.praxisplatform.uischema.annotation.DomainLineage(attributeId = "workforce.employee.salary")
        public java.math.BigDecimal salary;
    }

    @Test
    void tenArgConstructorProviderTakesPrecedenceAndControllerAttachesGuardsToManualEngine() {
        // 1. Explicit 10-arg constructor provider cannot be overwritten by bindAuthorizationGuards / attachDefaultAuthorizationGuards
        try (AnnotationConfigApplicationContext explicitCtx = new AnnotationConfigApplicationContext();
             AnnotationConfigApplicationContext fallbackCtx = new AnnotationConfigApplicationContext()) {
            explicitCtx.registerBean("explicitGuard", BulkAuthorizationGuard.class, () -> new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    return BulkGuardDecision.denied("EXPLICIT_CTOR_GUARD");
                }
            });
            explicitCtx.refresh();

            fallbackCtx.registerBean("fallbackGuard", BulkAuthorizationGuard.class, () -> new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    return BulkGuardDecision.denied("FALLBACK_GUARD");
                }
            });
            fallbackCtx.refresh();

            try (Harness explicitHarness = createHarness(explicitCtx.getBeanProvider(BulkAuthorizationGuard.class), true)) {
                ObjectProvider<BulkAuthorizationGuard> fallbackProvider = fallbackCtx.getBeanProvider(BulkAuthorizationGuard.class);
                explicitHarness.engine.bindAuthorizationGuards(fallbackProvider);
                explicitHarness.engine.attachDefaultAuthorizationGuards(fallbackProvider);

                assertThatThrownBy(() -> explicitHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101")))
                        .isInstanceOf(BulkAuthorizationDeniedException.class)
                        .satisfies(ex -> assertThat(((BulkAuthorizationDeniedException) ex).reasonCode())
                                .isEqualTo("EXPLICIT_CTOR_GUARD"));
            }
        }

        // 2. AbstractBulkGovernedResourceController attaches bulkAuthorizationGuards to a manually created 9-arg engine
        try (AnnotationConfigApplicationContext guardCtx = new AnnotationConfigApplicationContext();
             Harness controllerHarness = createHarness(null, false)) {
            guardCtx.registerBean("controllerGuard", BulkAuthorizationGuard.class, () -> new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    return BulkGuardDecision.denied("CONTROLLER_GUARD_DENIED");
                }
            });
            guardCtx.refresh();

            @SuppressWarnings("unchecked")
            JpaResourceBulkEngine<String, GenericFilterDTO> typedEngine =
                    (JpaResourceBulkEngine<String, GenericFilterDTO>) (JpaResourceBulkEngine<?, ?>) controllerHarness.engine;
            TestBulkController controller = new TestBulkController(typedEngine);
            ReflectionTestUtils.setField(controller, "bulkAuthorizationGuards",
                    guardCtx.getBeanProvider(BulkAuthorizationGuard.class));

            @SuppressWarnings("unchecked")
            BulkUniformEvaluationRequest<?, GenericFilterDTO> request =
                    (BulkUniformEvaluationRequest<?, GenericFilterDTO>) (BulkUniformEvaluationRequest<?, ?>) uniformExplicitRequest("101");

            assertThatThrownBy(() -> controller.evaluateBulkUpdate(request))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> assertThat(((BulkAuthorizationDeniedException) ex).reasonCode())
                            .isEqualTo("CONTROLLER_GUARD_DENIED"));
            verifyNoInteractions(controllerHarness.domain);
        }
    }

    @Test
    void eightArgContextSanitizesDefensivelyCopiesAndRedactsIdentitiesAndAttributes() throws Exception {
        List<Object> mutableIdentities = new ArrayList<>();
        mutableIdentities.add("emp-101");
        mutableIdentities.add(null);
        mutableIdentities.add("emp-102");

        Map<String, Object> rawAttributes = new LinkedHashMap<>();
        rawAttributes.put("pinnedPolicySetDigest", "sha256:abc123");
        rawAttributes.put("proposalPrincipalId", "user-42");
        rawAttributes.put("proposalTenantId", "tenant-north");
        rawAttributes.put("decisionPointKey", "dp.employees.bulk");
        rawAttributes.put("authorizationRevision", "authz-rev-9");
        rawAttributes.put("maxRetries", 3);
        rawAttributes.put("exactRate", new BigDecimal("1.25"));
        rawAttributes.put("bigCounter", new BigInteger("999999999999999999999"));
        rawAttributes.put("verified", true);
        // Sensitive keys (including delimiter-evasion variants) & unsupported non-scalars must be stripped fail-closed
        rawAttributes.put("password", "s3cr3t");
        rawAttributes.put("jwtToken", "eyJ.secret.jwt");
        rawAttributes.put("clientSecret", "top-secret");
        rawAttributes.put("apiKey", "k-123");
        rawAttributes.put("api-key", "k-hyphen");
        rawAttributes.put("api.key", "k-dot");
        rawAttributes.put("private-key", "pk-hyphen");
        rawAttributes.put("session-id", "sid-hyphen");
        rawAttributes.put("raw-header", "rh-hyphen");
        rawAttributes.put("auth-header", "ah-hyphen");
        rawAttributes.put("access-key", "ak-hyphen");
        rawAttributes.put("signing-key", "sk-hyphen");
        rawAttributes.put("bearerHeader", "Bearer xyz");
        rawAttributes.put("unsafeDouble", 1.5d);
        rawAttributes.put("nestedMap", Map.of("inner", "value"));
        rawAttributes.put("nestedList", List.of("a", "b"));
        rawAttributes.put("nullValue", null);

        BulkGuardContext ctx = new BulkGuardContext(
                "workforce.employees",
                OP_UNIFORM,
                BulkMode.UNIFORM_UPDATE,
                "proposal-999",
                Set.of("salary"),
                2,
                mutableIdentities,
                rawAttributes
        );
        mutableIdentities.add("emp-tampered");
        rawAttributes.put("pinnedPolicySetDigest", "sha256:tampered");

        assertThat(ctx.targetIdentities()).containsExactly("emp-101", "emp-102");
        assertThatThrownBy(() -> ctx.targetIdentities().add("emp-999"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(ctx.proposalGuardAttributes())
                .containsEntry("pinnedPolicySetDigest", "sha256:abc123")
                .containsEntry("proposalPrincipalId", "user-42")
                .containsEntry("proposalTenantId", "tenant-north")
                .containsEntry("decisionPointKey", "dp.employees.bulk")
                .containsEntry("authorizationRevision", "authz-rev-9")
                .containsEntry("maxRetries", 3)
                .containsEntry("exactRate", new BigDecimal("1.25"))
                .containsEntry("bigCounter", new BigInteger("999999999999999999999"))
                .containsEntry("verified", true)
                .doesNotContainKeys("password", "jwtToken", "clientSecret", "apiKey",
                        "api-key", "api.key", "private-key", "session-id",
                        "raw-header", "auth-header", "access-key", "signing-key",
                        "bearerHeader", "unsafeDouble", "nestedMap", "nestedList", "nullValue");
        assertThatThrownBy(() -> ctx.proposalGuardAttributes().put("extra", "v"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(ctx.toString())
                .doesNotContain("proposal-999")
                .doesNotContain("emp-101")
                .doesNotContain("emp-102")
                .doesNotContain("sha256:abc123")
                .doesNotContain("user-42")
                .doesNotContain("tenant-north");

        record Wrapper(String status, BulkGuardContext guardContext) { }
        String json = MAPPER.writeValueAsString(new Wrapper("ok", ctx));
        assertThat(json)
                .isEqualTo("{\"status\":\"ok\"}")
                .doesNotContain("emp-101")
                .doesNotContain("sha256:abc123");

        // Legacy guard that does not override authorizeItemExecution remains allowed
        BulkAuthorizationGuard legacyGuard = new BulkAuthorizationGuard() {
            @Override
            public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                return BulkGuardDecision.allowed();
            }
        };
        try (Harness legacyHarness = createHarness(null, false)) {
            legacyHarness.engine.setAuthorizationGuard(legacyGuard);
            BulkProposal proposal = legacyHarness.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101"));
            BulkExecution execution = legacyHarness.engine.confirm(
                    OP_UNIFORM, new BulkConfirmationRequest(proposal.proposalId()), "idem-legacy-item-hook");
            assertThat(execution.status()).isEqualTo(BulkExecutionStatus.COMPLETED);
            assertThat(legacyHarness.updateCalls.get()).isEqualTo(1);
        }
    }

    @Test
    void twoPhaseGuardAttributesAndTargetIdentitiesSurviveCodecPersistenceAcrossReplicas() {
        Map<UUID, EncodedEvaluationRow> sharedDatabase = new ConcurrentHashMap<>();

        // Replica A: evaluates proposal and persists encoded evaluation bytes
        try (Harness replicaA = createHarnessWithEncodedPersistence(sharedDatabase)) {
            BulkAuthorizationGuard replicaAGuard = new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    assertThat(context.proposalId()).isNull();
                    assertThat(context.targetIdentities()).containsExactly("101", "102");
                    assertThat(context.proposalGuardAttributes()).isEmpty();
                    return BulkGuardDecision.allowed(Map.of(
                            "pinnedPolicySetDigest", "sha256:policy-v1",
                            "proposalPrincipalId", "alice-admin",
                            "proposalTenantId", "tenant-alpha",
                            "jwtToken", "must-be-filtered"
                    ));
                }

                @Override
                public BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
                    assertThat(context.proposalId()).isNotBlank();
                    assertThat(context.targetIdentities()).containsExactly("101", "102");
                    assertThat(context.proposalGuardAttributes())
                            .containsEntry("pinnedPolicySetDigest", "sha256:policy-v1")
                            .containsEntry("proposalPrincipalId", "alice-admin")
                            .containsEntry("proposalTenantId", "tenant-alpha")
                            .doesNotContainKey("jwtToken");
                    return BulkGuardDecision.allowed(Map.of(
                            "pinnedPolicySetDigest", "sha256:policy-v2",
                            "cohortRevision", "cohort-rev-7"
                    ));
                }
            };
            replicaA.engine.setAuthorizationGuard(replicaAGuard);
            BulkProposal evaluated = replicaA.engine.evaluateUniform(OP_UNIFORM, uniformExplicitRequest("101", "102"));
            assertThat(evaluated.proposalId()).isNotBlank();
            UUID proposalId = UUID.fromString(evaluated.proposalId());
            EncodedEvaluationRow persistedRow = sharedDatabase.get(proposalId);
            assertThat(persistedRow).isNotNull();

            // Tampering persisted guardAttributes must fail codec verification without leaking payload
            String encodedJson = new String(persistedRow.payload(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(encodedJson).contains("guardAttributes").contains("sha256:policy-v2");
            String tamperedJson = encodedJson.replace("alice-admin", "mallory-admin");
            assertThatThrownBy(() -> BulkEvaluationStorageCodec.decode(
                    persistedRow.proposal(),
                    tamperedJson.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    persistedRow.fingerprint()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Invalid protected evaluation content")
                    .hasNoCause();

            // Snapshot matchesCurrentEvidence still holds when guardAttributes are present
            BulkEvaluationSnapshot decoded = BulkEvaluationStorageCodec.decode(
                    persistedRow.proposal(), persistedRow.payload(), persistedRow.fingerprint());
            assertThat(decoded.matchesCurrentEvidence(
                    persistedRow.proposal().snapshot().context(),
                    decoded.evaluatedAt().plusSeconds(1),
                    decoded.targets(),
                    decoded.governance())).isTrue();

            // Replica B: completely separate engine instance with empty local state confirms proposal
            try (Harness replicaB = createHarnessWithEncodedPersistence(sharedDatabase)) {
                List<BulkGuardContext> confirmationContexts = new ArrayList<>();
                List<Object> itemIdentities = new ArrayList<>();
                replicaB.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                    @Override
                    public BulkGuardDecision authorizeConfirmation(BulkGuardContext context) {
                        confirmationContexts.add(context);
                        return BulkGuardDecision.allowed();
                    }

                    @Override
                    public BulkGuardDecision authorizeItemExecution(BulkGuardContext context, Object targetIdentity) {
                        confirmationContexts.add(context);
                        itemIdentities.add(targetIdentity);
                        return BulkGuardDecision.allowed();
                    }
                });

                BulkExecution execution = replicaB.engine.confirm(
                        OP_UNIFORM, new BulkConfirmationRequest(evaluated.proposalId()), "idem-replica-b");
                assertThat(execution.status()).isEqualTo(BulkExecutionStatus.COMPLETED);
                assertThat(replicaB.updateCalls.get()).isEqualTo(2);
                assertThat(itemIdentities).containsExactly("101", "102");
                assertThat(confirmationContexts).hasSize(3);
                for (BulkGuardContext ctx : confirmationContexts) {
                    assertThat(ctx.proposalId()).isEqualTo(evaluated.proposalId());
                    assertThat(ctx.targetIdentities()).containsExactly("101", "102");
                    assertThat(ctx.proposalGuardAttributes())
                            .containsEntry("pinnedPolicySetDigest", "sha256:policy-v2")
                            .containsEntry("proposalPrincipalId", "alice-admin")
                            .containsEntry("proposalTenantId", "tenant-alpha")
                            .containsEntry("cohortRevision", "cohort-rev-7")
                            .doesNotContainKey("jwtToken");
                }
            }
        }

        // QUERY mode: admission has empty targetIdentities, cohort & confirmation carry resolved IDs
        sharedDatabase.clear();
        try (Harness queryHarness = createHarnessWithEncodedPersistence(sharedDatabase)) {
            List<BulkGuardContext> observed = new ArrayList<>();
            queryHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    observed.add(context);
                    return BulkGuardDecision.allowed(Map.of("proposalPrincipalId", "query-actor"));
                }

                @Override
                public BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
                    observed.add(context);
                    return BulkGuardDecision.allowed(Map.of("cohortDigest", "q-cohort-1"));
                }

                @Override
                public BulkGuardDecision authorizeConfirmation(BulkGuardContext context) {
                    observed.add(context);
                    return BulkGuardDecision.allowed();
                }
            });
            BulkUniformEvaluationRequest<String, Object> queryRequest = new BulkUniformEvaluationRequest<>(
                    BulkExecutionMode.SYNC,
                    new BulkSelection<>(BulkSelectionMode.QUERY, null, Map.of("status", "ACTIVE"), List.of()),
                    List.of(new BulkFieldChange("departmentId", BulkChangeOperator.SET,
                            JsonNodeFactory.instance.textNode("D2")))
            );
            BulkProposal queryProposal = queryHarness.engine.evaluateUniform(OP_UNIFORM, queryRequest);
            queryHarness.engine.confirm(
                    OP_UNIFORM, new BulkConfirmationRequest(queryProposal.proposalId()), "idem-query-replica");
            assertThat(observed).hasSize(3);
            assertThat(observed.get(0).targetIdentities()).isEmpty();
            assertThat(observed.get(0).targetCount()).isZero();
            assertThat(observed.get(1).targetIdentities()).containsExactly("101", "102");
            assertThat(observed.get(1).proposalGuardAttributes())
                    .containsExactlyInAnyOrderEntriesOf(Map.of("proposalPrincipalId", "query-actor"));
            assertThat(observed.get(2).targetIdentities()).containsExactly("101", "102");
            assertThat(observed.get(2).proposalGuardAttributes())
                    .containsExactlyInAnyOrderEntriesOf(Map.of(
                            "proposalPrincipalId", "query-actor",
                            "cohortDigest", "q-cohort-1"));
        }
    }

    @Test
    void authorizeItemExecutionFailsClosedBeforeItemMutationAcrossUniformCommandAndOrderedGuards() {
        // 1. DENIED on second item ("102") updates only "101" and aborts before mutating "102"
        List<String> mutatedIds = new ArrayList<>();
        try (Harness itemDeniedHarness = createHarness(null, false)) {
            Mockito.doAnswer(inv -> {
                mutatedIds.add(inv.getArgument(0));
                return null;
            }).when(itemDeniedHarness.domain).update(anyString(), anyString(), any(), any());
            itemDeniedHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeItemExecution(BulkGuardContext context, Object targetIdentity) {
                    assertThat(context.targetIdentities()).containsExactly("101", "102");
                    if ("102".equals(targetIdentity)) {
                        return BulkGuardDecision.denied("AUTHZ_ITEM_SCOPE_DENIED");
                    }
                    return BulkGuardDecision.allowed();
                }
            });
            BulkProposal proposal = itemDeniedHarness.engine.evaluateUniform(
                    OP_UNIFORM, uniformExplicitRequest("101", "102"));
            assertThatThrownBy(() -> itemDeniedHarness.engine.confirm(
                    OP_UNIFORM, new BulkConfirmationRequest(proposal.proposalId()), "idem-item-denied"))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException refused = (BulkAuthorizationDeniedException) ex;
                        assertThat(refused.state()).isEqualTo(BulkGuardDecision.State.DENIED);
                        assertThat(refused.reasonCode()).isEqualTo("AUTHZ_ITEM_SCOPE_DENIED");
                        assertThat(refused.phase()).isEqualTo("ITEM_EXECUTION");
                        assertThat(refused.httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    });
            assertThat(mutatedIds).containsExactly("101");
        }

        // 2. UNAVAILABLE, null, and throwing RuntimeException fail closed without leaking or mutating
        for (String variant : List.of("UNAVAILABLE", "NULL", "THROW")) {
            try (Harness failureHarness = createHarness(null, false)) {
                failureHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                    @Override
                    public BulkGuardDecision authorizeItemExecution(BulkGuardContext context, Object targetIdentity) {
                        return switch (variant) {
                            case "UNAVAILABLE" -> BulkGuardDecision.unavailable("AUTHZ_ITEM_OPA_DOWN");
                            case "NULL" -> null;
                            default -> throw new IllegalStateException("secret-item-stack 10.20.30.40");
                        };
                    }
                });
                BulkProposal proposal = failureHarness.engine.evaluateUniform(
                        OP_UNIFORM, uniformExplicitRequest("101"));
                assertThatThrownBy(() -> failureHarness.engine.confirm(
                        OP_UNIFORM, new BulkConfirmationRequest(proposal.proposalId()), "idem-item-" + variant))
                        .isInstanceOf(BulkAuthorizationDeniedException.class)
                        .satisfies(ex -> {
                            BulkAuthorizationDeniedException refused = (BulkAuthorizationDeniedException) ex;
                            assertThat(refused.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
                            assertThat(refused.phase()).isEqualTo("ITEM_EXECUTION");
                            assertThat(refused.httpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                            assertThat(refused.getMessage()).doesNotContain("10.20.30.40");
                        });
                assertThat(failureHarness.updateCalls.get()).isZero();
            }
        }

        // 3. Ordered guards stop on first refusal in authorizeItemExecution
        List<String> itemOrder = new ArrayList<>();
        try (AnnotationConfigApplicationContext appCtx = new AnnotationConfigApplicationContext()) {
            appCtx.registerBean("secondItemGuard", BulkAuthorizationGuard.class,
                    () -> new OrderedItemGuard(20, id -> {
                        itemOrder.add("second:" + id);
                        return BulkGuardDecision.allowed();
                    }));
            appCtx.registerBean("firstItemGuard", BulkAuthorizationGuard.class,
                    () -> new OrderedItemGuard(10, id -> {
                        itemOrder.add("first:" + id);
                        return BulkGuardDecision.denied("FIRST_ITEM_DENIED");
                    }));
            appCtx.refresh();
            try (Harness orderedItemHarness = createHarness(appCtx.getBeanProvider(BulkAuthorizationGuard.class), true)) {
                BulkProposal proposal = orderedItemHarness.engine.evaluateUniform(
                        OP_UNIFORM, uniformExplicitRequest("101"));
                assertThatThrownBy(() -> orderedItemHarness.engine.confirm(
                        OP_UNIFORM, new BulkConfirmationRequest(proposal.proposalId()), "idem-ordered-item"))
                        .isInstanceOf(BulkAuthorizationDeniedException.class)
                        .satisfies(ex -> assertThat(((BulkAuthorizationDeniedException) ex).reasonCode())
                                .isEqualTo("FIRST_ITEM_DENIED"));
                assertThat(itemOrder).containsExactly("first:101");
                assertThat(orderedItemHarness.updateCalls.get()).isZero();
            }
        }

        // 4. DOMAIN_COMMAND also enforces authorizeItemExecution before command.execute(...)
        try (Harness cmdHarness = createHarness(null, false)) {
            cmdHarness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeItemExecution(BulkGuardContext context, Object targetIdentity) {
                    return BulkGuardDecision.denied("CMD_ITEM_DENIED");
                }
            });
            BulkCommandEvaluationRequest<Map<String, Object>, String, Object> cmdRequest =
                    new BulkCommandEvaluationRequest<>(
                            BulkExecutionMode.SYNC,
                            new BulkSelection<>(BulkSelectionMode.EXPLICIT,
                                    List.of(new BulkTarget<>("101", "v1")), null, null),
                            Map.of("grade", "SENIOR")
                    );
            BulkProposal cmdProposal = cmdHarness.engine.evaluateDomainCommand(OP_COMMAND, cmdRequest);
            assertThatThrownBy(() -> cmdHarness.engine.confirm(
                    OP_COMMAND, new BulkConfirmationRequest(cmdProposal.proposalId()), "idem-cmd-item-denied"))
                    .isInstanceOf(BulkAuthorizationDeniedException.class)
                    .satisfies(ex -> {
                        BulkAuthorizationDeniedException refused = (BulkAuthorizationDeniedException) ex;
                        assertThat(refused.reasonCode()).isEqualTo("CMD_ITEM_DENIED");
                        assertThat(refused.phase()).isEqualTo("ITEM_EXECUTION");
                    });
            assertThat(cmdHarness.updateCalls.get()).isZero();
        }
    }

    @Test
    void proposalGuardAttributesAndContextNeverLeakIntoControllerHttpJsonResponses() throws Exception {
        try (Harness harness = createHarness(null, false)) {
            harness.engine.setAuthorizationGuard(new BulkAuthorizationGuard() {
                @Override
                public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
                    return BulkGuardDecision.allowed(Map.of(
                            "pinnedPolicySetDigest", "sha256:sentinel-policy-digest-value",
                            "proposalPrincipalId", "sentinel-principal-value",
                            "proposalTenantId", "sentinel-tenant-value"
                    ));
                }

                @Override
                public BulkGuardDecision authorizeCohortSelection(BulkGuardContext context) {
                    return BulkGuardDecision.allowed(Map.of(
                            "cohortMarker", "sentinel-cohort-marker-value"
                    ));
                }
            });

            CanonicalOperationResolver resolver = mock(CanonicalOperationResolver.class);
            when(resolver.resolveByOperationId(anyString())).thenAnswer(inv -> {
                String opId = inv.getArgument(0);
                return Optional.of(new CanonicalOperationRef("admin", opId, "/api/workforce/employees/bulk", "GET"));
            });

            @SuppressWarnings("unchecked")
            BaseResourceService<Object, String, GenericFilterDTO, Object, Object> service =
                    mock(BaseResourceService.class);
            when(service.getDatasetVersion()).thenReturn(Optional.of("1"));

            @SuppressWarnings("unchecked")
            JpaResourceBulkEngine<String, GenericFilterDTO> typedEngine =
                    (JpaResourceBulkEngine<String, GenericFilterDTO>) (JpaResourceBulkEngine<?, ?>) harness.engine;
            TestBulkController controller = new TestBulkController(typedEngine, service);
            ReflectionTestUtils.setField(controller, "bulkOperations", resolver);

            RequestContextHolder.setRequestAttributes(
                    new ServletRequestAttributes(new MockHttpServletRequest("POST", "/api/workforce/employees")));
            try {
                @SuppressWarnings("unchecked")
                BulkUniformEvaluationRequest<?, GenericFilterDTO> evalRequest =
                        (BulkUniformEvaluationRequest<?, GenericFilterDTO>) (BulkUniformEvaluationRequest<?, ?>)
                                uniformExplicitRequest("101", "102");
                ResponseEntity<RestApiResponse<BulkProposal>> proposalResponse =
                        controller.evaluateBulkUpdate(evalRequest);
                assertThat(proposalResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(proposalResponse.getBody()).isNotNull();

                String proposalId = proposalResponse.getBody().getData().proposalId();
                ResponseEntity<RestApiResponse<BulkExecution>> executionResponse =
                        controller.confirmBulkUpdate(new BulkConfirmationRequest(proposalId), "idem-http-no-leak");
                assertThat(executionResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(executionResponse.getBody()).isNotNull();

                ObjectMapper jsonMapper = MAPPER.copy().findAndRegisterModules();
                String proposalJson = jsonMapper.writeValueAsString(proposalResponse.getBody());
                String executionJson = jsonMapper.writeValueAsString(executionResponse.getBody());
                for (String payload : List.of(proposalJson, executionJson)) {
                    assertThat(payload)
                            .doesNotContain("proposalGuardAttributes")
                            .doesNotContain("guardAttributes")
                            .doesNotContain("pinnedPolicySetDigest")
                            .doesNotContain("proposalPrincipalId")
                            .doesNotContain("proposalTenantId")
                            .doesNotContain("cohortMarker")
                            .doesNotContain("sentinel-policy-digest-value")
                            .doesNotContain("sentinel-principal-value")
                            .doesNotContain("sentinel-tenant-value")
                            .doesNotContain("sentinel-cohort-marker-value")
                            .doesNotContain("targetIdentities")
                            .doesNotContain("BulkGuardContext");
                }
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }
        }
    }

    @ApiResource(value = "/api/workforce/employees", resourceKey = "employees")
    @BulkResourceOperations
    private static final class TestBulkController
            extends AbstractBulkGovernedResourceController<Object, String, GenericFilterDTO, Object, Object> {
        private final JpaResourceBulkEngine<String, GenericFilterDTO> engine;
        private final BaseResourceService<Object, String, GenericFilterDTO, Object, Object> service;

        private TestBulkController(JpaResourceBulkEngine<String, GenericFilterDTO> engine) {
            this(engine, null);
        }

        private TestBulkController(
                JpaResourceBulkEngine<String, GenericFilterDTO> engine,
                BaseResourceService<Object, String, GenericFilterDTO, Object, Object> service
        ) {
            this.engine = engine;
            this.service = service;
        }

        @Override
        protected BaseResourceService<Object, String, GenericFilterDTO, Object, Object> getService() {
            return service;
        }

        @Override
        protected String getResponseId(Object dto) {
            return null;
        }

        @Override
        protected JpaResourceBulkEngine<String, GenericFilterDTO> getBulkEngine() {
            return engine;
        }
    }

    private static BulkUniformEvaluationRequest<String, Object> uniformExplicitRequest(String... ids) {
        List<BulkTarget<String>> targets = java.util.Arrays.stream(ids)
                .map(id -> new BulkTarget<>(id, "v1"))
                .toList();
        return new BulkUniformEvaluationRequest<>(
                BulkExecutionMode.SYNC,
                new BulkSelection<>(BulkSelectionMode.EXPLICIT, targets, null, null),
                List.of(
                        new BulkFieldChange("departmentId", BulkChangeOperator.SET, JsonNodeFactory.instance.textNode("D2")),
                        new BulkFieldChange("salary", BulkChangeOperator.SET, JsonNodeFactory.instance.numberNode(9500))
                )
        );
    }

    private static Harness createHarness(ObjectProvider<BulkAuthorizationGuard> provider, boolean useTenArgCtor) {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        BulkExecutionInfrastructure infrastructure = mock(BulkExecutionInfrastructure.class,
                withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        when(infrastructure.namespace()).thenReturn("ns-test");
        when(infrastructure.deploymentId()).thenReturn("dep-test");
        when(infrastructure.transactionManager()).thenReturn(txManager);

        BulkEditableFields fields = mock(BulkEditableFields.class,
                withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        when(fields.writableFields(any())).thenReturn(Set.of("departmentId", "salary", "title"));
        when(fields.clearableFields(any())).thenReturn(Set.of("title"));
        when(fields.canonicalAttributeIdsByWireField()).thenReturn(Map.of());

        BulkOperationControlExpectation expectation = new BulkOperationControlExpectation(
                1L, "sha256:" + "a".repeat(64), "rev-1"
        );
        BulkOperationLifecycle.ReadyAdmission admission = mock(BulkOperationLifecycle.ReadyAdmission.class,
                withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        when(admission.matchesScope(any())).thenReturn(true);
        when(admission.matchesCodec(any())).thenReturn(true);
        when(admission.editableFields()).thenReturn(fields);
        when(admission.maxTargets()).thenReturn(100);
        when(admission.expectation()).thenReturn(expectation);

        BulkOperationLifecycle lifecycle = mock(BulkOperationLifecycle.class,
                withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        when(lifecycle.requireReady(any(), any(), any())).thenAnswer(inv -> {
            BulkOperationControlIdentity id = inv.getArgument(0);
            BulkMode resolvedMode = switch (id.confirmationOperationId()) {
                case OP_ITEMS -> BulkMode.PER_ITEM_UPDATE;
                case OP_COMMAND -> BulkMode.DOMAIN_COMMAND;
                default -> BulkMode.UNIFORM_UPDATE;
            };
            Set<BulkSelectionMode> selectionModes = resolvedMode == BulkMode.UNIFORM_UPDATE
                    ? Set.of(BulkSelectionMode.EXPLICIT, BulkSelectionMode.QUERY)
                    : Set.of(BulkSelectionMode.EXPLICIT);
            BulkOperationalProfile profile = new BulkOperationalProfile(
                    Set.of(resolvedMode),
                    Set.of(BulkExecutionMode.SYNC),
                    selectionModes,
                    100,
                    4096,
                    Duration.ofMinutes(10),
                    Duration.ofSeconds(5)
            );
            when(admission.mode()).thenReturn(resolvedMode);
            when(admission.profile()).thenReturn(profile);
            return admission;
        });

        @SuppressWarnings("unchecked")
        BulkDomainResourceAdapter<String, Object> domain = mock(BulkDomainResourceAdapter.class);
        when(domain.readFilter(any())).thenReturn(Map.of());
        when(domain.selectBulkIdentities(any(), any(), any(), anyInt())).thenAnswer(inv -> {
            @SuppressWarnings("unchecked")
            java.util.Collection<String> included = (java.util.Collection<String>) inv.getArgument(1);
            if (included != null) {
                return List.copyOf(included);
            }
            return List.of("101", "102");
        });
        when(domain.currentVersion(anyString())).thenReturn("v1");
        when(domain.evaluate(anyString(), anyString(), anyList(), any(), any())).thenAnswer(inv ->
                new BulkDomainResourceAdapter.Candidate("v1", MAPPER.createObjectNode(), MAPPER.createObjectNode()));

        AtomicInteger updateCalls = new AtomicInteger();
        Mockito.doAnswer(inv -> {
            updateCalls.incrementAndGet();
            return null;
        }).when(domain).update(anyString(), anyString(), any(), any());

        BulkDomainCommandAdapter<String> command = new BulkDomainCommandAdapter<>() {
            @Override
            public BulkDomainResourceAdapter.Candidate evaluate(String id, String expectedVersion, JsonNode parameters) {
                return new BulkDomainResourceAdapter.Candidate("v1", MAPPER.createObjectNode(), MAPPER.createObjectNode());
            }

            @Override
            public void execute(String id, String expectedVersion, JsonNode evaluatedPlan) {
                updateCalls.incrementAndGet();
            }
        };

        BulkResourcePolicy policy = new BulkResourcePolicy() {
            @Override
            public BulkFingerprintContext context(String confirmationOperationId) {
                String method = OP_COMMAND.equals(confirmationOperationId) ? "POST" : "PATCH";
                return new BulkFingerprintContext(
                        "ns-test",
                        "subject-1",
                        "employees",
                        new CanonicalOperationRef("admin", confirmationOperationId, "/employees/bulk", method),
                        "schema-v1",
                        ActionCollectionAtomicity.PER_ITEM
                );
            }

            @Override
            public void authorize(BulkFingerprintContext context) { }

            @Override
            public BulkEvaluationGovernance evaluateGovernance(BulkFingerprintContext context) {
                return new BulkEvaluationGovernance("eval-v1", "auth-v1", List.of());
            }

            @Override
            public BulkUnitAdmission admit(BulkExecutionUnit unit) {
                return BulkUnitAdmission.admit();
            }

            @Override
            public BulkReadAuthorizationProvider readAuthorization(String confirmationOperationId) {
                return mock(BulkReadAuthorizationProvider.class);
            }

            @Override
            public BulkProposalProjectionProvider proposalProjection(String confirmationOperationId) {
                return mock(BulkProposalProjectionProvider.class);
            }

            @Override
            public List<BulkPreviewProjection.PublicDiagnostic> publicDiagnostics(String confirmationOperationId) {
                return List.of();
            }
        };

        BulkReadCursorConfiguration cursors = mock(BulkReadCursorConfiguration.class,
                withSettings().mockMaker(org.mockito.MockMakers.INLINE));

        JpaResourceBulkEngine<String, Object> engine = useTenArgCtor
                ? new JpaResourceBulkEngine<>(
                        infrastructure, lifecycle, domain, BulkIdentityCodecs.strings(),
                        fields, MAPPER, policy, cursors, Map.of(OP_COMMAND, command), provider)
                : new JpaResourceBulkEngine<>(
                        infrastructure, lifecycle, domain, BulkIdentityCodecs.strings(),
                        fields, MAPPER, policy, cursors, Map.of(OP_COMMAND, command));

        Map<UUID, BulkEvaluationSnapshot> persistedProposals = new ConcurrentHashMap<>();
        JdbcBulkProposalStore proposalStore = mock(JdbcBulkProposalStore.class,
                withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        when(proposalStore.captureAndInsertEvaluated(any(), any(), any(), any(), any())).thenAnswer(inv -> {
            BulkStoredProposal stored = inv.getArgument(1);
            @SuppressWarnings("unchecked")
            java.util.function.BiFunction<java.sql.Connection, Supplier<Duration>, BulkEvaluationSnapshot> captureFn =
                    (java.util.function.BiFunction<java.sql.Connection, Supplier<Duration>, BulkEvaluationSnapshot>) inv.getArgument(2);
            BulkEvaluationSnapshot snapshot = captureFn.apply(null, () -> Duration.ofSeconds(30));
            persistedProposals.put(stored.id(), snapshot);
            return snapshot;
        });
        when(proposalStore.findEvaluation(any(), any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(1);
            return Optional.ofNullable(persistedProposals.get(id));
        });

        AtomicInteger reserveCalls = new AtomicInteger();
        JdbcBulkDurableExecution executionStore = mock(JdbcBulkDurableExecution.class,
                withSettings().mockMaker(org.mockito.MockMakers.INLINE));
        Map<UUID, BulkEvaluationSnapshot> reservedSnapshots = new ConcurrentHashMap<>();
        when(executionStore.reserve(any(), any(), anyString(), anyString(), anyString(), any(Supplier.class)))
                .thenAnswer(inv -> {
                    reserveCalls.incrementAndGet();
                    UUID proposalId = inv.getArgument(1);
                    UUID execId = UUID.randomUUID();
                    BulkEvaluationSnapshot retained = persistedProposals.get(proposalId);
                    reservedSnapshots.put(execId, retained);
                    BulkExecutionReservation reservation = mock(BulkExecutionReservation.class,
                            withSettings().mockMaker(org.mockito.MockMakers.INLINE));
                    when(reservation.executionId()).thenReturn(execId);
                    return reservation;
                });
        Mockito.doAnswer(inv -> {
            BulkExecutionReservation reservation = inv.getArgument(0);
            BulkUnitMutationCallback mutator = inv.getArgument(2);
            BulkEvaluationSnapshot retained = reservedSnapshots.get(reservation.executionId());
            int idx = 0;
            for (BulkTargetEvidence<?> target : retained.targets()) {
                BulkExecutionUnit unit = mock(BulkExecutionUnit.class,
                        withSettings().mockMaker(org.mockito.MockMakers.INLINE));
                when(unit.originalIntent()).thenReturn(retained.proposal().snapshot());
                when(unit.governance()).thenReturn(retained.governance());
                Mockito.doReturn(target).when(unit).targetEvidence();
                when(unit.ordinal()).thenReturn(idx++);
                mutator.apply(unit);
            }
            return null;
        }).when(executionStore).advance(any(), any(), any());

        ReflectionTestUtils.setField(engine, "proposals", proposalStore);
        ReflectionTestUtils.setField(engine, "executions", executionStore);

        BiFunction<BulkFingerprintContext, UUID, BulkProposal> proposalReadBack = (ctx, proposalId) -> {
            BulkEvaluationSnapshot retained = persistedProposals.get(proposalId);
            BulkStoredProposal stored = retained.proposal();
            int count = retained.targets().size();
            return new BulkProposal(
                    proposalId.toString(),
                    stored.snapshot().context().operationRef(),
                    stored.snapshot().mode(),
                    BulkExecutionMode.SYNC,
                    ActionCollectionAtomicity.PER_ITEM,
                    BulkProposalStatus.READY,
                    stored.createdAt(),
                    stored.expiresAt(),
                    new BulkProposalTotals(count, count, count, 0),
                    MAPPER.createObjectNode().put("redacted", true),
                    List.of(),
                    List.of()
            );
        };

        BiFunction<BulkFingerprintContext, UUID, BulkExecution> executionReadBack = (ctx, execId) -> {
            BulkEvaluationSnapshot retained = reservedSnapshots.get(execId);
            BulkStoredProposal stored = retained.proposal();
            int count = retained.targets().size();
            Instant now = Instant.now();
            return new BulkExecution(
                    execId.toString(),
                    stored.id().toString(),
                    stored.snapshot().context().operationRef(),
                    stored.snapshot().mode(),
                    BulkExecutionMode.SYNC,
                    ActionCollectionAtomicity.PER_ITEM,
                    BulkExecutionStatus.COMPLETED,
                    now,
                    now,
                    now,
                    new BulkExecutionTotals(count, 0, count, 0, 0, 0, 0, 0, 0),
                    List.of()
            );
        };

        ReflectionTestUtils.setField(engine, "proposalReadBack", proposalReadBack);
        ReflectionTestUtils.setField(engine, "executionReadBack", executionReadBack);

        return new Harness(
                engine,
                lifecycle,
                domain,
                persistedProposals,
                reserveCalls,
                updateCalls
        );
    }

    private record EncodedEvaluationRow(BulkStoredProposal proposal, byte[] payload, String fingerprint) { }

    private static Harness createHarnessWithEncodedPersistence(Map<UUID, EncodedEvaluationRow> byteStore) {
        Harness harness = createHarness(null, false);
        JdbcBulkProposalStore proposalStore = (JdbcBulkProposalStore) ReflectionTestUtils.getField(harness.engine, "proposals");
        JdbcBulkDurableExecution executionStore = (JdbcBulkDurableExecution) ReflectionTestUtils.getField(harness.engine, "executions");

        Mockito.doAnswer(inv -> {
            BulkStoredProposal stored = inv.getArgument(1);
            @SuppressWarnings("unchecked")
            BiFunction<java.sql.Connection, Supplier<Duration>, BulkEvaluationSnapshot> captureFn =
                    (BiFunction<java.sql.Connection, Supplier<Duration>, BulkEvaluationSnapshot>) inv.getArgument(2);
            BulkEvaluationSnapshot snapshot = captureFn.apply(null, () -> Duration.ofSeconds(30));
            byte[] encoded = BulkEvaluationStorageCodec.encode(snapshot);
            byteStore.put(stored.id(), new EncodedEvaluationRow(stored, encoded, snapshot.fingerprint()));
            harness.persistedProposals.put(stored.id(), snapshot);
            return snapshot;
        }).when(proposalStore).captureAndInsertEvaluated(any(), any(), any(), any(), any());
        Mockito.doAnswer(inv -> {
            UUID id = inv.getArgument(1);
            EncodedEvaluationRow row = byteStore.get(id);
            if (row == null) {
                return Optional.empty();
            }
            BulkEvaluationSnapshot decoded = BulkEvaluationStorageCodec.decode(
                    row.proposal(), row.payload(), row.fingerprint());
            return Optional.of(decoded);
        }).when(proposalStore).findEvaluation(any(), any());
        Mockito.doAnswer(inv -> {
                    harness.reserveCalls.incrementAndGet();
                    UUID proposalId = inv.getArgument(1);
                    EncodedEvaluationRow row = byteStore.get(proposalId);
                    BulkEvaluationSnapshot decoded = BulkEvaluationStorageCodec.decode(
                            row.proposal(), row.payload(), row.fingerprint());
                    harness.persistedProposals.put(proposalId, decoded);
                    UUID execId = UUID.randomUUID();
                    Map<UUID, BulkEvaluationSnapshot> reserved = new ConcurrentHashMap<>();
                    reserved.put(execId, decoded);
                    BulkExecutionReservation reservation = mock(BulkExecutionReservation.class,
                            withSettings().mockMaker(org.mockito.MockMakers.INLINE));
                    when(reservation.executionId()).thenReturn(execId);
                    Mockito.doAnswer(advanceInv -> {
                        BulkUnitMutationCallback mutator = advanceInv.getArgument(2);
                        int idx = 0;
                        for (BulkTargetEvidence<?> target : decoded.targets()) {
                            BulkExecutionUnit unit = mock(BulkExecutionUnit.class,
                                    withSettings().mockMaker(org.mockito.MockMakers.INLINE));
                            when(unit.originalIntent()).thenReturn(decoded.proposal().snapshot());
                            when(unit.governance()).thenReturn(decoded.governance());
                            Mockito.doReturn(target).when(unit).targetEvidence();
                            when(unit.ordinal()).thenReturn(idx++);
                            mutator.apply(unit);
                        }
                        return null;
                    }).when(executionStore).advance(Mockito.same(reservation), any(), any());
                    ReflectionTestUtils.setField(harness.engine, "executionReadBack",
                            (BiFunction<BulkFingerprintContext, UUID, BulkExecution>) (ctx, eId) -> {
                                BulkEvaluationSnapshot retained = reserved.get(eId);
                                BulkStoredProposal stored = retained.proposal();
                                int count = retained.targets().size();
                                Instant now = Instant.now();
                                return new BulkExecution(
                                        eId.toString(),
                                        stored.id().toString(),
                                        stored.snapshot().context().operationRef(),
                                        stored.snapshot().mode(),
                                        BulkExecutionMode.SYNC,
                                        ActionCollectionAtomicity.PER_ITEM,
                                        BulkExecutionStatus.COMPLETED,
                                        now,
                                        now,
                                        now,
                                        new BulkExecutionTotals(count, 0, count, 0, 0, 0, 0, 0, 0),
                                        List.of()
                                );
                            });
                    return reservation;
                }).when(executionStore).reserve(any(), any(), anyString(), anyString(), anyString(), any(Supplier.class));
        return harness;
    }

    private record Harness(
            JpaResourceBulkEngine<String, Object> engine,
            BulkOperationLifecycle lifecycle,
            BulkDomainResourceAdapter<String, Object> domain,
            Map<UUID, BulkEvaluationSnapshot> persistedProposals,
            AtomicInteger reserveCalls,
            AtomicInteger updateCalls
    ) implements AutoCloseable {
        @Override
        public void close() {
        }
    }

    private static final class OrderedGuard implements BulkAuthorizationGuard, Ordered {
        private final int order;
        private final Supplier<BulkGuardDecision> decision;

        private OrderedGuard(int order, Supplier<BulkGuardDecision> decision) {
            this.order = order;
            this.decision = decision;
        }

        @Override
        public int getOrder() {
            return order;
        }

        @Override
        public BulkGuardDecision authorizeProposalAdmission(BulkGuardContext context) {
            return decision.get();
        }
    }

    private static final class OrderedItemGuard implements BulkAuthorizationGuard, Ordered {
        private final int order;
        private final java.util.function.Function<Object, BulkGuardDecision> decision;

        private OrderedItemGuard(int order, java.util.function.Function<Object, BulkGuardDecision> decision) {
            this.order = order;
            this.decision = decision;
        }

        @Override
        public int getOrder() {
            return order;
        }

        @Override
        public BulkGuardDecision authorizeItemExecution(BulkGuardContext context, Object targetIdentity) {
            return decision.apply(targetIdentity);
        }
    }
}

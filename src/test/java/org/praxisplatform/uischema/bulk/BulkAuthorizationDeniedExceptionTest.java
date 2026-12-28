package org.praxisplatform.uischema.bulk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class BulkAuthorizationDeniedExceptionTest {

    @Test
    void constructorsDefaultToEmptyMetadataAndDefensivelyCopyNestedCollections() {
        BulkAuthorizationDeniedException threeArg = new BulkAuthorizationDeniedException(
                BulkGuardDecision.State.DENIED,
                "AUTHZ_BULK_DENIED",
                "PROPOSAL_ADMISSION"
        );
        assertThat(threeArg.state()).isEqualTo(BulkGuardDecision.State.DENIED);
        assertThat(threeArg.reasonCode()).isEqualTo("AUTHZ_BULK_DENIED");
        assertThat(threeArg.phase()).isEqualTo("PROPOSAL_ADMISSION");
        assertThat(threeArg.httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(threeArg.metadata()).isEmpty();
        assertThat(threeArg.getCause()).isNull();

        IllegalStateException cause = new IllegalStateException("backend failure");
        BulkAuthorizationDeniedException fourArg = new BulkAuthorizationDeniedException(
                BulkGuardDecision.State.UNAVAILABLE,
                "AUTHZ_OPA_DOWN",
                "CONFIRMATION",
                cause
        );
        assertThat(fourArg.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
        assertThat(fourArg.httpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(fourArg.metadata()).isEmpty();
        assertThat(fourArg.getCause()).isSameAs(cause);

        List<String> mutableFailureCodes = new ArrayList<>(List.of("AUTHZ_OBLIGATION_REQUIRE_APPROVAL"));
        Map<String, Object> mutableParameters = new LinkedHashMap<>();
        mutableParameters.put("schemaVersion", "praxis.authz.require-approval/v1");
        mutableParameters.put("approverRoles", new ArrayList<>(List.of("ROLE_HR_APPROVER")));
        Map<String, Object> mutableObligation = new LinkedHashMap<>();
        mutableObligation.put("type", "REQUIRE_APPROVAL");
        mutableObligation.put("parameters", mutableParameters);
        List<Map<String, Object>> mutableObligations = new ArrayList<>(List.of(mutableObligation));

        Map<String, Object> rawMetadata = new LinkedHashMap<>();
        rawMetadata.put(" decisionPointKey ", "workforce.employees.bulk");
        rawMetadata.put(" ", "ignored-blank-key");
        rawMetadata.put(null, "ignored-null-key");
        rawMetadata.put("nullValue", null);
        rawMetadata.put("failureCodes", mutableFailureCodes);
        rawMetadata.put("requiredObligations", mutableObligations);

        BulkAuthorizationDeniedException fiveArg = new BulkAuthorizationDeniedException(
                BulkGuardDecision.State.DENIED,
                "AUTHZ_BULK_OBLIGATION_REQUIRED",
                "CONFIRMATION",
                rawMetadata,
                cause
        );

        // Mutating original caller collections after construction must not affect exception metadata
        mutableFailureCodes.add("TAMPERED_CODE");
        mutableParameters.put("approverRoles", List.of("TAMPERED_ROLE"));
        mutableObligations.clear();
        rawMetadata.put("decisionPointKey", "tampered.key");

        assertThat(fiveArg.metadata())
                .containsOnlyKeys("decisionPointKey", "failureCodes", "requiredObligations")
                .containsEntry("decisionPointKey", "workforce.employees.bulk");
        assertThat(fiveArg.metadata().get("failureCodes"))
                .isEqualTo(List.of("AUTHZ_OBLIGATION_REQUIRE_APPROVAL"));
        assertThat(fiveArg.metadata().get("requiredObligations")).isInstanceOf(List.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> storedObligations =
                (List<Map<String, Object>>) fiveArg.metadata().get("requiredObligations");
        assertThat(storedObligations).hasSize(1);
        assertThat(storedObligations.getFirst()).containsEntry("type", "REQUIRE_APPROVAL");

        assertThatThrownBy(() -> fiveArg.metadata().put("extra", "value"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void fromDecisionPreservesMetadataForDeniedAndUnavailable() {
        Map<String, Object> deniedMetadata = Map.of(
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
        BulkGuardDecision deniedDecision = BulkGuardDecision.denied(
                "AUTHZ_BULK_OBLIGATION_REQUIRED",
                deniedMetadata
        );

        BulkAuthorizationDeniedException deniedEx =
                BulkAuthorizationDeniedException.fromDecision(deniedDecision, "CONFIRMATION");
        assertThat(deniedEx.state()).isEqualTo(BulkGuardDecision.State.DENIED);
        assertThat(deniedEx.reasonCode()).isEqualTo("AUTHZ_BULK_OBLIGATION_REQUIRED");
        assertThat(deniedEx.phase()).isEqualTo("CONFIRMATION");
        assertThat(deniedEx.httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(deniedEx.metadata()).isEqualTo(deniedMetadata);

        BulkGuardDecision unavailableDecision = BulkGuardDecision.unavailable(
                "AUTHZ_OPA_TIMEOUT",
                Map.of("decisionPointKey", "workforce.employees.bulk", "serviceKey", "workforce-api")
        );
        BulkAuthorizationDeniedException unavailableEx =
                BulkAuthorizationDeniedException.fromDecision(unavailableDecision, "PROPOSAL_ADMISSION");
        assertThat(unavailableEx.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
        assertThat(unavailableEx.reasonCode()).isEqualTo("AUTHZ_OPA_TIMEOUT");
        assertThat(unavailableEx.phase()).isEqualTo("PROPOSAL_ADMISSION");
        assertThat(unavailableEx.httpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(unavailableEx.metadata())
                .containsEntry("decisionPointKey", "workforce.employees.bulk")
                .containsEntry("serviceKey", "workforce-api");

        BulkAuthorizationDeniedException nullDecisionEx =
                BulkAuthorizationDeniedException.fromDecision(null, "COHORT_SELECTION");
        assertThat(nullDecisionEx.state()).isEqualTo(BulkGuardDecision.State.UNAVAILABLE);
        assertThat(nullDecisionEx.reasonCode())
                .isEqualTo(BulkAuthorizationDeniedException.DEFAULT_UNAVAILABLE_REASON_CODE);
        assertThat(nullDecisionEx.metadata()).isEmpty();

        assertThatThrownBy(() -> BulkAuthorizationDeniedException.fromDecision(
                BulkGuardDecision.allowed(), "CONFIRMATION"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

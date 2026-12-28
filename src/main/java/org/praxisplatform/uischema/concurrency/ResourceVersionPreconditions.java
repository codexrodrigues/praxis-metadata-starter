package org.praxisplatform.uischema.concurrency;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Validates the {@code If-Match} and {@code expectedVersion} shape used by Praxis versioned operations. */
public final class ResourceVersionPreconditions {

    private static final Pattern EDGE_WEAKENED_STRONG_ETAG_PATTERN =
            Pattern.compile("^W/(\"[A-Za-z0-9_\\-]{16,128}\")$");

    private ResourceVersionPreconditions() { }

    public static void requireMatch(
            ResourceVersionEtagService etags,
            String ifMatch,
            String resourceKey,
            Object resourceId,
            long version
    ) {
        requireMatch(etags, ifMatch, ResourceVersionScope.GLOBAL, resourceKey, resourceId, version);
    }

    public static void requireMatch(
            ResourceVersionEtagService etags,
            String ifMatch,
            ResourceVersionScope scope,
            String resourceKey,
            Object resourceId,
            long version
    ) {
        boolean acceptEdgeWeakened = etags != null && etags.isAcceptEdgeWeakenedStrongEtag();
        requireMatch(etags, ifMatch, scope, resourceKey, resourceId, version, acceptEdgeWeakened);
    }

    public static void requireMatch(
            ResourceVersionEtagService etags,
            String ifMatch,
            ResourceVersionScope scope,
            String resourceKey,
            Object resourceId,
            long version,
            boolean acceptEdgeWeakened
    ) {
        Objects.requireNonNull(etags, "etags must not be null");
        String candidate = normalizeCandidate(ifMatch, acceptEdgeWeakened);
        if (!etags.matches(candidate, scope, resourceKey, resourceId, version)) {
            throw ResourceVersionPreconditionException.stale();
        }
    }

    /**
     * Normalizes a single resource-version ETag candidate under strict fail-closed rules.
     *
     * <p>When {@code acceptEdgeWeakened} is {@code false} (RFC 9110 strict default), only a
     * single strong quoted ETag is accepted. When {@code acceptEdgeWeakened} is {@code true},
     * a single value matching {@code ^W/("[A-Za-z0-9_\-]{16,128}")$} has its {@code W/} prefix
     * stripped so callers can validate the underlying HMAC token cryptographically. Wildcards
     * ({@code *}), comma-separated lists, unquoted values, lowercase {@code w/}, invalid
     * characters, and out-of-range lengths always fail closed with
     * {@link ResourceVersionPreconditionException#invalid()}.</p>
     *
     * @param rawValue raw {@code If-Match} header or bulk {@code expectedVersion} value
     * @param acceptEdgeWeakened whether to normalize a single edge-weakened Praxis HMAC token
     * @return the normalized strong quoted ETag
     * @throws ResourceVersionPreconditionException when the value is absent or malformed
     */
    public static String normalizeCandidate(String rawValue, boolean acceptEdgeWeakened) {
        if (rawValue == null || rawValue.isBlank()) {
            throw ResourceVersionPreconditionException.required();
        }
        String candidate = rawValue.trim();
        if (acceptEdgeWeakened) {
            Matcher matcher = EDGE_WEAKENED_STRONG_ETAG_PATTERN.matcher(candidate);
            if (matcher.matches()) {
                return matcher.group(1);
            }
        }
        if ("*".equals(candidate)
                || candidate.contains(",")
                || candidate.length() <= 2
                || !candidate.startsWith("\"")
                || !candidate.endsWith("\"")
                || candidate.indexOf('"', 1) != candidate.length() - 1) {
            throw ResourceVersionPreconditionException.invalid();
        }
        return candidate;
    }

    /**
     * Validates the transport contract without comparing it to the current persisted version.
     *
     * <p>An idempotent replay may carry the original, now stale, ETag, but it must not bypass a
     * required {@code If-Match} precondition or accept a weak/multi-value header.</p>
     *
     * @param ifMatch raw {@code If-Match} request header
     * @return the normalized strong ETag
     * @throws ResourceVersionPreconditionException when the header is absent or is not one strong ETag
     */
    public static String requireStrongEtag(String ifMatch) {
        return normalizeCandidate(ifMatch, false);
    }

    /**
     * Validates the transport contract with optional edge-weakened strong ETag normalization.
     *
     * @param ifMatch raw {@code If-Match} request header or {@code expectedVersion}
     * @param acceptEdgeWeakened whether to accept a single {@code W/"<hmac>"} token
     * @return the normalized strong ETag
     * @throws ResourceVersionPreconditionException when the header is absent or malformed
     */
    public static String requireStrongEtag(String ifMatch, boolean acceptEdgeWeakened) {
        return normalizeCandidate(ifMatch, acceptEdgeWeakened);
    }
}

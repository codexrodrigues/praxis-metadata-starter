package org.praxisplatform.uischema.concurrency;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Cria e valida ETags fortes para uma versao persistida de recurso.
 *
 * <p>O valor e vinculado ao resource key, identificador e versao por HMAC; assim, um ETag de
 * outro recurso ou de outra versao nao pode ser reutilizado como precondicao.</p>
 */
public final class ResourceVersionEtagService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private final SecretKeySpec secretKey;
    private final boolean acceptEdgeWeakenedStrongEtag;

    public ResourceVersionEtagService(String secret) {
        this(secret, false);
    }

    public ResourceVersionEtagService(String secret, boolean acceptEdgeWeakenedStrongEtag) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("Resource version ETag secret must not be blank.");
        }
        this.secretKey = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
        this.acceptEdgeWeakenedStrongEtag = acceptEdgeWeakenedStrongEtag;
    }

    public boolean isAcceptEdgeWeakenedStrongEtag() {
        return acceptEdgeWeakenedStrongEtag;
    }

    public String create(String resourceKey, Object resourceId, long version) {
        return create(ResourceVersionScope.GLOBAL, resourceKey, resourceId, version);
    }

    public String create(ResourceVersionScope scope, String resourceKey, Object resourceId, long version) {
        if (resourceKey == null || resourceKey.isBlank() || resourceId == null || version < 0) {
            throw new IllegalArgumentException("Resource key, resource id and non-negative version are required.");
        }
        if (scope == null) {
            throw new IllegalArgumentException("Resource version scope is required.");
        }
        String canonicalId = org.praxisplatform.uischema.id.CompositeIdSupport.stringify(resourceId);
        String payload = scope.value() + "\n" + resourceKey.trim() + "\n" + canonicalId + "\n" + version;
        return "\"" + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(payload)) + "\"";
    }

    public boolean matches(String candidate, String resourceKey, Object resourceId, long version) {
        return matches(candidate, ResourceVersionScope.GLOBAL, resourceKey, resourceId, version);
    }

    public boolean matches(
            String candidate,
            ResourceVersionScope scope,
            String resourceKey,
            Object resourceId,
            long version
    ) {
        if (candidate == null) {
            return false;
        }
        String normalized;
        if (acceptEdgeWeakenedStrongEtag) {
            try {
                normalized = ResourceVersionPreconditions.normalizeCandidate(candidate, true);
            } catch (ResourceVersionPreconditionException invalid) {
                return false;
            }
        } else {
            normalized = candidate.trim();
        }
        String expected = create(scope, resourceKey, resourceId, version);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                normalized.getBytes(StandardCharsets.UTF_8)
        );
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(secretKey);
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Could not create resource version ETag.", ex);
        }
    }
}

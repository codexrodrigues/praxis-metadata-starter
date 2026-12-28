package org.praxisplatform.uischema.concurrency;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties governing optimistic concurrency ETag normalization.
 *
 * <p>By default ({@code false}), Praxis strictly enforces RFC 9110 strong ETags
 * ({@code "<hmac>"}). Deployments behind reverse proxies or CDN edges that rewrite
 * strong validators to weak syntax ({@code W/"<hmac>"}) may explicitly opt in via
 * {@code praxis.concurrency.etag.accept-edge-weakened-strong-etag=true}. Even when
 * enabled, only a single Praxis-formatted token is accepted and cryptographic
 * HMAC-SHA256 verification remains strictly fail-closed.</p>
 */
@ConfigurationProperties(prefix = "praxis.concurrency.etag")
public class PraxisConcurrencyProperties {

    private boolean acceptEdgeWeakenedStrongEtag = false;

    /**
     * Returns whether a single edge-weakened Praxis ETag ({@code W/"<hmac>"}) is normalized
     * to its strong form before cryptographic HMAC validation.
     *
     * @return {@code true} when edge-weakened strong ETags are accepted; {@code false} by default
     */
    public boolean isAcceptEdgeWeakenedStrongEtag() {
        return acceptEdgeWeakenedStrongEtag;
    }

    /**
     * Configures opt-in acceptance of edge-weakened Praxis ETags ({@code W/"<hmac>"}).
     *
     * @param acceptEdgeWeakenedStrongEtag {@code true} to enable strict single-token {@code W/} normalization
     */
    public void setAcceptEdgeWeakenedStrongEtag(boolean acceptEdgeWeakenedStrongEtag) {
        this.acceptEdgeWeakenedStrongEtag = acceptEdgeWeakenedStrongEtag;
    }
}

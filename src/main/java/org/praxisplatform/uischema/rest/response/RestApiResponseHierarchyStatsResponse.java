package org.praxisplatform.uischema.rest.response;

import org.praxisplatform.uischema.stats.dto.HierarchyStatsResponse;

import java.time.LocalDateTime;

/**
 * Envelope concreto de OpenAPI para respostas de {@code hierarchy stats}.
 */
public class RestApiResponseHierarchyStatsResponse extends RestApiResponse<HierarchyStatsResponse> {

    public RestApiResponseHierarchyStatsResponse() {
        super(null, null, null, null, null, LocalDateTime.now());
    }
}

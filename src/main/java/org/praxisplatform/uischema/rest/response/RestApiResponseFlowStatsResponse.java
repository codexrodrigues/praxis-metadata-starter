package org.praxisplatform.uischema.rest.response;

import org.praxisplatform.uischema.stats.dto.FlowStatsResponse;

import java.time.LocalDateTime;

/**
 * Envelope concreto de OpenAPI para respostas de {@code flow stats}.
 */
public class RestApiResponseFlowStatsResponse extends RestApiResponse<FlowStatsResponse> {

    public RestApiResponseFlowStatsResponse() {
        super(null, null, null, null, null, LocalDateTime.now());
    }
}

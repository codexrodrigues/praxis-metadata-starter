package org.praxisplatform.uischema.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiChartSpecContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void categorySliceExamplesAreValid() throws Exception {
        JsonSchema schema = chartSchema();

        assertTrue(schema.validate(example("x-ui-chart-funnel.valid.json")).isEmpty());
        assertTrue(schema.validate(example("x-ui-chart-pyramid.valid.json")).isEmpty());
        assertTrue(schema.validate(example("x-ui-chart-treemap.valid.json")).isEmpty());
    }

    @Test
    void gaugeExampleIsValid() throws Exception {
        assertTrue(chartSchema()
                .validate(example("x-ui-chart-gauge.valid.json"))
                .isEmpty());
    }

    @Test
    void funnelRequiresExactlyOneMetric() throws Exception {
        assertFalse(chartSchema()
                .validate(example("x-ui-chart-funnel.invalid.json"))
                .isEmpty());
    }

    @Test
    void treemapRequiresExactlyOneMetric() throws Exception {
        assertFalse(chartSchema()
                .validate(example("x-ui-chart-treemap.invalid.json"))
                .isEmpty());
    }

    @Test
    void gaugeRequiresOneMetricScaleAndAUnitaryRemoteLimit() throws Exception {
        JsonSchema schema = chartSchema();

        assertFalse(schema.validate(example("x-ui-chart-gauge-multiple-metrics.invalid.json")).isEmpty());
        assertFalse(schema.validate(example("x-ui-chart-gauge-missing-scale.invalid.json")).isEmpty());
        assertFalse(schema.validate(example("x-ui-chart-gauge-limit.invalid.json")).isEmpty());
    }

    @Test
    void hierarchyFlowReadingGuideAndPrivacySuppressedChartsAreSchemaValid() throws Exception {
        JsonSchema schema = chartSchema();

        JsonNode sunburst = objectMapper.readTree("""
                {
                  "version": "0.1.0",
                  "kind": "sunburst",
                  "source": {
                    "kind": "praxis.stats",
                    "resource": "/api/workforce/units",
                    "operation": "hierarchy",
                    "options": {
                      "hierarchyMode": "ADJACENCY",
                      "idField": "unitCode",
                      "parentField": "parentUnitCode",
                      "maxDepth": 4
                    }
                  },
                  "dimensions": [{ "field": "unitCode", "role": "category" }],
                  "metrics": [{ "field": "occupiedSlots", "aggregation": "sum" }],
                  "readingGuide": {
                    "title": "Distribuição hierárquica",
                    "summary": "Mostra ocupação por subárvore organizacional."
                  },
                  "privacySuppressed": false
                }
                """);
        assertTrue(schema.validate(sunburst).isEmpty(), () -> "Sunburst errors: " + schema.validate(sunburst));

        JsonNode chord = objectMapper.readTree("""
                {
                  "version": "0.1.0",
                  "kind": "chord",
                  "source": {
                    "kind": "praxis.stats",
                    "resource": "/api/workforce/transfers",
                    "operation": "flow",
                    "options": {
                      "flowMode": "PAIR",
                      "sourceField": "sourceUnit",
                      "targetField": "targetUnit",
                      "allowCycles": true,
                      "excludeSelfLoops": true
                    }
                  },
                  "dimensions": [
                    { "field": "sourceUnit", "role": "category" },
                    { "field": "targetUnit", "role": "category" }
                  ],
                  "metrics": [{ "field": "quantity", "aggregation": "sum" }]
                }
                """);
        assertTrue(schema.validate(chord).isEmpty(), () -> "Chord errors: " + schema.validate(chord));
    }

    private JsonSchema chartSchema() throws Exception {
        JsonNode schemaDocument = objectMapper.readTree(
                Path.of("docs/spec/x-ui-chart.schema.json").toFile());
        return JsonSchemaFactory
                .getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(schemaDocument);
    }

    private JsonNode example(String fileName) throws Exception {
        return objectMapper.readTree(
                Path.of("docs/spec/examples", fileName).toFile());
    }
}

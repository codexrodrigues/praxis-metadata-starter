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
                      "maxDepth": 6,
                      "maxNodes": 500
                    }
                  },
                  "dimensions": [{ "field": "unitCode", "role": "hierarchy" }],
                  "metrics": [{ "field": "occupiedSlots", "aggregation": "sum" }],
                  "readingGuide": {
                    "subjectKind": "indicator",
                    "title": "Distribuição hierárquica",
                    "summary": "Mostra ocupação por subárvore organizacional.",
                    "formula": "SUM(occupiedSlots) agregado por nó pai/filho.",
                    "interpretation": "Clique em um anel para aplicar recorte hierárquico.",
                    "caveat": "Aplica k-anonimato quando exigido pela governança.",
                    "epistemicKind": "DETERMINISTIC_LAW"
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
                    { "field": "sourceUnit", "role": "source" },
                    { "field": "targetUnit", "role": "target" }
                  ],
                  "metrics": [{ "field": "quantity", "aggregation": "sum" }]
                }
                """);
        assertTrue(schema.validate(chord).isEmpty(), () -> "Chord errors: " + schema.validate(chord));

        JsonNode stagesFlow = objectMapper.readTree("""
                {
                  "version": "0.1.0",
                  "kind": "sankey",
                  "source": {
                    "kind": "praxis.stats",
                    "resource": "/api/workforce/transfers",
                    "operation": "flow",
                    "options": {
                      "flowMode": "STAGES",
                      "stages": ["originDepartment", "roleCategory", "targetDepartment"]
                    }
                  },
                  "dimensions": [{ "field": "originDepartment", "role": "source" }],
                  "metrics": [{ "field": "quantity", "aggregation": "sum" }]
                }
                """);
        assertTrue(schema.validate(stagesFlow).isEmpty(), () -> "Stages flow errors: " + schema.validate(stagesFlow));

        JsonNode invalidLegacyGuideAndStageFields = objectMapper.readTree("""
                {
                  "version": "0.1.0",
                  "kind": "sankey",
                  "source": {
                    "kind": "praxis.stats",
                    "resource": "/api/workforce/transfers",
                    "operation": "flow",
                    "options": {
                      "flowMode": "STAGES",
                      "stageFields": ["a", "b"]
                    }
                  },
                  "dimensions": [{ "field": "a", "role": "source" }],
                  "metrics": [{ "field": "quantity", "aggregation": "sum" }],
                  "readingGuide": {
                    "howToRead": "legacy invented property"
                  }
                }
                """);
        assertFalse(schema.validate(invalidLegacyGuideAndStageFields).isEmpty());
    }

    @Test
    void legendFeatureSupportsEnabledAndCanonicalPositions() throws Exception {
        JsonSchema schema = chartSchema();

        JsonNode validLegend = objectMapper.readTree("""
                {
                  "version": "0.1.0",
                  "kind": "donut",
                  "source": {
                    "kind": "praxis.stats",
                    "resource": "/api/workforce/units",
                    "operation": "group-by"
                  },
                  "dimensions": [{ "field": "status", "role": "category" }],
                  "metrics": [{ "field": "id", "aggregation": "count" }],
                  "legend": {
                    "enabled": true,
                    "position": "bottom"
                  }
                }
                """);
        assertTrue(schema.validate(validLegend).isEmpty(), () -> "Legend errors: " + schema.validate(validLegend));

        JsonNode invalidLegendPosition = objectMapper.readTree("""
                {
                  "version": "0.1.0",
                  "kind": "donut",
                  "source": {
                    "kind": "praxis.stats",
                    "resource": "/api/workforce/units",
                    "operation": "group-by"
                  },
                  "dimensions": [{ "field": "status", "role": "category" }],
                  "metrics": [{ "field": "id", "aggregation": "count" }],
                  "legend": {
                    "enabled": true,
                    "position": "floating"
                  }
                }
                """);
        assertFalse(schema.validate(invalidLegendPosition).isEmpty());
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

package org.praxisplatform.uischema.controller.docs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.DateRangePresetPlacement;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.customfields.ResourceTenantContextResolver;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.schema.DateRangeShortcutContext;
import org.praxisplatform.uischema.schema.DateRangeShortcutProvider;
import org.praxisplatform.uischema.schema.DateRangeShortcutSchemaEnricher;
import org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver;
import org.praxisplatform.uischema.schema.StaticDateRangePreset;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DateRangeShortcutSpiTest {

    private static final String PATH = "/api/payroll/runs/filter";
    private static final String STATS_PATH = "/api/payroll/runs/stats/group-by";
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void requestScopedProviderMergesNonDestructivelyIsolatesTenantsLocaleAndTracksClockRollover() throws Exception {
        JsonSchema projectSpec = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(readProjectJson("docs/spec/x-ui-field.schema.json"));

        AtomicReference<Instant> currentInstant = new AtomicReference<>(Instant.parse("2026-04-15T12:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentInstant.get();
            }
        };

        AtomicReference<String> authenticatedTenant = new AtomicReference<>("tenant-a");
        DateRangeShortcutProvider provider = ctx -> {
            if (!"competencePeriod".equals(ctx.fieldName())) {
                return List.of();
            }
            boolean english = Locale.ENGLISH.getLanguage().equals(ctx.locale() == null ? null : ctx.locale().getLanguage());
            LocalDate monthStart = ctx.referenceDate().withDayOfMonth(1);
            LocalDate monthEnd = ctx.referenceDate().withDayOfMonth(ctx.referenceDate().lengthOfMonth());
            return List.of(
                    new StaticDateRangePreset(
                            "static-override",
                            (english ? "Current Period (" : "Competencia Atual (") + ctx.tenant() + ")",
                            monthStart,
                            monthEnd,
                            "America/Sao_Paulo",
                            "event",
                            "Server-resolved period window",
                            PresentationTone.MUTED,
                            monthStart,
                            monthEnd
                    ),
                    new StaticDateRangePreset(
                            "tenant-window",
                            (english ? "Window " : "Janela ") + ctx.tenant(),
                            ctx.referenceDate().minusDays(7),
                            ctx.referenceDate()
                    )
            );
        };

        TestOpenApiDocumentService documents = createDocuments();
        ApiDocsController controller = createController(
                documents,
                new DateRangeShortcutSchemaEnricher(List.of(provider), mutableClock, mapper),
                () -> Optional.ofNullable(authenticatedTenant.get())
        );

        ResponseEntity<Map<String, Object>> aprilTenantA = getFilterRequest(controller, null, Locale.ENGLISH);
        assertThat(aprilTenantA.getStatusCode().value()).isEqualTo(200);
        assertThat(aprilTenantA.getHeaders().getCacheControl()).contains("private").doesNotContain("public");
        assertThat(aprilTenantA.getHeaders().getVary()).contains("Accept-Language");

        JsonNode aprilFieldXui = mapper.valueToTree(aprilTenantA.getBody())
                .at("/properties/competencePeriod/x-ui");
        Set<ValidationMessage> specErrors = projectSpec.validate(aprilFieldXui);
        assertThat(specErrors).isEmpty();

        JsonNode aprilShortcuts = aprilFieldXui.at("/shortcuts");
        assertThat(aprilShortcuts.size()).isEqualTo(3);
        assertThat(aprilShortcuts.get(0).asText()).isEqualTo("today");
        assertThat(aprilShortcuts.get(1).path("id").asText()).isEqualTo("static-override");
        assertThat(aprilShortcuts.get(1).path("label").asText()).isEqualTo("Current Period (tenant-a)");
        assertThat(aprilShortcuts.get(1).path("tone").asText()).isEqualTo("muted");
        assertThat(aprilShortcuts.get(1).path("startDate").asText()).isEqualTo("2026-04-01");
        assertThat(aprilShortcuts.get(2).path("id").asText()).isEqualTo("tenant-window");

        // Shared OpenAPI document in OpenApiDocumentService remains unmutated.
        JsonNode cachedDoc = documents.getCachedDocument(documents.resolveGroupFromPath(PATH));
        assertThat(cachedDoc.at("/components/schemas/PayrollFilter/properties/competencePeriod/x-ui/shortcuts").size())
                .isEqualTo(2);

        // Conditional request returns 304 when tenant, locale and referenceDate match.
        ResponseEntity<Map<String, Object>> cachedHit = getFilterRequest(
                controller, aprilTenantA.getHeaders().getETag(), Locale.ENGLISH);
        assertThat(cachedHit.getStatusCode().value()).isEqualTo(304);
        assertThat(cachedHit.getHeaders().getETag()).isEqualTo(aprilTenantA.getHeaders().getETag());
        assertThat(cachedHit.getHeaders().getVary()).contains("Accept-Language");

        // Switching locale changes labels and ETag/X-Schema-Hash.
        ResponseEntity<Map<String, Object>> aprilTenantAPt = getFilterRequest(
                controller, aprilTenantA.getHeaders().getETag(), Locale.forLanguageTag("pt-BR"));
        assertThat(aprilTenantAPt.getStatusCode().value()).isEqualTo(200);
        assertThat(aprilTenantAPt.getHeaders().getETag()).isNotEqualTo(aprilTenantA.getHeaders().getETag());
        assertThat(mapper.valueToTree(aprilTenantAPt.getBody())
                .at("/properties/competencePeriod/x-ui/shortcuts/1/label").asText())
                .isEqualTo("Competencia Atual (tenant-a)");

        // Switching tenant changes ETag/X-Schema-Hash and invalidates previous ETag.
        authenticatedTenant.set("tenant-b");
        ResponseEntity<Map<String, Object>> aprilTenantB = getFilterRequest(
                controller, aprilTenantA.getHeaders().getETag(), Locale.ENGLISH);
        assertThat(aprilTenantB.getStatusCode().value()).isEqualTo(200);
        assertThat(aprilTenantB.getHeaders().getETag()).isNotEqualTo(aprilTenantA.getHeaders().getETag());
        assertThat(aprilTenantB.getHeaders().getFirst("X-Schema-Hash"))
                .isNotEqualTo(aprilTenantA.getHeaders().getFirst("X-Schema-Hash"));

        // Clock rollover to next month updates resolved period and ETag/X-Schema-Hash.
        authenticatedTenant.set("tenant-a");
        currentInstant.set(Instant.parse("2026-05-02T09:00:00Z"));
        ResponseEntity<Map<String, Object>> mayTenantA = getFilterRequest(
                controller, aprilTenantA.getHeaders().getETag(), Locale.ENGLISH);
        assertThat(mayTenantA.getStatusCode().value()).isEqualTo(200);
        assertThat(mayTenantA.getHeaders().getETag()).isNotEqualTo(aprilTenantA.getHeaders().getETag());
        assertThat(mapper.valueToTree(mayTenantA.getBody())
                .at("/properties/competencePeriod/x-ui/shortcuts/1/startDate").asText())
                .isEqualTo("2026-05-01");
    }

    @Test
    void enrichesNestedFilterPropertiesInsideStatsRequests() {
        DateRangeShortcutProvider provider = ctx -> "competencePeriod".equals(ctx.fieldName())
                ? List.of(new StaticDateRangePreset(
                        "stats-window",
                        "Periodo Analitico",
                        ctx.referenceDate().minusDays(30),
                        ctx.referenceDate()))
                : List.of();

        TestOpenApiDocumentService documents = createDocuments();
        ApiDocsController controller = createController(
                documents,
                new DateRangeShortcutSchemaEnricher(
                        List.of(provider),
                        Clock.fixed(Instant.parse("2026-06-10T10:00:00Z"), ZoneOffset.UTC),
                        mapper),
                () -> Optional.of("analytics-tenant")
        );

        ResponseEntity<Map<String, Object>> statsResponse = controller.getFilteredSchema(
                STATS_PATH, null, "post", false, "request", null, null, null, null, Locale.ENGLISH);
        assertThat(statsResponse.getStatusCode().value()).isEqualTo(200);
        assertThat(statsResponse.getHeaders().getCacheControl()).contains("private");
        assertThat(statsResponse.getHeaders().getVary()).contains("Accept-Language");
        JsonNode statsShortcuts = mapper.valueToTree(statsResponse.getBody())
                .at("/properties/filter/properties/competencePeriod/x-ui/shortcuts");
        assertThat(statsShortcuts.isArray()).isTrue();
        assertThat(statsShortcuts.size()).isEqualTo(1);
        assertThat(statsShortcuts.get(0).path("id").asText()).isEqualTo("stats-window");
        assertThat(statsShortcuts.get(0).path("startDate").asText()).isEqualTo("2026-05-11");
    }

    @Test
    void noOpShortcutProviderPreservesBaselinePublicCacheVaryAndEtag() {
        ApiDocsController baselineController = createController(createDocuments(), null, null);
        ApiDocsController emptyEnricherController = createController(
                createDocuments(),
                new DateRangeShortcutSchemaEnricher(List.of(ctx -> List.of()), Clock.systemUTC(), mapper),
                null
        );

        ResponseEntity<Map<String, Object>> baseline = getFilterRequest(baselineController, null, Locale.ENGLISH);
        ResponseEntity<Map<String, Object>> emptyEnricher = getFilterRequest(emptyEnricherController, null, Locale.ENGLISH);

        assertThat(emptyEnricher.getBody()).isEqualTo(baseline.getBody());
        assertThat(emptyEnricher.getHeaders().getETag()).isEqualTo(baseline.getHeaders().getETag());
        assertThat(emptyEnricher.getHeaders().getCacheControl()).isEqualTo(baseline.getHeaders().getCacheControl());
        assertThat(emptyEnricher.getHeaders().getCacheControl()).contains("public");
        assertThat(emptyEnricher.getHeaders().getVary()).isEqualTo(baseline.getHeaders().getVary());
        assertThat(emptyEnricher.getHeaders().getVary()).doesNotContain("Accept-Language");
    }

    @Test
    @SuppressWarnings("unchecked")
    void enricherHandlesImmutableXuiMapsAndTrimsStaticPresetIdsDuringReplacement() {
        DateRangeShortcutSchemaEnricher enricher = new DateRangeShortcutSchemaEnricher(
                List.of(ctx -> List.of(new StaticDateRangePreset(
                        "padded-id",
                        "Dynamic Replacement",
                        LocalDate.of(2026, 7, 1),
                        LocalDate.of(2026, 7, 31)
                ))),
                Clock.systemUTC(),
                mapper
        );

        Map<String, Object> immutableXui = Map.of(
                "controlType", "inlineDateRange",
                "shortcuts", List.of(Map.of(
                        "id", " padded-id ",
                        "label", "Placeholder",
                        "startDate", "2026-01-01",
                        "endDate", "2026-01-31"
                ))
        );
        Map<String, Object> propertyMap = new LinkedHashMap<>();
        propertyMap.put("x-ui", immutableXui);
        Map<String, Object> schemaMap = new LinkedHashMap<>();
        schemaMap.put("properties", new LinkedHashMap<>(Map.of("competencePeriod", propertyMap)));

        String fingerprint = enricher.enrich(schemaMap, "payroll.runs", "t1", Locale.ROOT, "request");
        assertThat(fingerprint).isNotBlank();

        Map<String, Object> updatedXui = (Map<String, Object>) propertyMap.get("x-ui");
        List<Map<String, Object>> shortcuts = (List<Map<String, Object>>) updatedXui.get("shortcuts");
        assertThat(shortcuts).hasSize(1);
        assertThat(shortcuts.get(0).get("id")).isEqualTo("padded-id");
        assertThat(shortcuts.get(0).get("label")).isEqualTo("Dynamic Replacement");
    }

    @Test
    void rejectsInvalidDynamicPresetsAndDuplicateIdsAcrossProviders() {
        assertThatThrownBy(() -> new StaticDateRangePreset(
                "bad-window",
                "Invertido",
                LocalDate.of(2026, 5, 10),
                LocalDate.of(2026, 5, 1)
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new StaticDateRangePreset(
                "bad-tz",
                "Fuso invalido",
                LocalDate.of(2026, 5, 1),
                LocalDate.of(2026, 5, 10),
                "Invalid/Timezone",
                null,
                null,
                PresentationTone.UNSPECIFIED,
                null,
                null
        )).isInstanceOf(Exception.class);

        DateRangeShortcutSchemaEnricher duplicateEnricher = new DateRangeShortcutSchemaEnricher(
                List.of(
                        (DateRangeShortcutContext ctx) -> List.of(new StaticDateRangePreset(
                                "dup-id", "A", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31))),
                        (DateRangeShortcutContext ctx) -> List.of(new StaticDateRangePreset(
                                "dup-id", "B", LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)))
                ),
                Clock.systemUTC(),
                mapper
        );

        Map<String, Object> schemaMap = new LinkedHashMap<>();
        Map<String, Object> fieldXui = new LinkedHashMap<>();
        fieldXui.put("controlType", "inlineDateRange");
        Map<String, Object> fieldMap = new LinkedHashMap<>();
        fieldMap.put("x-ui", fieldXui);
        schemaMap.put("properties", new LinkedHashMap<>(Map.of("competencePeriod", fieldMap)));

        assertThatThrownBy(() -> duplicateEnricher.enrich(schemaMap, "payroll.runs", "t1", Locale.ROOT, "request"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dup-id");
    }

    @Test
    @SuppressWarnings("unchecked")
    void dynamicPresetsHonorOrderPlacementAndAffectEtagWithoutSerializingPlacement() {
        AtomicReference<DateRangePresetPlacement> firstPlacement =
                new AtomicReference<>(DateRangePresetPlacement.BEFORE_BUILT_INS);
        DateRangeShortcutProvider provider = ctx -> "competencePeriod".equals(ctx.fieldName())
                ? List.of(
                        new StaticDateRangePreset(
                                "second-before",
                                "Segundo Antes",
                                LocalDate.of(2026, 4, 1),
                                LocalDate.of(2026, 4, 15)
                        ).withOrder(2).withPlacement(firstPlacement.get()),
                        new StaticDateRangePreset(
                                "first-before",
                                "Primeiro Antes",
                                LocalDate.of(2026, 3, 1),
                                LocalDate.of(2026, 3, 31)
                        ).withOrder(1).withPlacement(firstPlacement.get()),
                        new StaticDateRangePreset(
                                "after-last",
                                "Ultimo Depois",
                                LocalDate.of(2026, 5, 1),
                                LocalDate.of(2026, 5, 31)
                        ).withOrder(5).withPlacement(DateRangePresetPlacement.AFTER_BUILT_INS)
                )
                : List.of();

        ApiDocsController controller = createController(
                createDocuments(),
                new DateRangeShortcutSchemaEnricher(
                        List.of(provider),
                        Clock.fixed(Instant.parse("2026-04-02T12:00:00Z"), ZoneOffset.UTC),
                        mapper
                ),
                () -> Optional.of("tenant-order")
        );

        ResponseEntity<Map<String, Object>> beforeResponse = getFilterRequest(controller, null, Locale.ENGLISH);
        JsonNode shortcutsBefore = mapper.valueToTree(beforeResponse.getBody())
                .at("/properties/competencePeriod/x-ui/shortcuts");
        assertThat(shortcutsBefore.isArray()).isTrue();
        assertThat(shortcutsBefore.size()).isEqualTo(5);
        assertThat(shortcutsBefore.get(0).path("id").asText()).isEqualTo("first-before");
        assertThat(shortcutsBefore.get(0).path("order").asInt()).isEqualTo(1);
        assertThat(shortcutsBefore.get(0).has("placement")).isFalse();
        assertThat(shortcutsBefore.get(1).path("id").asText()).isEqualTo("second-before");
        assertThat(shortcutsBefore.get(1).path("order").asInt()).isEqualTo(2);
        assertThat(shortcutsBefore.get(2).asText()).isEqualTo("today");
        assertThat(shortcutsBefore.get(3).path("id").asText()).isEqualTo("static-override");
        assertThat(shortcutsBefore.get(4).path("id").asText()).isEqualTo("after-last");
        assertThat(shortcutsBefore.get(4).path("order").asInt()).isEqualTo(5);

        firstPlacement.set(DateRangePresetPlacement.AFTER_BUILT_INS);
        ResponseEntity<Map<String, Object>> afterResponse = getFilterRequest(
                controller, beforeResponse.getHeaders().getETag(), Locale.ENGLISH);
        assertThat(afterResponse.getStatusCode().value()).isEqualTo(200);
        assertThat(afterResponse.getHeaders().getETag()).isNotEqualTo(beforeResponse.getHeaders().getETag());
        JsonNode shortcutsAfter = mapper.valueToTree(afterResponse.getBody())
                .at("/properties/competencePeriod/x-ui/shortcuts");
        assertThat(shortcutsAfter.size()).isEqualTo(5);
        assertThat(shortcutsAfter.get(0).asText()).isEqualTo("today");
        assertThat(shortcutsAfter.get(1).path("id").asText()).isEqualTo("static-override");
        assertThat(shortcutsAfter.get(2).path("id").asText()).isEqualTo("first-before");
        assertThat(shortcutsAfter.get(3).path("id").asText()).isEqualTo("second-before");
        assertThat(shortcutsAfter.get(4).path("id").asText()).isEqualTo("after-last");
    }

    @Test
    void contextReferenceDateResolvesZoneRelativeToClock() {
        Clock utcMidnightPlusOne = Clock.fixed(Instant.parse("2026-04-02T01:30:00Z"), ZoneOffset.UTC);
        DateRangeShortcutContext context = new DateRangeShortcutContext(
                "payroll.runs",
                "competencePeriod",
                "tenant-a",
                Locale.forLanguageTag("pt-BR"),
                "request",
                LocalDate.now(utcMidnightPlusOne),
                utcMidnightPlusOne
        );

        assertThat(context.referenceDate(ZoneId.of("UTC"))).isEqualTo(LocalDate.of(2026, 4, 2));
        assertThat(context.referenceDate(ZoneId.of("America/Sao_Paulo"))).isEqualTo(LocalDate.of(2026, 4, 1));
    }

    private ResponseEntity<Map<String, Object>> getFilterRequest(
            ApiDocsController controller, String ifNoneMatch, Locale locale) {
        return controller.getFilteredSchema(PATH, null, "post", false, "request", null, null, ifNoneMatch, null, locale);
    }

    private TestOpenApiDocumentService createDocuments() {
        var support = new OpenApiDocsSupport();
        var documents = new TestOpenApiDocumentService(support);
        ObjectNode document = mapper.createObjectNode();

        ObjectNode paths = document.putObject("paths");
        ObjectNode operation = paths.putObject(PATH).putObject("post");
        operation.put("operationId", "filterPayrollRuns");
        ObjectNode ui = operation.putObject("x-ui");
        ui.put("responseSchema", "PayrollRun");
        ui.putObject("resource").put("resourceKey", "payroll.runs");
        operation.putObject("responses").putObject("200").putObject("content").putObject("application/json")
                .putObject("schema").put("$ref", "#/components/schemas/PayrollRun");
        operation.putObject("requestBody").putObject("content").putObject("application/json")
                .putObject("schema").put("$ref", "#/components/schemas/PayrollFilter");

        ObjectNode statsOperation = paths.putObject(STATS_PATH).putObject("post");
        statsOperation.put("operationId", "groupByPayrollRuns");
        ObjectNode statsUi = statsOperation.putObject("x-ui");
        statsUi.put("responseSchema", "PayrollRun");
        statsUi.putObject("resource").put("resourceKey", "payroll.runs");
        statsOperation.putObject("responses").putObject("200").putObject("content").putObject("application/json")
                .putObject("schema").put("$ref", "#/components/schemas/PayrollRun");
        statsOperation.putObject("requestBody").putObject("content").putObject("application/json")
                .putObject("schema").put("$ref", "#/components/schemas/PayrollStatsRequest");

        ObjectNode schemas = document.putObject("components").putObject("schemas");
        schemas.putObject("PayrollRun").put("type", "object").putObject("properties").putObject("id").put("type", "integer");

        ObjectNode filter = schemas.putObject("PayrollFilter");
        filter.put("type", "object");
        ObjectNode periodProp = filter.putObject("properties").putObject("competencePeriod");
        periodProp.put("type", "array");
        ObjectNode periodXui = periodProp.putObject("x-ui");
        periodXui.put("name", "competencePeriod");
        periodXui.put("label", "Competencia");
        periodXui.put("controlType", "inlineDateRange");
        ArrayNode staticShortcuts = periodXui.putArray("shortcuts");
        staticShortcuts.add("today");
        ObjectNode overrideTarget = staticShortcuts.addObject();
        overrideTarget.put("id", "static-override");
        overrideTarget.put("label", "Placeholder");
        overrideTarget.put("startDate", "2026-01-01");
        overrideTarget.put("endDate", "2026-01-31");

        ObjectNode statsReq = schemas.putObject("PayrollStatsRequest");
        statsReq.put("type", "object");
        ObjectNode statsFilterProp = statsReq.putObject("properties").putObject("filter");
        statsFilterProp.put("type", "object");
        ObjectNode statsPeriodProp = statsFilterProp.putObject("properties").putObject("competencePeriod");
        statsPeriodProp.put("type", "array");
        statsPeriodProp.putObject("x-ui").put("controlType", "inlineDateRange");

        documents.putDocument(documents.resolveGroupFromPath(PATH), document);
        return documents;
    }

    private ApiDocsController createController(
            TestOpenApiDocumentService documents,
            DateRangeShortcutSchemaEnricher shortcutEnricher,
            ResourceTenantContextResolver tenantResolver
    ) {
        var support = new OpenApiDocsSupport();
        var controller = new ApiDocsController();
        ReflectionTestUtils.setField(controller, "objectMapper", mapper);
        ReflectionTestUtils.setField(controller, "openApiDocsSupport", support);
        ReflectionTestUtils.setField(controller, "openApiDocumentService", documents);
        ReflectionTestUtils.setField(controller, "canonicalOperationResolver", new OpenApiCanonicalOperationResolver(documents, null));
        ReflectionTestUtils.setField(controller, "schemaReferenceResolver", new FilteredSchemaReferenceResolver());
        ReflectionTestUtils.setField(controller, "canonicalCapabilityResolver", new OpenApiCanonicalCapabilityResolver(documents));
        if (shortcutEnricher != null) {
            ReflectionTestUtils.setField(controller, "dateRangeShortcutSchemaEnricher", shortcutEnricher);
        }
        if (tenantResolver != null) {
            ReflectionTestUtils.setField(controller, "resourceTenantContextResolver", tenantResolver);
        }
        return controller;
    }

    private JsonNode readProjectJson(String relativePath) throws Exception {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            Path direct = current.resolve(relativePath);
            if (Files.exists(direct)) {
                return mapper.readTree(Files.readString(direct));
            }
            Path nested = current.resolve("praxis-metadata-starter").resolve(relativePath);
            if (Files.exists(nested)) {
                return mapper.readTree(Files.readString(nested));
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}

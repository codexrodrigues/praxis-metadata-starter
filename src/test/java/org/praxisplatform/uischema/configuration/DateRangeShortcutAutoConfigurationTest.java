package org.praxisplatform.uischema.configuration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.PresentationTone;
import org.praxisplatform.uischema.schema.DateRangeShortcutProvider;
import org.praxisplatform.uischema.schema.DateRangeShortcutSchemaEnricher;
import org.praxisplatform.uischema.schema.StaticDateRangePreset;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.annotation.Order;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DateRangeShortcutAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class))
            .withBean(ObjectMapper.class, ObjectMapper::new);

    @Test
    void registersDefaultEnricherWithZeroProvidersAndHandlesMultipleClockBeansSafely() {
        runner
                .withBean("utcClock", Clock.class, Clock::systemUTC)
                .withBean("brazilClock", Clock.class, () -> Clock.fixed(Instant.parse("2026-08-01T12:00:00Z"), ZoneOffset.UTC))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(DateRangeShortcutSchemaEnricher.class);
                    DateRangeShortcutSchemaEnricher enricher = context.getBean(DateRangeShortcutSchemaEnricher.class);
                    Map<String, Object> schemaMap = dateRangeSchemaMap();
                    assertThat(enricher.enrich(schemaMap, "hr.people", null, Locale.ENGLISH, "request")).isEmpty();
                });
    }

    @Test
    @SuppressWarnings("unchecked")
    void wiresOrderedProvidersAndSingleClockBeanIntoAutoConfiguredEnricher() {
        runner
                .withBean("fixedClock", Clock.class,
                        () -> Clock.fixed(Instant.parse("2026-09-15T12:00:00Z"), ZoneOffset.UTC))
                .withBean("secondProvider", OrderedSecondProvider.class, OrderedSecondProvider::new)
                .withBean("firstProvider", OrderedFirstProvider.class, OrderedFirstProvider::new)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(DateRangeShortcutSchemaEnricher.class);
                    DateRangeShortcutSchemaEnricher enricher = context.getBean(DateRangeShortcutSchemaEnricher.class);
                    Map<String, Object> schemaMap = dateRangeSchemaMap();
                    String fingerprint = enricher.enrich(schemaMap, "payroll.runs", "t1", Locale.ENGLISH, "request");
                    assertThat(fingerprint).isNotBlank();

                    Map<String, Object> fieldMap = (Map<String, Object>) ((Map<?, ?>) schemaMap.get("properties")).get("period");
                    Map<String, Object> xui = (Map<String, Object>) fieldMap.get("x-ui");
                    List<Map<String, Object>> shortcuts = (List<Map<String, Object>>) xui.get("shortcuts");
                    assertThat(shortcuts).extracting(m -> m.get("id")).containsExactly("first", "second");
                    assertThat(shortcuts.get(0).get("startDate")).isEqualTo("2026-09-01");
                });
    }

    @Test
    void honorsHostCustomEnricherOverrideViaConditionalOnMissingBean() {
        DateRangeShortcutSchemaEnricher custom = new DateRangeShortcutSchemaEnricher(List.of(), Clock.systemUTC(), new ObjectMapper());
        runner.withBean("customEnricher", DateRangeShortcutSchemaEnricher.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(DateRangeShortcutSchemaEnricher.class);
                    assertThat(context.getBean(DateRangeShortcutSchemaEnricher.class)).isSameAs(custom);
                });
    }

    @Order(1)
    private static final class OrderedFirstProvider implements DateRangeShortcutProvider {
        @Override
        public List<StaticDateRangePreset> resolveShortcuts(org.praxisplatform.uischema.schema.DateRangeShortcutContext ctx) {
            return List.of(new StaticDateRangePreset(
                    "first",
                    "Primeiro",
                    ctx.referenceDate().withDayOfMonth(1),
                    ctx.referenceDate(),
                    "UTC",
                    null,
                    null,
                    PresentationTone.INFO,
                    null,
                    null
            ));
        }
    }

    @Order(2)
    private static final class OrderedSecondProvider implements DateRangeShortcutProvider {
        @Override
        public List<StaticDateRangePreset> resolveShortcuts(org.praxisplatform.uischema.schema.DateRangeShortcutContext ctx) {
            return List.of(new StaticDateRangePreset(
                    "second",
                    "Segundo",
                    ctx.referenceDate().minusDays(5),
                    ctx.referenceDate()
            ));
        }
    }

    private static Map<String, Object> dateRangeSchemaMap() {
        Map<String, Object> xui = new LinkedHashMap<>();
        xui.put("controlType", "inlineDateRange");
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("x-ui", xui);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("period", field);
        Map<String, Object> schemaMap = new LinkedHashMap<>();
        schemaMap.put("properties", props);
        return schemaMap;
    }
}

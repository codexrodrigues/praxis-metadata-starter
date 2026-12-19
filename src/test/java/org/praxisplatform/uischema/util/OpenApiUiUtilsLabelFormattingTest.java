package org.praxisplatform.uischema.util;

import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.stats.StatsFieldCapability;
import org.praxisplatform.uischema.stats.StatsFieldDescriptor;
import org.praxisplatform.uischema.stats.StatsMetric;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OpenApiUiUtilsLabelFormattingTest {

    @Test
    void formatsIdentifiersInSentenceCasePreservingKnownAcronyms() {
        assertEquals("", OpenApiUiUtils.formatFieldNameAsLabel(null));
        assertEquals("", OpenApiUiUtils.formatFieldNameAsLabel("   "));
        assertEquals("Nome completo do usuario", OpenApiUiUtils.formatFieldNameAsLabel("nomeCompletoDoUsuario"));
        assertEquals("User email address", OpenApiUiUtils.formatFieldNameAsLabel("user_email_address"));
        assertEquals("Em andamento", OpenApiUiUtils.formatFieldNameAsLabel("em_andamento"));
        assertEquals("Ativo", OpenApiUiUtils.formatFieldNameAsLabel("ativo"));
        assertEquals("ID", OpenApiUiUtils.formatFieldNameAsLabel("id"));
        assertEquals("CPF servidor", OpenApiUiUtils.formatFieldNameAsLabel("cpfServidor"));
        assertEquals("User ID", OpenApiUiUtils.formatFieldNameAsLabel("userId"));
        assertEquals("URL callback API", OpenApiUiUtils.formatFieldNameAsLabel("urlCallbackApi"));
        assertEquals("ETag revisao", OpenApiUiUtils.formatFieldNameAsLabel("etagRevisao"));
    }

    @Test
    void statsFieldCapabilityDelegatesToSentenceCaseFormatter() {
        StatsFieldDescriptor descriptor = StatsFieldDescriptor.groupByBucket(
                "nivelEnsinoEstagio",
                "nivelEnsinoEstagio",
                Set.of(StatsMetric.COUNT)
        );

        StatsFieldCapability capability = StatsFieldCapability.from(descriptor);
        assertEquals("Nivel ensino estagio", capability.label());
    }
}

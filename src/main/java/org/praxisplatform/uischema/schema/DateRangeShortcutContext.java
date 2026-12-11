package org.praxisplatform.uischema.schema;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Contexto por requisicao fornecido aos provedores {@link DateRangeShortcutProvider}
 * durante a projecao {@code /schemas/filtered}.
 *
 * @since 8.0.0
 */
public record DateRangeShortcutContext(
        String resourceKey,
        String fieldName,
        String tenant,
        Locale locale,
        String schemaType,
        LocalDate referenceDate,
        Clock clock
) {
}

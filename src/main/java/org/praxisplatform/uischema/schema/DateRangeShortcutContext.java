package org.praxisplatform.uischema.schema;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;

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

    /**
     * Resolve a data de referencia corrente no fuso horario IANA informado.
     *
     * <p>Quando {@link #clock()} estiver presente e {@link #referenceDate()} corresponder ao relogio
     * base do enriquecedor, projeta o instante de {@link #clock()} no fuso {@code zone}; caso um
     * contexto manual tenha fixado {@link #referenceDate()} sem deslocamento por relogio, preserva
     * essa data.</p>
     *
     * @param zone fuso horario alvo (ex.: {@code ZoneId.of("America/Sao_Paulo")})
     * @return data civil de referencia na zona informada
     */
    public LocalDate referenceDate(ZoneId zone) {
        Objects.requireNonNull(zone, "zone must not be null.");
        if (clock != null) {
            if (referenceDate != null && !referenceDate.equals(LocalDate.now(clock))) {
                return referenceDate;
            }
            return LocalDate.now(clock.withZone(zone));
        }
        if (referenceDate != null) {
            return referenceDate;
        }
        return LocalDate.now(zone);
    }
}

package org.praxisplatform.uischema.schema;

import java.util.List;

/**
 * SPI por requisicao para injetar periodos moveis dependentes da data corrente e do tenant
 * em {@code x-ui.shortcuts} durante a projecao {@code /schemas/filtered}.
 *
 * <p>Implementacoes nunca devem ser executadas no startup do OpenAPI compartilhado; o
 * {@code ApiDocsController} aciona este SPI sobre a copia isolada por requisicao.</p>
 *
 * @since 8.0.0
 */
@FunctionalInterface
public interface DateRangeShortcutProvider {

    /**
     * Resolve atalhos dinamicos aplicaveis ao campo e contexto informados.
     *
     * @param context contexto da requisicao atual
     * @return lista ordenada de presets fechados (vazia quando nao aplicavel)
     */
    List<StaticDateRangePreset> resolveShortcuts(DateRangeShortcutContext context);
}

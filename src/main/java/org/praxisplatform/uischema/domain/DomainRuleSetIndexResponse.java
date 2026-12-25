package org.praxisplatform.uischema.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Indice global leve de {@code RuleSetDefinition}s publicados pelo host em
 * {@code GET /schemas/domain/rulesets}.
 *
 * @param rulesets lista ordenada e deterministica de descritores compactos de RuleSets
 * @param total quantidade total de RuleSets retornados apos filtragem
 * @since 8.0.0
 */
public record DomainRuleSetIndexResponse(
        List<RuleSetIndexItem> rulesets,
        int total
) {
    public DomainRuleSetIndexResponse {
        rulesets = rulesets == null ? List.of() : List.copyOf(rulesets);
        total = rulesets.size();
    }

    public static DomainRuleSetIndexResponse of(List<RuleSetIndexItem> rulesets) {
        List<RuleSetIndexItem> safe = rulesets == null ? List.of() : List.copyOf(rulesets);
        return new DomainRuleSetIndexResponse(safe, safe.size());
    }

    /**
     * Entrada compacta de um RuleSet no indice global {@code GET /schemas/domain/rulesets}.
     *
     * @param resourceKey chave semantica canonica do recurso governado
     * @param resourcePath caminho REST canonico do recurso (quando descoberto localmente)
     * @param ruleSetKey identificador estavel do RuleSet
     * @param operationKey operacao governada pelo RuleSet (ex.: {@code CREATE}, {@code UPDATE})
     * @param kind natureza de execucao ({@code json-logic}, {@code java}, {@code hybrid} ou {@code declarative})
     * @param studioEditable indica se o RuleSet possui slots editaveis/parametrizaveis no Studio
     * @param title titulo humano do RuleSet
     * @param groupKey grupo documental/dominio do recurso
     */
    public record RuleSetIndexItem(
            String resourceKey,
            @JsonInclude(JsonInclude.Include.NON_NULL) String resourcePath,
            String ruleSetKey,
            String operationKey,
            String kind,
            boolean studioEditable,
            String title,
            @JsonInclude(JsonInclude.Include.NON_NULL) String groupKey
    ) {
    }
}

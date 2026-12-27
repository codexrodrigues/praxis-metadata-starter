package org.praxisplatform.uischema.configuration;

import org.praxisplatform.uischema.configuration.PraxisRequestMappingHandlerMappingResolver.ResolutionOutcome;
import org.praxisplatform.uischema.configuration.PraxisRequestMappingHandlerMappingResolver.ResolutionStatus;
import org.springframework.boot.autoconfigure.condition.ConditionMessage;
import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.ConfigurationCondition;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Matches only when {@link PraxisRequestMappingHandlerMappingResolver#inspect} resolves a single
 * unambiguous {@link org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping}.
 *
 * <p>Ambiguous and invalid-selector states return {@code noMatch} here so Spring Boot's condition
 * evaluation report remains intact; fail-fast enforcement happens in
 * {@code praxisRequestMappingHandlerMappingResolver}.</p>
 */
final class OnResolvableRequestMappingHandlerMappingCondition extends SpringBootCondition
        implements ConfigurationCondition {

    @Override
    public ConfigurationPhase getConfigurationPhase() {
        return ConfigurationPhase.REGISTER_BEAN;
    }

    @Override
    public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
        ConditionMessage.Builder message = ConditionMessage.forCondition("Resolvable RequestMappingHandlerMapping");
        ResolutionOutcome outcome = PraxisRequestMappingHandlerMappingResolver.inspect(
                context.getBeanFactory(),
                context.getEnvironment()
        );
        if (outcome.status() == ResolutionStatus.RESOLVED) {
            return ConditionOutcome.match(message.because(outcome.diagnosticMessage()));
        }
        return ConditionOutcome.noMatch(message.because(outcome.diagnosticMessage()));
    }
}

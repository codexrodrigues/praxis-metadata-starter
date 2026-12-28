package org.praxisplatform.uischema.configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import org.praxisplatform.uischema.constants.ApiPaths;
import org.praxisplatform.uischema.concurrency.PraxisConcurrencyProperties;
import org.praxisplatform.uischema.concurrency.ResourceVersionEtagService;
import org.praxisplatform.uischema.concurrency.ResourceVersionScope;
import org.praxisplatform.uischema.concurrency.ResourceVersionScopeProvider;
import org.praxisplatform.uischema.rest.response.RestApiResource;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationExcludeFilter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.hateoas.EntityModel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Auto-configuracao principal do `praxis-metadata-starter`.
 *
 * <p>
 * Esta classe registra a infraestrutura base do starter: component scan, customizacoes OpenAPI,
 * mapeamentos de tipos e grupos documentais de infraestrutura. Ela funciona como a fundacao sobre
 * a qual as demais configuracoes especificas do metadata-driven sao montadas.
 * </p>
 */
// Group definitions must exist when Springdoc decides whether its OpenAPI builder is per group.
@AutoConfiguration(before = SpringDocConfiguration.class)
@EnableConfigurationProperties(PraxisConcurrencyProperties.class)
@ComponentScan(basePackages = {
    "org.praxisplatform.uischema.controller.cockpit",
    "org.praxisplatform.uischema.controller.docs",
    "org.praxisplatform.uischema.rest.exceptionhandler",
    "org.praxisplatform.uischema.service",
    "org.praxisplatform.uischema.filter",
    "org.praxisplatform.uischema.configuration"
}, excludeFilters = @ComponentScan.Filter(type = FilterType.CUSTOM, classes = AutoConfigurationExcludeFilter.class))
public class PraxisMetadataAutoConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "praxis.resource-version.etag", name = "secret")
    public ResourceVersionEtagService resourceVersionEtagService(
            @org.springframework.beans.factory.annotation.Value("${praxis.resource-version.etag.secret}") String secret,
            ObjectProvider<PraxisConcurrencyProperties> concurrencyPropertiesProvider
    ) {
        boolean acceptEdgeWeakened = concurrencyPropertiesProvider
                .getIfAvailable(PraxisConcurrencyProperties::new)
                .isAcceptEdgeWeakenedStrongEtag();
        return new ResourceVersionEtagService(secret, acceptEdgeWeakened);
    }

    @Bean
    @ConditionalOnMissingBean(ResourceVersionScopeProvider.class)
    public ResourceVersionScopeProvider resourceVersionScopeProvider() {
        return () -> ResourceVersionScope.GLOBAL;
    }

    /**
     * Compatibility overload preserved for direct invocations outside Spring container wiring.
     */
    public static org.springframework.beans.factory.config.BeanPostProcessor eagerDynamicSwaggerConfigPostProcessor(
            org.springframework.beans.factory.ObjectProvider<DynamicSwaggerConfig> dynamicSwaggerConfigProvider
    ) {
        return eagerDynamicSwaggerConfigPostProcessor(dynamicSwaggerConfigProvider, null, null);
    }

    @Bean
    @ConditionalOnMissingBean(name = "eagerDynamicSwaggerConfigPostProcessor")
    public static org.springframework.beans.factory.config.BeanPostProcessor eagerDynamicSwaggerConfigPostProcessor(
            org.springframework.beans.factory.ObjectProvider<DynamicSwaggerConfig> dynamicSwaggerConfigProvider,
            org.springframework.beans.factory.config.ConfigurableListableBeanFactory beanFactory,
            org.springframework.core.env.Environment environment
    ) {
        return new org.springframework.beans.factory.config.BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping mapping) {
                    if (beanFactory != null) {
                        PraxisRequestMappingHandlerMappingResolver.ResolutionOutcome outcome =
                                PraxisRequestMappingHandlerMappingResolver.inspect(beanFactory, environment);
                        if (outcome.status() == PraxisRequestMappingHandlerMappingResolver.ResolutionStatus.RESOLVED
                                && beanName.equals(outcome.selectedBeanName())) {
                            dynamicSwaggerConfigProvider.ifAvailable(config -> config.createDynamicGroups(mapping));
                        }
                    } else if (PraxisRequestMappingHandlerMappingResolver.CANONICAL_BEAN_NAME.equals(beanName)) {
                        dynamicSwaggerConfigProvider.ifAvailable(config -> config.createDynamicGroups(mapping));
                    }
                } else if (PraxisRequestMappingHandlerMappingResolver.CANONICAL_BEAN_NAME.equals(beanName)) {
                    dynamicSwaggerConfigProvider.ifAvailable(ignored -> { });
                }
                return bean;
            }
        };
    }

    static {
        // Alinha o schema bruto ao JSON real dos itens de colecao antes da geracao do OpenAPI.
        SpringDocUtils.getConfig().replaceWithClass(EntityModel.class, RestApiResource.class);
    }

    @Bean
    public GlobalOpenApiCustomizer restApiResourceComponentCustomizer() {
        return this::customizeRestApiResourceSchemas;
    }

    /**
     * <h3>🏗️ Bean GroupedOpenApi para Infraestrutura do Praxis</h3>
     *
     * <p>Cria um grupo OpenAPI específico para endpoints de infraestrutura do sistema
     * Praxis Metadata, separando a documentação interna dos endpoints de aplicação.</p>
     *
     * <h4>🎯 Objetivo:</h4>
     * <p>Organizar a documentação OpenAPI separando endpoints internos do framework
     * (infraestrutura) dos endpoints específicos da aplicação do usuário.</p>
     *
     * <h4>📡 Endpoints Incluídos:</h4>
     * <ul>
     *   <li><strong>/schemas/filtered:</strong> Resolução automática de schemas por path</li>
     *   <li><strong>/schemas/catalog:</strong> Catálogo resumido de domínios e superfícies publicadas</li>
     *   <li><strong>Outros endpoints futuros em /schemas/*:</strong> somente quando realmente implementados pelo starter</li>
     * </ul>
     *
     * <h4>🔄 Padrão de Matching:</h4>
     * <pre>
     * pathsToMatch("/schemas/**", "/praxis/cockpit/**")
     *
     * ✅ Incluídos:
     * /schemas/filtered?path=/api/funcionarios
     * /schemas/catalog
     *
     * ❌ Excluídos:
     * /api/funcionarios (aplicação)
     * /api/departamentos (aplicação)
     * /health (outros sistemas)
     * </pre>
     *
     * <h4>🎪 Benefícios da Separação:</h4>
     * <ul>
     *   <li><strong>Organização:</strong> Documentação interna separada da aplicação</li>
     *   <li><strong>Clareza:</strong> Desenvolvedores veem APIs do framework vs. negócio</li>
     *   <li><strong>Manutenção:</strong> Mudanças internas não poluem docs da aplicação</li>
     *   <li><strong>Versionamento:</strong> Infraestrutura pode ter ciclo diferente da aplicação</li>
     * </ul>
     *
     * <h4>📋 Uso no Swagger UI:</h4>
     * <pre>
     * Swagger UI Dropdown:
     * ├── praxis-metadata-infra (este grupo)
     * │   └── Endpoints: /schemas/filtered, /schemas/{group}
     * ├── application (próximo bean)
     * │   └── Endpoints: /api/funcionarios, /api/departamentos
     * └── api-human-resources-funcionarios (grupos dinâmicos)
     *     └── Endpoints: /api/human-resources/funcionarios/**
     * </pre>
     *
     * <h4>🔗 Integração:</h4>
     * <p>Este grupo é consumido pelo {@code OpenApiGroupResolver} junto com outros grupos,
     * mas tem prioridade diferente por ser específico de infraestrutura.</p>
     *
     * <h4>⚡ Performance:</h4>
     * <p>Documento pequeno (~2-5KB) focado apenas nos endpoints de infraestrutura,
     * carregamento rápido para desenvolvedores que querem entender a API interna do framework.</p>
     *
     * @return GroupedOpenApi configurado para endpoints de infraestrutura Praxis
     */
    @Bean
    public GroupedOpenApi praxisMetadataInfraOpenApi() {
        return GroupedOpenApi.builder()
            .group("praxis-metadata-infra")
            .pathsToMatch(ApiPaths.Framework.SCHEMAS + "/**", ApiPaths.Framework.COCKPIT_PATTERN)
            .build();
    }

    /**
     * <h3>🌐 Bean GroupedOpenApi para Aplicação Geral ({@code application})</h3>
     *
     * <p>Cria um grupo OpenAPI "catch-all" que captura todos os endpoints da aplicação,
     * exceto a infraestrutura do framework ({@code /schemas/**} e {@code /praxis/cockpit/**}).</p>
     *
     * <h4>🎯 Objetivo:</h4>
     * <p>Fornecer um grupo de documentação completo e fallback para endpoints que não possuem
     * grupo dedicado no {@code DynamicSwaggerConfig}, bem como um alvo padrão para
     * {@code GET /schemas/catalog} quando nenhum {@code group} ou {@code path} é informado.</p>
     *
     * <h4>📡 Endpoints Incluídos:</h4>
     * <pre>
     * pathsToMatch("/**")
     * pathsToExclude("/schemas/**", "/praxis/cockpit/**")
     *
     * ✅ Incluídos no documento "application":
     * /api/funcionarios/**     (controllers @ApiResource também são correspondidos pelo padrão "/**")
     * /health, /actuator/**    (endpoints de sistema)
     * /api/custom/**           (controllers REST convencionais)
     *
     * ❌ Excluídos:
     * /schemas/**              (grupo praxis-metadata-infra)
     * /praxis/cockpit/**       (ativos/cockpit embutido)
     * </pre>
     *
     * <h4>🔄 Hierarquia de Resolução no {@code OpenApiGroupResolver}:</h4>
     * <ol>
     *   <li><strong>Grupos Dinâmicos:</strong> Criados pelo {@code DynamicSwaggerConfig} (mais específicos, maior comprimento de prefixo)</li>
     *   <li><strong>Infraestrutura:</strong> {@code praxis-metadata-infra} ({@code /schemas/**}, {@code /praxis/cockpit/**})</li>
     *   <li><strong>Application:</strong> Este grupo (menor especificidade; escolhido apenas quando não há grupo mais específico)</li>
     * </ol>
     *
     * <h4>🏢 Desabilitação em Hosts Corporativos Multi-Grupo:</h4>
     * <p>Registrado com {@code @ConditionalOnMissingBean(name = "praxisMetadataApplicationOpenApi")} e
     * {@code @ConditionalOnProperty(prefix = "praxis.openapi.application-group", name = "enabled", havingValue = "true", matchIfMissing = true)}.</p>
     * <ul>
     *   <li>Em hosts corporativos com dezenas de grupos dedicados, definir
     *   {@code praxis.openapi.application-group.enabled=false} evita materializar, capturar e
     *   indexar um documento agregado redundante com todos os endpoints da aplicação.</li>
     *   <li>Quando desabilitado (e sem bean {@code GroupedOpenApi} customizado com grupo
     *   {@code "application"}), chamadas a {@code GET /schemas/catalog} sem {@code group} nem
     *   {@code path} retornam HTTP {@code 400 Bad Request}, e leituras diretas do grupo
     *   {@code "application"} falham explicitamente em vez de degradarem para {@code /v3/api-docs}.</li>
     *   <li>Um host também pode substituir apenas este bean definindo um bean Spring nomeado
     *   {@code praxisMetadataApplicationOpenApi}.</li>
     * </ul>
     *
     * @return GroupedOpenApi configurado como fallback geral para os endpoints da aplicação
     */
    @Bean
    @ConditionalOnMissingBean(name = "praxisMetadataApplicationOpenApi")
    @ConditionalOnProperty(
            prefix = "praxis.openapi.application-group",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true
    )
    public GroupedOpenApi praxisMetadataApplicationOpenApi() {
        return GroupedOpenApi.builder()
            .group("application")
            .pathsToMatch("/**")
            .pathsToExclude(ApiPaths.Framework.SCHEMAS + "/**", ApiPaths.Framework.COCKPIT_PATTERN)
            .build();
    }

    private void customizeRestApiResourceSchemas(OpenAPI openApi) {
        Components components = openApi.getComponents();
        if (components == null || components.getSchemas() == null || components.getSchemas().isEmpty()) {
            return;
        }

        Map<String, Schema> schemas = components.getSchemas();
        customizeRestApiLinksSchema(schemas);
        schemas.values().forEach(schema -> applyDefaultDecimalFormat(schema, Collections.newSetFromMap(new IdentityHashMap<>())));
        for (String schemaName : new ArrayList<>(schemas.keySet())) {
            if (schemaName.startsWith("PageEntityModel")) {
                rewriteArrayItemRef(schemas, schemaName, "content", schemaName.substring("PageEntityModel".length()));
                continue;
            }
            if (schemaName.startsWith("CursorPageEntityModel")) {
                rewriteArrayItemRef(schemas, schemaName, "content", schemaName.substring("CursorPageEntityModel".length()));
                continue;
            }
            if (schemaName.startsWith("RestApiResponseListEntityModel")) {
                rewriteArrayItemRef(schemas, schemaName, "data", schemaName.substring("RestApiResponseListEntityModel".length()));
            }
        }
    }

    private void customizeRestApiLinksSchema(Map<String, Schema> schemas) {
        ObjectSchema linkObject = new ObjectSchema();
        linkObject.setDescription("Objeto de link canonico publicado dentro de `_links`.");
        linkObject.addProperty("href", new StringSchema().description("URL absoluta ou relativa do affordance."));
        linkObject.addProperty("templated", new BooleanSchema().description("Indica se o href e URI template."));
        linkObject.addProperty("type", new StringSchema().description("Media type associado ao link."));
        linkObject.addProperty("deprecation", new StringSchema().description("URL de deprecacao quando aplicavel."));
        linkObject.addProperty("profile", new StringSchema().description("Profile URI associado ao link."));
        linkObject.addProperty("name", new StringSchema().description("Nome opcional do link."));
        linkObject.addProperty("title", new StringSchema().description("Titulo humano opcional."));
        linkObject.addProperty("hreflang", new StringSchema().description("Idioma associado ao link."));
        schemas.put("RestApiLinkObject", linkObject);

        ArraySchema repeatedLinks = new ArraySchema();
        repeatedLinks.setItems(refSchema("RestApiLinkObject"));

        Schema<?> linkValue = new Schema<>().oneOf(List.of(refSchema("RestApiLinkObject"), repeatedLinks));

        ObjectSchema linksSchema = new ObjectSchema();
        linksSchema.setDescription("Mapa canonico de `_links` por rel. Cada rel aponta para um objeto unico ou para uma lista quando houver multiplas ocorrencias.");
        linksSchema.setAdditionalProperties(linkValue);
        schemas.put("RestApiLinks", linksSchema);
    }

    /** Reads a unique non-null type without coupling customizers to Swagger's concrete schema classes. */
    private String singleNonNullSchemaType(Schema<?> schema) {
        if (schema == null) return null;
        String legacyType = schema.getType();
        Set<String> types = schema.getTypes();
        if (types == null || types.isEmpty()) {
            return legacyType == null || legacyType.isBlank() || "null".equals(legacyType) ? null : legacyType;
        }
        String resolved = null;
        for (String type : types) {
            if (type == null || type.isBlank()) return null;
            if ("null".equals(type)) continue;
            if (resolved != null && !resolved.equals(type)) return null;
            resolved = type;
        }
        if (resolved == null || (legacyType != null && !legacyType.isBlank()
                && !"null".equals(legacyType) && !legacyType.equals(resolved))) return null;
        return resolved;
    }

    private void applyDefaultDecimalFormat(Schema<?> schema, Set<Schema<?>> visited) {
        if (schema == null || !visited.add(schema)) {
            return;
        }

        if ("number".equals(singleNonNullSchemaType(schema)) && (schema.getFormat() == null || schema.getFormat().isBlank())) {
            schema.setFormat("decimal");
        }

        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(property -> applyDefaultDecimalFormat(property, visited));
        }
        applyDefaultDecimalFormat(schema.getItems(), visited);
        Object additionalProperties = schema.getAdditionalProperties();
        if (additionalProperties instanceof Schema<?> additionalPropertiesSchema) {
            applyDefaultDecimalFormat(additionalPropertiesSchema, visited);
        }
        if (schema.getAllOf() != null) {
            schema.getAllOf().forEach(child -> applyDefaultDecimalFormat(child, visited));
        }
        if (schema.getAnyOf() != null) {
            schema.getAnyOf().forEach(child -> applyDefaultDecimalFormat(child, visited));
        }
        if (schema.getOneOf() != null) {
            schema.getOneOf().forEach(child -> applyDefaultDecimalFormat(child, visited));
        }
        if (schema.getNot() != null) {
            applyDefaultDecimalFormat(schema.getNot(), visited);
        }
    }

    private void rewriteArrayItemRef(Map<String, Schema> schemas, String containerSchemaName, String arrayProperty, String dtoSchemaName) {
        Schema<?> containerSchema = schemas.get(containerSchemaName);
        if (containerSchema == null || containerSchema.getProperties() == null) {
            return;
        }

        Schema<?> arrayCandidate = containerSchema.getProperties().get(arrayProperty);
        if (arrayCandidate == null) {
            return;
        }

        Schema<?> resolvedArray = dereferenceSchema(schemas, arrayCandidate);
        if (!"array".equals(singleNonNullSchemaType(resolvedArray)) || resolvedArray.getItems() == null) {
            return;
        }

        Schema<?> resolvedItems = dereferenceSchema(schemas, resolvedArray.getItems());
        if (!isGenericRestApiResourceRef(resolvedArray.getItems(), resolvedItems)) {
            return;
        }

        String resourceSchemaName = ensureConcreteRestApiResourceSchema(schemas, dtoSchemaName);
        resolvedArray.setItems(refSchema(resourceSchemaName));
    }

    private Schema<?> dereferenceSchema(Map<String, Schema> schemas, Schema<?> schema) {
        if (schema == null || schema.get$ref() == null) {
            return schema;
        }
        String ref = schema.get$ref();
        String prefix = "#/components/schemas/";
        if (!ref.startsWith(prefix)) {
            return schema;
        }
        return schemas.getOrDefault(ref.substring(prefix.length()), schema);
    }

    private boolean isGenericRestApiResourceRef(Schema<?> rawItems, Schema<?> resolvedItems) {
        if (rawItems != null && "#/components/schemas/RestApiResource".equals(rawItems.get$ref())) {
            return true;
        }
        return resolvedItems != null
                && resolvedItems.getProperties() != null
                && resolvedItems.getProperties().containsKey("content")
                && resolvedItems.getProperties().containsKey("_links");
    }

    private String ensureConcreteRestApiResourceSchema(Map<String, Schema> schemas, String dtoSchemaName) {
        String resourceSchemaName = "RestApiResource" + dtoSchemaName;
        if (schemas.containsKey(resourceSchemaName)) {
            return resourceSchemaName;
        }

        if (!schemas.containsKey(dtoSchemaName)) {
            return "RestApiResource";
        }

        ComposedSchema resourceSchema = new ComposedSchema();
        resourceSchema.addAllOfItem(refSchema(dtoSchemaName));

        ObjectSchema linksSchema = new ObjectSchema();
        linksSchema.addProperty("_links", refSchema("RestApiLinks"));
        resourceSchema.addAllOfItem(linksSchema);

        schemas.put(resourceSchemaName, resourceSchema);
        return resourceSchemaName;
    }

    private Schema<?> refSchema(String schemaName) {
        return new Schema<>().$ref("#/components/schemas/" + schemaName);
    }
}


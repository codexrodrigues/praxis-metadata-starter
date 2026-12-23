package org.praxisplatform.uischema.surface;

import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.annotation.WorkflowAction;
import org.praxisplatform.uischema.controller.base.AbstractCreateUpdateResourceController;
import org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController;
import org.praxisplatform.uischema.controller.base.AbstractResourceController;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.CanonicalOperationResolver;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;
import org.praxisplatform.uischema.schema.SchemaReferenceResolver;
import org.praxisplatform.uischema.validation.AnnotationConflictMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.ResolvableType;
import org.praxisplatform.uischema.schema.ApiResourceIdentityResolver;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.HttpEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Descobre surfaces a partir de metodos reais registrados no Spring MVC.
 *
 * <p>
 * O registry apoia-se em {@link RequestMappingHandlerMapping}, {@link CanonicalOperationResolver}
 * e {@link SchemaReferenceResolver}. Ele nao constroi contrato paralelo; apenas aponta para
 * operacoes e schemas canonicamente publicados.
 * </p>
 *
 * <p>
 * Alem de surfaces explicitas anotadas com {@link UiSurface}, a implementacao tambem deriva
 * automaticamente surfaces baseline para operacoes resource-oriented como list, detail, create e
 * edit quando a hierarquia canonica do controller permite isso.
 * </p>
 */
public class AnnotationDrivenSurfaceDefinitionRegistry implements SurfaceDefinitionRegistry {

    private static final Logger logger = LoggerFactory.getLogger(AnnotationDrivenSurfaceDefinitionRegistry.class);
    private static final Method GET_ID_FIELD_METHOD = resolveControllerMethod("getIdFieldName");

    private final RequestMappingHandlerMapping handlerMapping;
    private final ApplicationContext applicationContext;
    private final CanonicalOperationResolver canonicalOperationResolver;
    private final SchemaReferenceResolver schemaReferenceResolver;
    private final ApiResourceIdentityResolver resourceIdentityResolver;
    private final AnnotationConflictMode conflictMode;
    private volatile SurfaceRegistrySnapshot cachedSnapshot;

    public AnnotationDrivenSurfaceDefinitionRegistry(
            RequestMappingHandlerMapping handlerMapping,
            ApplicationContext applicationContext,
            CanonicalOperationResolver canonicalOperationResolver,
            SchemaReferenceResolver schemaReferenceResolver,
            AnnotationConflictMode conflictMode
    ) {
        this.handlerMapping = handlerMapping;
        this.resourceIdentityResolver = new ApiResourceIdentityResolver(handlerMapping);
        this.applicationContext = applicationContext;
        this.canonicalOperationResolver = canonicalOperationResolver;
        this.schemaReferenceResolver = schemaReferenceResolver;
        this.conflictMode = conflictMode;
    }

    @Override
    public List<SurfaceDefinition> findByResourceKey(String resourceKey) {
        return snapshot().byResourceKey().getOrDefault(resourceKey, List.of());
    }

    @Override
    public List<SurfaceDefinition> findByGroup(String group) {
        return snapshot().byGroup().getOrDefault(group, List.of());
    }

    private SurfaceRegistrySnapshot snapshot() {
        SurfaceRegistrySnapshot current = cachedSnapshot;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            current = cachedSnapshot;
            if (current == null) {
                current = buildSnapshot();
                cachedSnapshot = current;
            }
            return current;
        }
    }

    private SurfaceRegistrySnapshot buildSnapshot() {
        Map<RequestMappingInfo, HandlerMethod> handlerMethods = handlerMapping.getHandlerMethods();
        Map<String, String> resourceIconsByKey = indexResourceIconsByKey(handlerMethods);
        List<SurfaceDefinition> definitions = handlerMethods.entrySet().stream()
                .flatMap(entry -> toDefinitions(entry, handlerMethods, resourceIconsByKey).stream())
                .sorted(Comparator
                        .comparing(SurfaceDefinition::resourceKey, Comparator.nullsLast(String::compareTo))
                        .thenComparingInt(SurfaceDefinition::order)
                        .thenComparing(SurfaceDefinition::id, Comparator.nullsLast(String::compareTo))
                )
                .toList();
        Map<String, List<SurfaceDefinition>> byResourceKey = indexBy(definitions, SurfaceDefinition::resourceKey);
        Map<String, List<SurfaceDefinition>> byGroup = indexBy(definitions, SurfaceDefinition::group);
        return new SurfaceRegistrySnapshot(definitions, byResourceKey, byGroup);
    }

    private Map<String, String> indexResourceIconsByKey(
            Map<RequestMappingInfo, HandlerMethod> handlerMethods
    ) {
        if (handlerMethods == null || handlerMethods.isEmpty()) {
            return Map.of();
        }
        Map<String, String> iconsByKey = new LinkedHashMap<>();
        for (HandlerMethod method : handlerMethods.values()) {
            Class<?> beanType = org.springframework.util.ClassUtils.getUserClass(method.getBeanType());
            ApiResource targetResource = AnnotationUtils.findAnnotation(beanType, ApiResource.class);
            if (targetResource != null
                    && StringUtils.hasText(targetResource.resourceKey())
                    && StringUtils.hasText(targetResource.icon())) {
                iconsByKey.putIfAbsent(targetResource.resourceKey().trim(), targetResource.icon().trim());
            }
        }
        return iconsByKey;
    }

    private List<SurfaceDefinition> toDefinitions(
            Map.Entry<RequestMappingInfo, HandlerMethod> entry,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods,
            Map<String, String> resourceIconsByKey
    ) {
        HandlerMethod handlerMethod = entry.getValue();
        Class<?> controllerClass = handlerMethod.getBeanType();
        if (!AbstractResourceQueryController.class.isAssignableFrom(controllerClass)) {
            return List.of();
        }
        if (isWorkflowLikeMapping(entry.getKey())) {
            return List.of();
        }

        ResourceDescriptor resource = resolveResourceDescriptor(handlerMethod, controllerClass);
        if (resource == null) {
            return List.of();
        }

        UiSurface explicitSurface = AnnotationUtils.findAnnotation(handlerMethod.getMethod(), UiSurface.class);
        WorkflowAction workflowAction = AnnotationUtils.findAnnotation(handlerMethod.getMethod(), WorkflowAction.class);
        if (workflowAction != null) {
            handleConflictIfPresent(handlerMethod, explicitSurface);
            return List.of();
        }
        if (explicitSurface != null) {
            SurfaceDefinition definition = buildExplicitSurface(
                    entry.getKey(), handlerMethod, resource, explicitSurface, handlerMethods, resourceIconsByKey);
            return definition != null ? List.of(definition) : List.of();
        }

        SurfaceDefinition automatic = buildAutomaticSurface(
                entry.getKey(), handlerMethod, resource, handlerMethods, resourceIconsByKey);
        return automatic != null ? List.of(automatic) : List.of();
    }

    private void handleConflictIfPresent(HandlerMethod handlerMethod, UiSurface explicitSurface) {
        if (explicitSurface == null) {
            return;
        }

        String message = "Method %s#%s declares both @UiSurface and @WorkflowAction. Choose exactly one semantic catalog."
                .formatted(
                        handlerMethod.getBeanType().getName(),
                        handlerMethod.getMethod().getName()
                );

        switch (conflictMode) {
            case FAIL -> throw new IllegalStateException(message);
            case WARN -> logger.warn(message);
            case IGNORE -> {
                // no-op
            }
        }
    }

    private SurfaceDefinition buildExplicitSurface(
            RequestMappingInfo mappingInfo,
            HandlerMethod handlerMethod,
            ResourceDescriptor resource,
            UiSurface surface,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods,
            Map<String, String> resourceIconsByKey
    ) {
        CanonicalOperationRef operationRef = canonicalOperationResolver.resolve(handlerMethod, mappingInfo);
        String schemaType = schemaTypeFor(surface.kind());
        RelatedResourceSurface relatedResource = relatedResource(resource, surface);
        String idField = relatedSchemaIdField(relatedResource, handlerMethods);
        if (relatedResource == null && surface.scope() == SurfaceScope.ITEM && "response".equals(schemaType)) {
            idField = resourceIdentityResolver.resolve(resource.resourcePath(), operationRef.path(), operationRef.method())
                    .map(identity -> identity.get("keyField"))
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .filter(StringUtils::hasText)
                    .orElse(idField);
        }
        CanonicalSchemaRef schemaRef = resolveSchema(operationRef, schemaType, resource, idField);
        SurfaceResponseCardinality responseCardinality = responseCardinalityFor(handlerMethod);

        return new SurfaceDefinition(
                surface.id(),
                resource.resourceKey(),
                resource.resourcePath(),
                resource.group(),
                surface.kind(),
                surface.scope(),
                surface.title(),
                surface.description(),
                StringUtils.hasText(surface.intent()) ? surface.intent() : surface.id(),
                resolveSurfaceIcon(
                        surface.icon(),
                        surface.kind(),
                        surface.id(),
                        resource,
                        relatedResource,
                        resourceIconsByKey),
                schemaType,
                responseCardinality,
                operationRef,
                schemaRef,
                surface.order(),
                List.copyOf(Arrays.asList(surface.requiredAuthorities())),
                List.copyOf(Arrays.asList(surface.allowedStates())),
                List.copyOf(Arrays.asList(surface.tags())),
                relatedResource,
                surface.legalPurpose() != null && surface.legalPurpose().isSpecified()
                        ? surface.legalPurpose().wireValue()
                        : null,
                StringUtils.hasText(surface.legalBasisRef()) ? surface.legalBasisRef().trim() : null,
                contextualReadPath(
                        resource, surface, operationRef, responseCardinality, relatedResource, handlerMethod, handlerMethods),
                surface.primary() ? Boolean.TRUE : null
        );
    }

    private String resolveSurfaceIcon(
            String explicitIcon,
            SurfaceKind kind,
            String surfaceId,
            ResourceDescriptor resource,
            RelatedResourceSurface relatedResource,
            Map<String, String> resourceIconsByKey
    ) {
        if (StringUtils.hasText(explicitIcon)) {
            return explicitIcon.trim();
        }
        if (relatedResource != null
                && StringUtils.hasText(relatedResource.childResourceKey())
                && resourceIconsByKey != null) {
            String targetIcon = resourceIconsByKey.get(relatedResource.childResourceKey().trim());
            if (StringUtils.hasText(targetIcon)) {
                return targetIcon;
            }
        }
        if (kind == SurfaceKind.PARTIAL_FORM) {
            return "tune";
        }
        if (kind == SurfaceKind.FORM) {
            return "create".equals(surfaceId) ? "add" : "edit";
        }
        return resource != null ? resource.icon() : null;
    }

    private String contextualReadPath(
            ResourceDescriptor resource,
            UiSurface surface,
            CanonicalOperationRef operation,
            SurfaceResponseCardinality cardinality,
            RelatedResourceSurface relatedResource,
            HandlerMethod handler,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods
    ) {
        if (!StringUtils.hasText(surface.contextualReadPath())) {
            return resolveDefaultContextualReadPath(
                    resource,
                    surface.id(),
                    surface.kind(),
                    surface.scope(),
                    operation,
                    cardinality,
                    relatedResource,
                    handler,
                    handlerMethods
            );
        }
        String path = surface.contextualReadPath();
        boolean bound = path.startsWith(resource.resourcePath() + "/")
                && path.matches("/[A-Za-z0-9/_-]+\\{id}[A-Za-z0-9/_-]+")
                && handlerMethods.entrySet().stream()
                        .anyMatch(entry -> entry.getValue().getBeanType().equals(handler.getBeanType())
                                && entry.getKey().getPatternValues().contains(path)
                                && entry.getKey().getMethodsCondition().getMethods().equals(
                                        java.util.Set.of(org.springframework.web.bind.annotation.RequestMethod.GET)));
        if (!bound || surface.scope() != SurfaceScope.ITEM || !"GET".equalsIgnoreCase(operation.method())
                || cardinality != SurfaceResponseCardinality.OBJECT
                || (surface.kind() != SurfaceKind.VIEW && surface.kind() != SurfaceKind.READ_PROJECTION)) {
            throw new IllegalStateException("Invalid contextual read binding for " + surface.id());
        }
        return path;
    }

    private String resolveDefaultContextualReadPath(
            ResourceDescriptor resource,
            String surfaceId,
            SurfaceKind kind,
            SurfaceScope scope,
            CanonicalOperationRef operation,
            SurfaceResponseCardinality cardinality,
            RelatedResourceSurface relatedResource,
            HandlerMethod handler,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods
    ) {
        if (relatedResource != null
                || scope != SurfaceScope.ITEM
                || !"GET".equalsIgnoreCase(operation.method())
                || cardinality != SurfaceResponseCardinality.OBJECT
                || (kind != SurfaceKind.VIEW && kind != SurfaceKind.READ_PROJECTION)
                || !StringUtils.hasText(surfaceId)
                || !surfaceId.matches("[A-Za-z0-9_-]+")
                || handler == null
                || !AbstractResourceQueryController.class.isAssignableFrom(handler.getBeanType())) {
            return null;
        }
        Class<?> responseDtoClass = ResolvableType.forClass(handler.getBeanType())
                .as(AbstractResourceQueryController.class)
                .getGeneric(0)
                .resolve();
        Class<?> payloadClass = unwrapSurfacePayloadClass(
                ResolvableType.forMethodReturnType(handler.getMethod(), handler.getBeanType()));
        if (responseDtoClass == null || payloadClass == null || !payloadClass.equals(responseDtoClass)) {
            return null;
        }
        String summaryTemplate =
                resource.resourcePath() + AbstractResourceQueryController.ITEM_SURFACE_SUMMARY_SUBPATH;
        boolean summaryEndpointMapped = handlerMethods.entrySet().stream()
                .anyMatch(entry -> entry.getValue().getBeanType().equals(handler.getBeanType())
                        && entry.getKey().getPatternValues().contains(summaryTemplate)
                        && entry.getKey().getMethodsCondition().getMethods().equals(
                                java.util.Set.of(org.springframework.web.bind.annotation.RequestMethod.GET)));
        if (!summaryEndpointMapped) {
            return null;
        }
        return resource.resourcePath() + "/{id}/surfaces/" + surfaceId + "/summary";
    }

    private Class<?> unwrapSurfacePayloadClass(ResolvableType type) {
        ResolvableType current = type;
        while (current != null && current != ResolvableType.NONE) {
            Class<?> rawClass = current.resolve();
            if (rawClass == null) {
                return null;
            }
            if (ResponseEntity.class.isAssignableFrom(rawClass)
                    || HttpEntity.class.isAssignableFrom(rawClass)
                    || RestApiResponse.class.isAssignableFrom(rawClass)
                    || org.springframework.hateoas.EntityModel.class.isAssignableFrom(rawClass)) {
                current = current.getGeneric(0);
                continue;
            }
            return rawClass;
        }
        return null;
    }

    private RelatedResourceSurface relatedResource(ResourceDescriptor resource, UiSurface surface) {
        List<RelatedFilterBinding> filterBindings = surface.relatedFilterBindings() == null
                ? List.of()
                : Arrays.stream(surface.relatedFilterBindings())
                        .map(binding -> new RelatedFilterBinding(
                                binding.sourceField(),
                                binding.targetFilterField(),
                                binding.operator(),
                                binding.required() ? Boolean.TRUE : null
                        ))
                        .toList();
        RelatedResourceSurface related = new RelatedResourceSurface(
                resource.resourceKey(),
                surface.relatedParentIdPathVariable(),
                surface.relatedChildResourceKey(),
                surface.relatedChildResourcePath(),
                surface.relatedChildParentField(),
                surface.relatedSelectable(),
                surface.relatedSelectionKeyField(),
                List.copyOf(Arrays.asList(surface.relatedChildOperations())),
                filterBindings
        );
        return related.present() ? related : null;
    }

    private SurfaceDefinition buildAutomaticSurface(
            RequestMappingInfo mappingInfo,
            HandlerMethod handlerMethod,
            ResourceDescriptor resource,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods,
            Map<String, String> resourceIconsByKey
    ) {
        AutomaticSurface automaticSurface = resolveAutomaticSurface(handlerMethod, resource.readOnly());
        if (automaticSurface == null) {
            return null;
        }

        CanonicalOperationRef operationRef = canonicalOperationResolver.resolve(handlerMethod, mappingInfo);
        CanonicalSchemaRef schemaRef = resolveSchema(operationRef, automaticSurface.schemaType(), resource);
        SurfaceResponseCardinality responseCardinality = responseCardinalityFor(handlerMethod);
        Operation operation = handlerMethod.getMethodAnnotation(Operation.class);
        String title = operation != null && StringUtils.hasText(operation.summary())
                ? operation.summary()
                : automaticSurface.defaultTitle();
        String description = operation != null && StringUtils.hasText(operation.description())
                ? operation.description()
                : "";

        return new SurfaceDefinition(
                automaticSurface.id(),
                resource.resourceKey(),
                resource.resourcePath(),
                resource.group(),
                automaticSurface.kind(),
                automaticSurface.scope(),
                title,
                description,
                automaticSurface.intent(),
                resolveSurfaceIcon(
                        null,
                        automaticSurface.kind(),
                        automaticSurface.id(),
                        resource,
                        null,
                        resourceIconsByKey),
                automaticSurface.schemaType(),
                responseCardinality,
                operationRef,
                schemaRef,
                automaticSurface.order(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null,
                resolveDefaultContextualReadPath(
                        resource,
                        automaticSurface.id(),
                        automaticSurface.kind(),
                        automaticSurface.scope(),
                        operationRef,
                        responseCardinality,
                        null,
                        handlerMethod,
                        handlerMethods
                )
        );
    }

    private AutomaticSurface resolveAutomaticSurface(HandlerMethod handlerMethod, boolean readOnly) {
        String methodName = handlerMethod.getMethod().getName();
        return switch (methodName) {
            case "getAll" -> new AutomaticSurface("list", SurfaceKind.VIEW, SurfaceScope.COLLECTION, "list", "response", 20, "Listar");
            case "getById" -> new AutomaticSurface("detail", SurfaceKind.VIEW, SurfaceScope.ITEM, "detail", "response", 30, "Detalhar");
            case "create" -> readOnly || !AbstractCreateUpdateResourceController.class.isAssignableFrom(handlerMethod.getBeanType())
                    ? null
                    : new AutomaticSurface("create", SurfaceKind.FORM, SurfaceScope.COLLECTION, "create", "request", 10, "Criar");
            case "update" -> readOnly || !AbstractCreateUpdateResourceController.class.isAssignableFrom(handlerMethod.getBeanType())
                    ? null
                    : new AutomaticSurface("edit", SurfaceKind.FORM, SurfaceScope.ITEM, "edit", "request", 40, "Editar");
            default -> null;
        };
    }

    private CanonicalSchemaRef resolveSchema(
            CanonicalOperationRef operationRef,
            String schemaType,
            ResourceDescriptor resource
    ) {
        return resolveSchema(operationRef, schemaType, resource, null);
    }

    private CanonicalSchemaRef resolveSchema(
            CanonicalOperationRef operationRef,
            String schemaType,
            ResourceDescriptor resource,
            String idFieldOverride
    ) {
        return schemaReferenceResolver.resolve(
                operationRef.path(),
                operationRef.method(),
                schemaType,
                false,
                null,
                null,
                StringUtils.hasText(idFieldOverride) ? idFieldOverride : resource.idField(),
                resource.readOnly()
        );
    }

    private String relatedSchemaIdField(
            RelatedResourceSurface relatedResource,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods
    ) {
        if (relatedResource == null) {
            return null;
        }
        if (relatedResource.selectable()) {
            return relatedResource.selectionKeyField();
        }
        if (!StringUtils.hasText(relatedResource.childResourcePath())) {
            return null;
        }
        String childPath = normalizePath(relatedResource.childResourcePath());
        Map<Class<?>, HandlerMethod> candidatesByController = new LinkedHashMap<>();
        for (HandlerMethod method : handlerMethods.values()) {
            Class<?> beanType = method.getBeanType();
            String basePath = extractControllerBasePath(beanType);
            if (StringUtils.hasText(basePath) && childPath.equals(normalizePath(basePath))) {
                candidatesByController.putIfAbsent(ClassUtils.getUserClass(beanType), method);
            }
        }
        if (candidatesByController.isEmpty()) {
            return null;
        }
        List<HandlerMethod> sortedCandidates = new ArrayList<>(candidatesByController.values());
        sortedCandidates.sort(childControllerPriorityComparator());
        String fallbackIdField = null;
        for (HandlerMethod method : sortedCandidates) {
            Class<?> beanType = method.getBeanType();
            ApiResource childApiResource = AnnotationUtils.findAnnotation(beanType, ApiResource.class);
            if (childApiResource != null && StringUtils.hasText(childApiResource.identity().keyField())) {
                return childApiResource.identity().keyField().trim();
            }
            ResourceIdentity childIdentity = AnnotationUtils.findAnnotation(beanType, ResourceIdentity.class);
            if (childIdentity != null && StringUtils.hasText(childIdentity.keyField())) {
                return childIdentity.keyField().trim();
            }
            String dtoKeyField = resolveResponseDtoIdentityKeyField(beanType, handlerMethods);
            if (StringUtils.hasText(dtoKeyField)) {
                return dtoKeyField;
            }
            Object bean = resolveControllerBean(method);
            if (bean instanceof AbstractResourceQueryController<?, ?, ?>) {
                return resolveIdField(bean);
            }
            fallbackIdField = "id";
        }
        return fallbackIdField;
    }

    private static Comparator<HandlerMethod> childControllerPriorityComparator() {
        return Comparator
                .<HandlerMethod, Boolean>comparing(method ->
                        AnnotationUtils.findAnnotation(ClassUtils.getUserClass(method.getBeanType()), ApiResource.class) == null)
                .thenComparing(method ->
                        !AbstractResourceQueryController.class.isAssignableFrom(ClassUtils.getUserClass(method.getBeanType())))
                .thenComparing(method -> ClassUtils.getUserClass(method.getBeanType()).getName());
    }

    private String resolveResponseDtoIdentityKeyField(
            Class<?> controllerClass,
            Map<RequestMappingInfo, HandlerMethod> handlerMethods
    ) {
        Class<?> userType = org.springframework.util.ClassUtils.getUserClass(controllerClass);
        if (AbstractResourceQueryController.class.isAssignableFrom(userType)) {
            Class<?>[] args = org.springframework.core.GenericTypeResolver.resolveTypeArguments(
                    userType, AbstractResourceQueryController.class);
            if (args != null && args.length >= 1 && args[0] != null && args[0] != Object.class) {
                ResourceIdentity dtoIdentity = AnnotationUtils.findAnnotation(args[0], ResourceIdentity.class);
                if (dtoIdentity != null && StringUtils.hasText(dtoIdentity.keyField())) {
                    return dtoIdentity.keyField().trim();
                }
            }
        }
        return handlerMethods.values().stream()
                .filter(handler -> org.springframework.util.ClassUtils.getUserClass(handler.getBeanType()).equals(userType))
                .sorted(Comparator.comparing(handler -> AnnotationUtils.findAnnotation(
                        handler.getMethod(), UiSurface.class) != null))
                .map(handler -> unwrapResponseDtoClass(
                        ResolvableType.forMethodReturnType(handler.getMethod(), handler.getBeanType())))
                .filter(java.util.Objects::nonNull)
                .map(dto -> AnnotationUtils.findAnnotation(dto, ResourceIdentity.class))
                .filter(identity -> identity != null && StringUtils.hasText(identity.keyField()))
                .map(identity -> identity.keyField().trim())
                .findFirst()
                .orElse(null);
    }

    private Class<?> unwrapResponseDtoClass(ResolvableType type) {
        ResolvableType current = type;
        while (current != null && current != ResolvableType.NONE) {
            Class<?> rawClass = current.resolve();
            if (rawClass == null || rawClass == Void.TYPE || rawClass == Void.class || rawClass == Object.class) {
                return null;
            }
            if (ResponseEntity.class.isAssignableFrom(rawClass)
                    || HttpEntity.class.isAssignableFrom(rawClass)
                    || RestApiResponse.class.isAssignableFrom(rawClass)
                    || PagedModel.class.isAssignableFrom(rawClass)
                    || CollectionModel.class.isAssignableFrom(rawClass)
                    || org.springframework.hateoas.EntityModel.class.isAssignableFrom(rawClass)
                    || Collection.class.isAssignableFrom(rawClass)
                    || rawClass.getName().startsWith("org.springframework.data.domain.Page")
                    || rawClass.getName().startsWith("org.praxisplatform.uischema.dto.CursorPage")) {
                current = current.getGeneric(0);
                continue;
            }
            return rawClass.isArray() ? rawClass.getComponentType() : rawClass;
        }
        return null;
    }

    private ResourceDescriptor resolveResourceDescriptor(HandlerMethod handlerMethod, Class<?> controllerClass) {
        String resourcePath = extractControllerBasePath(controllerClass);
        if (!StringUtils.hasText(resourcePath)) {
            return null;
        }

        ApiResource apiResource = AnnotationUtils.findAnnotation(controllerClass, ApiResource.class);
        ApiGroup apiGroup = AnnotationUtils.findAnnotation(controllerClass, ApiGroup.class);
        String resourceKey = apiResource != null
                ? apiResource.resourceKey().trim()
                : deriveResourceKey(resourcePath);
        Object controllerBean = resolveControllerBean(handlerMethod);
        String idField = resolveIdField(controllerBean);

        return new ResourceDescriptor(
                resourceKey,
                normalizePath(resourcePath),
                apiGroup != null && StringUtils.hasText(apiGroup.value())
                        ? apiGroup.value()
                        : canonicalOperationResolver.resolve(resourcePath, "GET").group(),
                AbstractReadOnlyResourceController.class.isAssignableFrom(controllerClass),
                idField,
                apiResource != null && StringUtils.hasText(apiResource.icon()) ? apiResource.icon().trim() : null
        );
    }

    private Object resolveControllerBean(HandlerMethod handlerMethod) {
        Object bean = handlerMethod.getBean();
        if (bean instanceof String beanName && applicationContext != null && applicationContext.containsBean(beanName)) {
            return applicationContext.getBean(beanName);
        }
        return bean;
    }

    private String resolveIdField(Object controllerBean) {
        if (!(controllerBean instanceof AbstractResourceQueryController<?, ?, ?>)) {
            return "id";
        }
        try {
            if (!GET_ID_FIELD_METHOD.canAccess(controllerBean)) {
                GET_ID_FIELD_METHOD.setAccessible(true);
            }
            Object value = GET_ID_FIELD_METHOD.invoke(controllerBean);
            return value instanceof String stringValue && StringUtils.hasText(stringValue)
                    ? stringValue
                    : "id";
        } catch (Exception ex) {
            return "id";
        }
    }

    private String extractControllerBasePath(Class<?> controllerClass) {
        ApiResource apiResource = AnnotationUtils.findAnnotation(controllerClass, ApiResource.class);
        if (apiResource != null) {
            return firstPath(apiResource.value(), apiResource.path());
        }

        RequestMapping requestMapping = AnnotationUtils.findAnnotation(controllerClass, RequestMapping.class);
        if (requestMapping != null) {
            return firstPath(requestMapping.value(), requestMapping.path());
        }
        return null;
    }

    private String firstPath(String[] values, String[] paths) {
        if (values != null && values.length > 0 && StringUtils.hasText(values[0])) {
            return values[0];
        }
        if (paths != null && paths.length > 0 && StringUtils.hasText(paths[0])) {
            return paths[0];
        }
        return null;
    }

    private String deriveResourceKey(String resourcePath) {
        String normalized = normalizePath(resourcePath);
        String withoutApiPrefix = normalized.startsWith("/api/")
                ? normalized.substring("/api/".length())
                : normalized.substring(1);
        return withoutApiPrefix.replace('/', '.');
    }

    private boolean isWorkflowLikeMapping(RequestMappingInfo mappingInfo) {
        return mappingInfo.getPatternValues().stream().anyMatch(this::isWorkflowLikePath);
    }

    private boolean isWorkflowLikePath(String path) {
        if (!StringUtils.hasText(path)) {
            return false;
        }
        String normalized = normalizePath(path);
        return normalized.contains("/actions/") || normalized.matches(".+:[A-Za-z][A-Za-z0-9-]*$");
    }

    private Map<String, List<SurfaceDefinition>> indexBy(
            List<SurfaceDefinition> definitions,
            java.util.function.Function<SurfaceDefinition, String> keyExtractor
    ) {
        Map<String, List<SurfaceDefinition>> index = new LinkedHashMap<>();
        for (SurfaceDefinition definition : definitions) {
            String key = keyExtractor.apply(definition);
            if (!StringUtils.hasText(key)) {
                continue;
            }
            index.computeIfAbsent(key, ignored -> new ArrayList<>()).add(definition);
        }
        Map<String, List<SurfaceDefinition>> immutableIndex = new LinkedHashMap<>();
        index.forEach((key, value) -> immutableIndex.put(key, List.copyOf(value)));
        return java.util.Collections.unmodifiableMap(immutableIndex);
    }

    private String normalizePath(String path) {
        if (!StringUtils.hasText(path)) {
            return "/";
        }
        String normalized = path.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String schemaTypeFor(SurfaceKind kind) {
        return switch (kind) {
            case FORM, PARTIAL_FORM -> "request";
            case VIEW, READ_PROJECTION, CHART, HIERARCHY_TREE -> "response";
        };
    }

    private SurfaceResponseCardinality responseCardinalityFor(HandlerMethod handlerMethod) {
        if (handlerMethod == null) {
            return SurfaceResponseCardinality.UNKNOWN;
        }
        return responseCardinalityFor(ResolvableType.forMethodReturnType(handlerMethod.getMethod()));
    }

    private SurfaceResponseCardinality responseCardinalityFor(ResolvableType type) {
        if (type == null || type == ResolvableType.NONE) {
            return SurfaceResponseCardinality.UNKNOWN;
        }
        Class<?> rawClass = type.toClass();
        if (rawClass == Void.TYPE || rawClass == Void.class) {
            return SurfaceResponseCardinality.VOID;
        }
        if (ResponseEntity.class.isAssignableFrom(rawClass) || HttpEntity.class.isAssignableFrom(rawClass)) {
            return responseCardinalityFor(type.getGeneric(0));
        }
        if (RestApiResponse.class.isAssignableFrom(rawClass)) {
            return responseCardinalityFor(type.getGeneric(0));
        }
        if (PagedModel.class.isAssignableFrom(rawClass)) {
            return SurfaceResponseCardinality.PAGE;
        }
        if (CollectionModel.class.isAssignableFrom(rawClass)) {
            return SurfaceResponseCardinality.COLLECTION;
        }
        if (rawClass.isArray() || Collection.class.isAssignableFrom(rawClass)) {
            return SurfaceResponseCardinality.COLLECTION;
        }
        if (rawClass.getName().startsWith("org.springframework.data.domain.Page")) {
            return SurfaceResponseCardinality.PAGE;
        }
        if (rawClass == Object.class && type.hasUnresolvableGenerics()) {
            return SurfaceResponseCardinality.UNKNOWN;
        }
        return SurfaceResponseCardinality.OBJECT;
    }

    private static Method resolveControllerMethod(String name) {
        try {
            return AbstractResourceQueryController.class.getDeclaredMethod(name);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException("Metodo canonico do controller nao encontrado: " + name, ex);
        }
    }

    private record AutomaticSurface(
            String id,
            SurfaceKind kind,
            SurfaceScope scope,
            String intent,
            String schemaType,
            int order,
            String defaultTitle
    ) {
    }

    private record ResourceDescriptor(
            String resourceKey,
            String resourcePath,
            String group,
            boolean readOnly,
            String idField,
            String icon
    ) {
    }

    private record SurfaceRegistrySnapshot(
            List<SurfaceDefinition> definitions,
            Map<String, List<SurfaceDefinition>> byResourceKey,
            Map<String, List<SurfaceDefinition>> byGroup
    ) {
    }
}

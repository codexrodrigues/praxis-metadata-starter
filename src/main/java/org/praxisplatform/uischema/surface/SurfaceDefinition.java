package org.praxisplatform.uischema.surface;

import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;

import java.util.List;

/**
 * Definicao estavel de uma surface descoberta a partir de operacoes reais do recurso.
 *
 * <p>
 * Este record representa a camada interna canonica usada pelo registry e pelo catalogo de
 * surfaces. Ele conecta identidade semantica, operacao OpenAPI canonica e referencia de schema
 * sem carregar payload inline ou contrato paralelo.
 * </p>
 */
public record SurfaceDefinition(
        String id,
        String resourceKey,
        String resourcePath,
        String group,
        SurfaceKind kind,
        SurfaceScope scope,
        String title,
        String description,
        String intent,
        String icon,
        String schemaType,
        SurfaceResponseCardinality responseCardinality,
        CanonicalOperationRef operation,
        CanonicalSchemaRef schema,
        int order,
        List<String> requiredAuthorities,
        List<String> allowedStates,
        List<String> tags,
        RelatedResourceSurface relatedResource,
        String legalPurpose,
        String legalBasisRef,
        String contextualReadPath,
        Boolean primary
) {
    public SurfaceDefinition(
            String id,
            String resourceKey,
            String resourcePath,
            String group,
            SurfaceKind kind,
            SurfaceScope scope,
            String title,
            String description,
            String intent,
            String icon,
            String schemaType,
            SurfaceResponseCardinality responseCardinality,
            CanonicalOperationRef operation,
            CanonicalSchemaRef schema,
            int order,
            List<String> requiredAuthorities,
            List<String> allowedStates,
            List<String> tags,
            RelatedResourceSurface relatedResource,
            String legalPurpose,
            String legalBasisRef,
            String contextualReadPath
    ) {
        this(id, resourceKey, resourcePath, group, kind, scope, title, description, intent, icon, schemaType,
                responseCardinality, operation, schema, order, requiredAuthorities, allowedStates, tags,
                relatedResource, legalPurpose, legalBasisRef, contextualReadPath, null);
    }

    public SurfaceDefinition(
        String id,
        String resourceKey,
        String resourcePath,
        String group,
        SurfaceKind kind,
        SurfaceScope scope,
        String title,
        String description,
        String intent,
        String icon,
        String schemaType,
        SurfaceResponseCardinality responseCardinality,
        CanonicalOperationRef operation,
        CanonicalSchemaRef schema,
        int order,
        List<String> requiredAuthorities,
        List<String> allowedStates,
        List<String> tags,
        RelatedResourceSurface relatedResource,
        String legalPurpose,
        String legalBasisRef
    ) {
        this(id, resourceKey, resourcePath, group, kind, scope, title, description, intent, icon, schemaType, responseCardinality, operation, schema, order, requiredAuthorities, allowedStates, tags, relatedResource, legalPurpose, legalBasisRef, null, null);
    }

    public SurfaceDefinition {
        icon = icon != null && !icon.isBlank() ? icon.trim() : null;
        legalPurpose = legalPurpose != null && !legalPurpose.isBlank() ? legalPurpose.trim() : null;
        legalBasisRef = legalBasisRef != null && !legalBasisRef.isBlank() ? legalBasisRef.trim() : null;
        primary = Boolean.TRUE.equals(primary) ? Boolean.TRUE : null;
    }

    public SurfaceDefinition(
            String id,
            String resourceKey,
            String resourcePath,
            String group,
            SurfaceKind kind,
            SurfaceScope scope,
            String title,
            String description,
            String intent,
            String icon,
            String schemaType,
            SurfaceResponseCardinality responseCardinality,
            CanonicalOperationRef operation,
            CanonicalSchemaRef schema,
            int order,
            List<String> requiredAuthorities,
            List<String> allowedStates,
            List<String> tags,
            RelatedResourceSurface relatedResource
    ) {
        this(
                id,
                resourceKey,
                resourcePath,
                group,
                kind,
                scope,
                title,
                description,
                intent,
                icon,
                schemaType,
                responseCardinality,
                operation,
                schema,
                order,
                requiredAuthorities,
                allowedStates,
                tags,
                relatedResource,
                null,
                null
        );
    }

    public SurfaceDefinition(
            String id,
            String resourceKey,
            String resourcePath,
            String group,
            SurfaceKind kind,
            SurfaceScope scope,
            String title,
            String description,
            String intent,
            String schemaType,
            SurfaceResponseCardinality responseCardinality,
            CanonicalOperationRef operation,
            CanonicalSchemaRef schema,
            int order,
            List<String> requiredAuthorities,
            List<String> allowedStates,
            List<String> tags,
            RelatedResourceSurface relatedResource
    ) {
        this(
                id,
                resourceKey,
                resourcePath,
                group,
                kind,
                scope,
                title,
                description,
                intent,
                null,
                schemaType,
                responseCardinality,
                operation,
                schema,
                order,
                requiredAuthorities,
                allowedStates,
                tags,
                relatedResource,
                null,
                null
        );
    }

    public SurfaceDefinition(
            String id,
            String resourceKey,
            String resourcePath,
            String group,
            SurfaceKind kind,
            SurfaceScope scope,
            String title,
            String description,
            String intent,
            String schemaType,
            SurfaceResponseCardinality responseCardinality,
            CanonicalOperationRef operation,
            CanonicalSchemaRef schema,
            int order,
            List<String> requiredAuthorities,
            List<String> allowedStates,
            List<String> tags
    ) {
        this(
                id,
                resourceKey,
                resourcePath,
                group,
                kind,
                scope,
                title,
                description,
                intent,
                null,
                schemaType,
                responseCardinality,
                operation,
                schema,
                order,
                requiredAuthorities,
                allowedStates,
                tags,
                null,
                null,
                null
        );
    }
}

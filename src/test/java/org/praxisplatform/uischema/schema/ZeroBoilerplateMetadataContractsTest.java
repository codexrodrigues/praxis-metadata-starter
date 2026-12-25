package org.praxisplatform.uischema.schema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.FieldConfigProperties;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.DrawerRelation;
import org.praxisplatform.uischema.annotation.FilterBinding;
import org.praxisplatform.uischema.annotation.KpiAggregation;
import org.praxisplatform.uischema.annotation.UiBoolean;
import org.praxisplatform.uischema.annotation.UiDrawer;
import org.praxisplatform.uischema.annotation.UiFileAttachment;
import org.praxisplatform.uischema.annotation.UiFileBinding;
import org.praxisplatform.uischema.annotation.UiFormat;
import org.praxisplatform.uischema.annotation.UiKpiBand;
import org.praxisplatform.uischema.annotation.UiKpiBandItem;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.authoring.XUiFieldSchemaRegistry;
import org.praxisplatform.uischema.capability.OpenApiCanonicalCapabilityResolver;
import org.praxisplatform.uischema.controller.base.AbstractResourceQueryController;
import org.praxisplatform.uischema.extension.CustomOpenApiResolver;
import org.praxisplatform.uischema.extension.FilterFieldMetadataInheritanceSupport;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.service.base.BaseResourceQueryService;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ZeroBoilerplateMetadataContractsTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void resourceSortabilitySchemaEnricherEmitsDefaultSortAndOmitsWhenUnsorted() throws Exception {
        Sort expectedSort = Sort.by(Sort.Order.desc("priorityRank"), Sort.Order.asc("projectCode"));
        SortedProjectsController sortedController = new SortedProjectsController(expectedSort);
        UnsortedProjectsController unsortedController = new UnsortedProjectsController();

        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        Method filterMethod = SortedProjectsController.class.getMethod("listProjects");
        Method unsortedMethod = UnsortedProjectsController.class.getMethod("listProjects");
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/projects/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(sortedController, filterMethod)
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/unsorted-projects/filter").methods(RequestMethod.POST).build(),
                new HandlerMethod(unsortedController, unsortedMethod)
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        ResourceSortabilitySchemaEnricher enricher = new ResourceSortabilitySchemaEnricher(mapping, null);

        Map<String, Object> responseSchema = new LinkedHashMap<>();
        Map<String, Object> resourceMeta = new LinkedHashMap<>();
        resourceMeta.put("idField", "id");
        resourceMeta.put("idFieldValid", true);
        resourceMeta.put("readOnly", false);
        resourceMeta.put("resourceKey", "catalog.projects");
        resourceMeta.put("capabilities", Map.of("filter", true));
        Map<String, Object> xUi = new LinkedHashMap<>();
        xUi.put("resource", resourceMeta);
        responseSchema.put("x-ui", xUi);
        responseSchema.put("properties", new LinkedHashMap<>(Map.of(
                "projectCode", new LinkedHashMap<>(Map.of("type", "string"))
        )));

        enricher.enrich(responseSchema, "/api/catalog/projects", "response");

        List<Map<String, Object>> defaultSort = (List<Map<String, Object>>) resourceMeta.get("defaultSort");
        assertNotNull(defaultSort);
        assertEquals(2, defaultSort.size());
        assertEquals(Map.of("field", "priorityRank", "direction", "desc"), defaultSort.get(0));
        assertEquals(Map.of("field", "projectCode", "direction", "asc"), defaultSort.get(1));

        JsonSchema resourceSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(objectMapper.readTree(resolveProjectFile("docs/spec/x-ui-resource.schema.json").toFile()));
        Set<ValidationMessage> errors = resourceSchema.validate(objectMapper.valueToTree(resourceMeta));
        assertTrue(errors.isEmpty(), "x-ui.resource with defaultSort must pass schema: " + errors);

        // Negative: unsorted service omits defaultSort
        Map<String, Object> unsortedSchema = new LinkedHashMap<>();
        Map<String, Object> unsortedResourceMeta = new LinkedHashMap<>();
        unsortedSchema.put("x-ui", new LinkedHashMap<>(Map.of("resource", unsortedResourceMeta)));
        unsortedSchema.put("properties", new LinkedHashMap<>());
        enricher.enrich(unsortedSchema, "/api/catalog/unsorted-projects", "response");
        assertFalse(unsortedResourceMeta.containsKey("defaultSort"));

        // Negative: request schema does not receive defaultSort
        Map<String, Object> requestSchema = new LinkedHashMap<>();
        Map<String, Object> requestResourceMeta = new LinkedHashMap<>();
        requestSchema.put("x-ui", new LinkedHashMap<>(Map.of("resource", requestResourceMeta)));
        requestSchema.put("properties", new LinkedHashMap<>());
        enricher.enrich(requestSchema, "/api/catalog/projects", "request");
        assertFalse(requestResourceMeta.containsKey("defaultSort"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void filteredSchemaProjectionPreservesDefaultSortDrawerKpiBandFileAttachmentAndGovernedByResourceKey() throws Exception {
        Sort expectedSort = Sort.by(Sort.Order.desc("createdAt"));
        RichProjectController controller = new RichProjectController(expectedSort);
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        Method getAllMethod = RichProjectController.class.getMethod("listProjects");
        Method createMethod = RichProjectController.class.getMethod("createProject");
        Method relatedTasksMethod = RichProjectController.class.getMethod("relatedTasks", Long.class);
        Method duplicateManualMethod = RichProjectController.class.getMethod("manualDocs", Long.class);
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/rich-projects").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, getAllMethod)
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/rich-projects").methods(RequestMethod.POST).build(),
                new HandlerMethod(controller, createMethod)
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/rich-projects/{id}/tasks").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, relatedTasksMethod)
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/rich-projects/{id}/documents").methods(RequestMethod.GET).build(),
                new HandlerMethod(controller, duplicateManualMethod)
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        JsonNode openApiDoc = objectMapper.readTree("""
                {
                  "paths": {
                    "/api/catalog/rich-projects": {
                      "get": {
                        "operationId": "listProjects",
                        "responses": {
                          "200": {
                            "content": {
                              "application/json": {
                                "schema": { "$ref": "#/components/schemas/RichProjectDTO" }
                              }
                            }
                          }
                        }
                      },
                      "post": {
                        "operationId": "createProject",
                        "requestBody": {
                          "content": {
                            "application/json": {
                              "schema": { "$ref": "#/components/schemas/RichProjectDTO" }
                            }
                          }
                        },
                        "responses": {
                          "200": {
                            "content": {
                              "application/json": {
                                "schema": { "$ref": "#/components/schemas/RichProjectDTO" }
                              }
                            }
                          }
                        }
                      }
                    }
                  },
                  "components": {
                    "schemas": {
                      "RichProjectDTO": {
                        "type": "object",
                        "properties": {
                          "id": { "type": "integer" },
                          "createdAt": { "type": "string" }
                        }
                      }
                    }
                  }
                }
                """);

        OpenApiDocumentService docService = new StaticOpenApiDocService("catalog", openApiDoc);
        FilteredSchemaProjectionService projectionService = new FilteredSchemaProjectionService(
                objectMapper,
                null,
                docService,
                new OpenApiCanonicalOperationResolver(docService, null),
                new FilteredSchemaReferenceResolver(),
                new OpenApiCanonicalCapabilityResolver(docService),
                () -> null,
                null,
                null,
                null,
                new ApiResourceIdentityResolver(mapping),
                null,
                null,
                new ResourceSortabilitySchemaEnricher(mapping, null),
                null
        );

        FilteredSchemaProjectionResult responseResult = projectionService.project(new FilteredSchemaProjectionRequest(
                "/api/catalog/rich-projects", null, "get", false, "response", null, null, null));
        Map<String, Object> responseXUi = (Map<String, Object>) responseResult.schema().get("x-ui");
        assertNotNull(responseXUi);

        // 1. defaultSort + governedByResourceKey in x-ui.resource
        Map<String, Object> resourceMeta = (Map<String, Object>) responseXUi.get("resource");
        assertEquals("catalog.projects", resourceMeta.get("governedByResourceKey"));
        List<Map<String, Object>> defaultSort = (List<Map<String, Object>>) resourceMeta.get("defaultSort");
        assertEquals(List.of(Map.of("field", "createdAt", "direction", "desc")), defaultSort);

        // 2. drawer with explicit relation + projected @UiSurface(relatedChildResourcePath) without duplication
        Map<String, Object> drawer = (Map<String, Object>) responseXUi.get("drawer");
        assertNotNull(drawer);
        assertEquals("Detalhes do projeto", drawer.get("title"));
        assertEquals("lg", drawer.get("width"));
        assertEquals(Boolean.TRUE, drawer.get("showQuickView"));
        List<Map<String, Object>> relations = (List<Map<String, Object>>) drawer.get("relations");
        assertEquals(2, relations.size());
        assertEquals("documents", relations.get(0).get("id"));
        assertEquals("/api/catalog/documents", relations.get(0).get("resourcePath"));
        assertEquals(Boolean.TRUE, relations.get(0).get("primary"));
        assertEquals("tasks", relations.get(1).get("id"));
        assertEquals("/api/catalog/tasks", relations.get(1).get("resourcePath"));
        assertEquals("projectId", relations.get(1).get("parentField"));
        assertEquals("tasks", relations.get(1).get("sourceSurfaceId"));
        List<Map<String, Object>> projectedBindings = (List<Map<String, Object>>) relations.get(1).get("filterBindings");
        assertEquals(1, projectedBindings.size());
        assertEquals("id", projectedBindings.get(0).get("sourceField"));
        assertEquals("projectId", projectedBindings.get(0).get("targetFilterField"));

        // 3. kpiBand
        Map<String, Object> kpiBand = (Map<String, Object>) responseXUi.get("kpiBand");
        assertNotNull(kpiBand);
        assertEquals("Resumo executivo", kpiBand.get("title"));
        List<Map<String, Object>> kpiItems = (List<Map<String, Object>>) kpiBand.get("items");
        assertEquals(2, kpiItems.size());
        assertEquals("COUNT", kpiItems.get(0).get("aggregation"));
        assertEquals("status", kpiItems.get(0).get("keyFilterField"));
        assertEquals("SUM", kpiItems.get(1).get("aggregation"));
        assertEquals("budgetAmount", kpiItems.get(1).get("field"));

        // 4. class-level fileAttachment
        Map<String, Object> fileAttachment = (Map<String, Object>) responseXUi.get("fileAttachment");
        assertNotNull(fileAttachment);
        assertEquals("/api/files", fileAttachment.get("resourcePath"));
        assertEquals(List.of("application/pdf", "image/png"), fileAttachment.get("acceptedMimeTypes"));
        assertEquals(5_242_880L, fileAttachment.get("maxFileSizeBytes"));
        assertEquals(Boolean.TRUE, fileAttachment.get("multiple"));

        // Negative: request schema strips response-only drawer & kpiBand, but preserves form-level fileAttachment
        FilteredSchemaProjectionResult requestResult = projectionService.project(new FilteredSchemaProjectionRequest(
                "/api/catalog/rich-projects", null, "post", false, "request", null, null, null));
        Map<String, Object> requestXUi = (Map<String, Object>) requestResult.schema().get("x-ui");
        assertFalse(requestXUi.containsKey("drawer"));
        assertFalse(requestXUi.containsKey("kpiBand"));
        assertNotNull(requestXUi.get("fileAttachment"), "Form request schema should retain class-level @UiFileAttachment");

        // Verify defaultSort participates in X-Schema-Hash / ETag
        RichProjectController altSortController = new RichProjectController(Sort.by(Sort.Order.asc("createdAt")));
        RequestMappingHandlerMapping altMapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> altHandlers = new LinkedHashMap<>();
        altHandlers.put(
                RequestMappingInfo.paths("/api/catalog/rich-projects").methods(RequestMethod.GET).build(),
                new HandlerMethod(altSortController, getAllMethod)
        );
        altHandlers.put(
                RequestMappingInfo.paths("/api/catalog/rich-projects/{id}/tasks").methods(RequestMethod.GET).build(),
                new HandlerMethod(altSortController, relatedTasksMethod)
        );
        altHandlers.put(
                RequestMappingInfo.paths("/api/catalog/rich-projects/{id}/documents").methods(RequestMethod.GET).build(),
                new HandlerMethod(altSortController, duplicateManualMethod)
        );
        when(altMapping.getHandlerMethods()).thenReturn(altHandlers);
        FilteredSchemaProjectionService altProjectionService = new FilteredSchemaProjectionService(
                objectMapper,
                null,
                docService,
                new OpenApiCanonicalOperationResolver(docService, null),
                new FilteredSchemaReferenceResolver(),
                new OpenApiCanonicalCapabilityResolver(docService),
                () -> null,
                null,
                null,
                null,
                new ApiResourceIdentityResolver(altMapping),
                null,
                null,
                new ResourceSortabilitySchemaEnricher(altMapping, null),
                null
        );
        FilteredSchemaProjectionResult altResponseResult = altProjectionService.project(new FilteredSchemaProjectionRequest(
                "/api/catalog/rich-projects", null, "get", false, "response", null, null, null));
        assertNotEquals(responseResult.schemaHash(), altResponseResult.schemaHash(),
                "Changing defaultSort must change X-Schema-Hash");
        assertNotEquals(responseResult.eTag(), altResponseResult.eTag(),
                "Changing defaultSort must change ETag");
    }

    @Test
    @SuppressWarnings("unchecked")
    void uiDrawerWithoutIncludeRelatedSurfacesDoesNotMergeRelatedSurfacesAndAbsentDrawerEmitsNothing() throws Exception {
        ManualOnlyDrawerController manualOnly = new ManualOnlyDrawerController();
        PlainRelatedSurfaceController plain = new PlainRelatedSurfaceController();

        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/manual-drawer").methods(RequestMethod.GET).build(),
                new HandlerMethod(manualOnly, ManualOnlyDrawerController.class.getMethod("listItems"))
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/manual-drawer/{id}/tasks").methods(RequestMethod.GET).build(),
                new HandlerMethod(manualOnly, ManualOnlyDrawerController.class.getMethod("relatedTasks", Long.class))
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/plain").methods(RequestMethod.GET).build(),
                new HandlerMethod(plain, PlainRelatedSurfaceController.class.getMethod("listItems"))
        );
        handlers.put(
                RequestMappingInfo.paths("/api/catalog/plain/{id}/tasks").methods(RequestMethod.GET).build(),
                new HandlerMethod(plain, PlainRelatedSurfaceController.class.getMethod("relatedTasks", Long.class))
        );
        when(mapping.getHandlerMethods()).thenReturn(handlers);

        ApiResourceIdentityResolver resolver = new ApiResourceIdentityResolver(mapping);

        Map<String, Object> manualDrawer = resolver.resolveDrawer("/api/catalog/manual-drawer", "get").orElseThrow();
        List<Map<String, Object>> relations = (List<Map<String, Object>>) manualDrawer.get("relations");
        assertEquals(1, relations.size());
        assertEquals("/api/catalog/notes", relations.get(0).get("resourcePath"));

        // Backward compatibility: controller without @UiDrawer emits no drawer even if @UiSurface(relatedChildResourcePath) exists
        assertTrue(resolver.resolveDrawer("/api/catalog/plain", "get").isEmpty());
        assertTrue(resolver.resolveKpiBand("/api/catalog/plain", "get").isEmpty());
        assertTrue(resolver.resolveFileAttachment("/api/catalog/plain", "get").isEmpty());
        assertFalse(resolver.resolveResourceMetadata("/api/catalog/plain").map(m -> m.containsKey("governedByResourceKey")).orElse(false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void uiFormatUseGroupingAndFileAnnotationsProjectAndPassStrictFieldSchema() {
        JsonSchema fieldSchema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(XUiFieldSchemaRegistry.loadSchema(objectMapper));

        ModelConverters converters = new ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(objectMapper));
        Schema<?> dtoSchema = converters.resolveAsResolvedSchema(
                new AnnotatedType(ProjectDetailDTO.class).resolveAsRef(false)
        ).schema;
        assertNotNull(dtoSchema);

        // Positive: @UiFormat(useGrouping = false)
        Map<String, Object> refYearXui = getXui(dtoSchema.getProperties().get("referenceYear"));
        assertEquals(Boolean.FALSE, refYearXui.get(FieldConfigProperties.USE_GROUPING.getValue()));
        Map<String, Object> valuePresentation = (Map<String, Object>) refYearXui.get("valuePresentation");
        assertNotNull(valuePresentation);
        assertEquals("number", valuePresentation.get("type"));
        assertEquals(Boolean.FALSE, ((Map<String, Object>) valuePresentation.get("number")).get("useGrouping"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(refYearXui)).isEmpty());

        // Backward compatibility: default @UiFormat omits useGrouping
        Map<String, Object> amountXui = getXui(dtoSchema.getProperties().get("budgetAmount"));
        assertFalse(amountXui.containsKey(FieldConfigProperties.USE_GROUPING.getValue()));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(amountXui)).isEmpty());

        // Positive: @UiFileAttachment and @UiFileBinding on fields
        Map<String, Object> attachmentXui = getXui(dtoSchema.getProperties().get("attachments"));
        Map<String, Object> fileAttachment = (Map<String, Object>) attachmentXui.get("fileAttachment");
        assertNotNull(fileAttachment);
        assertEquals("/api/files", fileAttachment.get("resourcePath"));
        assertEquals(3, fileAttachment.get("maxFiles"));
        assertEquals(Boolean.TRUE, fileAttachment.get("allowPreview"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(attachmentXui)).isEmpty());

        Map<String, Object> contractFileXui = getXui(dtoSchema.getProperties().get("contractFileId"));
        Map<String, Object> fileBinding = (Map<String, Object>) contractFileXui.get("fileBinding");
        assertNotNull(fileBinding);
        assertEquals("contractFileName", fileBinding.get("fileNameField"));
        assertEquals("/api/files/upload", fileBinding.get("uploadEndpoint"));
        assertEquals("/api/files/{fileId}/content", fileBinding.get("downloadEndpointTemplate"));
        assertTrue(fieldSchema.validate(objectMapper.valueToTree(contractFileXui)).isEmpty());

        // Filter inheritance preserves useGrouping=false on numeric filter target
        Schema<?> filterSchema = converters.resolveAsResolvedSchema(
                new AnnotatedType(ProjectFilterDTO.class).resolveAsRef(false)
        ).schema;
        FilterFieldMetadataInheritanceSupport.inheritToOpenApiFilterSchema(
                filterSchema, ProjectFilterDTO.class, dtoSchema, ProjectDetailDTO.class, Map.of());
        Map<String, Object> inheritedFilterXui = getXui(filterSchema.getProperties().get("referenceYear"));
        assertEquals(Boolean.FALSE, inheritedFilterXui.get(FieldConfigProperties.USE_GROUPING.getValue()));
    }

    @Test
    void failFastValidationsRejectInvalidKpiBandDrawerRelationFilterBindingAndFileBounds() {
        assertThrows(IllegalArgumentException.class, () ->
                CustomOpenApiResolver.serializeUiKpiBand(InvalidSumKpiDTO.class.getAnnotation(UiKpiBand.class)));
        assertThrows(IllegalArgumentException.class, () ->
                CustomOpenApiResolver.serializeUiKpiBand(EmptyKpiDTO.class.getAnnotation(UiKpiBand.class)));
        assertThrows(IllegalArgumentException.class, () ->
                CustomOpenApiResolver.serializeUiKpiBand(DuplicateIdKpiDTO.class.getAnnotation(UiKpiBand.class)));
        assertThrows(IllegalArgumentException.class, () ->
                CustomOpenApiResolver.serializeUiDrawer(InvalidDrawerDTO.class.getAnnotation(UiDrawer.class)));
        assertThrows(IllegalArgumentException.class, () ->
                CustomOpenApiResolver.serializeUiFileAttachment(InvalidFileAttachmentDTO.class.getAnnotation(UiFileAttachment.class)));
    }

    // --- Synthetic Neutral Fixtures ---

    static class ProjectFilterDTO implements GenericFilterDTO {
        @Filterable(operation = Filterable.FilterOperation.EQUAL)
        @UISchema(label = "Ano de referencia", type = FieldDataType.NUMBER, controlType = FieldControlType.NUMERIC_TEXT_BOX)
        private Integer referenceYear;

        public Integer getReferenceYear() { return referenceYear; }
        public void setReferenceYear(Integer referenceYear) { this.referenceYear = referenceYear; }
    }

    static class ProjectDetailDTO {
        private Long id;

        @UISchema(label = "Ano de referencia", type = FieldDataType.NUMBER, controlType = FieldControlType.NUMERIC_TEXT_BOX)
        @UiFormat(useGrouping = false)
        private Integer referenceYear;

        @UISchema(label = "Orcamento", type = FieldDataType.NUMBER, controlType = FieldControlType.CURRENCY_INPUT)
        @UiFormat(currency = "BRL", locale = "pt-BR", decimalPlaces = 2)
        private BigDecimal budgetAmount;

        @UISchema(label = "Anexos", type = FieldDataType.FILE, controlType = FieldControlType.FILE_UPLOAD)
        @UiFileAttachment(resourcePath = "/api/files", maxFiles = 3, allowPreview = UiBoolean.TRUE)
        private List<String> attachments;

        @UISchema(label = "Arquivo do contrato", type = FieldDataType.TEXT, controlType = FieldControlType.INPUT)
        @UiFileBinding(
                fileNameField = "contractFileName",
                mimeTypeField = "contractMimeType",
                uploadEndpoint = "/api/files/upload",
                downloadEndpointTemplate = "/api/files/{fileId}/content",
                acceptedMimeTypes = {"application/pdf"},
                maxFileSizeBytes = 2_097_152L
        )
        private String contractFileId;

        public Long getId() { return id; }
        public Integer getReferenceYear() { return referenceYear; }
        public BigDecimal getBudgetAmount() { return budgetAmount; }
        public List<String> getAttachments() { return attachments; }
        public String getContractFileId() { return contractFileId; }
    }

    @UiKpiBand(items = {
            @UiKpiBandItem(id = "total-budget", label = "Total", aggregation = KpiAggregation.SUM)
    })
    static class InvalidSumKpiDTO {}

    @UiKpiBand(items = {})
    static class EmptyKpiDTO {}

    @UiKpiBand(items = {
            @UiKpiBandItem(id = "dup", label = "A"),
            @UiKpiBandItem(id = "dup", label = "B")
    })
    static class DuplicateIdKpiDTO {}

    @UiDrawer(relations = {
            @DrawerRelation(title = "Sem path", resourcePath = "   ")
    })
    static class InvalidDrawerDTO {}

    @UiFileAttachment(maxFileSizeBytes = -2L)
    static class InvalidFileAttachmentDTO {}

    @ApiResource(value = "/api/catalog/projects", resourceKey = "catalog.projects")
    static class SortedProjectsController extends AbstractResourceQueryController<ProjectDetailDTO, Long, ProjectFilterDTO> {
        private final Sort defaultSort;

        SortedProjectsController(Sort defaultSort) {
            this.defaultSort = defaultSort;
        }

        public ResponseEntity<List<ProjectDetailDTO>> listProjects() { return null; }

        @Override
        protected BaseResourceQueryService<ProjectDetailDTO, Long, ProjectFilterDTO> getService() {
            BaseResourceQueryService<ProjectDetailDTO, Long, ProjectFilterDTO> svc = mock(BaseResourceQueryService.class);
            when(svc.getDefaultSort()).thenReturn(defaultSort);
            when(svc.isPropertySortable("projectCode")).thenReturn(Optional.of(true));
            return svc;
        }

        @Override
        protected Long getResponseId(ProjectDetailDTO dto) { return dto.getId(); }
    }

    @ApiResource(value = "/api/catalog/unsorted-projects", resourceKey = "catalog.unsorted-projects")
    static class UnsortedProjectsController extends AbstractResourceQueryController<ProjectDetailDTO, Long, ProjectFilterDTO> {
        public ResponseEntity<List<ProjectDetailDTO>> listProjects() { return null; }
        @Override
        protected BaseResourceQueryService<ProjectDetailDTO, Long, ProjectFilterDTO> getService() {
            BaseResourceQueryService<ProjectDetailDTO, Long, ProjectFilterDTO> svc = mock(BaseResourceQueryService.class);
            when(svc.getDefaultSort()).thenReturn(Sort.unsorted());
            return svc;
        }

        @Override
        protected Long getResponseId(ProjectDetailDTO dto) { return dto.getId(); }
    }

    @ApiResource(
            value = "/api/catalog/rich-projects",
            resourceKey = "catalog.rich-projects",
            governedByResourceKey = "catalog.projects",
            title = "Projetos"
    )
    @UiDrawer(
            title = "Detalhes do projeto",
            subtitleField = "projectCode",
            width = "lg",
            showQuickView = UiBoolean.TRUE,
            relations = {
                    @DrawerRelation(
                            id = "documents",
                            title = "Documentos",
                            resourceKey = "catalog.documents",
                            resourcePath = "/api/catalog/documents",
                            parentField = "projectId",
                            primary = true,
                            order = 1
                    )
            }
    )
    @UiKpiBand(
            title = "Resumo executivo",
            items = {
                    @UiKpiBandItem(id = "active-count", label = "Ativos", aggregation = KpiAggregation.COUNT, keyFilterField = "status", filterValue = "ACTIVE", icon = "check_circle", tone = "success", order = 1),
                    @UiKpiBandItem(id = "total-budget", label = "Orcamento total", aggregation = KpiAggregation.SUM, field = "budgetAmount", keyFilterField = "departmentId", format = "currency", order = 2)
            }
    )
    @UiFileAttachment(
            resourcePath = "/api/files",
            category = "project-attachment",
            acceptedMimeTypes = {"application/pdf", "image/png"},
            maxFileSizeBytes = 5_242_880L,
            multiple = UiBoolean.TRUE
    )
    static class RichProjectController extends AbstractResourceQueryController<ProjectDetailDTO, Long, ProjectFilterDTO> {
        private final Sort defaultSort;

        RichProjectController(Sort defaultSort) {
            this.defaultSort = defaultSort;
        }

        @GetMapping
        public ResponseEntity<RestApiResponse<List<ProjectDetailDTO>>> listProjects() { return null; }

        @org.springframework.web.bind.annotation.PostMapping
        public ResponseEntity<RestApiResponse<ProjectDetailDTO>> createProject() { return null; }

        @GetMapping("/{id}/tasks")
        @UiSurface(
                id = "tasks",
                kind = SurfaceKind.VIEW,
                scope = SurfaceScope.ITEM,
                title = "Tarefas",
                relatedChildResourceKey = "catalog.tasks",
                relatedChildResourcePath = "/api/catalog/tasks",
                relatedChildParentField = "projectId",
                relatedFilterBindings = {
                        @FilterBinding(sourceField = "id", targetFilterField = "projectId", operator = "eq", required = true)
                },
                order = 2
        )
        public ResponseEntity<List<Object>> relatedTasks(@PathVariable Long id) { return null; }

        @GetMapping("/{id}/documents")
        @UiSurface(
                id = "documents",
                kind = SurfaceKind.VIEW,
                scope = SurfaceScope.ITEM,
                title = "Documentos duplicados",
                relatedChildResourceKey = "catalog.documents",
                relatedChildResourcePath = "/api/catalog/documents",
                relatedChildParentField = "projectId",
                order = 3
        )
        public ResponseEntity<List<Object>> manualDocs(@PathVariable Long id) { return null; }

        @Override
        protected BaseResourceQueryService<ProjectDetailDTO, Long, ProjectFilterDTO> getService() {
            BaseResourceQueryService<ProjectDetailDTO, Long, ProjectFilterDTO> svc = mock(BaseResourceQueryService.class);
            when(svc.getDefaultSort()).thenReturn(defaultSort);
            return svc;
        }

        @Override
        protected Long getResponseId(ProjectDetailDTO dto) { return dto.getId(); }
    }

    @ApiResource(value = "/api/catalog/manual-drawer", resourceKey = "catalog.manual-drawer")
    @UiDrawer(
            includeRelatedSurfaces = false,
            relations = {
                    @DrawerRelation(title = "Notas", resourcePath = "/api/catalog/notes")
            }
    )
    static class ManualOnlyDrawerController {
        @GetMapping
        public ResponseEntity<ProjectDetailDTO> listItems() { return null; }

        @GetMapping("/{id}/tasks")
        @UiSurface(
                id = "tasks",
                kind = SurfaceKind.VIEW,
                scope = SurfaceScope.ITEM,
                title = "Tarefas",
                relatedChildResourceKey = "catalog.tasks",
                relatedChildResourcePath = "/api/catalog/tasks",
                relatedChildParentField = "projectId"
        )
        public ResponseEntity<List<Object>> relatedTasks(@PathVariable Long id) { return null; }
    }

    @ApiResource(value = "/api/catalog/plain", resourceKey = "catalog.plain")
    static class PlainRelatedSurfaceController {
        @GetMapping
        public ResponseEntity<ProjectDetailDTO> listItems() { return null; }

        @GetMapping("/{id}/tasks")
        @UiSurface(
                id = "tasks",
                kind = SurfaceKind.VIEW,
                scope = SurfaceScope.ITEM,
                title = "Tarefas",
                relatedChildResourceKey = "catalog.tasks",
                relatedChildResourcePath = "/api/catalog/tasks",
                relatedChildParentField = "projectId"
        )
        public ResponseEntity<List<Object>> relatedTasks(@PathVariable Long id) { return null; }
    }

    private static final class StaticOpenApiDocService implements OpenApiDocumentService {
        private final String group;
        private final JsonNode document;

        private StaticOpenApiDocService(String group, JsonNode document) {
            this.group = group;
            this.document = document;
        }

        @Override
        public String resolveGroupFromPath(String path) { return group; }

        @Override
        public JsonNode getDocumentForGroup(String groupName) { return document; }

        @Override
        public String getOrComputeSchemaHash(String schemaId, java.util.function.Supplier<JsonNode> payloadSupplier) {
            return org.praxisplatform.uischema.hash.SchemaHashUtil.sha256Hex(payloadSupplier.get());
        }

        @Override
        public void clearCaches() {}
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> getXui(Schema<?> property) {
        assertNotNull(property);
        assertNotNull(property.getExtensions());
        return (Map<String, Object>) property.getExtensions().get("x-ui");
    }

    private static Path resolveProjectFile(String relativePath) {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            Path direct = current.resolve(relativePath);
            if (Files.exists(direct)) {
                return direct;
            }
            Path nested = current.resolve("praxis-metadata-starter").resolve(relativePath);
            if (Files.exists(nested)) {
                return nested;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}

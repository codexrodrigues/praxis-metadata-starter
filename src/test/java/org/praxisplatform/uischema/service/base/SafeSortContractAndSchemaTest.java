package org.praxisplatform.uischema.service.base;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.annotation.DomainLineage;
import org.praxisplatform.uischema.annotation.DomainLineageTransformation;
import org.praxisplatform.uischema.annotation.MicroVisualization;
import org.praxisplatform.uischema.annotation.MicroVisualizationKind;
import org.praxisplatform.uischema.authoring.SemanticMetadataIssueSeverity;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewer;
import org.praxisplatform.uischema.controller.base.AbstractReadOnlyResourceController;
import org.praxisplatform.uischema.extension.CustomOpenApiResolver;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.filter.specification.GenericSpecificationsBuilder;
import org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.repository.base.BaseCrudRepository;
import org.praxisplatform.uischema.rest.exceptionhandler.GlobalExceptionHandler;
import org.praxisplatform.uischema.rest.exceptionhandler.exception.InvalidSortParameterException;
import org.praxisplatform.uischema.schema.ResourceSortabilitySchemaEnricher;
import org.praxisplatform.uischema.validation.PraxisExpressionStaticValidator;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.data.util.TypeInformation;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SafeSortContractAndSchemaTest {

    @Entity(name = "SafeSortUnit")
    static class UnitEntity {
        @Id
        Long id;
        String name;

        UnitEntity() {}

        UnitEntity(Long id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    @Entity(name = "SafeSortRecord")
    static class RecordEntity {
        @Id
        @org.praxisplatform.uischema.service.base.annotation.DefaultSortColumn(priority = 1)
        Long id;
        String title;
        String status;
        @ManyToOne
        UnitEntity unit;

        RecordEntity() {}

        RecordEntity(Long id, String title, String status, UnitEntity unit) {
            this.id = id;
            this.title = title;
            this.status = status;
            this.unit = unit;
        }
    }

    static class RecordFilterDTO implements GenericFilterDTO {
        @Filterable(operation = Filterable.FilterOperation.LIKE, relations = {"title", "unit.name"})
        private String searchTerm;

        public String getSearchTerm() {
            return searchTerm;
        }

        public void setSearchTerm(String searchTerm) {
            this.searchTerm = searchTerm;
        }
    }

    static class RecordResponseDTO {
        @Schema(description = "Identificador estável do registro.")
        @UISchema(label = "ID", order = 10, tableHidden = true)
        private Long id;

        @Schema(description = "Título operacional do registro.")
        @UISchema(label = "Título", order = 20)
        private String title;

        public String getTitle() {
            return title;
        }

        @Schema(description = "Situação operacional do registro.")
        @UISchema(label = "Situação", order = 30)
        private String status;

        @Schema(description = "Unidade organizacional associada ao registro.")
        @UISchema(label = "Unidade", order = 40, sortPath = "unit.name")
        private String unitName;

        @Schema(description = "Campos dinâmicos customizados.")
        @UISchema(label = "Custom", order = 50, tableHidden = true)
        private Map<String, Object> customFields;

        @Schema(description = "Dias de vigência calculados.")
        @MicroVisualization(
                kind = MicroVisualizationKind.BULLET,
                valueExpr = "row.durationDays",
                target = 365,
                fallbackText = "Vigência sem duração fechada",
                emptyText = "Sem prazo",
                emptyTextExpr = "row.title"
        )
        @UISchema(label = "Dias", order = 60, sortable = false)
        public Long getDurationDays() {
            return null;
        }
    }

    static class DisabledTitleResponseDTO extends RecordResponseDTO {
        @Override
        @UISchema(label = "Title", order = 20, sortable = false)
        public String getTitle() {
            return super.getTitle();
        }
    }

    static class BadAuthoringDto {
        @Schema(description = "Título.")
        @UISchema(label = "Título", order = 10)
        private String title;

        @Schema(description = "Coluna sem order misturada com order > 0.")
        @UISchema(label = "Sem ordem")
        private String unorderedVisible;

        @Schema(description = "Conflito entre sortable=false e sortPath.")
        @UISchema(label = "Conflito", order = 20, sortable = false, sortPath = "unit.name")
        private String conflictingSort;

        @Schema(description = "sortPath inválido apontando para caminho inexistente.")
        @UISchema(label = "Path inválido", order = 25, sortPath = "nonexistent.field")
        private String invalidSortPath;

        @DomainLineage(transformation = DomainLineageTransformation.DERIVED, sourcePaths = {"title"})
        @Schema(description = "Campo derivado sem sortable=false.")
        @UISchema(label = "Derivado", order = 30)
        private String derivedField;

        @Schema(description = "Getter derivado sem sortable=false.")
        @UISchema(label = "Getter", order = 40)
        public Long getComputedDays() {
            return 1L;
        }
    }

    static class TestRecordService extends AbstractReadOnlyResourceService<RecordEntity, RecordResponseDTO, Long, RecordFilterDTO> {
        private final EntityManager em;
        private CollectionInvalidSortPolicy policy = CollectionInvalidSortPolicy.REJECT;

        TestRecordService(BaseCrudRepository<RecordEntity, Long> repository, EntityManager em) {
            super(repository, RecordEntity.class);
            this.em = em;
        }

        void setPolicy(CollectionInvalidSortPolicy policy) {
            this.policy = policy;
        }

        @Override
        protected EntityManager getEntityManager() {
            return em;
        }

        @Override
        protected CollectionInvalidSortPolicy getInvalidSortPolicy() {
            return policy;
        }

        @Override
        protected ResourceMapper<RecordEntity, RecordResponseDTO, ?, ?, Long> getResourceMapper() {
            return new ResourceMapper<>() {
                @Override
                public RecordResponseDTO toResponse(RecordEntity entity) {
                    RecordResponseDTO dto = new RecordResponseDTO();
                    dto.id = entity.id;
                    dto.title = entity.title;
                    dto.status = entity.status;
                    dto.unitName = entity.unit != null ? entity.unit.name : null;
                    return dto;
                }

                @Override
                public RecordEntity newEntity(Object dto) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void applyUpdate(RecordEntity entity, Object dto) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public Long extractId(RecordEntity entity) {
                    return entity.id;
                }
            };
        }
    }

    static class TestRecordController extends AbstractReadOnlyResourceController<RecordResponseDTO, Long, RecordFilterDTO> {
        private final TestRecordService service;

        TestRecordController(TestRecordService service) {
            this.service = service;
        }

        @Override
        protected BaseResourceQueryService<RecordResponseDTO, Long, RecordFilterDTO> getService() {
            return service;
        }

        @Override
        protected Long getResponseId(RecordResponseDTO dto) {
            return dto.id;
        }
    }

    static StandardServiceRegistry serviceRegistry;
    static EntityManagerFactory emf;

    @BeforeAll
    static void startDb() {
        serviceRegistry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.driver_class", "org.h2.Driver")
                .applySetting("hibernate.connection.url", "jdbc:h2:mem:safe-sort-contract;DB_CLOSE_DELAY=-1")
                .applySetting("hibernate.hbm2ddl.auto", "create-drop")
                .build();
        emf = new MetadataSources(serviceRegistry)
                .addAnnotatedClass(UnitEntity.class)
                .addAnnotatedClass(RecordEntity.class)
                .buildMetadata()
                .buildSessionFactory();

        try (EntityManager em = emf.createEntityManager()) {
            em.getTransaction().begin();
            UnitEntity alpha = new UnitEntity(10L, "Alpha");
            UnitEntity zeta = new UnitEntity(20L, "Zeta");
            em.persist(alpha);
            em.persist(zeta);

            em.persist(new RecordEntity(1L, "Match Zeta", "ACTIVE", zeta));
            em.persist(new RecordEntity(2L, "Match Alpha", "ACTIVE", alpha));
            em.persist(new RecordEntity(3L, "Match Null Unit", "ACTIVE", null));
            em.getTransaction().commit();
        }
    }

    @AfterAll
    static void stopDb() {
        if (emf != null) {
            emf.close();
        }
        if (serviceRegistry != null) {
            StandardServiceRegistryBuilder.destroy(serviceRegistry);
        }
    }

    @SuppressWarnings("unchecked")
    private BaseCrudRepository<RecordEntity, Long> mockCountRepository(EntityManager em) {
        BaseCrudRepository<RecordEntity, Long> repo = mock(BaseCrudRepository.class);
        when(repo.count(any(org.springframework.data.jpa.domain.Specification.class))).thenAnswer(inv -> {
            org.springframework.data.jpa.domain.Specification<RecordEntity> spec = inv.getArgument(0);
            var cb = em.getCriteriaBuilder();
            var cq = cb.createQuery(Long.class);
            var root = cq.from(RecordEntity.class);
            var pred = spec.toPredicate(root, cq, cb);
            if (pred != null) cq.where(pred);
            cq.select(cq.isDistinct() ? cb.countDistinct(root) : cb.count(root));
            cq.distinct(false);
            return em.createQuery(cq).getSingleResult();
        });
        return repo;
    }

    @Test
    void leftJoinSortPreservesNullableManyToOneRowsAndWorksWithDistinctFilter() {
        try (EntityManager em = emf.createEntityManager()) {
            TestRecordService service = new TestRecordService(mockCountRepository(em), em);

            // 1. Plain LEFT JOIN sort (NATIVE null handling) preserves row with unit == null without killing indexes
            Page<RecordResponseDTO> page = service.filter(
                    new RecordFilterDTO(),
                    PageRequest.of(0, 10, Sort.by(Sort.Order.asc("unitName").nullsLast())),
                    List.of()
            );
            assertThat(page.getTotalElements()).isEqualTo(3);
            assertThat(page.getContent())
                    .extracting(dto -> dto.unitName)
                    .containsExactly("Alpha", "Zeta", null);
            assertThat(page.getSort().getOrderFor("unitName")).isNotNull();

            // 1b. NATIVE null handling also preserves null row and handles ignoreCase on non-String gracefully
            Page<RecordResponseDTO> nativePage = service.filter(
                    new RecordFilterDTO(),
                    PageRequest.of(0, 10, Sort.by(Sort.Order.asc("unitName"), Sort.Order.asc("id").ignoreCase())),
                    List.of()
            );
            assertThat(nativePage.getTotalElements()).isEqualTo(3);
            assertThat(nativePage.getContent())
                    .extracting(dto -> dto.unitName)
                    .containsExactlyInAnyOrder("Alpha", "Zeta", null);

            // 2. Multi-relation LIKE filter + LEFT JOIN ORDER BY + real pagination (page size 2 exercises countForSpec)
            RecordFilterDTO distinctFilter = new RecordFilterDTO();
            distinctFilter.setSearchTerm("Match");
            Page<RecordResponseDTO> distinctPage = service.filter(
                    distinctFilter,
                    PageRequest.of(0, 2, Sort.by(Sort.Order.desc("unitName").nullsLast())),
                    List.of()
            );
            assertThat(distinctPage.getTotalElements()).isEqualTo(3);
            assertThat(distinctPage.getContent())
                    .extracting(dto -> dto.unitName)
                    .containsExactly("Zeta", "Alpha");
        }
    }

    @Test
    void rejectsUnsupportedSortWithHttp400AndRespectsGovernancePrecedenceAndIgnorePolicy() {
        try (EntityManager em = emf.createEntityManager()) {
            TestRecordService service = new TestRecordService(mockCountRepository(em), em);

            // 1. REJECT throws InvalidSortParameterException
            assertThatThrownBy(() -> service.filter(
                    new RecordFilterDTO(),
                    PageRequest.of(0, 10, Sort.by("durationDays")),
                    List.of()
            )).isInstanceOf(InvalidSortParameterException.class)
                    .hasMessageContaining("durationDays");

            // 2. Governance interceptor runs BEFORE ResourceSortRegistry (INV-3) and receives expanded JPA paths
            AtomicBoolean governanceInvoked = new AtomicBoolean(false);
            List<String> capturedGovernanceProps = new java.util.ArrayList<>();
            service.setResourceGovernanceInterceptors(List.of(new ResourceGovernanceInterceptor() {
                @Override
                public void verifySortProperties(BaseResourceQueryService<?, ?, ?> svc, Collection<String> props) {
                    governanceInvoked.set(true);
                    capturedGovernanceProps.clear();
                    capturedGovernanceProps.addAll(props);
                    if (props.contains("durationDays")) {
                        throw new SecurityException("SORT_FORBIDDEN_BY_POLICY");
                    }
                }
            }));
            assertThatThrownBy(() -> service.filter(
                    new RecordFilterDTO(),
                    PageRequest.of(0, 10, Sort.by("durationDays")),
                    List.of()
            )).isInstanceOf(SecurityException.class)
                    .hasMessage("SORT_FORBIDDEN_BY_POLICY");
            assertThat(governanceInvoked).isTrue();

            // 2b. verifySortProperties receives both logical name ("unitName") AND resolved JPA path ("unit.name")
            service.filter(new RecordFilterDTO(), PageRequest.of(0, 10, Sort.by("unitName")), List.of());
            assertThat(capturedGovernanceProps).contains("unitName", "unit.name");

            // 2c. Unsorted request still succeeds even when defaultSort points to a sortable=false DTO property
            TestRecordService disabledDefaultSortService = new TestRecordService(mockCountRepository(em), em) {
                @Override
                public Sort getDefaultSort() {
                    return Sort.by("title");
                }

                @Override
                @SuppressWarnings("unchecked")
                protected Class<RecordResponseDTO> getResponseType() {
                    return (Class<RecordResponseDTO>) (Class<?>) DisabledTitleResponseDTO.class;
                }
            };
            assertThat(disabledDefaultSortService.isPropertySortable("title")).contains(false);
            var unsortedDefaultQuery = disabledDefaultSortService.resolveResourceFilterQuery(
                    new RecordFilterDTO(),
                    PageRequest.of(0, 10)
            );
            assertThat(unsortedDefaultQuery.pageable().getSort().getOrderFor("title")).isNotNull();
            assertThatThrownBy(() -> disabledDefaultSortService.resolveResourceFilterQuery(
                    new RecordFilterDTO(),
                    PageRequest.of(0, 10, Sort.by("title"))
            )).isInstanceOf(InvalidSortParameterException.class);

            // 3. IGNORE policy drops unsupported sort and falls back cleanly
            service.setResourceGovernanceInterceptors(List.of());
            service.setPolicy(CollectionInvalidSortPolicy.IGNORE);
            var query = service.resolveResourceFilterQuery(
                    new RecordFilterDTO(),
                    PageRequest.of(0, 10, Sort.by("durationDays"))
            );
            assertThat(query.pageable().getSort().getOrderFor("id")).isNotNull();
        }
    }

    @Test
    void globalExceptionHandlerMapsInvalidSortAndPropertyReferenceToHttp400WithoutLeakingInternals() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        ServletWebRequest req = new ServletWebRequest(new MockHttpServletRequest("POST", "/api/records/filter"));

        var res1 = handler.handleInvalidSortParameterException(
                new InvalidSortParameterException("durationDays", "hr.records"), req
        );
        assertThat(res1.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res1.getBody()).isNotNull();
        assertThat(res1.getBody().getErrors().get(0).getCode()).isEqualTo("INVALID_SORT_FIELD");
        assertThat(res1.getBody().getErrors().get(0).getTarget()).isEqualTo("durationDays");

        PropertyReferenceException pre = new PropertyReferenceException(
                "durationDays", TypeInformation.of(RecordEntity.class), List.of()
        );
        var res2 = handler.handleInvalidDataAccessApiUsageException(
                new InvalidDataAccessApiUsageException(pre.getMessage(), pre), req
        );
        assertThat(res2.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res2.getBody()).isNotNull();
        assertThat(res2.getBody().getErrors().get(0).getCode()).isEqualTo("INVALID_SORT_FIELD");
        assertThat(res2.getBody().getErrors().get(0).getTarget()).isEqualTo("durationDays");
        assertThat(res2.getBody().getErrors().get(0).getMessage()).doesNotContain("RecordEntity");
    }

    @Test
    void schemaEnricherAlignsXUiSortableDeterministically() throws Exception {
        try (EntityManager em = emf.createEntityManager()) {
            TestRecordService service = new TestRecordService(mockCountRepository(em), em);
            TestRecordController controller = new TestRecordController(service);

            RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
            Method method = AbstractReadOnlyResourceController.class.getMethod("getAll");
            HandlerMethod hm = new HandlerMethod(controller, method);
            RequestMappingInfo info = RequestMappingInfo.paths("/api/records/all").build();
            when(mapping.getHandlerMethods()).thenReturn(Map.of(info, hm));

            ResourceSortabilitySchemaEnricher enricher = new ResourceSortabilitySchemaEnricher(mapping, null);

            Map<String, Object> properties = new LinkedHashMap<>();
            properties.put("id", propWithSortable(true));
            properties.put("title", propWithSortable(true));
            properties.put("unitName", propWithSortable(true));
            properties.put("durationDays", propWithSortable(true));
            properties.put("customFields", propWithSortable(true));
            Map<String, Object> schemaMap = new LinkedHashMap<>();
            schemaMap.put("properties", properties);

            enricher.enrich(schemaMap, "/api/records", "response");

            assertThat(extractSortable(properties.get("id"))).isTrue();
            assertThat(extractSortable(properties.get("title"))).isTrue();
            assertThat(extractSortable(properties.get("unitName"))).isTrue();
            assertThat(extractSortable(properties.get("durationDays"))).isFalse();
            assertThat(extractSortable(properties.get("customFields"))).isFalse();
        }
    }

    @Test
    void microVisualizationEmitsEmptyTextAndPassesStaticExpressionValidation() {
        PraxisExpressionStaticValidator validator = new PraxisExpressionStaticValidator();
        assertThat(validator.validateDtoClasses(List.of(RecordResponseDTO.class), true)).isEmpty();

        io.swagger.v3.core.converter.ModelConverters converters = new io.swagger.v3.core.converter.ModelConverters();
        converters.addConverter(new CustomOpenApiResolver(new com.fasterxml.jackson.databind.ObjectMapper()));
        var resolved = converters.readAllAsResolvedSchema(RecordResponseDTO.class);
        io.swagger.v3.oas.models.media.Schema<?> durationSchema =
                (io.swagger.v3.oas.models.media.Schema<?>) resolved.schema.getProperties().get("durationDays");
        assertThat(durationSchema).isNotNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> xUi = (Map<String, Object>) durationSchema.getExtensions().get("x-ui");
        @SuppressWarnings("unchecked")
        Map<String, Object> presentation = (Map<String, Object>) xUi.get("presentation");
        @SuppressWarnings("unchecked")
        Map<String, Object> viz = (Map<String, Object>) presentation.get("visualization");
        assertThat(viz.get("fallbackText")).isEqualTo("Vigência sem duração fechada");
        assertThat(viz.get("emptyText")).isEqualTo("Sem prazo");
        assertThat(viz.get("emptyTextExpr")).isEqualTo("row.title");
    }

    @Test
    void semanticMetadataReviewerFlagsMixedOrderSortableConflictAndDerivedGetter() {
        SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();
        var report = reviewer.review(BadAuthoringDto.class);

        assertThat(report.issues()).anyMatch(i ->
                "uischema-mixed-explicit-and-omitted-order".equals(i.code())
                        && "unorderedVisible".equals(i.fieldName())
                        && i.severity() == SemanticMetadataIssueSeverity.WARNING);

        assertThat(report.issues()).anyMatch(i ->
                "uischema-sortable-conflict".equals(i.code())
                        && "conflictingSort".equals(i.fieldName())
                        && i.severity() == SemanticMetadataIssueSeverity.ERROR);

        var sortReport = reviewer.reviewSortContract(BadAuthoringDto.class, RecordEntity.class);
        assertThat(sortReport.issues()).anyMatch(i ->
                "uischema-sort-path-invalid".equals(i.code())
                        && "invalidSortPath".equals(i.fieldName())
                        && i.severity() == SemanticMetadataIssueSeverity.ERROR);
        assertThat(sortReport.issues()).anyMatch(i ->
                "uischema-derived-property-missing-sortable-false".equals(i.code())
                        && "derivedField".equals(i.fieldName())
                        && i.severity() == SemanticMetadataIssueSeverity.WARNING);
        assertThat(sortReport.issues()).anyMatch(i ->
                "uischema-derived-property-missing-sortable-false".equals(i.code())
                        && "computedDays".equals(i.fieldName())
                        && i.severity() == SemanticMetadataIssueSeverity.WARNING);
    }

    @Test
    void globalExceptionHandlerMapsDirectPropertyReferenceExceptionToHttp400() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        var req = new org.springframework.web.context.request.ServletWebRequest(
                new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/records/filter"));
        var propEx = new org.springframework.data.mapping.PropertyReferenceException(
                "nonExistentCol",
                org.springframework.data.util.TypeInformation.of(RecordEntity.class),
                List.of()
        );
        var response = handler.handlePropertyReferenceException(propEx, req);
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getErrors().get(0).getCode()).isEqualTo("INVALID_SORT_FIELD");
        assertThat(response.getBody().getErrors().get(0).getTarget()).isEqualTo("nonExistentCol");
    }

    @Test
    void sortExceedingMaxClausesIsRejectedWithInvalidSortParameterException() {
        try (EntityManager em = emf.createEntityManager()) {
            TestRecordService svc = new TestRecordService(mockCountRepository(em), em);
            svc.setMaxSortOrders(2);
            Sort tooMany = Sort.by(
                    Sort.Order.asc("id"),
                    Sort.Order.asc("title"),
                    Sort.Order.asc("unitName")
            );
            assertThatThrownBy(() -> svc.filter(new RecordFilterDTO(), PageRequest.of(0, 10, tooMany), List.of()))
                    .isInstanceOf(InvalidSortParameterException.class);
        }
    }

    private static Map<String, Object> propWithSortable(boolean sortable) {
        Map<String, Object> xUi = new LinkedHashMap<>();
        xUi.put("sortable", sortable);
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "string");
        prop.put("x-ui", xUi);
        return prop;
    }

    @SuppressWarnings("unchecked")
    private static Boolean extractSortable(Object propObj) {
        Map<String, Object> prop = (Map<String, Object>) propObj;
        Map<String, Object> xUi = (Map<String, Object>) prop.get("x-ui");
        return (Boolean) xUi.get("sortable");
    }
}

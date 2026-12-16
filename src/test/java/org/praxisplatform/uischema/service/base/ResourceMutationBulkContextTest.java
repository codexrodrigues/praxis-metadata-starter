package org.praxisplatform.uischema.service.base;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.*;
import org.praxisplatform.uischema.annotation.BulkEditable;
import org.praxisplatform.uischema.bulk.*;
import org.praxisplatform.uischema.concurrency.*;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.test.util.ReflectionTestUtils;

class ResourceMutationBulkContextTest {
    static EntityManagerFactory factory;
    EntityManager em; Probe service;
    final ObjectMapper json=new ObjectMapper();
    final ResourceVersionEtagService etags=new ResourceVersionEtagService("native-context-bulk-test");
    final ResourceVersionScope scope=new ResourceVersionScope("tenant=1");
    @BeforeAll static void start() {
        factory=new Configuration().addAnnotatedClass(CoreResourceEvolutionIntegrationTest.Item.class)
            .setProperty("hibernate.connection.driver_class","org.h2.Driver")
            .setProperty("hibernate.connection.url","jdbc:h2:mem:mutation-bulk;DB_CLOSE_DELAY=-1")
            .setProperty("hibernate.hbm2ddl.auto","create-drop").buildSessionFactory();
    }
    @AfterAll static void closeFactory(){factory.close();}
    @BeforeEach void setup(){
        em=factory.createEntityManager();em.getTransaction().begin();
        em.persist(new CoreResourceEvolutionIntegrationTest.Item(1,1,"old")); em.flush();em.clear();
        service=new Probe(new JpaRepositoryFactory(em).getRepository(CoreResourceEvolutionIntegrationTest.ItemRepository.class));
        ReflectionTestUtils.setField(service,"entityManager",em);
    }
    @AfterEach void cleanup(){if(em.getTransaction().isActive())em.getTransaction().rollback();em.close();}
    String version(){return etags.create(scope,"items",1L,0);}
    BulkEditableFields fields() throws Exception {
        return BulkEditableFields.compile(json,json.constructType(Write.class),json.readTree("{\"type\":\"object\",\"properties\":{\"name\":{\"type\":\"string\"}}}"),
            io.swagger.v3.oas.models.SpecVersion.V30,Set.of());
    }
    @ParameterizedTest
    @CsvSource({
        "UNIFORM_UPDATE, EVALUATION",
        "UNIFORM_UPDATE, CONFIRMATION",
        "PER_ITEM_UPDATE, EVALUATION",
        "PER_ITEM_UPDATE, CONFIRMATION"
    })
    void bothModesCarryProposalAndConfirmationWithoutWritingDuringEvaluation(
            BulkMode mode, ResourceMutationContext.Stage stage) throws Exception {
        try (var validator = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var adapter = service.bulkDomainAdapter(json, validator.getValidator(), etags, () -> scope);
            var context = stage == ResourceMutationContext.Stage.EVALUATION
                ? ResourceMutationContext.bulkEvaluation(mode, Instant.EPOCH)
                : ResourceMutationContext.bulkConfirmation(mode, Instant.EPOCH);
            var candidate = adapter.evaluate(
                1L, version(), List.of(BulkFieldChange.set("name", json.valueToTree("new"))), context, fields());
            assertEquals(List.of(context), service.contexts);
            assertEquals("old", em.find(CoreResourceEvolutionIntegrationTest.Item.class, 1L).name);
            assertEquals("1", candidate.facts().path("admission").path("policy").asText());
            assertEquals(0, service.effects);
        }
    }
    @Test void confirmationReusesTheLockedVersionAndExecutesItsOwnContext() throws Exception {
        try(var validator=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var adapter=service.bulkDomainAdapter(json,validator.getValidator(),etags,()->scope);
            var context=ResourceMutationContext.bulkConfirmation(BulkMode.PER_ITEM_UPDATE,Instant.EPOCH);
            adapter.update(1L,version(),json.valueToTree(new Write("new")),context);
            assertEquals(List.of(context),service.contexts); assertEquals("new",em.find(CoreResourceEvolutionIntegrationTest.Item.class,1L).name);
            assertEquals(1,service.effects);
            assertThrows(ResourceVersionPreconditionException.class,()->adapter.update(1L,version(),json.valueToTree(new Write("other")),context));
            assertEquals(1,service.effects);
        }
    }
    @Test void changedPolicyProducesDifferentProtectedEvidenceFromTheSameAdmission() throws Exception {
        try(var validator=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var adapter=service.bulkDomainAdapter(json,validator.getValidator(),etags,()->scope);
            var context=ResourceMutationContext.bulkEvaluation(BulkMode.UNIFORM_UPDATE,Instant.EPOCH);
            var changes=List.of(BulkFieldChange.set("name",json.valueToTree("new")));
            var first=adapter.evaluate(1L,version(),changes,context,fields()); service.policy=2;
            var second=adapter.evaluate(1L,version(),changes,context,fields());
            assertNotEquals(first.facts(),second.facts()); assertEquals(0,service.effects);
        }
    }

    @Test void plainServiceMasksCandidateFactsViaGovernanceInterceptorAndVerifiesWriteHook() throws Exception {
        List<String> verifyCalls = new ArrayList<>();
        org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor interceptor =
                new org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor() {
                    @Override
                    public <E, R> R decorateResponse(
                            org.praxisplatform.uischema.service.base.BaseResourceQueryService<?, ?, ?> svc,
                            E entity, R dto, String surfaceOrOperation) {
                        if (dto instanceof CoreResourceEvolutionIntegrationTest.Response r) {
                            var masked = new CoreResourceEvolutionIntegrationTest.Response();
                            masked.id = r.id;
                            masked.name = "***MASKED***";
                            @SuppressWarnings("unchecked")
                            R typed = (R) masked;
                            return typed;
                        }
                        return dto;
                    }

                    @Override
                    public <E> void verifyBulkCandidateMutation(
                            org.praxisplatform.uischema.service.base.BaseResourceQueryService<?, ?, ?> svc,
                            org.praxisplatform.uischema.governance.MutationContext mutationContext,
                            E candidate, E previous) {
                        verifyCalls.add(mutationContext.kind().name());
                        if (candidate instanceof CoreResourceEvolutionIntegrationTest.Item item
                                && "forbidden".equals(item.name)) {
                            throw new SecurityException("FIELD_WRITE_DENIED");
                        }
                    }
                };
        org.springframework.beans.factory.ObjectProvider<org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor> provider =
                new org.springframework.beans.factory.ObjectProvider<>() {
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getObject(Object... args) { return interceptor; }
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getIfAvailable() { return interceptor; }
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getIfUnique() { return interceptor; }
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getObject() { return interceptor; }
                    @Override public java.util.stream.Stream<org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor> orderedStream() {
                        return java.util.stream.Stream.of(interceptor);
                    }
                };
        ReflectionTestUtils.setField(service, "resourceGovernanceInterceptorProvider", provider);

        try (var validator = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var adapter = service.bulkDomainAdapter(json, validator.getValidator(), etags, () -> scope);
            var context = ResourceMutationContext.bulkEvaluation(BulkMode.UNIFORM_UPDATE, Instant.EPOCH);
            var candidate = adapter.evaluate(
                    1L, version(), List.of(BulkFieldChange.set("name", json.valueToTree("new"))), context, fields());
            assertEquals("***MASKED***", candidate.facts().path("resource").path("name").asText());
            assertEquals("new", candidate.plan().path("name").asText());
            assertEquals(List.of("BULK_UPDATE"), verifyCalls);

            assertThrows(SecurityException.class, () -> adapter.evaluate(
                    1L, version(), List.of(BulkFieldChange.set("name", json.valueToTree("forbidden"))), context, fields()));
        }
    }

    @Test void verifyBulkCandidateMutationCarriesDryRunFlagAndDetectsInPlaceResponseMasking() throws Exception {
        List<Boolean> dryRunCalls = new ArrayList<>();
        org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor interceptor =
                new org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor() {
                    @Override
                    public <E, R> R decorateResponse(
                            org.praxisplatform.uischema.service.base.BaseResourceQueryService<?, ?, ?> svc,
                            E entity, R dto, String surfaceOrOperation) {
                        if (dto instanceof CoreResourceEvolutionIntegrationTest.Response r) {
                            // In-place mutation must still be detected against pre-governance rawTree.
                            r.name = "***INPLACE***";
                        }
                        return dto;
                    }

                    @Override
                    public <E> void verifyBulkCandidateMutation(
                            org.praxisplatform.uischema.service.base.BaseResourceQueryService<?, ?, ?> svc,
                            org.praxisplatform.uischema.governance.MutationContext mutationContext,
                            E candidate, E previous, boolean dryRun) {
                        dryRunCalls.add(dryRun);
                    }
                };
        org.springframework.beans.factory.ObjectProvider<org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor> provider =
                new org.springframework.beans.factory.ObjectProvider<>() {
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getObject(Object... args) { return interceptor; }
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getIfAvailable() { return interceptor; }
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getIfUnique() { return interceptor; }
                    @Override public org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor getObject() { return interceptor; }
                    @Override public java.util.stream.Stream<org.praxisplatform.uischema.governance.ResourceGovernanceInterceptor> orderedStream() {
                        return java.util.stream.Stream.of(interceptor);
                    }
                };
        ReflectionTestUtils.setField(service, "resourceGovernanceInterceptorProvider", provider);

        try (var validator = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var adapter = service.bulkDomainAdapter(json, validator.getValidator(), etags, () -> scope);
            var changes = List.of(BulkFieldChange.set("name", json.valueToTree("new")));
            var evalCandidate = adapter.evaluate(
                    1L, version(), changes, ResourceMutationContext.bulkEvaluation(BulkMode.UNIFORM_UPDATE, Instant.EPOCH), fields());
            assertEquals("***INPLACE***", evalCandidate.facts().path("resource").path("name").asText());

            adapter.evaluate(
                    1L, version(), changes, ResourceMutationContext.bulkConfirmation(BulkMode.UNIFORM_UPDATE, Instant.EPOCH), fields());
            assertEquals(List.of(Boolean.TRUE, Boolean.FALSE), dryRunCalls);
        }
    }
    record Write(@BulkEditable(modes={BulkMode.UNIFORM_UPDATE,BulkMode.PER_ITEM_UPDATE}) String name){}
    static class Probe extends AbstractBaseResourceService<CoreResourceEvolutionIntegrationTest.Item,CoreResourceEvolutionIntegrationTest.Response,Long,CoreResourceEvolutionIntegrationTest.Filter,Write,Write>
        implements VersionedCreateUpdateResourceService<CoreResourceEvolutionIntegrationTest.Response,Long,CoreResourceEvolutionIntegrationTest.Filter,Write,Write>{
        List<ResourceMutationContext> contexts=new ArrayList<>();int effects;int policy=1;
        Probe(CoreResourceEvolutionIntegrationTest.ItemRepository repository){super(repository,CoreResourceEvolutionIntegrationTest.Item.class);}
        protected String resolveResourceKey(){return "items";}
        protected ResourceMapper<CoreResourceEvolutionIntegrationTest.Item,CoreResourceEvolutionIntegrationTest.Response,Write,Write,Long> getResourceMapper(){return new ResourceMapper<>(){
            public CoreResourceEvolutionIntegrationTest.Response toResponse(CoreResourceEvolutionIntegrationTest.Item row){var dto=new CoreResourceEvolutionIntegrationTest.Response();dto.id=row.pk;dto.name=row.name;return dto;}
            public CoreResourceEvolutionIntegrationTest.Item newEntity(Write dto){return new CoreResourceEvolutionIntegrationTest.Item(10,1,dto.name());}
            public void applyUpdate(CoreResourceEvolutionIntegrationTest.Item row,Write dto){row.name=dto.name();}
            public Long extractId(CoreResourceEvolutionIntegrationTest.Item row){return row.pk;}
        };}
        protected JsonNode validateUpdate(ResourceMutationContext context,Long id,CoreResourceEvolutionIntegrationTest.Item current,Write dto){
            assertFalse(getEntityManager().unwrap(org.hibernate.Session.class).isDirty()); contexts.add(context);
            return new ObjectMapper().createObjectNode().put("policy",Integer.toString(policy));
        }
        protected void afterUpdate(Long id,CoreResourceEvolutionIntegrationTest.Item row,Write dto){effects++;}
    }
}

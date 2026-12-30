package org.praxisplatform.uischema.bulk;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.action.ActionCatalogResponse;
import org.praxisplatform.uischema.action.ActionCatalogService;
import org.praxisplatform.uischema.action.ActionCollectionAtomicity;
import org.praxisplatform.uischema.action.ActionDefinition;
import org.praxisplatform.uischema.action.ActionDefinitionRegistry;
import org.praxisplatform.uischema.action.ActionExecutionContract;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.BulkEditable;
import org.praxisplatform.uischema.annotation.BulkOperation;
import org.praxisplatform.uischema.authoring.SemanticMetadataReviewer;
import org.praxisplatform.uischema.capability.AvailabilityDecision;
import org.praxisplatform.uischema.capability.CanonicalCapabilityResolver;
import org.praxisplatform.uischema.capability.CapabilityOperation;
import org.praxisplatform.uischema.capability.CapabilitySnapshot;
import org.praxisplatform.uischema.capability.DefaultCapabilityService;
import org.praxisplatform.uischema.capability.NoOpResourceOperationAvailabilityProvider;
import org.praxisplatform.uischema.capability.NoOpResourceStateSnapshotProvider;
import org.praxisplatform.uischema.command.ResourceCommandErrorCategory;
import org.praxisplatform.uischema.command.ResourceCommandMessage;
import org.praxisplatform.uischema.controller.base.AbstractBulkGovernedResourceController;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.openapi.CanonicalOperationRef;
import org.praxisplatform.uischema.openapi.OpenApiCanonicalOperationResolver;
import org.praxisplatform.uischema.openapi.OpenApiDocumentService;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.schema.CanonicalSchemaRef;
import org.praxisplatform.uischema.schema.FilteredSchemaReferenceResolver;
import org.praxisplatform.uischema.service.base.BaseResourceService;
import org.praxisplatform.uischema.service.base.ResourceMutationContext;
import org.praxisplatform.uischema.surface.SurfaceCatalogResponse;
import org.praxisplatform.uischema.surface.SurfaceCatalogService;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BulkCreateContractTest {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void bulkModeRequiresUpdateSourceOnlyForUpdateModes() {
        assertFalse(BulkMode.DOMAIN_COMMAND.requiresUpdateSource());
        assertTrue(BulkMode.UNIFORM_UPDATE.requiresUpdateSource());
        assertTrue(BulkMode.PER_ITEM_UPDATE.requiresUpdateSource());
        assertFalse(BulkMode.BULK_CREATE.requiresUpdateSource());
    }

    @Test
    void createDtosProtocolReaderAndHttpConverterValidateStrictContract() throws Exception {
        BulkCreateItem<PersonCreateDTO> row0 = BulkCreateItem.ofRow(0, new PersonCreateDTO("Maria Silva", "12345678901"));
        assertEquals("row:0", row0.clientItemId());
        assertThrows(IllegalArgumentException.class, () -> BulkCreateItem.ofRow(-1, new PersonCreateDTO("A", "1")));
        assertThrows(IllegalArgumentException.class, () -> new BulkCreateItem<>("  ", new PersonCreateDTO("A", "1")));
        assertThrows(IllegalArgumentException.class, () -> new BulkCreateItem<>(" row:0", new PersonCreateDTO("A", "1")));
        assertThrows(NullPointerException.class, () -> new BulkCreateItem<>("row:0", null));
        assertThrows(IllegalArgumentException.class, () -> new BulkCreateEvaluationRequest<>(
                BulkExecutionMode.SYNC, List.of(row0, BulkCreateItem.ofRow(0, new PersonCreateDTO("Dup", "2")))));

        byte[] validJson = Files.readAllBytes(resolveProjectFile("docs/spec/examples/bulk-create-evaluation.valid.json"));
        BulkProtocolReader<String, String> reader = new BulkProtocolReader<>(BulkIdentityCodecs.strings());
        BulkCreateEvaluationRequest<PersonCreateDTO> parsed = reader.readCreate(
                validJson, node -> MAPPER.convertValue(node, PersonCreateDTO.class));
        assertEquals(BulkExecutionMode.SYNC, parsed.executionMode());
        assertEquals(2, parsed.items().size());
        assertEquals("row:0", parsed.items().get(0).clientItemId());
        assertEquals("Maria Silva", parsed.items().get(0).payload().fullName());

        // HTTP message converter reads typed BulkCreateEvaluationRequest<PersonCreateDTO>
        PraxisBulkProtocolHttpMessageConverter converter = new PraxisBulkProtocolHttpMessageConverter(MAPPER, List.of());
        ResolvableType targetType = ResolvableType.forClassWithGenerics(BulkCreateEvaluationRequest.class, PersonCreateDTO.class);
        assertTrue(converter.canRead(targetType.getType(), CreateOnlyController.class, MediaType.APPLICATION_JSON));
        @SuppressWarnings("unchecked")
        BulkCreateEvaluationRequest<PersonCreateDTO> converted = (BulkCreateEvaluationRequest<PersonCreateDTO>) converter.read(
                targetType.getType(), CreateOnlyController.class, jsonInput(validJson));
        assertEquals(parsed, converted);

        // Inherited generic parameter BulkCreateEvaluationRequest<C> resolves against concrete subclass
        Method inheritedEval = AbstractOptInBulkCreateController.class.getMethod(
                "evaluateBulkCreate", BulkCreateEvaluationRequest.class);
        Type inheritedParamType = inheritedEval.getGenericParameterTypes()[0];
        assertTrue(converter.canRead(inheritedParamType, CreateOnlyController.class, MediaType.APPLICATION_JSON));
        @SuppressWarnings("unchecked")
        BulkCreateEvaluationRequest<PersonCreateDTO> inheritedConverted =
                (BulkCreateEvaluationRequest<PersonCreateDTO>) converter.read(
                        inheritedParamType, CreateOnlyController.class, jsonInput(validJson));
        assertEquals(parsed, inheritedConverted);

        // Unresolved/raw generic type must fail closed
        assertThrows(BulkProtocolPayloadException.class, () -> converter.read(
                BulkCreateEvaluationRequest.class, CreateOnlyController.class, jsonInput(validJson)));
        assertThrows(BulkProtocolPayloadException.class, () -> converter.read(
                ResolvableType.forClassWithGenerics(BulkCreateEvaluationRequest.class, Object.class).getType(),
                CreateOnlyController.class, jsonInput(validJson)));

        // Reject unknown properties, non-object payload, invalid examples
        byte[] invalidJson = Files.readAllBytes(resolveProjectFile("docs/spec/examples/bulk-create-evaluation.invalid.json"));
        assertThrows(IllegalArgumentException.class, () -> reader.readCreate(invalidJson, JsonNode::deepCopy));
        assertThrows(IllegalArgumentException.class, () -> reader.readCreate(
                "{\"executionMode\":\"SYNC\",\"items\":[{\"clientItemId\":\"row:0\",\"payload\":{},\"extra\":true}]}".getBytes(StandardCharsets.UTF_8),
                JsonNode::deepCopy));

        // Schema validation for examples
        JsonSchema createSchema = schemaFor("BulkCreateEvaluationRequest");
        assertTrue(createSchema.validate(MAPPER.readTree(validJson)).isEmpty());
        assertFalse(createSchema.validate(MAPPER.readTree(invalidJson)).isEmpty());
    }

    @Test
    void snapshotStorageCodecProposalAndItemResultSupportBulkCreateAndApprovalPolicy() throws Exception {
        CanonicalOperationRef opRef = new CanonicalOperationRef("people", "people.bulk.create", "/people/bulk/create", "POST");
        BulkFingerprintContext ctx = new BulkFingerprintContext(
                "ns-1", "actor-1", "people", opRef, "rev-1", ActionCollectionAtomicity.PER_ITEM);
        BulkCreateEvaluationRequest<PersonCreateDTO> request = new BulkCreateEvaluationRequest<>(
                BulkExecutionMode.SYNC,
                List.of(BulkCreateItem.ofRow(0, new PersonCreateDTO("Ana", "11122233344")))
        );

        BulkIntentSnapshot snapshot = BulkIntentSnapshot.create(ctx, request, MAPPER::valueToTree);
        assertEquals(BulkMode.BULK_CREATE, snapshot.mode());
        byte[] encoded = BulkSnapshotStorageCodec.encode(snapshot);
        BulkIntentSnapshot decoded = BulkSnapshotStorageCodec.decode(encoded, snapshot.fingerprint());
        assertEquals(snapshot.fingerprint(), decoded.fingerprint());
        assertEquals(BulkMode.BULK_CREATE, decoded.mode());

        Instant created = Instant.parse("2026-12-30T10:00:00Z");
        Instant expires = created.plus(Duration.ofHours(24));
        BulkStoredProposal stored = new BulkStoredProposal(UUID.randomUUID(), created, expires, snapshot);
        BulkTargetEvidence<String> evidence = new BulkTargetEvidence<>(
                new BulkTarget<>("row:0", "new"),
                "new",
                MAPPER.createObjectNode(),
                MAPPER.createObjectNode(),
                BulkTargetEligibility.executable()
        );
        BulkEvaluationSnapshot evalSnapshot = new BulkEvaluationSnapshot(
                stored,
                created.plusSeconds(1),
                List.of(evidence),
                new BulkEvaluationGovernance("perm-fp", "grant-fp", List.of())
        );
        assertEquals(1, evalSnapshot.targets().size());
        assertEquals("row:0", evalSnapshot.targets().getFirst().target().id());

        // BulkProposal with FOUR_EYES round-trips and passes schema
        BulkProposal fourEyesProposal = new BulkProposal(
                "prop-create-1", opRef, BulkMode.BULK_CREATE, BulkExecutionMode.SYNC,
                ActionCollectionAtomicity.PER_ITEM, BulkProposalStatus.READY,
                created, expires,
                new BulkProposalTotals(1, 1, 1, 0),
                MAPPER.readTree("{\"itemCount\":1}"),
                List.of(), List.of(), BulkApprovalPolicy.FOUR_EYES
        );
        byte[] proposalBytes = MAPPER.writeValueAsBytes(fourEyesProposal);
        assertEquals("FOUR_EYES", MAPPER.readTree(proposalBytes).path("approvalPolicy").asText());
        assertEquals(fourEyesProposal, MAPPER.readValue(proposalBytes, BulkProposal.class));
        assertTrue(schemaFor("BulkProposal").validate(MAPPER.readTree(proposalBytes)).isEmpty());

        // Legacy 12-arg BulkProposal omits approvalPolicy in JSON
        BulkProposal legacyProposal = new BulkProposal(
                "prop-legacy", opRef, BulkMode.BULK_CREATE, BulkExecutionMode.SYNC,
                ActionCollectionAtomicity.PER_ITEM, BulkProposalStatus.READY,
                created, expires,
                new BulkProposalTotals(1, 1, 1, 0),
                MAPPER.readTree("{\"itemCount\":1}"),
                List.of(), List.of()
        );
        assertFalse(MAPPER.readTree(MAPPER.writeValueAsBytes(legacyProposal)).has("approvalPolicy"));

        // BulkItemResult with createdId on CONFIRMED
        BulkItemResult<String> createdReceipt = new BulkItemResult<>("row:0", BulkItemStatus.CONFIRMED, List.of(), "9001");
        byte[] receiptBytes = MAPPER.writeValueAsBytes(createdReceipt);
        assertEquals("9001", MAPPER.readTree(receiptBytes).path("createdId").asText());
        assertEquals(createdReceipt, MAPPER.readValue(receiptBytes, BulkItemResult.class));
        assertTrue(schemaFor("StringBulkItemResult").validate(MAPPER.readTree(receiptBytes)).isEmpty());

        // createdId rejected on non-CONFIRMED items and blank strings
        ResourceCommandMessage err = new ResourceCommandMessage(
                ResourceCommandErrorCategory.VALIDATION, "INVALID_ROW", "Invalid row", null, Map.of());
        assertThrows(IllegalArgumentException.class, () ->
                new BulkItemResult<>("row:0", BulkItemStatus.INVALID, List.of(err), "9001"));
        assertThrows(IllegalArgumentException.class, () ->
                new BulkItemResult<>("row:0", BulkItemStatus.CONFIRMED, List.of(), "   "));
        assertThrows(IllegalArgumentException.class, () ->
                new BulkItemResult<>("row:0", BulkItemStatus.CONFIRMED, List.of(), " 9001"));
        assertThrows(IllegalArgumentException.class, () ->
                new BulkItemResult<>("row:0", BulkItemStatus.CONFIRMED, List.of(), "9001\n"));
    }

    @Test
    void structuralCompilerAndOperationalComposerCompileBulkCreateWithoutUpdateSource() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(CreateOnlyConfig.class)) {
            RequestMappingHandlerMapping mapping = context.getBean(RequestMappingHandlerMapping.class);
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(mapping);
            assertTrue(bindings.diagnostics().isEmpty(), () -> "Unexpected diagnostics: " + bindings.diagnostics());
            assertEquals(1, bindings.bulkOperations().size());

            BulkOperationBinding binding = bindings.bulkOperations().getFirst();
            assertEquals(BulkMode.BULK_CREATE, binding.mode());
            assertEquals(BulkApprovalPolicy.FOUR_EYES, binding.approvalPolicy());
            assertTrue(binding.updateSourceOperationId().isEmpty());
            assertTrue(binding.updateSourceHandler().isEmpty());
            assertEquals("people.bulk.create", binding.confirmationOperationId());
            assertEquals("people.bulk.create.evaluate", binding.evaluationOperationId());

            // Synthesize OpenAPI request schema for BulkCreateEvaluationRequest and feed it
            // directly into the structural compiler + operational composer (proving wireSchema == canonicalWireSchema)
            ObjectNode openApiDoc = createOnlyOpenApiDocument();
            OpenAPI synthesized = Json.mapper().treeToValue(openApiDoc, OpenAPI.class);
            BulkEvaluationSchemaSynthesizer.synthesize(synthesized, bindings, MAPPER);
            assertNotNull(synthesized.getComponents().getSchemas().get("CreateOnlyBulkCreateEvaluationRequest"));
            ObjectNode synthesizedDoc = (ObjectNode) MAPPER.readTree(Json.mapper().writeValueAsString(synthesized));

            // Compile structural descriptor WITHOUT UPDATE_SOURCE (PUT) from synthesized OpenAPI
            OpenApiDocumentService docs = new StubOpenApiDocuments(synthesizedDoc);
            var operationResolver = new OpenApiCanonicalOperationResolver(docs, mapping, bindings);
            var schemaRefs = new FilteredSchemaReferenceResolver();
            var capabilities = new StubCapabilities();
            ActionDefinitionRegistry emptyActions = new ActionDefinitionRegistry() {
                @Override public List<ActionDefinition> findByResourceKey(String resourceKey) { return List.of(); }
                @Override public List<ActionDefinition> findByGroup(String group) { return List.of(); }
            };
            var compiler = new BulkOperationStructuralCompiler(
                    bindings, operationResolver, docs, emptyActions, MAPPER, schemaRefs, capabilities);
            List<BulkOperationStructuralDescriptor> compiled = compiler.compileAll();
            assertEquals(1, compiled.size());

            BulkOperationStructuralDescriptor descriptor = compiled.getFirst();
            assertEquals(BulkMode.BULK_CREATE, descriptor.mode());
            assertEquals(BulkApprovalPolicy.FOUR_EYES, descriptor.approvalPolicy());
            assertThrows(IllegalStateException.class, descriptor::update);
            assertThrows(IllegalStateException.class, descriptor::action);

            // Structural digest changes when approvalPolicy changes
            BulkOperationStructuralDescriptor singleOwnerCopy = new BulkOperationStructuralDescriptor(
                    descriptor.resourceKey(), descriptor.openApiGroup(), descriptor.mode(), descriptor.atomicity(),
                    BulkApprovalPolicy.SINGLE_OWNER, null, null, descriptor.operations());
            assertNotEquals(
                    BulkStructuralSegmentDigest.compute(descriptor),
                    BulkStructuralSegmentDigest.compute(singleOwnerCopy)
            );

            // Operational composition accepts clientItemId pointer with String codec and rejects update pointer
            BulkExecutionInfrastructure runtime = mock(BulkExecutionInfrastructure.class,
                    withSettings().mockMaker(org.mockito.MockMakers.INLINE));
            when(runtime.namespace()).thenReturn("ns-1");
            when(runtime.deploymentId()).thenReturn("dep-1");
            BulkOperationDescriptorProvider validProvider = createProvider(
                    "people.bulk.create", "/properties/items/items/properties/clientItemId", runtime);
            BulkOperationalDescriptor operational = BulkOperationalDescriptorComposer.compose(descriptor, validProvider);
            BulkExecutionContract contract = BulkExecutionContract.from(operational);
            assertEquals(BulkMode.BULK_CREATE, contract.mode());
            assertEquals("bulk-create", contract.crudCapabilityId());
            assertEquals(BulkApprovalPolicy.FOUR_EYES, contract.approvalPolicy());
            assertNull(contract.editableFields());
            assertNull(contract.parametersPointer());

            BulkOperationDescriptorProvider wrongPointerProvider = createProvider(
                    "people.bulk.create", "/properties/items/items/properties/id", runtime);
            assertThrows(IllegalArgumentException.class, () ->
                    BulkOperationalDescriptorComposer.compose(descriptor, wrongPointerProvider));

            // BulkExecutionContract rejects editableFields or parametersPointer on BULK_CREATE
            assertThrows(IllegalArgumentException.class, () -> new BulkExecutionContract(
                    BulkMode.BULK_CREATE,
                    contract.evaluationOperation(), contract.confirmationOperation(),
                    contract.proposalOperation(), contract.proposalResultsOperation(),
                    contract.executionOperation(), contract.resultsOperation(), contract.cancelOperation(),
                    contract.selectionModes(), contract.executionModes(), contract.atomicity(),
                    contract.limits(), "/properties/parameters", null, BulkApprovalPolicy.FOUR_EYES));

            // declaresUpdateConfirmation tracks BULK_CREATE as a non-command CRUD bulk confirmation
            assertTrue(bindings.declaresUpdateConfirmation("people.bulk.create"));

            // DefaultCapabilityService exposes bulk-create with FOUR_EYES and null editableFields
            BulkCapabilityContractProvider capProvider = new BulkCapabilityContractProvider() {
                @Override
                public Map<String, BulkExecutionContract> resourceContracts(String resourceKey) {
                    return "people".equals(resourceKey) ? Map.of(contract.crudCapabilityId(), contract) : Map.of();
                }

                @Override
                public Map<String, ActionExecutionContract> actionContracts(List<ActionDefinition> definitions) {
                    return Map.of();
                }
            };
            DefaultCapabilityService capabilityService = new DefaultCapabilityService(
                    capabilities,
                    new SurfaceCatalogService(null, null, null) {
                        @Override public SurfaceCatalogResponse findByResourceKey(String resourceKey) {
                            return new SurfaceCatalogResponse(resourceKey, "/people", "people", null, List.of());
                        }
                        @Override public SurfaceCatalogResponse findItemSurfaces(String resourceKey, Object resourceId) {
                            return new SurfaceCatalogResponse(resourceKey, "/people", "people", resourceId, List.of());
                        }
                    },
                    new ActionCatalogService(null, null, null) {
                        @Override public ActionCatalogResponse findCollectionActions(String resourceKey) {
                            return new ActionCatalogResponse(resourceKey, "/people", "people", null, List.of());
                        }
                        @Override public ActionCatalogResponse findItemActions(String resourceKey, Object resourceId) {
                            return new ActionCatalogResponse(resourceKey, "/people", "people", resourceId, List.of());
                        }
                    },
                    docs,
                    new NoOpResourceOperationAvailabilityProvider(),
                    new NoOpResourceStateSnapshotProvider(),
                    null,
                    () -> null,
                    () -> capProvider
            );
            CapabilitySnapshot capSnapshot = capabilityService.collectionCapabilities("people", "/people");
            CapabilityOperation bulkCreateOp = capSnapshot.operations().get("bulk-create");
            assertNotNull(bulkCreateOp);
            assertEquals(BulkMode.BULK_CREATE, bulkCreateOp.bulk().mode());
            assertEquals(BulkApprovalPolicy.FOUR_EYES, bulkCreateOp.bulk().approvalPolicy());
            assertNull(bulkCreateOp.bulk().editableFields());
            assertEquals("bulk-create-atomic", BulkExecutionContract.crudCapabilityId(
                    BulkMode.BULK_CREATE, ActionCollectionAtomicity.ATOMIC));

            Method confirmMethod = AbstractOptInBulkCreateController.class.getMethod("confirmBulkCreate", BulkConfirmationRequest.class);
            Method evalMethod = AbstractOptInBulkCreateController.class.getMethod("evaluateBulkCreate", BulkCreateEvaluationRequest.class);
            Object bean = context.getBean(CreateOnlyController.class);
            assertEquals("people.bulk.create", BulkControllerOperationIds.operationId(new HandlerMethod(bean, confirmMethod)));
            assertEquals("people.bulk.create.evaluate", BulkControllerOperationIds.operationId(new HandlerMethod(bean, evalMethod)));
        }
    }

    @Test
    void hybridControllerWithUpdatesAndBulkCreateDiscoversSynthesizesCompilesAndComposesEndToEnd() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(HybridConfig.class);
            context.refresh();
            RequestMappingHandlerMapping mapping = context.getBean(RequestMappingHandlerMapping.class);
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(mapping);
            assertTrue(bindings.diagnostics().isEmpty(), () -> "Unexpected diagnostics: " + bindings.diagnostics());
            assertEquals(3, bindings.bulkOperations().size());
            assertTrue(bindings.declaresUpdateConfirmation("hybrid-people.bulk.update"));
            assertTrue(bindings.declaresUpdateConfirmation("hybrid-people.bulk.update-items"));
            assertTrue(bindings.declaresUpdateConfirmation("hybrid-people.bulk.create"));

            // Synthesize OpenAPI schemas for all 3 modes (UNIFORM_UPDATE, PER_ITEM_UPDATE, BULK_CREATE)
            ObjectNode baseDoc = hybridOpenApiDocument();
            OpenAPI synthesized = Json.mapper().treeToValue(baseDoc, OpenAPI.class);
            BulkEvaluationSchemaSynthesizer.synthesize(synthesized, bindings, MAPPER);
            assertNotNull(synthesized.getComponents().getSchemas().get("HybridBulkUniformEvaluationRequest"));
            assertNotNull(synthesized.getComponents().getSchemas().get("HybridBulkItemEvaluationRequest"));
            assertNotNull(synthesized.getComponents().getSchemas().get("HybridBulkCreateEvaluationRequest"));
            ObjectNode synthesizedDoc = (ObjectNode) MAPPER.readTree(Json.mapper().writeValueAsString(synthesized));

            OpenApiDocumentService docs = new StubOpenApiDocuments(synthesizedDoc) {
                @Override public String resolveGroupFromPath(String path) { return "hybrid-people"; }
            };
            var operationResolver = new OpenApiCanonicalOperationResolver(docs, mapping, bindings);
            var schemaRefs = new FilteredSchemaReferenceResolver();
            var capabilities = new StubCapabilities();
            ActionDefinitionRegistry emptyActions = new ActionDefinitionRegistry() {
                @Override public List<ActionDefinition> findByResourceKey(String resourceKey) { return List.of(); }
                @Override public List<ActionDefinition> findByGroup(String group) { return List.of(); }
            };
            var compiler = new BulkOperationStructuralCompiler(
                    bindings, operationResolver, docs, emptyActions, MAPPER, schemaRefs, capabilities);
            List<BulkOperationStructuralDescriptor> compiled = compiler.compileAll();
            assertEquals(3, compiled.size());

            BulkExecutionInfrastructure runtime = mock(BulkExecutionInfrastructure.class,
                    withSettings().mockMaker(org.mockito.MockMakers.INLINE));
            when(runtime.namespace()).thenReturn("ns-hybrid");
            when(runtime.deploymentId()).thenReturn("dep-hybrid");

            // AnnotationDrivenBulkDescriptorDiscovery produces valid providers for all 3 modes
            List<BulkOperationDescriptorProvider> discovered = new AnnotationDrivenBulkDescriptorDiscovery(
                    bindings, runtime, List.of()).discoverProviders(List.of());
            assertEquals(3, discovered.size());
            Map<String, BulkOperationDescriptorProvider> providersByOp = new java.util.HashMap<>();
            for (var p : discovered) {
                providersByOp.put(p.confirmationOperationId(), p);
            }

            for (BulkOperationStructuralDescriptor descriptor : compiled) {
                String confirmOpId = descriptor.operation(BulkOperationStructuralDescriptor.Role.CONFIRMATION)
                        .reference().operationId();
                BulkOperationDescriptorProvider provider = providersByOp.get(confirmOpId);
                assertNotNull(provider, "Missing discovered provider for " + confirmOpId);
                BulkOperationalDescriptor operational = BulkOperationalDescriptorComposer.compose(descriptor, provider);
                BulkExecutionContract contract = BulkExecutionContract.from(operational);
                if (descriptor.mode() == BulkMode.BULK_CREATE) {
                    assertEquals("string", provider.identityCodec().codecId());
                    assertEquals("/properties/items/items/properties/clientItemId", provider.identitySchemaPointer());
                    assertEquals("bulk-create", contract.crudCapabilityId());
                    assertEquals(BulkApprovalPolicy.FOUR_EYES, contract.approvalPolicy());
                    assertNull(contract.editableFields());
                    assertThrows(IllegalStateException.class, descriptor::update);
                } else {
                    assertEquals("long", provider.identityCodec().codecId());
                    assertNotNull(contract.editableFields());
                    assertEquals(List.of("fullName"), contract.editableFields().writableFields());
                    assertEquals(BulkApprovalPolicy.SINGLE_OWNER, contract.approvalPolicy());
                }
            }
        }
    }

    @Test
    void malformedBulkCreateControllerStillRecordsCrudConfirmationClaim() {
        try (var context = new AnnotationConfigApplicationContext(MalformedBulkCreateConfig.class)) {
            RequestMappingHandlerMapping mapping = context.getBean(RequestMappingHandlerMapping.class);
            BulkResourceOperationBindings bindings = BulkResourceOperationBindings.from(mapping);
            assertFalse(bindings.diagnostics().isEmpty());
            assertTrue(bindings.bulkOperations().isEmpty());
            assertTrue(bindings.declaresUpdateConfirmation("broken.bulk.create"));
        }
    }

    @Test
    void resourceMutationContextSupportsBulkCreateWithKindCreateOnly() {
        Instant now = Instant.parse("2026-12-30T10:00:00Z");
        ResourceMutationContext evalCtx = ResourceMutationContext.bulkEvaluation(BulkMode.BULK_CREATE, now);
        assertEquals(ResourceMutationContext.Kind.CREATE, evalCtx.kind());
        assertEquals(ResourceMutationContext.Stage.EVALUATION, evalCtx.stage());
        assertEquals(BulkMode.BULK_CREATE, evalCtx.bulkMode());

        ResourceMutationContext confirmCtx = ResourceMutationContext.bulkConfirmation(BulkMode.BULK_CREATE, now);
        assertEquals(ResourceMutationContext.Kind.CREATE, confirmCtx.kind());
        assertEquals(ResourceMutationContext.Stage.CONFIRMATION, confirmCtx.stage());

        assertThrows(IllegalArgumentException.class, () -> new ResourceMutationContext(
                ResourceMutationContext.Kind.UPDATE, ResourceMutationContext.Stage.EVALUATION,
                BulkMode.BULK_CREATE, false, now));
    }

    @Test
    void semanticMetadataReviewerRejectsBulkCreateOnBulkEditable() {
        var reviewer = new SemanticMetadataReviewer();
        var issues = reviewer.review(InvalidBulkEditableCreateDTO.class).issues();
        assertTrue(issues.stream().anyMatch(issue -> "bulk-editable-invalid-mode".equals(issue.code())),
                "SemanticMetadataReviewer must reject @BulkEditable(modes = {BULK_CREATE})");
    }

    private static BulkOperationDescriptorProvider createProvider(
            String opId, String pointer, BulkExecutionInfrastructure runtime) {
        return new BulkOperationDescriptorProvider() {
            @Override public String confirmationOperationId() { return opId; }
            @Override public String providerId() { return "test-create-provider"; }
            @Override public String providerRevision() { return "r1"; }
            @Override public BulkIdentityCodec<?, ?> identityCodec() { return BulkIdentityCodecs.strings(); }
            @Override public String identitySchemaPointer() { return pointer; }
            @Override public BulkOperationalProfile profile() {
                return new BulkOperationalProfile(
                        Set.of(BulkMode.BULK_CREATE),
                        Set.of(BulkExecutionMode.SYNC),
                        Set.of(BulkSelectionMode.EXPLICIT),
                        200,
                        1_048_576,
                        Duration.ofMinutes(10),
                        Duration.ofSeconds(5)
                );
            }
            @Override public BulkExecutionInfrastructure executionInfrastructure() { return runtime; }
        };
    }

    private static ObjectNode createOnlyOpenApiDocument() throws Exception {
        return (ObjectNode) MAPPER.readTree("""
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/people/bulk/create/evaluation": {
                      "post": {
                        "operationId": "people.bulk.create.evaluate",
                        "requestBody": {
                          "required": true,
                          "content": {
                            "application/json": {
                              "schema": { "$ref": "#/components/schemas/BulkCreateEvalReq" }
                            }
                          }
                        },
                        "responses": {
                          "200": {
                            "description": "ok",
                            "content": {
                              "application/json": {
                                "schema": { "$ref": "#/components/schemas/GenericResp" }
                              }
                            }
                          }
                        }
                      }
                    },
                    "/people/bulk/create": {
                      "post": {
                        "operationId": "people.bulk.create",
                        "requestBody": {
                          "required": true,
                          "content": {
                            "application/json": {
                              "schema": { "$ref": "#/components/schemas/BulkConfirmReq" }
                            }
                          }
                        },
                        "responses": {
                          "200": {
                            "description": "ok",
                            "content": {
                              "application/json": {
                                "schema": { "$ref": "#/components/schemas/GenericResp" }
                              }
                            }
                          }
                        }
                      }
                    },
                    "/people/bulk/proposals/{proposalId}": {
                      "get": {
                        "operationId": "people.bulk.proposal",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/people/bulk/proposals/{proposalId}/results": {
                      "get": {
                        "operationId": "people.bulk.proposal-results",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/people/bulk/executions/{executionId}": {
                      "get": {
                        "operationId": "people.bulk.execution",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/people/bulk/executions/{executionId}/results": {
                      "get": {
                        "operationId": "people.bulk.execution-results",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/people/bulk/executions/{executionId}/cancel": {
                      "post": {
                        "operationId": "people.bulk.cancel",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    }
                  },
                  "components": {
                    "schemas": {
                      "BulkCreateEvalReq": {
                        "type": "object",
                        "additionalProperties": false,
                        "required": ["executionMode", "items"],
                        "properties": {
                          "executionMode": { "type": "string", "enum": ["SYNC"] },
                          "items": {
                            "type": "array",
                            "minItems": 1,
                            "items": {
                              "type": "object",
                              "additionalProperties": false,
                              "required": ["clientItemId", "payload"],
                              "properties": {
                                "clientItemId": { "type": "string", "minLength": 1 },
                                "payload": {
                                  "type": "object",
                                  "properties": {
                                    "fullName": { "type": "string" },
                                    "taxId": { "type": "string" }
                                  }
                                }
                              }
                            }
                          }
                        }
                      },
                      "BulkConfirmReq": {
                        "type": "object",
                        "additionalProperties": false,
                        "required": ["proposalId"],
                        "properties": { "proposalId": { "type": "string", "minLength": 1 } }
                      },
                      "GenericResp": {
                        "type": "object",
                        "properties": { "status": { "type": "string" } }
                      }
                    }
                  }
                }
                """);
    }

    private static HttpInputMessage jsonInput(byte[] body) {
        return new HttpInputMessage() {
            @Override public InputStream getBody() { return new ByteArrayInputStream(body); }
            @Override public HttpHeaders getHeaders() {
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                return headers;
            }
        };
    }

    private static JsonSchema schemaFor(String definition) throws Exception {
        JsonNode root = MAPPER.readTree(Files.readString(resolveProjectFile("docs/spec/bulk-protocol.schema.json")));
        ObjectNode binding = MAPPER.createObjectNode();
        binding.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        binding.set("$defs", root.path("$defs"));
        binding.put("$ref", "#/$defs/" + definition);
        return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(binding);
    }

    private static Path resolveProjectFile(String relativePath) {
        for (Path base : List.of(Path.of(""), Path.of(".."))) {
            Path direct = base.resolve(relativePath).normalize();
            if (Files.exists(direct)) {
                return direct;
            }
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }

    private static ObjectNode hybridOpenApiDocument() throws Exception {
        return (ObjectNode) MAPPER.readTree("""
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/hybrid-people/{id}": {
                      "put": {
                        "operationId": "hybrid-people.update",
                        "requestBody": {
                          "required": true,
                          "content": {
                            "application/json": {
                              "schema": { "$ref": "#/components/schemas/PersonUpdateDTO" }
                            }
                          }
                        },
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/update/evaluation": {
                      "post": {
                        "operationId": "hybrid-people.bulk.update.evaluate",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/update": {
                      "post": {
                        "operationId": "hybrid-people.bulk.update",
                        "requestBody": {
                          "required": true,
                          "content": {
                            "application/json": {
                              "schema": { "$ref": "#/components/schemas/BulkConfirmReq" }
                            }
                          }
                        },
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/update-items/evaluation": {
                      "post": {
                        "operationId": "hybrid-people.bulk.update-items.evaluate",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/update-items": {
                      "post": {
                        "operationId": "hybrid-people.bulk.update-items",
                        "requestBody": {
                          "required": true,
                          "content": {
                            "application/json": {
                              "schema": { "$ref": "#/components/schemas/BulkConfirmReq" }
                            }
                          }
                        },
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/create/evaluation": {
                      "post": {
                        "operationId": "hybrid-people.bulk.create.evaluate",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/create": {
                      "post": {
                        "operationId": "hybrid-people.bulk.create",
                        "requestBody": {
                          "required": true,
                          "content": {
                            "application/json": {
                              "schema": { "$ref": "#/components/schemas/BulkConfirmReq" }
                            }
                          }
                        },
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/proposals/{proposalId}": {
                      "get": {
                        "operationId": "hybrid-people.bulk.proposal",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/proposals/{proposalId}/results": {
                      "get": {
                        "operationId": "hybrid-people.bulk.proposal-results",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/executions/{executionId}": {
                      "get": {
                        "operationId": "hybrid-people.bulk.execution",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/executions/{executionId}/results": {
                      "get": {
                        "operationId": "hybrid-people.bulk.execution-results",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    },
                    "/hybrid-people/bulk/executions/{executionId}/cancel": {
                      "post": {
                        "operationId": "hybrid-people.bulk.cancel",
                        "responses": {
                          "200": { "description": "ok", "content": { "application/json": { "schema": { "$ref": "#/components/schemas/GenericResp" } } } }
                        }
                      }
                    }
                  },
                  "components": {
                    "schemas": {
                      "PersonUpdateDTO": {
                        "type": "object",
                        "properties": {
                          "fullName": { "type": "string" },
                          "taxId": { "type": "string" }
                        }
                      },
                      "BulkConfirmReq": {
                        "type": "object",
                        "additionalProperties": false,
                        "required": ["proposalId"],
                        "properties": { "proposalId": { "type": "string", "minLength": 1 } }
                      },
                      "GenericResp": {
                        "type": "object",
                        "properties": { "status": { "type": "string" } }
                      }
                    }
                  }
                }
                """);
    }

    public record PersonCreateDTO(String fullName, String taxId) { }

    public static class PersonUpdateDTO {
        @BulkEditable
        private String fullName;
        private String taxId;
        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }
        public String getTaxId() { return taxId; }
        public void setTaxId(String taxId) { this.taxId = taxId; }
    }

    public static class HybridFilterDTO implements GenericFilterDTO { }

    abstract static class AbstractHybridBulkCreateController<R, ID, F extends GenericFilterDTO, C, U>
            extends AbstractBulkGovernedResourceController<R, ID, F, C, U> {
        @PostMapping("/bulk/create/evaluation")
        @BulkResourceOperation(BulkResourceOperation.Role.CREATE_EVALUATION)
        @Operation(summary = "Evaluate hybrid bulk create")
        public Map<String, Object> evaluateBulkCreate(@RequestBody BulkCreateEvaluationRequest<C> request) {
            return Map.of();
        }

        @PostMapping("/bulk/create")
        @BulkResourceOperation(BulkResourceOperation.Role.CREATE_CONFIRMATION)
        @BulkOperation(
                mode = BulkMode.BULK_CREATE,
                evaluationOperationId = "",
                atomicity = ActionCollectionAtomicity.PER_ITEM,
                approvalPolicy = BulkApprovalPolicy.FOUR_EYES
        )
        @Operation(summary = "Confirm hybrid bulk create")
        public Map<String, Object> confirmBulkCreate(@RequestBody BulkConfirmationRequest request) {
            return Map.of();
        }
    }

    @RestController
    @RequestMapping("/hybrid-people")
    @ApiResource(value = "/hybrid-people", resourceKey = "hybrid-people")
    @BulkResourceOperations(
            updateSourceOperationId = "hybrid-people.update",
            protectedUpdateFields = {"taxId"}
    )
    static class HybridController extends AbstractHybridBulkCreateController<PersonCreateDTO, Long, HybridFilterDTO, PersonCreateDTO, PersonUpdateDTO> {
        @Override protected BaseResourceService<PersonCreateDTO, Long, HybridFilterDTO, PersonCreateDTO, PersonUpdateDTO> getService() { return null; }
        @Override protected Long getResponseId(PersonCreateDTO dto) { return 1L; }
        @Override protected JpaResourceBulkEngine<Long, HybridFilterDTO> getBulkEngine() { return null; }
        @Override
        @PutMapping("/{id}")
        @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
        @Operation(operationId = "hybrid-people.update", summary = "Update person")
        public ResponseEntity<RestApiResponse<PersonCreateDTO>> update(@PathVariable Long id, @RequestBody PersonUpdateDTO body) {
            return ResponseEntity.ok(RestApiResponse.success(null, null));
        }
    }

    @Configuration
    @EnableWebMvc
    static class HybridConfig {
        @Bean ObjectMapper objectMapper() { return MAPPER; }
        @Bean org.praxisplatform.uischema.openapi.CanonicalOperationResolver canonicalOperationResolver() {
            return mock(org.praxisplatform.uischema.openapi.CanonicalOperationResolver.class);
        }
        @Bean HybridController controller() { return new HybridController(); }
    }

    @RestController
    @RequestMapping("/broken")
    @ApiResource(value = "/broken", resourceKey = "broken")
    @BulkResourceOperations
    static class MalformedBulkCreateController {
        @PostMapping("/bulk/create")
        @BulkOperation(
                mode = BulkMode.BULK_CREATE,
                evaluationOperationId = "broken.bulk.create.evaluate",
                atomicity = ActionCollectionAtomicity.PER_ITEM
        )
        @Operation(operationId = "broken.bulk.create")
        public Map<String, Object> confirm(@RequestBody BulkConfirmationRequest request) {
            return Map.of();
        }
    }

    @Configuration
    static class MalformedBulkCreateConfig {
        @Bean MalformedBulkCreateController controller() { return new MalformedBulkCreateController(); }
        @Bean RequestMappingHandlerMapping mapping() { return new RequestMappingHandlerMapping(); }
    }

    static class InvalidBulkEditableCreateDTO {
        @BulkEditable(modes = {BulkMode.BULK_CREATE})
        private String fullName;
        public String getFullName() { return fullName; }
    }

    abstract static class AbstractOptInBulkCreateController<C> implements BulkResourceController {
        @PostMapping("/bulk/create/evaluation")
        @BulkResourceOperation(BulkResourceOperation.Role.CREATE_EVALUATION)
        @Operation(summary = "Evaluate bulk create")
        public Map<String, Object> evaluateBulkCreate(@RequestBody BulkCreateEvaluationRequest<C> request) {
            return Map.of();
        }

        @PostMapping("/bulk/create")
        @BulkResourceOperation(BulkResourceOperation.Role.CREATE_CONFIRMATION)
        @BulkOperation(
                mode = BulkMode.BULK_CREATE,
                evaluationOperationId = "",
                atomicity = ActionCollectionAtomicity.PER_ITEM,
                approvalPolicy = BulkApprovalPolicy.FOUR_EYES
        )
        @Operation(summary = "Confirm bulk create")
        public Map<String, Object> confirmBulkCreate(@RequestBody BulkConfirmationRequest request) {
            return Map.of();
        }

        @GetMapping("/bulk/proposals/{proposalId}")
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL)
        public Map<String, Object> proposal(@PathVariable UUID proposalId) { return Map.of(); }

        @GetMapping("/bulk/proposals/{proposalId}/results")
        @BulkResourceOperation(BulkResourceOperation.Role.PROPOSAL_RESULTS)
        public Map<String, Object> proposalResults(@PathVariable UUID proposalId) { return Map.of(); }

        @GetMapping("/bulk/executions/{executionId}")
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION)
        public Map<String, Object> execution(@PathVariable UUID executionId) { return Map.of(); }

        @GetMapping("/bulk/executions/{executionId}/results")
        @BulkResourceOperation(BulkResourceOperation.Role.EXECUTION_RESULTS)
        public Map<String, Object> executionResults(@PathVariable UUID executionId) { return Map.of(); }

        @PostMapping("/bulk/executions/{executionId}/cancel")
        @BulkResourceOperation(BulkResourceOperation.Role.CANCEL)
        public Map<String, Object> cancel(@PathVariable UUID executionId) { return Map.of(); }
    }

    @RestController
    @RequestMapping("/people")
    @ApiResource(value = "/people", resourceKey = "people")
    @BulkResourceOperations
    static class CreateOnlyController extends AbstractOptInBulkCreateController<PersonCreateDTO> { }

    @Configuration
    static class CreateOnlyConfig {
        @Bean CreateOnlyController controller() { return new CreateOnlyController(); }
        @Bean RequestMappingHandlerMapping mapping() { return new RequestMappingHandlerMapping(); }
    }

    private static class StubOpenApiDocuments implements OpenApiDocumentService {
        private final JsonNode document;
        StubOpenApiDocuments(JsonNode document) { this.document = document; }
        @Override public String resolveGroupFromPath(String path) { return "people"; }
        @Override public JsonNode getDocumentForGroup(String groupName) { return document.deepCopy(); }
        @Override public JsonNode getDocumentForGroupStrict(String groupName) { return document.deepCopy(); }
        @Override public String getOrComputeSchemaHash(String schemaId, java.util.function.Supplier<JsonNode> payloadSupplier) { return "hash-1"; }
        @Override public void clearCaches() { }
    }

    private static final class StubCapabilities implements CanonicalCapabilityResolver {
        @Override public Map<String, Boolean> resolve(String resourcePath) { return Map.of("create", true); }
        @Override public Map<String, Boolean> resolve(JsonNode openApiDocument, String resourcePath) { return resolve(resourcePath); }
        @Override public Map<String, CapabilityOperation> resolveCrudOperations(String resourcePath) {
            return Map.of("create", new CapabilityOperation("create", true, "COLLECTION", "POST", "create", AvailabilityDecision.allowAll()));
        }
        @Override public Map<String, CapabilityOperation> resolveCrudOperations(JsonNode openApiDocument, String resourcePath) { return resolveCrudOperations(resourcePath); }
        @Override public Map<String, CapabilityOperation> resolveOperations(String resourcePath) { return resolveCrudOperations(resourcePath); }
        @Override public Map<String, CapabilityOperation> resolveOperations(JsonNode openApiDocument, String resourcePath) { return resolveCrudOperations(resourcePath); }
    }
}

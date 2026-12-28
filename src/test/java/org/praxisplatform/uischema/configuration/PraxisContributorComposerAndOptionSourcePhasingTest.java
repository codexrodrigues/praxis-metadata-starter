package org.praxisplatform.uischema.configuration;

import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.options.OptionSourceContributionPhase;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourcePolicy;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.OptionSourceRegistryContributor;
import org.praxisplatform.uischema.options.OptionSourceType;
import org.praxisplatform.uischema.repository.base.BaseCrudRepository;
import org.praxisplatform.uischema.service.base.AbstractReadOnlyResourceService;
import org.praxisplatform.uischema.spi.PraxisContributorComposer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class PraxisContributorComposerAndOptionSourcePhasingTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    OptionSourceRegistryAutoConfiguration.class,
                    OpenApiUiSchemaAutoConfiguration.class
            ));

    @Test
    void composeOrderedMergesSpringAndFallbackDeduplicatingByIdentityAndRespectingOrder() {
        OrderedItem late = new LateOrderedItem("late");
        OrderedItem early = new EarlyOrderedItem("early");
        OrderedItem middle = new OrderedItem("middle", 10);

        ObjectProvider<OrderedItem> provider = PraxisContributorComposer.forTesting(late, early);
        List<OrderedItem> composed = PraxisContributorComposer.composeOrdered(
                provider,
                List.of(middle, early)
        );

        assertEquals(List.of("early", "middle", "late"), composed.stream().map(OrderedItem::name).toList());
        assertSame(early, composed.get(0));
    }

    @Test
    void collectUniquePreservesDeterministicOrderAndFailsClosedOnDuplicateNullOrBlankKeys() {
        KeyedContributor first = new KeyedContributor(List.of(new KeyedEntry("alpha", "A"), new KeyedEntry("beta", "B")));
        KeyedContributor second = new KeyedContributor(List.of(new KeyedEntry("gamma", "G")));

        Map<String, KeyedEntry> collected = PraxisContributorComposer.collectUnique(
                List.of(second, first),
                KeyedContributor::entries,
                KeyedEntry::key,
                "directory entry"
        );
        assertEquals(List.of("alpha", "beta", "gamma"), List.copyOf(collected.keySet()));
        assertThrows(UnsupportedOperationException.class, () -> collected.put("x", new KeyedEntry("x", "X")));

        KeyedContributor duplicate = new KeyedContributor(List.of(new KeyedEntry("beta", "B2")));
        IllegalStateException dupEx = assertThrows(IllegalStateException.class, () ->
                PraxisContributorComposer.collectUnique(
                        List.of(first, duplicate),
                        KeyedContributor::entries,
                        KeyedEntry::key,
                        "directory entry"
                ));
        assertTrue(dupEx.getMessage().contains("beta"));
        assertTrue(dupEx.getMessage().contains("directory entry"));

        KeyedContributor blank = new KeyedContributor(List.of(new KeyedEntry("   ", "blank")));
        assertThrows(IllegalStateException.class, () ->
                PraxisContributorComposer.collectUnique(List.of(blank), KeyedContributor::entries, KeyedEntry::key, "entry"));

        List<KeyedEntry> listWithNull = new ArrayList<>();
        listWithNull.add(null);
        KeyedContributor nullItem = new KeyedContributor(listWithNull);
        assertThrows(IllegalStateException.class, () ->
                PraxisContributorComposer.collectUnique(List.of(nullItem), KeyedContributor::entries, KeyedEntry::key, "entry"));
    }

    @Test
    void forTestingObjectProviderHandlesEmptySingleAndMultipleContributors() {
        ObjectProvider<String> empty = PraxisContributorComposer.forTesting();
        assertNull(empty.getIfAvailable());
        assertNull(empty.getIfUnique());
        assertEquals("fallback", empty.getIfAvailable(() -> "fallback"));
        assertThrows(NoSuchElementException.class, empty::getObject);

        ObjectProvider<String> single = PraxisContributorComposer.forTesting("only");
        assertEquals("only", single.getIfAvailable());
        assertEquals("only", single.getIfUnique());
        assertEquals("only", single.getObject());

        ObjectProvider<String> multiple = PraxisContributorComposer.forTesting("a", "b");
        assertEquals("a", multiple.getIfAvailable());
        assertNull(multiple.getIfUnique());
        assertThrows(IllegalStateException.class, multiple::getObject);
    }

    @Test
    void corePhaseRunsBeforeExtensionRegardlessOfOrderAndExposesImmutableCoreSnapshot() {
        List<String> executionOrder = new ArrayList<>();
        AtomicReference<OptionSourceRegistry> observedSnapshot = new AtomicReference<>();

        OptionSourceRegistryContributor coreLateOrder = new LowestOrderCoreContributor(executionOrder);
        OptionSourceRegistryContributor extensionEarlyOrder = new HighestOrderExtensionContributor(executionOrder, observedSnapshot);
        OptionSourceRegistryContributor legacyLambda = builder -> {
            executionOrder.add("legacy");
            builder.add(OrderEntity.class, descriptor("orderStatus", "/orders"));
        };

        OptionSourceRegistryAutoConfiguration autoConfig = new OptionSourceRegistryAutoConfiguration();
        OptionSourceRegistry registry = autoConfig.assemble(
                PraxisContributorComposer.forTesting(),
                PraxisContributorComposer.forTesting(extensionEarlyOrder, legacyLambda, coreLateOrder)
        );

        assertEquals(List.of("core", "extension", "legacy"), executionOrder);
        OptionSourceRegistry snapshot = observedSnapshot.get();
        assertNotNull(snapshot);
        assertTrue(snapshot.contains(DepartmentEntity.class, "departments"));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.descriptorsByResource().clear());

        assertTrue(registry.contains(DepartmentEntity.class, "departments"));
        assertTrue(registry.contains(EmployeeEntity.class, "employees"));
        assertTrue(registry.contains(OrderEntity.class, "orderStatus"));
    }

    @Test
    void duplicateOptionSourceKeysFailFastAcrossAllPhasesAndServices() {
        OptionSourceRegistryAutoConfiguration autoConfig = new OptionSourceRegistryAutoConfiguration();

        // Duplicate within the same contributor
        OptionSourceRegistryContributor intraDuplicate = builder -> {
            builder.add(DepartmentEntity.class, descriptor("departments", "/departments"));
            builder.add(DepartmentEntity.class, descriptor("departments", "/departments"));
        };
        assertThrows(IllegalStateException.class, () ->
                autoConfig.assemble(PraxisContributorComposer.forTesting(), PraxisContributorComposer.forTesting(intraDuplicate)));

        // Duplicate CORE vs CORE
        OptionSourceRegistryContributor core1 = new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments"));
        OptionSourceRegistryContributor core2 = new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments"));
        IllegalStateException coreDup = assertThrows(IllegalStateException.class, () ->
                autoConfig.assemble(PraxisContributorComposer.forTesting(), PraxisContributorComposer.forTesting(core1, core2)));
        assertTrue(coreDup.getMessage().contains("SingleCoreContributor"));
        assertTrue(!coreDup.getMessage().contains("RegistryEntrySource"));

        // Duplicate CORE vs EXTENSION
        OptionSourceRegistryContributor extColliding = builder ->
                builder.add(DepartmentEntity.class, descriptor("departments", "/departments"));
        assertThrows(IllegalStateException.class, () ->
                autoConfig.assemble(PraxisContributorComposer.forTesting(), PraxisContributorComposer.forTesting(core1, extColliding)));

        // Duplicate EXTENSION vs EXTENSION
        OptionSourceRegistryContributor ext2 = builder ->
                builder.add(DepartmentEntity.class, descriptor("departments", "/departments"));
        assertThrows(IllegalStateException.class, () ->
                autoConfig.assemble(PraxisContributorComposer.forTesting(), PraxisContributorComposer.forTesting(extColliding, ext2)));

        // Duplicate resourcePath + key across different Java classes
        OptionSourceRegistryContributor differentClassSamePath = builder ->
                builder.add(EmployeeEntity.class, descriptor("departments", "/departments"));
        IllegalStateException pathDup = assertThrows(IllegalStateException.class, () ->
                autoConfig.assemble(PraxisContributorComposer.forTesting(), PraxisContributorComposer.forTesting(core1, differentClassSamePath)));
        assertTrue(pathDup.getMessage().contains("SingleCoreContributor"));
        assertTrue(!pathDup.getMessage().contains("RegistryEntrySource"));

        // Duplicate service-declared vs contributor
        DepartmentService service = new DepartmentService();
        IllegalStateException serviceDup = assertThrows(IllegalStateException.class, () ->
                autoConfig.assemble(PraxisContributorComposer.forTesting(service), PraxisContributorComposer.forTesting(core1)));
        assertTrue(serviceDup.getMessage().contains("DepartmentService"));
        assertTrue(serviceDup.getMessage().contains("SingleCoreContributor"));
        assertTrue(!serviceDup.getMessage().contains("RegistryEntrySource"));
    }

    @Test
    void nullContributionPhaseFailsClosed() {
        OptionSourceRegistryAutoConfiguration autoConfig = new OptionSourceRegistryAutoConfiguration();
        OptionSourceRegistryContributor nullPhase = new OptionSourceRegistryContributor() {
            @Override
            public OptionSourceContributionPhase phase() {
                return null;
            }

            @Override
            public void contribute(OptionSourceRegistry.Builder builder) {
            }
        };
        assertThrows(IllegalStateException.class, () ->
                autoConfig.assemble(PraxisContributorComposer.forTesting(), PraxisContributorComposer.forTesting(nullPhase)));
    }

    @Test
    void autoConfigRunsBeforeOpenApiUiSchemaWithoutConflictAndRespectsHostOverride() {
        contextRunner
                .withBean("coreDepartments", OptionSourceRegistryContributor.class,
                        () -> new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments")))
                .withBean("employeeExtension", OptionSourceRegistryContributor.class,
                        () -> new OptionSourceRegistryContributor() {
                            @Override
                            public void contribute(OptionSourceRegistry.Builder builder) {
                            }

                            @Override
                            public void contribute(OptionSourceRegistry.Builder builder, OptionSourceRegistry coreSnapshot) {
                                if (coreSnapshot.contains(DepartmentEntity.class, "departments")) {
                                    builder.add(EmployeeEntity.class, descriptor("employees", "/employees"));
                                }
                            }
                        })
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    OptionSourceRegistry registry = context.getBean(OptionSourceRegistry.class);
                    assertTrue(registry.contains(DepartmentEntity.class, "departments"));
                    assertTrue(registry.contains(EmployeeEntity.class, "employees"));
                });

        OptionSourceRegistry customRegistry = OptionSourceRegistry.builder()
                .add(OrderEntity.class, descriptor("customOrders", "/orders"))
                .build();
        contextRunner
                .withBean(OptionSourceRegistry.class, () -> customRegistry)
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertSame(customRegistry, context.getBean(OptionSourceRegistry.class));
                });

        contextRunner
                .withBean("coreDup1", OptionSourceRegistryContributor.class,
                        () -> new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments")))
                .withBean("coreDup2", OptionSourceRegistryContributor.class,
                        () -> new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments")))
                .run(context -> assertNotNull(context.getStartupFailure()));
    }

    @Test
    void openApiUiSchemaAutoConfigurationAloneUsesPhasedCoreToExtensionAssemblyAndFailsClosed() {
        ApplicationContextRunner openApiOnlyRunner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OpenApiUiSchemaAutoConfiguration.class));

        openApiOnlyRunner
                .withBean("coreDepartments", OptionSourceRegistryContributor.class,
                        () -> new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments")))
                .withBean("employeeExtension", OptionSourceRegistryContributor.class,
                        () -> new OptionSourceRegistryContributor() {
                            @Override
                            public void contribute(OptionSourceRegistry.Builder builder) {
                                throw new AssertionError("Two-argument contribute must be invoked.");
                            }

                            @Override
                            public void contribute(OptionSourceRegistry.Builder builder, OptionSourceRegistry coreSnapshot) {
                                assertTrue(coreSnapshot.contains(DepartmentEntity.class, "departments"));
                                assertThrows(UnsupportedOperationException.class,
                                        () -> coreSnapshot.descriptorsByResource().clear());
                                builder.add(EmployeeEntity.class, descriptor("employees", "/employees"));
                            }
                        })
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    OptionSourceRegistry registry = context.getBean(OptionSourceRegistry.class);
                    assertTrue(registry.contains(DepartmentEntity.class, "departments"));
                    assertTrue(registry.contains(EmployeeEntity.class, "employees"));
                });

        openApiOnlyRunner
                .withBean("coreDup1", OptionSourceRegistryContributor.class,
                        () -> new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments")))
                .withBean("coreDup2", OptionSourceRegistryContributor.class,
                        () -> new SingleCoreContributor(DepartmentEntity.class, descriptor("departments", "/departments")))
                .run(context -> {
                    Throwable failure = context.getStartupFailure();
                    assertNotNull(failure);
                    assertTrue(failure.getCause() != null
                            && failure.getCause().getMessage().contains("SingleCoreContributor"));
                });
    }

    private static OptionSourceDescriptor descriptor(String key, String path) {
        return new OptionSourceDescriptor(
                key,
                OptionSourceType.LIGHT_LOOKUP,
                path,
                null,
                null,
                "name",
                "id",
                List.of(),
                OptionSourcePolicy.defaults()
        );
    }

    static class OrderedItem implements Ordered {
        private final String name;
        private final int order;

        OrderedItem(String name, int order) {
            this.name = name;
            this.order = order;
        }

        String name() {
            return name;
        }

        @Override
        public int getOrder() {
            return order;
        }
    }

    @Order(1)
    static final class EarlyOrderedItem extends OrderedItem {
        EarlyOrderedItem(String name) {
            super(name, 1);
        }
    }

    @Order(100)
    static final class LateOrderedItem extends OrderedItem {
        LateOrderedItem(String name) {
            super(name, 100);
        }
    }

    record KeyedEntry(String key, String value) {
    }

    static final class KeyedContributor implements Ordered {
        private final List<KeyedEntry> entries;

        KeyedContributor(List<KeyedEntry> entries) {
            this.entries = entries;
        }

        List<KeyedEntry> entries() {
            return entries;
        }

        @Override
        public int getOrder() {
            return entries.isEmpty() ? 0 : entries.getFirst().key().compareTo("m");
        }
    }

    static final class SingleCoreContributor implements OptionSourceRegistryContributor {
        private final Class<?> resourceClass;
        private final OptionSourceDescriptor descriptor;

        SingleCoreContributor(Class<?> resourceClass, OptionSourceDescriptor descriptor) {
            this.resourceClass = resourceClass;
            this.descriptor = descriptor;
        }

        @Override
        public OptionSourceContributionPhase phase() {
            return OptionSourceContributionPhase.CORE;
        }

        @Override
        public void contribute(OptionSourceRegistry.Builder builder) {
            builder.add(resourceClass, descriptor);
        }
    }

    @Order(Ordered.LOWEST_PRECEDENCE)
    static final class LowestOrderCoreContributor implements OptionSourceRegistryContributor {
        private final List<String> order;

        LowestOrderCoreContributor(List<String> order) {
            this.order = order;
        }

        @Override
        public OptionSourceContributionPhase phase() {
            return OptionSourceContributionPhase.CORE;
        }

        @Override
        public void contribute(OptionSourceRegistry.Builder builder) {
            order.add("core");
            builder.add(DepartmentEntity.class, descriptor("departments", "/departments"));
        }
    }

    @Order(Ordered.HIGHEST_PRECEDENCE)
    static final class HighestOrderExtensionContributor implements OptionSourceRegistryContributor {
        private final List<String> order;
        private final AtomicReference<OptionSourceRegistry> observed;

        HighestOrderExtensionContributor(List<String> order, AtomicReference<OptionSourceRegistry> observed) {
            this.order = order;
            this.observed = observed;
        }

        @Override
        public OptionSourceContributionPhase phase() {
            return OptionSourceContributionPhase.EXTENSION;
        }

        @Override
        public void contribute(OptionSourceRegistry.Builder builder) {
            throw new AssertionError("Two-argument contribute(builder, coreSnapshot) must be invoked.");
        }

        @Override
        public void contribute(OptionSourceRegistry.Builder builder, OptionSourceRegistry coreSnapshot) {
            order.add("extension");
            observed.set(coreSnapshot);
            assertTrue(coreSnapshot.contains(DepartmentEntity.class, "departments"));
            builder.add(EmployeeEntity.class, descriptor("employees", "/employees"));
        }
    }

    static final class DepartmentEntity {
        Long id;
        String name;
    }

    static final class EmployeeEntity {
        Long id;
        String name;
    }

    static final class OrderEntity {
        Long id;
        String name;
    }

    record DepartmentDto(Long id, String name) {
    }

    static final class EmptyFilter implements GenericFilterDTO {
    }

    static final class DepartmentService extends AbstractReadOnlyResourceService<
            DepartmentEntity, DepartmentDto, Long, EmptyFilter> {
        private static final OptionSourceRegistry DECLARED = OptionSourceRegistry.builder()
                .add(DepartmentEntity.class, descriptor("departments", "/departments"))
                .build();

        @SuppressWarnings("unchecked")
        DepartmentService() {
            super(mock(BaseCrudRepository.class), DepartmentEntity.class);
        }

        @Override
        protected ResourceMapper<DepartmentEntity, DepartmentDto, ?, ?, Long> getResourceMapper() {
            return new ResourceMapper<>() {
                @Override
                public DepartmentDto toResponse(DepartmentEntity entity) {
                    return new DepartmentDto(entity.id, entity.name);
                }

                @Override
                public DepartmentEntity newEntity(Object dto) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void applyUpdate(DepartmentEntity entity, Object dto) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public Long extractId(DepartmentEntity entity) {
                    return entity.id;
                }
            };
        }

        @Override
        public OptionSourceRegistry getDeclaredOptionSourceRegistry() {
            return DECLARED;
        }
    }
}

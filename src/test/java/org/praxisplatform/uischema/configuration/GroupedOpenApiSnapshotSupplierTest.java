package org.praxisplatform.uischema.configuration;

import org.junit.jupiter.api.Test;
import org.praxisplatform.uischema.util.OpenApiGroupResolver;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.core.annotation.Order;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupedOpenApiSnapshotSupplierTest {

    static class OrderedGroupFactory {
        @Order(1)
        GroupedOpenApi highPriorityGroup() {
            return GroupedOpenApi.builder()
                    .group("high-priority")
                    .pathsToMatch("/api/shared/**")
                    .build();
        }

        @Order(20)
        GroupedOpenApi lowerPriorityGroup() {
            return GroupedOpenApi.builder()
                    .group("lower-priority")
                    .pathsToMatch("/api/shared/**")
                    .build();
        }
    }

    @Test
    void resolvesManualSingletonsAndOrderedBeanDefinitionsInSteadyStateO1WithoutBeanDefinitionStorm() throws Exception {
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("orderedGroupFactory", new OrderedGroupFactory());

        RootBeanDefinition lowerDef = new RootBeanDefinition(GroupedOpenApi.class);
        lowerDef.setFactoryBeanName("orderedGroupFactory");
        lowerDef.setFactoryMethodName("lowerPriorityGroup");
        lowerDef.setResolvedFactoryMethod(OrderedGroupFactory.class.getDeclaredMethod("lowerPriorityGroup"));
        beanFactory.registerBeanDefinition("lowerPriorityGroup", lowerDef);

        RootBeanDefinition highDef = new RootBeanDefinition(GroupedOpenApi.class);
        highDef.setFactoryBeanName("orderedGroupFactory");
        highDef.setFactoryMethodName("highPriorityGroup");
        highDef.setResolvedFactoryMethod(OrderedGroupFactory.class.getDeclaredMethod("highPriorityGroup"));
        beanFactory.registerBeanDefinition("highPriorityGroup", highDef);

        for (int i = 0; i < 200; i++) {
            String groupName = "api-domain-resource-" + i;
            GroupedOpenApi manualSingleton = GroupedOpenApi.builder()
                    .group(groupName)
                    .pathsToMatch("/api/domain/resource-" + i, "/api/domain/resource-" + i + "/**")
                    .build();
            beanFactory.registerSingleton(groupName.replace("-", "_") + "_ApiGroup", manualSingleton);
        }

        var supplier = new OpenApiUiSchemaAutoConfiguration.GroupedOpenApiSnapshotSupplier(
                beanFactory,
                beanFactory.getBeanProvider(GroupedOpenApi.class)
        );

        List<GroupedOpenApi> first = supplier.get();
        List<GroupedOpenApi> second = supplier.get();
        assertSame(first, second, "Steady-state calls must return the cached immutable snapshot");
        assertEquals(202, first.size());
        assertEquals("high-priority", first.get(0).getGroup());
        assertEquals("lower-priority", first.get(1).getGroup());

        OpenApiGroupResolver resolver = new OpenApiGroupResolver(supplier);
        assertEquals("high-priority", resolver.resolveGroup("/api/shared/items"));
        assertEquals("api-domain-resource-199", resolver.resolveGroup("/api/domain/resource-199/filter"));
        assertTrue(resolver.hasRegisteredGroup("api-domain-resource-0"));

        // Registering a new manual singleton dynamically must invalidate the cached snapshot immediately.
        GroupedOpenApi addedLater = GroupedOpenApi.builder()
                .group("api-domain-resource-200")
                .pathsToMatch("/api/domain/resource-200", "/api/domain/resource-200/**")
                .build();
        beanFactory.registerSingleton("api_domain_resource_200_ApiGroup", addedLater);

        assertEquals("api-domain-resource-200", resolver.resolveGroup("/api/domain/resource-200/filter"));
        assertTrue(supplier.groupNames().contains("api-domain-resource-200"));
    }

    @Test
    void delegatesToObjectProviderWhenParentBeanFactoryExists() {
        DefaultListableBeanFactory parent = new DefaultListableBeanFactory();
        parent.registerSingleton("parentGroup", GroupedOpenApi.builder()
                .group("parent-group")
                .pathsToMatch("/api/parent/**")
                .build());

        DefaultListableBeanFactory child = new DefaultListableBeanFactory(parent);
        child.registerSingleton("childGroup", GroupedOpenApi.builder()
                .group("child-group")
                .pathsToMatch("/api/child/**")
                .build());

        var supplier = new OpenApiUiSchemaAutoConfiguration.GroupedOpenApiSnapshotSupplier(
                child,
                child.getBeanProvider(GroupedOpenApi.class)
        );

        List<String> names = supplier.groupNames();
        assertTrue(names.contains("parent-group"), "Parent bean factory groups must remain visible");
        assertTrue(names.contains("child-group"), "Child bean factory groups must remain visible");
    }
}

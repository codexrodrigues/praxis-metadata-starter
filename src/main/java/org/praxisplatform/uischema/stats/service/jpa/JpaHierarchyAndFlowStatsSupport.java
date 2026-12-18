package org.praxisplatform.uischema.stats.service.jpa;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Selection;
import org.praxisplatform.uischema.id.CompositeIdSupport;
import org.praxisplatform.uischema.id.JpaCriteriaPathSupport;
import org.praxisplatform.uischema.stats.StatsBucketOrder;
import org.praxisplatform.uischema.stats.StatsFieldDescriptor;
import org.praxisplatform.uischema.stats.StatsMetric;
import org.praxisplatform.uischema.stats.dto.FlowStatsLink;
import org.praxisplatform.uischema.stats.dto.FlowStatsMode;
import org.praxisplatform.uischema.stats.dto.FlowStatsNode;
import org.praxisplatform.uischema.stats.dto.FlowStatsRequest;
import org.praxisplatform.uischema.stats.dto.FlowStatsResponse;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsMode;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsNode;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsRequest;
import org.praxisplatform.uischema.stats.dto.HierarchyStatsResponse;
import org.praxisplatform.uischema.stats.dto.StatsMetricRequest;
import org.praxisplatform.uischema.stats.service.ResolvedStatsMetric;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport.HierarchyNodeSdcInput;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport.HierarchySdcOutcome;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport.SdcTotals;
import org.praxisplatform.uischema.stats.service.StatsDisclosureControlSupport.SuppressionCandidate1D;
import org.springframework.data.jpa.domain.Specification;

import java.time.temporal.Temporal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Implementacao JPA Criteria para agregacoes single-resource {@code /stats/hierarchy} e
 * {@code /stats/flow} com RLS ({@link Specification}) e Statistical Disclosure Control (SDC).
 */
final class JpaHierarchyAndFlowStatsSupport {

    private JpaHierarchyAndFlowStatsSupport() {
    }

    static boolean isSqlMaxCompatible(Class<?> javaType) {
        if (javaType == null
                || CompositeIdSupport.isCompositeIdType(javaType)
                || !Comparable.class.isAssignableFrom(javaType)) {
            return false;
        }
        return String.class.equals(javaType)
                || Number.class.isAssignableFrom(javaType)
                || Temporal.class.isAssignableFrom(javaType);
    }

    static <E> HierarchyStatsResponse executeHierarchy(
            EntityManager entityManager,
            Class<E> entityClass,
            Specification<E> specification,
            List<StatsFieldDescriptor> dimensionDescriptors,
            StatsFieldDescriptor idDescriptor,
            StatsFieldDescriptor parentDescriptor,
            List<ResolvedStatsMetric> resolvedMetrics,
            HierarchyStatsRequest<?> request,
            int maxDepth,
            int maxNodes,
            int defaultMinBucketCount
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Hierarchy stats request must not be null");
        }
        if (resolvedMetrics == null || resolvedMetrics.isEmpty()) {
            throw new IllegalArgumentException("At least one metric is required for hierarchy stats");
        }
        for (ResolvedStatsMetric metric : resolvedMetrics) {
            StatsMetric op = metric.metric().operation();
            if (op != StatsMetric.COUNT
                    && op != StatsMetric.SUM
                    && op != StatsMetric.AVG
                    && op != StatsMetric.MIN
                    && op != StatsMetric.MAX) {
                throw new IllegalArgumentException("Hierarchy stats only supports additive/rollable metrics (COUNT, SUM, AVG, MIN, MAX): " + op);
            }
        }

        int serverMaxDepth = Math.max(1, maxDepth);
        int effectiveMaxDepth = request.maxDepth() != null && request.maxDepth() > 0
                ? Math.min(serverMaxDepth, request.maxDepth())
                : serverMaxDepth;
        int serverMaxNodes = Math.max(1, maxNodes);
        int effectiveMaxNodes = request.maxNodes() != null && request.maxNodes() > 0
                ? Math.min(serverMaxNodes, request.maxNodes())
                : serverMaxNodes;

        HierarchyStatsMode mode = request.effectiveMode();
        List<StatsFieldDescriptor> allDescriptors = new ArrayList<>();
        if (mode == HierarchyStatsMode.DIMENSIONS) {
            if (dimensionDescriptors == null || dimensionDescriptors.size() < 2) {
                throw new IllegalArgumentException("DIMENSIONS hierarchy mode requires at least 2 dimensions");
            }
            if (dimensionDescriptors.size() > serverMaxDepth) {
                throw new IllegalArgumentException("Hierarchy dimensions exceed maxDepth (" + serverMaxDepth + "): " + dimensionDescriptors.size());
            }
            allDescriptors.addAll(dimensionDescriptors);
        } else {
            if (idDescriptor == null || parentDescriptor == null) {
                throw new IllegalArgumentException("ADJACENCY hierarchy mode requires idField and parentField descriptors");
            }
            allDescriptors.add(idDescriptor);
            allDescriptors.add(parentDescriptor);
        }

        int effectiveMinBucketCount = StatsDisclosureControlSupport.resolveMinBucketCount(
                allDescriptors,
                resolvedMetrics,
                defaultMinBucketCount
        );

        Map<String, MutableHierarchyNode> allNodes = mode == HierarchyStatsMode.DIMENSIONS
                ? buildDimensionalTree(entityManager, entityClass, specification, dimensionDescriptors, resolvedMetrics, request.rootKey())
                : buildAdjacencyTree(entityManager, entityClass, specification, idDescriptor, parentDescriptor, resolvedMetrics, request.rootKey());

        List<StatsMetricRequest> metricRequests = resolvedMetrics.stream().map(ResolvedStatsMetric::metric).toList();
        StatsMetricRequest primaryMetric = metricRequests.get(0);
        if (allNodes.isEmpty()) {
            SdcTotals emptyTotals = StatsDisclosureControlSupport.resolveSdcTotals(0L, 0L, 0, effectiveMinBucketCount);
            return new HierarchyStatsResponse(
                    mode,
                    mode == HierarchyStatsMode.DIMENSIONS ? dimensionDescriptors.stream().map(StatsFieldDescriptor::field).toList() : null,
                    idDescriptor == null ? null : idDescriptor.field(),
                    parentDescriptor == null ? null : parentDescriptor.field(),
                    primaryMetric,
                    metricRequests.size() > 1 ? metricRequests : null,
                    List.of(),
                    effectiveMinBucketCount > 0 ? Boolean.FALSE : null,
                    effectiveMinBucketCount > 0 ? 0 : null,
                    effectiveMinBucketCount > 0 ? effectiveMinBucketCount : null,
                    emptyTotals.populationTotalCount(),
                    emptyTotals.suppressedPoolCount(),
                    Boolean.FALSE
            );
        }

        // Bottom-up roll-up across the complete tree BEFORE SDC or truncation.
        rollUpTree(allNodes, resolvedMetrics);

        // Apply bottom-up sibling complementary SDC on the complete tree.
        List<HierarchyNodeSdcInput<String>> sdcInputs = new ArrayList<>(allNodes.size());
        for (MutableHierarchyNode node : allNodes.values()) {
            sdcInputs.add(new HierarchyNodeSdcInput<>(
                    node.id,
                    node.parentId,
                    node.ownCount,
                    node.rolledUpCount,
                    node.ownPositiveNumericCounts(resolvedMetrics),
                    node.rolledUpPositiveNumericCounts(resolvedMetrics)
            ));
        }
        HierarchySdcOutcome<String> sdcOutcome = StatsDisclosureControlSupport.suppressHierarchyTreeBottomUp(
                sdcInputs,
                effectiveMinBucketCount,
                String::compareTo
        );
        Set<String> suppressedIds = sdcOutcome.suppressedNodeIds();

        // Project visible nodes with deterministic sibling ordering, maxDepth, and maxNodes truncation.
        Map<String, List<MutableHierarchyNode>> visibleChildrenByParent = new LinkedHashMap<>();
        List<MutableHierarchyNode> visibleRoots = new ArrayList<>();
        for (MutableHierarchyNode node : allNodes.values()) {
            if (suppressedIds.contains(node.id) || node.rolledUpCount <= 0L) {
                continue;
            }
            if (node.parentId == null || !allNodes.containsKey(node.parentId) || suppressedIds.contains(node.parentId)) {
                visibleRoots.add(node);
            } else {
                visibleChildrenByParent.computeIfAbsent(node.parentId, ignored -> new ArrayList<>()).add(node);
            }
        }

        StatsBucketOrder effectiveOrder = request.orderBy() == null ? StatsBucketOrder.VALUE_DESC : request.orderBy();
        Comparator<MutableHierarchyNode> siblingComparator = buildHierarchyNodeComparator(primaryMetric, effectiveOrder);
        visibleRoots.sort(siblingComparator);
        for (List<MutableHierarchyNode> children : visibleChildrenByParent.values()) {
            children.sort(siblingComparator);
        }

        List<HierarchyStatsNode> projected = new ArrayList<>();
        boolean truncated = false;
        Deque<MutableHierarchyNode> queue = new ArrayDeque<>(visibleRoots);
        while (!queue.isEmpty()) {
            MutableHierarchyNode current = queue.poll();
            if (current.depth >= effectiveMaxDepth) {
                truncated = true;
                continue;
            }
            if (projected.size() >= effectiveMaxNodes) {
                truncated = true;
                break;
            }
            List<MutableHierarchyNode> visibleChildren = visibleChildrenByParent.getOrDefault(current.id, List.of());
            List<MutableHierarchyNode> depthAllowedChildren = new ArrayList<>();
            for (MutableHierarchyNode child : visibleChildren) {
                if (child.depth < effectiveMaxDepth) {
                    depthAllowedChildren.add(child);
                } else {
                    truncated = true;
                }
            }
            Map<String, Number> values = current.rolledUpValues(resolvedMetrics);
            Number primaryValue = values.get(primaryMetric.effectiveAlias());
            projected.add(new HierarchyStatsNode(
                    current.id,
                    current.parentId,
                    current.key,
                    current.label,
                    current.depth,
                    current.path,
                    primaryValue,
                    current.rolledUpCount,
                    metricRequests.size() > 1 ? values : null,
                    !depthAllowedChildren.isEmpty(),
                    depthAllowedChildren.size(),
                    current.dimensionField,
                    null
            ));
            for (MutableHierarchyNode child : depthAllowedChildren) {
                queue.add(child);
            }
        }

        int suppressedNodeCount = suppressedIds.size();
        Integer exposedSuppressedCount = (effectiveMinBucketCount > 0 && !sdcOutcome.hideSuppressedCount())
                ? suppressedNodeCount
                : null;
        return new HierarchyStatsResponse(
                mode,
                mode == HierarchyStatsMode.DIMENSIONS ? dimensionDescriptors.stream().map(StatsFieldDescriptor::field).toList() : null,
                idDescriptor == null ? null : idDescriptor.field(),
                parentDescriptor == null ? null : parentDescriptor.field(),
                primaryMetric,
                metricRequests.size() > 1 ? metricRequests : null,
                projected,
                effectiveMinBucketCount > 0 ? (suppressedNodeCount > 0) : null,
                exposedSuppressedCount,
                effectiveMinBucketCount > 0 ? effectiveMinBucketCount : null,
                sdcOutcome.totals().populationTotalCount(),
                sdcOutcome.totals().suppressedPoolCount(),
                truncated
        );
    }

    static <E> FlowStatsResponse executeFlow(
            EntityManager entityManager,
            Class<E> entityClass,
            Specification<E> specification,
            StatsFieldDescriptor sourceDescriptor,
            StatsFieldDescriptor targetDescriptor,
            List<StatsFieldDescriptor> stageDescriptors,
            List<ResolvedStatsMetric> resolvedMetrics,
            FlowStatsRequest<?> request,
            int maxStages,
            int maxLinks,
            int defaultMinBucketCount
    ) {
        if (request == null) {
            throw new IllegalArgumentException("Flow stats request must not be null");
        }
        if (resolvedMetrics == null || resolvedMetrics.isEmpty()) {
            throw new IllegalArgumentException("At least one metric is required for flow stats");
        }
        for (ResolvedStatsMetric metric : resolvedMetrics) {
            StatsMetric op = metric.metric().operation();
            if (op.isPercentile() || op == StatsMetric.AVG_PER_CYCLE_OCCURRENCE) {
                throw new IllegalArgumentException("Flow stats does not support metric operation: " + op);
            }
        }

        int serverMaxStages = Math.max(2, maxStages);
        int serverMaxLinks = Math.max(1, maxLinks);
        int effectiveMaxLinks = request.limit() != null && request.limit() > 0
                ? Math.min(serverMaxLinks, request.limit())
                : serverMaxLinks;

        FlowStatsMode mode = request.effectiveMode();
        List<StatsFieldDescriptor> allDescriptors = new ArrayList<>();
        if (mode == FlowStatsMode.PAIR) {
            if (sourceDescriptor == null || targetDescriptor == null) {
                throw new IllegalArgumentException("PAIR flow mode requires sourceField and targetField descriptors");
            }
            allDescriptors.add(sourceDescriptor);
            allDescriptors.add(targetDescriptor);
        } else {
            if (stageDescriptors == null || stageDescriptors.size() < 2) {
                throw new IllegalArgumentException("STAGES flow mode requires at least 2 stages");
            }
            if (stageDescriptors.size() > serverMaxStages) {
                throw new IllegalArgumentException("Flow stages exceed maxStages (" + serverMaxStages + "): " + stageDescriptors.size());
            }
            allDescriptors.addAll(stageDescriptors);
        }

        int effectiveMinBucketCount = StatsDisclosureControlSupport.resolveMinBucketCount(
                allDescriptors,
                resolvedMetrics,
                defaultMinBucketCount
        );
        List<StatsMetricRequest> metricRequests = resolvedMetrics.stream().map(ResolvedStatsMetric::metric).toList();
        StatsMetricRequest primaryMetric = metricRequests.get(0);

        boolean singleStagePair = mode == FlowStatsMode.PAIR || stageDescriptors.size() == 2;
        List<List<MutableFlowEdge>> stageEdgesList = new ArrayList<>();
        if (mode == FlowStatsMode.PAIR) {
            List<MutableFlowEdge> rawEdges = queryFlowEdgePair(
                    entityManager,
                    entityClass,
                    specification,
                    sourceDescriptor,
                    targetDescriptor,
                    null,
                    resolvedMetrics,
                    request.effectiveExcludeSelfLoops(),
                    effectiveMinBucketCount
            );
            stageEdgesList.add(rawEdges);
        } else {
            for (int stageIdx = 0; stageIdx < stageDescriptors.size() - 1; stageIdx++) {
                StatsFieldDescriptor fromDesc = stageDescriptors.get(stageIdx);
                StatsFieldDescriptor toDesc = stageDescriptors.get(stageIdx + 1);
                List<MutableFlowEdge> stageEdges = queryFlowEdgePair(
                        entityManager,
                        entityClass,
                        specification,
                        fromDesc,
                        toDesc,
                        stageIdx,
                        resolvedMetrics,
                        false,
                        effectiveMinBucketCount
                );
                stageEdgesList.add(stageEdges);
            }
        }

        // Apply 2D marginal anti-differentiation SDC per stage pair, then enforce fixed-point
        // cross-stage flow-conservation SDC across intermediate nodes (closing P0-1).
        Set<String> suppressedKeys = new LinkedHashSet<>();
        for (List<MutableFlowEdge> stageEdges : stageEdgesList) {
            suppressedKeys.addAll(applyFlowEdgeSdc(stageEdges, effectiveMinBucketCount));
        }
        if (effectiveMinBucketCount > 0 && stageEdgesList.size() >= 2) {
            enforceMultiStageFlowConservationSdc(stageEdgesList, suppressedKeys, effectiveMinBucketCount);
        }

        List<MutableFlowEdge> visibleEdges = new ArrayList<>();
        long populationTotalRows = 0L;
        int totalSuppressedEdges = 0;
        boolean allStageTotalsSafe = true;
        SdcTotals firstStageTotals = new SdcTotals(0L, null);
        for (int p = 0; p < stageEdgesList.size(); p++) {
            List<MutableFlowEdge> stageEdges = stageEdgesList.get(p);
            long stageTotalRows = 0L;
            long stageSuppressedSum = 0L;
            int stageSuppressedCount = 0;
            for (MutableFlowEdge edge : stageEdges) {
                stageTotalRows += edge.count;
                if (suppressedKeys.contains(edge.edgeKey())) {
                    stageSuppressedCount++;
                    stageSuppressedSum += edge.count;
                } else {
                    visibleEdges.add(edge);
                }
            }
            if (p == 0) {
                populationTotalRows = stageTotalRows;
            }
            totalSuppressedEdges += stageSuppressedCount;
            SdcTotals pairTotals = StatsDisclosureControlSupport.resolveSdcTotals(
                    stageTotalRows,
                    stageSuppressedSum,
                    stageSuppressedCount,
                    effectiveMinBucketCount
            );
            if (p == 0) {
                firstStageTotals = pairTotals;
            }
            if (effectiveMinBucketCount > 0 && stageSuppressedCount > 0 && pairTotals.populationTotalCount() == null) {
                allStageTotalsSafe = false;
            }
        }

        boolean acyclic = mode == FlowStatsMode.STAGES || isDirectedGraphAcyclic(visibleEdges);
        if (!acyclic && !request.effectiveAllowCycles()) {
            throw new IllegalArgumentException("Flow graph contains a cycle and allowCycles is false");
        }

        StatsBucketOrder effectiveOrder = request.orderBy() == null ? StatsBucketOrder.VALUE_DESC : request.orderBy();
        visibleEdges.sort(buildFlowEdgeComparator(primaryMetric, effectiveOrder));

        boolean truncated = visibleEdges.size() > effectiveMaxLinks;
        List<MutableFlowEdge> retainedEdges = truncated
                ? visibleEdges.subList(0, effectiveMaxLinks)
                : visibleEdges;

        Map<String, MutableFlowNode> nodeMap = new LinkedHashMap<>();
        List<FlowStatsLink> projectedLinks = new ArrayList<>(retainedEdges.size());
        for (MutableFlowEdge edge : retainedEdges) {
            Number primaryVal = edge.values.get(primaryMetric.effectiveAlias());
            double numericVal = primaryVal == null ? 0d : primaryVal.doubleValue();

            MutableFlowNode srcNode = nodeMap.computeIfAbsent(
                    edge.sourceId,
                    ignored -> new MutableFlowNode(
                            edge.sourceId,
                            edge.sourceKey,
                            edge.sourceLabel,
                            edge.stageIndex,
                            edge.sourceStageField
                    )
            );
            srcNode.totalOut += numericVal;

            MutableFlowNode tgtNode = nodeMap.computeIfAbsent(
                    edge.targetId,
                    ignored -> new MutableFlowNode(
                            edge.targetId,
                            edge.targetKey,
                            edge.targetLabel,
                            edge.stageIndex == null ? null : edge.stageIndex + 1,
                            edge.targetStageField
                    )
            );
            tgtNode.totalIn += numericVal;

            projectedLinks.add(new FlowStatsLink(
                    edge.sourceId,
                    edge.targetId,
                    edge.sourceKey,
                    edge.targetKey,
                    edge.sourceLabel,
                    edge.targetLabel,
                    edge.stageIndex,
                    primaryVal,
                    edge.count,
                    metricRequests.size() > 1 ? edge.values : null,
                    null
            ));
        }

        List<FlowStatsNode> projectedNodes = new ArrayList<>(nodeMap.size());
        for (MutableFlowNode node : nodeMap.values()) {
            projectedNodes.add(new FlowStatsNode(
                    node.id,
                    node.key,
                    node.label,
                    node.stageIndex,
                    node.stageField,
                    node.totalIn,
                    node.totalOut,
                    null
            ));
        }

        SdcTotals totals;
        if (singleStagePair) {
            totals = firstStageTotals;
        } else if (effectiveMinBucketCount <= 0) {
            totals = new SdcTotals(populationTotalRows, null);
        } else if (totalSuppressedEdges == 0) {
            totals = StatsDisclosureControlSupport.resolveSdcTotals(populationTotalRows, 0L, 0, effectiveMinBucketCount);
        } else {
            // Multi-stage flow has overlapping populations across stage pairs; expose populationTotalCount
            // ONLY when every stage pair satisfies resolveSdcTotals' pigeonhole guard, and hide pool count.
            totals = new SdcTotals(allStageTotalsSafe ? firstStageTotals.populationTotalCount() : null, null);
        }
        Integer exposedSuppressedCount = (effectiveMinBucketCount > 0 && (totalSuppressedEdges == 0 || allStageTotalsSafe))
                ? totalSuppressedEdges
                : null;

        return new FlowStatsResponse(
                mode,
                sourceDescriptor == null ? null : sourceDescriptor.field(),
                targetDescriptor == null ? null : targetDescriptor.field(),
                mode == FlowStatsMode.STAGES ? stageDescriptors.stream().map(StatsFieldDescriptor::field).toList() : null,
                primaryMetric,
                metricRequests.size() > 1 ? metricRequests : null,
                projectedNodes,
                projectedLinks,
                acyclic,
                effectiveMinBucketCount > 0 ? (totalSuppressedEdges > 0) : null,
                exposedSuppressedCount,
                effectiveMinBucketCount > 0 ? effectiveMinBucketCount : null,
                totals.populationTotalCount(),
                totals.suppressedPoolCount(),
                truncated
        );
    }

    private static <E> Map<String, MutableHierarchyNode> buildDimensionalTree(
            EntityManager entityManager,
            Class<E> entityClass,
            Specification<E> specification,
            List<StatsFieldDescriptor> dimensions,
            List<ResolvedStatsMetric> resolvedMetrics,
            String rootKey
    ) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<E> root = query.from(entityClass);

        Predicate predicate = specification == null ? null : specification.toPredicate(root, query, cb);
        if (predicate != null) {
            query.where(predicate);
        }

        int depthCount = dimensions.size();
        List<Selection<?>> selections = new ArrayList<>();
        List<Expression<?>> groupByExpressions = new ArrayList<>();
        int[] keySlotIndices = new int[depthCount];
        int[] labelSlotIndices = new int[depthCount];
        boolean[] hasDistinctLabel = new boolean[depthCount];

        for (int d = 0; d < depthCount; d++) {
            StatsFieldDescriptor dim = dimensions.get(d);
            Path<?> keyPath = JpaCriteriaPathSupport.resolvePath(root, dim.keyPropertyPath(), true);
            if (CompositeIdSupport.isCompositeIdType(keyPath.getJavaType())) {
                throw new IllegalArgumentException("Composite ID fields are not supported as hierarchy dimensions: " + dim.field());
            }
            keySlotIndices[d] = selections.size();
            selections.add(keyPath);
            groupByExpressions.add(keyPath);

            if (!Objects.equals(dim.keyPropertyPath(), dim.labelPropertyPath())) {
                hasDistinctLabel[d] = true;
                Path<?> labelPath = JpaCriteriaPathSupport.resolvePath(root, dim.labelPropertyPath(), true);
                labelSlotIndices[d] = selections.size();
                if (isSqlMaxCompatible(labelPath.getJavaType())) {
                    selections.add(sqlMaxExpression(cb, labelPath));
                } else {
                    selections.add(labelPath);
                    groupByExpressions.add(labelPath);
                }
            } else {
                labelSlotIndices[d] = -1;
            }
        }

        int countSlotIndex = selections.size();
        selections.add(cb.count(root));
        MetricTupleSlots[] metricSlots = addRollableMetricSelections(cb, root, resolvedMetrics, selections);

        query.multiselect(selections);
        query.groupBy(groupByExpressions);
        List<Tuple> tuples = entityManager.createQuery(query).getResultList();

        String normalizedRootKey = rootKey == null || rootKey.isBlank() ? null : rootKey.trim();
        Map<String, MutableHierarchyNode> nodes = new LinkedHashMap<>();

        for (Tuple tuple : tuples) {
            long leafRowCount = ((Number) tuple.get(countSlotIndex)).longValue();
            if (leafRowCount <= 0L) {
                continue;
            }
            Object[] keys = new Object[depthCount];
            String[] labels = new String[depthCount];
            for (int d = 0; d < depthCount; d++) {
                Object rawKey = normalizeKey(tuple.get(keySlotIndices[d]));
                Object rawLabel = hasDistinctLabel[d] ? normalizeKey(tuple.get(labelSlotIndices[d])) : rawKey;
                keys[d] = rawKey;
                labels[d] = stringifyLabel(rawLabel, rawKey);
            }
            if (normalizedRootKey != null && !Objects.equals(stringifyKey(keys[0]), normalizedRootKey)) {
                continue;
            }

            String parentId = null;
            List<String> currentPath = new ArrayList<>(depthCount);
            StringBuilder idBuilder = new StringBuilder();
            for (int d = 0; d < depthCount; d++) {
                String keyText = stringifyKey(keys[d]);
                if (d > 0) {
                    idBuilder.append('\u001f');
                }
                idBuilder.append(dimensions.get(d).field()).append('=').append(keyText);
                String nodeId = idBuilder.toString();
                currentPath.add(labels[d]);

                final String capturedParent = parentId;
                final Object capturedKey = keys[d];
                final String capturedLabel = labels[d];
                final int capturedDepth = d;
                final List<String> capturedPath = List.copyOf(currentPath);
                final String capturedField = dimensions.get(d).field();

                MutableHierarchyNode node = nodes.computeIfAbsent(
                        nodeId,
                        ignored -> new MutableHierarchyNode(
                                nodeId,
                                capturedParent,
                                capturedKey,
                                capturedLabel,
                                capturedDepth,
                                capturedPath,
                                capturedField,
                                resolvedMetrics.size()
                        )
                );
                if (d == depthCount - 1) {
                    node.accumulateOwn(leafRowCount, tuple, resolvedMetrics, metricSlots);
                }
                parentId = nodeId;
            }
        }
        return nodes;
    }

    private static <E> Map<String, MutableHierarchyNode> buildAdjacencyTree(
            EntityManager entityManager,
            Class<E> entityClass,
            Specification<E> specification,
            StatsFieldDescriptor idDescriptor,
            StatsFieldDescriptor parentDescriptor,
            List<ResolvedStatsMetric> resolvedMetrics,
            String rootKey
    ) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<E> root = query.from(entityClass);

        Predicate predicate = specification == null ? null : specification.toPredicate(root, query, cb);
        if (predicate != null) {
            query.where(predicate);
        }

        Path<?> idPath = JpaCriteriaPathSupport.resolvePath(root, idDescriptor.keyPropertyPath(), true);
        Path<?> parentPath = JpaCriteriaPathSupport.resolvePath(root, parentDescriptor.keyPropertyPath(), true);
        if (CompositeIdSupport.isCompositeIdType(idPath.getJavaType())
                || CompositeIdSupport.isCompositeIdType(parentPath.getJavaType())) {
            throw new IllegalArgumentException("Composite ID fields are not supported in ADJACENCY hierarchy mode");
        }

        List<Selection<?>> selections = new ArrayList<>();
        List<Expression<?>> groupByExpressions = new ArrayList<>();

        int idSlot = selections.size();
        selections.add(idPath);
        groupByExpressions.add(idPath);

        int parentSlot = selections.size();
        selections.add(parentPath);
        groupByExpressions.add(parentPath);

        boolean hasDistinctLabel = !Objects.equals(idDescriptor.keyPropertyPath(), idDescriptor.labelPropertyPath());
        int labelSlot = -1;
        if (hasDistinctLabel) {
            Path<?> labelPath = JpaCriteriaPathSupport.resolvePath(root, idDescriptor.labelPropertyPath(), true);
            labelSlot = selections.size();
            if (isSqlMaxCompatible(labelPath.getJavaType())) {
                selections.add(sqlMaxExpression(cb, labelPath));
            } else {
                selections.add(labelPath);
                groupByExpressions.add(labelPath);
            }
        }

        int countSlot = selections.size();
        selections.add(cb.count(root));
        MetricTupleSlots[] metricSlots = addRollableMetricSelections(cb, root, resolvedMetrics, selections);

        query.multiselect(selections);
        query.groupBy(groupByExpressions);
        List<Tuple> tuples = entityManager.createQuery(query).getResultList();

        Map<String, MutableHierarchyNode> rawNodes = new LinkedHashMap<>();
        for (Tuple tuple : tuples) {
            long rowCount = ((Number) tuple.get(countSlot)).longValue();
            if (rowCount <= 0L) {
                continue;
            }
            Object rawId = normalizeKey(tuple.get(idSlot));
            if (rawId == null) {
                continue;
            }
            String nodeId = stringifyKey(rawId);
            Object rawParent = normalizeKey(tuple.get(parentSlot));
            String parentId = rawParent == null ? null : stringifyKey(rawParent);
            if (Objects.equals(nodeId, parentId)) {
                parentId = null;
            }
            Object rawLabel = hasDistinctLabel ? normalizeKey(tuple.get(labelSlot)) : rawId;
            String label = stringifyLabel(rawLabel, rawId);

            final String capturedParent = parentId;
            MutableHierarchyNode node = rawNodes.computeIfAbsent(
                    nodeId,
                    ignored -> new MutableHierarchyNode(
                            nodeId,
                            capturedParent,
                            rawId,
                            label,
                            0,
                            List.of(label),
                            idDescriptor.field(),
                            resolvedMetrics.size()
                    )
            );
            node.accumulateOwn(rowCount, tuple, resolvedMetrics, metricSlots);
        }

        if (rawNodes.isEmpty()) {
            return Map.of();
        }

        // Break orphan parent references and cycles deterministically before computing depths/paths.
        for (MutableHierarchyNode node : rawNodes.values()) {
            if (node.parentId != null && !rawNodes.containsKey(node.parentId)) {
                node.parentId = null;
            }
        }
        breakAdjacencyCycles(rawNodes);

        Map<String, List<String>> childrenByParent = new LinkedHashMap<>();
        List<String> rootIds = new ArrayList<>();
        for (MutableHierarchyNode node : rawNodes.values()) {
            if (node.parentId == null) {
                rootIds.add(node.id);
            } else {
                childrenByParent.computeIfAbsent(node.parentId, ignored -> new ArrayList<>()).add(node.id);
            }
        }

        String normalizedRootKey = rootKey == null || rootKey.isBlank() ? null : rootKey.trim();
        if (normalizedRootKey != null) {
            MutableHierarchyNode requestedRoot = rawNodes.get(normalizedRootKey);
            if (requestedRoot == null) {
                return Map.of();
            }
            Map<String, MutableHierarchyNode> subtree = new LinkedHashMap<>();
            Deque<String> queue = new ArrayDeque<>();
            requestedRoot.parentId = null;
            queue.add(requestedRoot.id);
            while (!queue.isEmpty()) {
                String currentId = queue.poll();
                MutableHierarchyNode current = rawNodes.get(currentId);
                if (current == null || subtree.containsKey(currentId)) {
                    continue;
                }
                subtree.put(currentId, current);
                for (String childId : childrenByParent.getOrDefault(currentId, List.of())) {
                    queue.add(childId);
                }
            }
            assignDepthsAndPaths(subtree, List.of(requestedRoot.id), childrenByParent);
            return subtree;
        }

        assignDepthsAndPaths(rawNodes, rootIds, childrenByParent);
        return rawNodes;
    }

    private static void breakAdjacencyCycles(Map<String, MutableHierarchyNode> nodes) {
        Map<String, Integer> visitState = new HashMap<>(); // 1 = visiting, 2 = done
        for (String startId : nodes.keySet()) {
            if (visitState.getOrDefault(startId, 0) == 2) {
                continue;
            }
            List<String> chain = new ArrayList<>();
            String current = startId;
            while (current != null && nodes.containsKey(current)) {
                int state = visitState.getOrDefault(current, 0);
                if (state == 2) {
                    break;
                }
                if (state == 1) {
                    // Cycle detected: break the parent pointer of the node closing the cycle.
                    MutableHierarchyNode cycleNode = nodes.get(current);
                    if (cycleNode != null) {
                        cycleNode.parentId = null;
                    }
                    break;
                }
                visitState.put(current, 1);
                chain.add(current);
                MutableHierarchyNode node = nodes.get(current);
                current = node == null ? null : node.parentId;
            }
            for (String visited : chain) {
                visitState.put(visited, 2);
            }
        }
    }

    private static void assignDepthsAndPaths(
            Map<String, MutableHierarchyNode> nodes,
            List<String> rootIds,
            Map<String, List<String>> childrenByParent
    ) {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        for (String rootId : rootIds) {
            MutableHierarchyNode rootNode = nodes.get(rootId);
            if (rootNode != null && visited.add(rootId)) {
                rootNode.depth = 0;
                rootNode.path = List.of(rootNode.label);
                queue.add(rootId);
            }
        }
        while (!queue.isEmpty()) {
            String currentId = queue.poll();
            MutableHierarchyNode parent = nodes.get(currentId);
            if (parent == null) {
                continue;
            }
            for (String childId : childrenByParent.getOrDefault(currentId, List.of())) {
                MutableHierarchyNode child = nodes.get(childId);
                if (child != null && visited.add(childId)) {
                    child.depth = parent.depth + 1;
                    List<String> childPath = new ArrayList<>(parent.path.size() + 1);
                    childPath.addAll(parent.path);
                    childPath.add(child.label);
                    child.path = List.copyOf(childPath);
                    queue.add(childId);
                }
            }
        }
    }

    private static void rollUpTree(
            Map<String, MutableHierarchyNode> nodes,
            List<ResolvedStatsMetric> resolvedMetrics
    ) {
        Map<String, List<String>> childrenByParent = new LinkedHashMap<>();
        List<String> roots = new ArrayList<>();
        for (MutableHierarchyNode node : nodes.values()) {
            if (node.parentId == null || !nodes.containsKey(node.parentId)) {
                roots.add(node.id);
            } else {
                childrenByParent.computeIfAbsent(node.parentId, ignored -> new ArrayList<>()).add(node.id);
            }
        }
        // Iterative post-order traversal for bottom-up aggregation.
        List<String> postOrder = new ArrayList<>(nodes.size());
        Map<String, Integer> state = new HashMap<>();
        for (String rootId : roots) {
            if (state.containsKey(rootId)) {
                continue;
            }
            List<String> stack = new ArrayList<>();
            stack.add(rootId);
            while (!stack.isEmpty()) {
                String current = stack.get(stack.size() - 1);
                Integer st = state.get(current);
                if (st == null) {
                    state.put(current, 1);
                    List<String> children = childrenByParent.getOrDefault(current, List.of());
                    for (int i = children.size() - 1; i >= 0; i--) {
                        String childId = children.get(i);
                        if (!state.containsKey(childId)) {
                            stack.add(childId);
                        }
                    }
                } else {
                    stack.remove(stack.size() - 1);
                    if (st == 1) {
                        state.put(current, 2);
                        postOrder.add(current);
                    }
                }
            }
        }
        for (String nodeId : postOrder) {
            MutableHierarchyNode node = nodes.get(nodeId);
            if (node == null) {
                continue;
            }
            node.initRollUpFromOwn();
            for (String childId : childrenByParent.getOrDefault(nodeId, List.of())) {
                MutableHierarchyNode child = nodes.get(childId);
                if (child != null) {
                    node.mergeChildRollUp(child, resolvedMetrics);
                }
            }
        }
    }

    private static <E> List<MutableFlowEdge> queryFlowEdgePair(
            EntityManager entityManager,
            Class<E> entityClass,
            Specification<E> specification,
            StatsFieldDescriptor sourceDescriptor,
            StatsFieldDescriptor targetDescriptor,
            Integer stageIndex,
            List<ResolvedStatsMetric> resolvedMetrics,
            boolean excludeSelfLoops,
            int effectiveMinBucketCount
    ) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<E> root = query.from(entityClass);

        Predicate predicate = specification == null ? null : specification.toPredicate(root, query, cb);
        if (predicate != null) {
            query.where(predicate);
        }

        Path<?> srcKeyPath = JpaCriteriaPathSupport.resolvePath(root, sourceDescriptor.keyPropertyPath(), true);
        Path<?> tgtKeyPath = JpaCriteriaPathSupport.resolvePath(root, targetDescriptor.keyPropertyPath(), true);
        if (CompositeIdSupport.isCompositeIdType(srcKeyPath.getJavaType())
                || CompositeIdSupport.isCompositeIdType(tgtKeyPath.getJavaType())) {
            throw new IllegalArgumentException("Composite ID fields are not supported in flow stats");
        }

        List<Selection<?>> selections = new ArrayList<>();
        List<Expression<?>> groupByExpressions = new ArrayList<>();

        int srcKeySlot = selections.size();
        selections.add(srcKeyPath);
        groupByExpressions.add(srcKeyPath);

        int tgtKeySlot = selections.size();
        selections.add(tgtKeyPath);
        groupByExpressions.add(tgtKeyPath);

        boolean srcDistinctLabel = !Objects.equals(sourceDescriptor.keyPropertyPath(), sourceDescriptor.labelPropertyPath());
        int srcLabelSlot = -1;
        if (srcDistinctLabel) {
            Path<?> srcLabelPath = JpaCriteriaPathSupport.resolvePath(root, sourceDescriptor.labelPropertyPath(), true);
            srcLabelSlot = selections.size();
            if (isSqlMaxCompatible(srcLabelPath.getJavaType())) {
                selections.add(sqlMaxExpression(cb, srcLabelPath));
            } else {
                selections.add(srcLabelPath);
                groupByExpressions.add(srcLabelPath);
            }
        }

        boolean tgtDistinctLabel = !Objects.equals(targetDescriptor.keyPropertyPath(), targetDescriptor.labelPropertyPath());
        int tgtLabelSlot = -1;
        if (tgtDistinctLabel) {
            Path<?> tgtLabelPath = JpaCriteriaPathSupport.resolvePath(root, targetDescriptor.labelPropertyPath(), true);
            tgtLabelSlot = selections.size();
            if (isSqlMaxCompatible(tgtLabelPath.getJavaType())) {
                selections.add(sqlMaxExpression(cb, tgtLabelPath));
            } else {
                selections.add(tgtLabelPath);
                groupByExpressions.add(tgtLabelPath);
            }
        }

        int countSlot = selections.size();
        selections.add(cb.count(root));

        int[] metricSlots = new int[resolvedMetrics.size()];
        int[] numericCountSlots = new int[resolvedMetrics.size()];
        for (int m = 0; m < resolvedMetrics.size(); m++) {
            ResolvedStatsMetric metric = resolvedMetrics.get(m);
            StatsMetric op = metric.metric().operation();
            metricSlots[m] = selections.size();
            if (op == StatsMetric.COUNT) {
                selections.add(cb.count(root));
                numericCountSlots[m] = -1;
            } else if (op == StatsMetric.DISTINCT_COUNT) {
                Path<?> fieldPath = JpaCriteriaPathSupport.resolvePath(root, Objects.requireNonNull(metric.descriptor()).keyPropertyPath(), true);
                selections.add(cb.countDistinct(fieldPath));
                numericCountSlots[m] = -1;
            } else {
                Path<Number> numPath = resolveNumericPath(root, Objects.requireNonNull(metric.descriptor()).keyPropertyPath());
                Expression<? extends Number> expr = switch (op) {
                    case SUM, AVG -> cb.sum(numPath);
                    case MIN -> cb.min(numPath);
                    case MAX -> cb.max(numPath);
                    default -> throw new IllegalArgumentException("Unsupported flow metric: " + op);
                };
                selections.add(expr);
                numericCountSlots[m] = selections.size();
                selections.add(cb.count(numPath));
            }
        }

        query.multiselect(selections);
        query.groupBy(groupByExpressions);
        List<Tuple> tuples = entityManager.createQuery(query).getResultList();

        Map<String, MutableFlowEdge> edgesByKey = new LinkedHashMap<>();
        for (Tuple tuple : tuples) {
            long rowCount = ((Number) tuple.get(countSlot)).longValue();
            if (rowCount <= 0L) {
                continue;
            }
            Object rawSrcKey = normalizeKey(tuple.get(srcKeySlot));
            Object rawTgtKey = normalizeKey(tuple.get(tgtKeySlot));
            String srcKeyStr = stringifyKey(rawSrcKey);
            String tgtKeyStr = stringifyKey(rawTgtKey);
            if (excludeSelfLoops && Objects.equals(srcKeyStr, tgtKeyStr)) {
                continue;
            }

            Object rawSrcLabel = srcDistinctLabel ? normalizeKey(tuple.get(srcLabelSlot)) : rawSrcKey;
            Object rawTgtLabel = tgtDistinctLabel ? normalizeKey(tuple.get(tgtLabelSlot)) : rawTgtKey;
            String srcLabel = stringifyLabel(rawSrcLabel, rawSrcKey);
            String tgtLabel = stringifyLabel(rawTgtLabel, rawTgtKey);

            String sourceId = stageIndex == null ? srcKeyStr : stageIndex + ":" + srcKeyStr;
            String targetId = stageIndex == null ? tgtKeyStr : (stageIndex + 1) + ":" + tgtKeyStr;
            String edgeKey = sourceId + "\u001f" + targetId;

            MutableFlowEdge edge = edgesByKey.computeIfAbsent(
                    edgeKey,
                    ignored -> new MutableFlowEdge(
                            sourceId,
                            targetId,
                            rawSrcKey,
                            rawTgtKey,
                            srcLabel,
                            tgtLabel,
                            stageIndex,
                            sourceDescriptor.field(),
                            targetDescriptor.field(),
                            resolvedMetrics.size()
                    )
            );
            edge.accumulate(rowCount, tuple, resolvedMetrics, metricSlots, numericCountSlots);
        }
        List<MutableFlowEdge> result = new ArrayList<>(edgesByKey.size());
        for (MutableFlowEdge edge : edgesByKey.values()) {
            edge.finalizeMetrics(resolvedMetrics, effectiveMinBucketCount > 0);
            result.add(edge);
        }
        return result;
    }

    private static Set<String> applyFlowEdgeSdc(List<MutableFlowEdge> edges, int effectiveMinBucketCount) {
        if (effectiveMinBucketCount <= 0 || edges.isEmpty()) {
            return Set.of();
        }
        List<StatsDisclosureControlSupport.MultiDimCellSdcInput<String>> cells = new ArrayList<>(edges.size());
        for (MutableFlowEdge edge : edges) {
            if (edge.count > 0L) {
                cells.add(new StatsDisclosureControlSupport.MultiDimCellSdcInput<>(
                        edge.edgeKey(),
                        List.of(edge.sourceId, edge.targetId),
                        edge.count,
                        edge.positiveNumericCounts
                ));
            }
        }
        return StatsDisclosureControlSupport.suppressCellsAntiDifferentiation(
                cells,
                2,
                effectiveMinBucketCount,
                String::compareTo
        );
    }

    private static void enforceMultiStageFlowConservationSdc(
            List<List<MutableFlowEdge>> stageEdgesList,
            Set<String> suppressedKeys,
            int k
    ) {
        if (k <= 0 || stageEdgesList.size() < 2) {
            return;
        }
        boolean changed;
        do {
            changed = false;
            for (int stageIdx = 0; stageIdx < stageEdgesList.size() - 1; stageIdx++) {
                List<MutableFlowEdge> incomingStage = stageEdgesList.get(stageIdx);
                List<MutableFlowEdge> outgoingStage = stageEdgesList.get(stageIdx + 1);
                Map<String, List<MutableFlowEdge>> inByNode = new LinkedHashMap<>();
                Map<String, List<MutableFlowEdge>> outByNode = new LinkedHashMap<>();
                Set<String> intermediateNodes = new LinkedHashSet<>();
                for (MutableFlowEdge edge : incomingStage) {
                    if (edge.count > 0L) {
                        inByNode.computeIfAbsent(edge.targetId, ignored -> new ArrayList<>()).add(edge);
                        intermediateNodes.add(edge.targetId);
                    }
                }
                for (MutableFlowEdge edge : outgoingStage) {
                    if (edge.count > 0L) {
                        outByNode.computeIfAbsent(edge.sourceId, ignored -> new ArrayList<>()).add(edge);
                        intermediateNodes.add(edge.sourceId);
                    }
                }
                for (String nodeId : intermediateNodes) {
                    List<MutableFlowEdge> inEdges = inByNode.getOrDefault(nodeId, List.of());
                    List<MutableFlowEdge> outEdges = outByNode.getOrDefault(nodeId, List.of());

                    if (hasAnySuppressed(outEdges, suppressedKeys)) {
                        EdgeGroupProtectionResult outResult = protectEdgeGroup(outEdges, suppressedKeys, k);
                        if (outResult.addedAny()) {
                            changed = true;
                        }
                        if (!outResult.safe()) {
                            for (MutableFlowEdge inEdge : inEdges) {
                                if (suppressedKeys.add(inEdge.edgeKey())) {
                                    changed = true;
                                }
                            }
                        }
                    }
                    if (hasAnySuppressed(inEdges, suppressedKeys)) {
                        EdgeGroupProtectionResult inResult = protectEdgeGroup(inEdges, suppressedKeys, k);
                        if (inResult.addedAny()) {
                            changed = true;
                        }
                        if (!inResult.safe()) {
                            for (MutableFlowEdge outEdge : outEdges) {
                                if (suppressedKeys.add(outEdge.edgeKey())) {
                                    changed = true;
                                }
                            }
                        }
                    }
                }
            }

            // Re-verify 2D row/col + 1D complementary protection on every stage pair after cascades.
            for (List<MutableFlowEdge> stageEdges : stageEdgesList) {
                if (hasAnySuppressed(stageEdges, suppressedKeys)) {
                    Map<String, List<MutableFlowEdge>> bySource = new LinkedHashMap<>();
                    Map<String, List<MutableFlowEdge>> byTarget = new LinkedHashMap<>();
                    for (MutableFlowEdge edge : stageEdges) {
                        if (edge.count > 0L) {
                            bySource.computeIfAbsent(edge.sourceId, ignored -> new ArrayList<>()).add(edge);
                            byTarget.computeIfAbsent(edge.targetId, ignored -> new ArrayList<>()).add(edge);
                        }
                    }
                    for (List<MutableFlowEdge> group : bySource.values()) {
                        if (hasAnySuppressed(group, suppressedKeys) && protectEdgeGroup(group, suppressedKeys, k).addedAny()) {
                            changed = true;
                        }
                    }
                    for (List<MutableFlowEdge> group : byTarget.values()) {
                        if (hasAnySuppressed(group, suppressedKeys) && protectEdgeGroup(group, suppressedKeys, k).addedAny()) {
                            changed = true;
                        }
                    }
                    if (protectEdgeGroup(stageEdges, suppressedKeys, k).addedAny()) {
                        changed = true;
                    }
                }
            }
        } while (changed);
    }

    private record EdgeGroupProtectionResult(boolean addedAny, boolean safe) {
    }

    private static boolean hasAnySuppressed(List<MutableFlowEdge> edges, Set<String> suppressedKeys) {
        for (MutableFlowEdge edge : edges) {
            if (edge.count > 0L && suppressedKeys.contains(edge.edgeKey())) {
                return true;
            }
        }
        return false;
    }

    private static EdgeGroupProtectionResult protectEdgeGroup(
            List<MutableFlowEdge> group,
            Set<String> suppressedKeys,
            int k
    ) {
        int numericWidth = 0;
        for (MutableFlowEdge edge : group) {
            if (edge.positiveNumericCounts != null) {
                numericWidth = Math.max(numericWidth, edge.positiveNumericCounts.size());
            }
        }
        int suppressedCount = 0;
        long suppressedRowSum = 0L;
        long[] suppressedNumericSums = new long[numericWidth];
        List<MutableFlowEdge> visible = new ArrayList<>();
        for (MutableFlowEdge edge : group) {
            if (edge.count <= 0L) {
                continue;
            }
            if (suppressedKeys.contains(edge.edgeKey())) {
                suppressedCount++;
                suppressedRowSum += edge.count;
                accumulateNumericCounts(suppressedNumericSums, edge.positiveNumericCounts);
            } else {
                visible.add(edge);
            }
        }
        if (suppressedCount == 0) {
            return new EdgeGroupProtectionResult(false, true);
        }

        boolean addedAny = false;
        while (!visible.isEmpty() && edgeGroupNeedsPartner(suppressedCount, suppressedRowSum, suppressedNumericSums, k)) {
            MutableFlowEdge partner = visible.stream()
                    .min((left, right) -> {
                        int strengthCmp = Long.compare(effectiveEdgeStrength(left), effectiveEdgeStrength(right));
                        if (strengthCmp != 0) {
                            return strengthCmp;
                        }
                        return left.edgeKey().compareTo(right.edgeKey());
                    })
                    .orElse(null);
            if (partner == null) {
                break;
            }
            visible.remove(partner);
            if (suppressedKeys.add(partner.edgeKey())) {
                addedAny = true;
            }
            suppressedCount++;
            suppressedRowSum += partner.count;
            accumulateNumericCounts(suppressedNumericSums, partner.positiveNumericCounts);
        }

        boolean safe = !edgeGroupNeedsPartner(suppressedCount, suppressedRowSum, suppressedNumericSums, k);
        return new EdgeGroupProtectionResult(addedAny, safe);
    }

    private static boolean edgeGroupNeedsPartner(
            int suppressedCount,
            long suppressedRowSum,
            long[] suppressedNumericSums,
            int k
    ) {
        if (suppressedCount <= 0) {
            return false;
        }
        if (suppressedCount < 2 || suppressedRowSum < k || suppressedRowSum < (long) suppressedCount + k - 1L) {
            return true;
        }
        for (long numericSum : suppressedNumericSums) {
            if (numericSum > 0L && (numericSum < k || numericSum < (long) suppressedCount + k - 1L)) {
                return true;
            }
        }
        return false;
    }

    private static long effectiveEdgeStrength(MutableFlowEdge edge) {
        long strength = edge.count;
        if (edge.positiveNumericCounts != null) {
            for (Long nc : edge.positiveNumericCounts) {
                if (nc != null && nc > 0L && nc < strength) {
                    strength = nc;
                }
            }
        }
        return strength;
    }

    private static void accumulateNumericCounts(long[] target, List<Long> source) {
        if (source == null || source.isEmpty()) {
            return;
        }
        int len = Math.min(target.length, source.size());
        for (int i = 0; i < len; i++) {
            Long v = source.get(i);
            if (v != null && v > 0L) {
                target[i] += v;
            }
        }
    }

    private static boolean isDirectedGraphAcyclic(List<MutableFlowEdge> edges) {
        Map<String, List<String>> adjacency = new HashMap<>();
        Set<String> allNodeIds = new LinkedHashSet<>();
        for (MutableFlowEdge edge : edges) {
            allNodeIds.add(edge.sourceId);
            allNodeIds.add(edge.targetId);
            adjacency.computeIfAbsent(edge.sourceId, ignored -> new ArrayList<>()).add(edge.targetId);
        }
        Map<String, Integer> state = new HashMap<>(); // 0=unvisited, 1=visiting, 2=done
        for (String nodeId : allNodeIds) {
            if (state.getOrDefault(nodeId, 0) != 0) {
                continue;
            }
            List<String> stack = new ArrayList<>();
            List<Integer> nextIdx = new ArrayList<>();
            stack.add(nodeId);
            nextIdx.add(0);
            state.put(nodeId, 1);
            while (!stack.isEmpty()) {
                int top = stack.size() - 1;
                String current = stack.get(top);
                int idx = nextIdx.get(top);
                List<String> neighbors = adjacency.getOrDefault(current, List.of());
                if (idx < neighbors.size()) {
                    nextIdx.set(top, idx + 1);
                    String next = neighbors.get(idx);
                    int nextState = state.getOrDefault(next, 0);
                    if (nextState == 1) {
                        return false;
                    }
                    if (nextState == 0) {
                        state.put(next, 1);
                        stack.add(next);
                        nextIdx.add(0);
                    }
                } else {
                    state.put(current, 2);
                    stack.remove(top);
                    nextIdx.remove(top);
                }
            }
        }
        return true;
    }

    private static MetricTupleSlots[] addRollableMetricSelections(
            CriteriaBuilder cb,
            Root<?> root,
            List<ResolvedStatsMetric> resolvedMetrics,
            List<Selection<?>> selections
    ) {
        MetricTupleSlots[] result = new MetricTupleSlots[resolvedMetrics.size()];
        for (int m = 0; m < resolvedMetrics.size(); m++) {
            ResolvedStatsMetric metric = resolvedMetrics.get(m);
            StatsMetric op = metric.metric().operation();
            if (op == StatsMetric.COUNT) {
                result[m] = new MetricTupleSlots(-1, -1);
            } else {
                Path<Number> numPath = resolveNumericPath(root, Objects.requireNonNull(metric.descriptor()).keyPropertyPath());
                int aggSlot = selections.size();
                Expression<? extends Number> expr = switch (op) {
                    case SUM, AVG -> cb.sum(numPath);
                    case MIN -> cb.min(numPath);
                    case MAX -> cb.max(numPath);
                    default -> throw new IllegalArgumentException("Unsupported hierarchy metric: " + op);
                };
                selections.add(expr);
                int numCountSlot = selections.size();
                selections.add(cb.count(numPath));
                result[m] = new MetricTupleSlots(aggSlot, numCountSlot);
            }
        }
        return result;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Expression<?> sqlMaxExpression(CriteriaBuilder cb, Path<?> path) {
        return cb.greatest((Expression) path);
    }

    @SuppressWarnings("unchecked")
    private static Path<Number> resolveNumericPath(Root<?> root, String propertyPath) {
        Path<?> path = JpaCriteriaPathSupport.resolvePath(root, propertyPath, true);
        Class<?> type = path.getJavaType();
        if (type == null || !Number.class.isAssignableFrom(type) && !type.isPrimitive()) {
            throw new IllegalArgumentException("Numeric stats metric requires numeric property path: " + propertyPath);
        }
        return (Path<Number>) path;
    }

    private static Object normalizeKey(Object raw) {
        if (raw instanceof Enum<?> enumValue) {
            return enumValue.name();
        }
        return raw;
    }

    private static String stringifyKey(Object key) {
        return key == null ? "null" : CompositeIdSupport.stringify(key);
    }

    private static String stringifyLabel(Object rawLabel, Object rawKey) {
        if (rawLabel != null) {
            return CompositeIdSupport.stringify(rawLabel);
        }
        return rawKey == null ? "null" : CompositeIdSupport.stringify(rawKey);
    }

    private static Comparator<MutableHierarchyNode> buildHierarchyNodeComparator(
            StatsMetricRequest primaryMetric,
            StatsBucketOrder orderBy
    ) {
        String alias = primaryMetric.effectiveAlias();
        return (left, right) -> {
            int cmp = switch (orderBy) {
                case KEY_ASC -> String.CASE_INSENSITIVE_ORDER.compare(left.label, right.label);
                case KEY_DESC -> String.CASE_INSENSITIVE_ORDER.compare(right.label, left.label);
                case VALUE_ASC -> compareNullableNumbers(left.rolledUpMetricValue(primaryMetric), right.rolledUpMetricValue(primaryMetric));
                case VALUE_DESC -> compareNullableNumbers(right.rolledUpMetricValue(primaryMetric), left.rolledUpMetricValue(primaryMetric));
            };
            if (cmp != 0) {
                return cmp;
            }
            return left.id.compareTo(right.id);
        };
    }

    private static Comparator<MutableFlowEdge> buildFlowEdgeComparator(
            StatsMetricRequest primaryMetric,
            StatsBucketOrder orderBy
    ) {
        String alias = primaryMetric.effectiveAlias();
        return (left, right) -> {
            int cmp = switch (orderBy) {
                case KEY_ASC -> String.CASE_INSENSITIVE_ORDER.compare(left.sourceLabel + "->" + left.targetLabel, right.sourceLabel + "->" + right.targetLabel);
                case KEY_DESC -> String.CASE_INSENSITIVE_ORDER.compare(right.sourceLabel + "->" + right.targetLabel, left.sourceLabel + "->" + left.targetLabel);
                case VALUE_ASC -> compareNullableNumbers(left.values.get(alias), right.values.get(alias));
                case VALUE_DESC -> compareNullableNumbers(right.values.get(alias), left.values.get(alias));
            };
            if (cmp != 0) {
                return cmp;
            }
            return left.edgeKey().compareTo(right.edgeKey());
        };
    }

    private static int compareNullableNumbers(Number left, Number right) {
        if (left == null && right == null) {
            return 0;
        }
        if (left == null) {
            return -1;
        }
        if (right == null) {
            return 1;
        }
        return Double.compare(left.doubleValue(), right.doubleValue());
    }

    private record MetricTupleSlots(int aggregateSlot, int numericCountSlot) {
    }

    private static final class MutableHierarchyNode {
        final String id;
        String parentId;
        final Object key;
        final String label;
        int depth;
        List<String> path;
        final String dimensionField;

        long ownCount;
        final double[] ownSum;
        final Double[] ownMin;
        final Double[] ownMax;
        final long[] ownNumericCount;

        long rolledUpCount;
        final double[] rolledUpSum;
        final Double[] rolledUpMin;
        final Double[] rolledUpMax;
        final long[] rolledUpNumericCount;
        private Map<String, Number> cachedRolledUpValues;

        MutableHierarchyNode(
                String id,
                String parentId,
                Object key,
                String label,
                int depth,
                List<String> path,
                String dimensionField,
                int metricCount
        ) {
            this.id = id;
            this.parentId = parentId;
            this.key = key;
            this.label = label;
            this.depth = depth;
            this.path = path;
            this.dimensionField = dimensionField;
            this.ownSum = new double[metricCount];
            this.ownMin = new Double[metricCount];
            this.ownMax = new Double[metricCount];
            this.ownNumericCount = new long[metricCount];
            this.rolledUpSum = new double[metricCount];
            this.rolledUpMin = new Double[metricCount];
            this.rolledUpMax = new Double[metricCount];
            this.rolledUpNumericCount = new long[metricCount];
        }

        void accumulateOwn(
                long rowCount,
                Tuple tuple,
                List<ResolvedStatsMetric> metrics,
                MetricTupleSlots[] slots
        ) {
            this.ownCount += rowCount;
            for (int m = 0; m < metrics.size(); m++) {
                StatsMetric op = metrics.get(m).metric().operation();
                if (op == StatsMetric.COUNT) {
                    continue;
                }
                Number aggVal = (Number) tuple.get(slots[m].aggregateSlot());
                Number numCountVal = (Number) tuple.get(slots[m].numericCountSlot());
                long nc = numCountVal == null ? 0L : Math.max(0L, numCountVal.longValue());
                this.ownNumericCount[m] += nc;
                if (aggVal != null && nc > 0L) {
                    double v = aggVal.doubleValue();
                    if (op == StatsMetric.SUM || op == StatsMetric.AVG) {
                        this.ownSum[m] += v;
                    } else if (op == StatsMetric.MIN) {
                        this.ownMin[m] = this.ownMin[m] == null ? v : Math.min(this.ownMin[m], v);
                    } else if (op == StatsMetric.MAX) {
                        this.ownMax[m] = this.ownMax[m] == null ? v : Math.max(this.ownMax[m], v);
                    }
                }
            }
        }

        void initRollUpFromOwn() {
            this.rolledUpCount = this.ownCount;
            System.arraycopy(this.ownSum, 0, this.rolledUpSum, 0, this.ownSum.length);
            System.arraycopy(this.ownMin, 0, this.rolledUpMin, 0, this.ownMin.length);
            System.arraycopy(this.ownMax, 0, this.rolledUpMax, 0, this.ownMax.length);
            System.arraycopy(this.ownNumericCount, 0, this.rolledUpNumericCount, 0, this.ownNumericCount.length);
            this.cachedRolledUpValues = null;
        }

        void mergeChildRollUp(MutableHierarchyNode child, List<ResolvedStatsMetric> metrics) {
            this.rolledUpCount += child.rolledUpCount;
            for (int m = 0; m < metrics.size(); m++) {
                StatsMetric op = metrics.get(m).metric().operation();
                if (op == StatsMetric.COUNT) {
                    continue;
                }
                this.rolledUpNumericCount[m] += child.rolledUpNumericCount[m];
                if (op == StatsMetric.SUM || op == StatsMetric.AVG) {
                    this.rolledUpSum[m] += child.rolledUpSum[m];
                } else if (op == StatsMetric.MIN && child.rolledUpMin[m] != null) {
                    this.rolledUpMin[m] = this.rolledUpMin[m] == null
                            ? child.rolledUpMin[m]
                            : Math.min(this.rolledUpMin[m], child.rolledUpMin[m]);
                } else if (op == StatsMetric.MAX && child.rolledUpMax[m] != null) {
                    this.rolledUpMax[m] = this.rolledUpMax[m] == null
                            ? child.rolledUpMax[m]
                            : Math.max(this.rolledUpMax[m], child.rolledUpMax[m]);
                }
            }
            this.cachedRolledUpValues = null;
        }

        List<Long> ownPositiveNumericCounts(List<ResolvedStatsMetric> metrics) {
            return extractPositiveNumericCounts(metrics, this.ownNumericCount);
        }

        List<Long> rolledUpPositiveNumericCounts(List<ResolvedStatsMetric> metrics) {
            return extractPositiveNumericCounts(metrics, this.rolledUpNumericCount);
        }

        private static List<Long> extractPositiveNumericCounts(List<ResolvedStatsMetric> metrics, long[] counts) {
            List<Long> aligned = new ArrayList<>(metrics.size());
            boolean anyNumeric = false;
            for (int m = 0; m < metrics.size(); m++) {
                StatsMetric op = metrics.get(m).metric().operation();
                if (op != StatsMetric.COUNT) {
                    anyNumeric = true;
                    aligned.add(Math.max(0L, counts[m]));
                } else {
                    aligned.add(0L);
                }
            }
            return anyNumeric ? aligned : List.of();
        }

        Map<String, Number> rolledUpValues(List<ResolvedStatsMetric> metrics) {
            if (cachedRolledUpValues != null) {
                return cachedRolledUpValues;
            }
            Map<String, Number> values = new LinkedHashMap<>();
            for (int m = 0; m < metrics.size(); m++) {
                ResolvedStatsMetric metric = metrics.get(m);
                StatsMetric op = metric.metric().operation();
                Number val = switch (op) {
                    case COUNT -> this.rolledUpCount;
                    case SUM -> this.rolledUpNumericCount[m] == 0L ? null : this.rolledUpSum[m];
                    case AVG -> this.rolledUpNumericCount[m] == 0L ? null : this.rolledUpSum[m] / this.rolledUpNumericCount[m];
                    case MIN -> this.rolledUpMin[m];
                    case MAX -> this.rolledUpMax[m];
                    default -> this.rolledUpCount;
                };
                values.put(metric.alias(), val);
            }
            cachedRolledUpValues = values;
            return values;
        }

        Number rolledUpMetricValue(StatsMetricRequest primaryMetric) {
            if (cachedRolledUpValues != null) {
                return cachedRolledUpValues.get(primaryMetric.effectiveAlias());
            }
            return switch (primaryMetric.operation()) {
                case COUNT -> this.rolledUpCount;
                case SUM -> this.rolledUpNumericCount[0] == 0L ? null : this.rolledUpSum[0];
                case AVG -> this.rolledUpNumericCount[0] == 0L ? null : this.rolledUpSum[0] / this.rolledUpNumericCount[0];
                case MIN -> this.rolledUpMin[0];
                case MAX -> this.rolledUpMax[0];
                default -> this.rolledUpCount;
            };
        }
    }

    private static final class MutableFlowEdge {
        final String sourceId;
        final String targetId;
        final Object sourceKey;
        final Object targetKey;
        final String sourceLabel;
        final String targetLabel;
        final Integer stageIndex;
        final String sourceStageField;
        final String targetStageField;
        long count;
        final double[] sumValues;
        final Double[] minValues;
        final Double[] maxValues;
        final long[] distinctCounts;
        final long[] numericCounts;
        Map<String, Number> values = Map.of();
        List<Long> positiveNumericCounts = List.of();

        MutableFlowEdge(
                String sourceId,
                String targetId,
                Object sourceKey,
                Object targetKey,
                String sourceLabel,
                String targetLabel,
                Integer stageIndex,
                String sourceStageField,
                String targetStageField,
                int metricCount
        ) {
            this.sourceId = sourceId;
            this.targetId = targetId;
            this.sourceKey = sourceKey;
            this.targetKey = targetKey;
            this.sourceLabel = sourceLabel;
            this.targetLabel = targetLabel;
            this.stageIndex = stageIndex;
            this.sourceStageField = sourceStageField;
            this.targetStageField = targetStageField;
            this.sumValues = new double[metricCount];
            this.minValues = new Double[metricCount];
            this.maxValues = new Double[metricCount];
            this.distinctCounts = new long[metricCount];
            this.numericCounts = new long[metricCount];
        }

        void accumulate(
                long rowCount,
                Tuple tuple,
                List<ResolvedStatsMetric> metrics,
                int[] metricSlots,
                int[] numericCountSlots
        ) {
            this.count += rowCount;
            for (int m = 0; m < metrics.size(); m++) {
                StatsMetric op = metrics.get(m).metric().operation();
                if (op == StatsMetric.COUNT) {
                    continue;
                }
                Number aggVal = (Number) tuple.get(metricSlots[m]);
                if (op == StatsMetric.DISTINCT_COUNT) {
                    if (aggVal != null) {
                        this.distinctCounts[m] += aggVal.longValue();
                    }
                    continue;
                }
                Number ncVal = numericCountSlots[m] >= 0 ? (Number) tuple.get(numericCountSlots[m]) : null;
                long nc = ncVal == null ? 0L : Math.max(0L, ncVal.longValue());
                this.numericCounts[m] += nc;
                if (aggVal == null || nc == 0L) {
                    continue;
                }
                double dv = aggVal.doubleValue();
                switch (op) {
                    case SUM, AVG -> this.sumValues[m] += dv;
                    case MIN -> this.minValues[m] = this.minValues[m] == null ? dv : Math.min(this.minValues[m], dv);
                    case MAX -> this.maxValues[m] = this.maxValues[m] == null ? dv : Math.max(this.maxValues[m], dv);
                    default -> {
                    }
                }
            }
        }

        void finalizeMetrics(List<ResolvedStatsMetric> metrics, boolean trackPositiveNumericCounts) {
            Map<String, Number> computed = new LinkedHashMap<>();
            List<Long> posCounts = new ArrayList<>(metrics.size());
            boolean anyNumeric = false;
            for (int m = 0; m < metrics.size(); m++) {
                ResolvedStatsMetric metric = metrics.get(m);
                StatsMetric op = metric.metric().operation();
                Number val = switch (op) {
                    case COUNT -> this.count;
                    case DISTINCT_COUNT -> this.distinctCounts[m];
                    case SUM -> this.numericCounts[m] == 0L ? null : this.sumValues[m];
                    case AVG -> this.numericCounts[m] == 0L ? null : this.sumValues[m] / this.numericCounts[m];
                    case MIN -> this.minValues[m];
                    case MAX -> this.maxValues[m];
                    default -> this.count;
                };
                computed.put(metric.alias(), val);
                if (trackPositiveNumericCounts && op != StatsMetric.COUNT && op != StatsMetric.DISTINCT_COUNT) {
                    anyNumeric = true;
                    posCounts.add(this.numericCounts[m]);
                } else {
                    posCounts.add(0L);
                }
            }
            this.values = computed;
            this.positiveNumericCounts = anyNumeric ? posCounts : List.of();
        }

        String edgeKey() {
            return sourceId + "\u001f" + targetId;
        }
    }

    private static final class MutableFlowNode {
        final String id;
        final Object key;
        final String label;
        final Integer stageIndex;
        final String stageField;
        double totalIn;
        double totalOut;

        MutableFlowNode(String id, Object key, String label, Integer stageIndex, String stageField) {
            this.id = id;
            this.key = key;
            this.label = label;
            this.stageIndex = stageIndex;
            this.stageField = stageField;
        }
    }
}

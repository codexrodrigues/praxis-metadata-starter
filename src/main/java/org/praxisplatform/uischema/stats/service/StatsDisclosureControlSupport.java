package org.praxisplatform.uischema.stats.service;

import org.praxisplatform.uischema.stats.StatsFieldDescriptor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Motor reutilizavel de Statistical Disclosure Control (SDC / k-anonymity LGPD) para agregacoes
 * estatisticas 1D, N-D, comparativas, de fluxo e hierarquicas.
 *
 * <p>
 * Centraliza supressao primaria, supressao complementar (evitando reconstrucao por subtracao do
 * total), guarda de particao ({@code suppressedRowSum >= suppressedCount + k - 1}), protecao de
 * metricas numericas esparsas e supressao hierarquica bottom-up por grupo de irmaos
 * ({@code parent.total - sum(visibleChildren)}).
 * </p>
 */
public final class StatsDisclosureControlSupport {

    private StatsDisclosureControlSupport() {
    }

    /**
     * Totais agregados de universo apos aplicacao das regras de disclosure control.
     */
    public record SdcTotals(Long populationTotalCount, Long suppressedPoolCount) {
    }

    /**
     * Candidato 1D (bucket, ponto temporal, aresta de fluxo ou no irmao) para avaliacao de SDC.
     */
    public record SuppressionCandidate1D<K>(K key, long rowCount, List<Long> positiveNumericCounts) {

        public long effectiveStrength() {
            long strength = rowCount;
            if (positiveNumericCounts != null) {
                for (Long num : positiveNumericCounts) {
                    if (num != null && num > 0L && num < strength) {
                        strength = num;
                    }
                }
            }
            return strength;
        }
    }

    /**
     * Celula N-D (com lista de coordenadas por eixo) para supressao anti-diferenciacao marginal.
     */
    public record MultiDimCellSdcInput<K>(
            K key,
            List<Object> coordinates,
            long rowCount,
            List<Long> positiveNumericCounts
    ) {
    }

    /**
     * No de entrada da arvore completa para supressao complementar hierarquica bottom-up.
     *
     * @param id identificador estavel do no
     * @param parentId identificador do no pai, ou {@code null} para nos raiz
     * @param ownCount contagem de registros diretamente associados ao no (nao a descendentes)
     * @param rolledUpCount contagem total acumulada do no ({@code ownCount + sum(children.rolledUpCount)})
     * @param ownPositiveNumericCounts contagens nao-nulas das metricas numericas nos registros proprios
     * @param rolledUpPositiveNumericCounts contagens nao-nulas acumuladas das metricas numericas na subarvore
     */
    public record HierarchyNodeSdcInput<K>(
            K id,
            K parentId,
            long ownCount,
            long rolledUpCount,
            List<Long> ownPositiveNumericCounts,
            List<Long> rolledUpPositiveNumericCounts
    ) {
    }

    /**
     * Resultado da supressao complementar hierarquica bottom-up.
     *
     * @param suppressedNodeIds todos os nos suprimidos (primarios, complementares ou descendentes podados)
     * @param suppressedRootCount quantidade de nos raiz suprimidos
     * @param totals totais de universo seguros no nivel raiz
     */
    public record HierarchySdcOutcome<K>(
            Set<K> suppressedNodeIds,
            int suppressedRootCount,
            SdcTotals totals,
            boolean hideSuppressedCount
    ) {
        public HierarchySdcOutcome {
            suppressedNodeIds = suppressedNodeIds == null ? Set.of() : Set.copyOf(suppressedNodeIds);
            totals = totals == null ? new SdcTotals(null, null) : totals;
        }

        public HierarchySdcOutcome(
                Set<K> suppressedNodeIds,
                int suppressedRootCount,
                SdcTotals totals
        ) {
            this(suppressedNodeIds, suppressedRootCount, totals, false);
        }
    }

    /**
     * Resolve {@code populationTotalCount} e {@code suppressedPoolCount} protegendo contra
     * reconstrucao de buckets suprimidos por subtracao ou particao (pigeonhole guard).
     */
    public static SdcTotals resolveSdcTotals(
            long totalRows,
            long suppressedRowSum,
            int suppressedBucketCount,
            int effectiveMinBucketCount
    ) {
        if (effectiveMinBucketCount <= 0) {
            return new SdcTotals(totalRows, null);
        }
        if (suppressedBucketCount <= 0) {
            if (totalRows == 0L) {
                return new SdcTotals(0L, 0L);
            }
            if (totalRows < effectiveMinBucketCount) {
                return new SdcTotals(null, null);
            }
            return new SdcTotals(totalRows, 0L);
        }
        if (totalRows < effectiveMinBucketCount
                || suppressedRowSum < effectiveMinBucketCount
                || suppressedRowSum < (long) suppressedBucketCount + effectiveMinBucketCount - 1L) {
            return new SdcTotals(null, null);
        }
        return new SdcTotals(totalRows, suppressedRowSum);
    }

    public static boolean violatesMinBucketCount(
            long rowCount,
            List<Long> positiveNumericCounts,
            int minBucketCount
    ) {
        if (minBucketCount <= 0) {
            return false;
        }
        if (rowCount < minBucketCount) {
            return true;
        }
        if (positiveNumericCounts != null) {
            for (Long numericCount : positiveNumericCounts) {
                if (numericCount != null && numericCount > 0L && numericCount < minBucketCount) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void addAlignedNumericCounts(long[] targetSums, List<Long> counts) {
        if (targetSums == null || targetSums.length == 0 || counts == null || counts.isEmpty()) {
            return;
        }
        int bound = Math.min(targetSums.length, counts.size());
        for (int i = 0; i < bound; i++) {
            Long value = counts.get(i);
            if (value != null && value > 0L) {
                targetSums[i] += value;
            }
        }
    }

    public static boolean hasUnderprotectedNumericMetric(long[] suppressedNumericSums, int effectiveMinBucketCount) {
        if (suppressedNumericSums == null || effectiveMinBucketCount <= 0) {
            return false;
        }
        for (long sum : suppressedNumericSums) {
            if (sum > 0L && sum < effectiveMinBucketCount) {
                return true;
            }
        }
        return false;
    }

    /**
     * Aplica supressao primaria e complementar 1D mantendo a semantica historica da plataforma.
     */
    public static <K> Set<K> apply1DComplementarySuppression(
            List<SuppressionCandidate1D<K>> candidates,
            int effectiveMinBucketCount,
            Comparator<K> keyComparator
    ) {
        return apply1DComplementarySuppression(candidates, effectiveMinBucketCount, keyComparator, false);
    }

    /**
     * Aplica supressao primaria e complementar 1D com guarda opcional de particao
     * ({@code suppressedRowSum >= suppressedCount + k - 1}).
     */
    public static <K> Set<K> apply1DComplementarySuppression(
            List<SuppressionCandidate1D<K>> candidates,
            int effectiveMinBucketCount,
            Comparator<K> keyComparator,
            boolean enforcePartitionGuard
    ) {
        if (effectiveMinBucketCount <= 0 || candidates == null || candidates.isEmpty()) {
            return Set.of();
        }
        int numericWidth = 0;
        for (SuppressionCandidate1D<K> candidate : candidates) {
            if (candidate.positiveNumericCounts() != null) {
                numericWidth = Math.max(numericWidth, candidate.positiveNumericCounts().size());
            }
        }
        Set<K> suppressed = new LinkedHashSet<>();
        List<SuppressionCandidate1D<K>> visible = new ArrayList<>();
        long suppressedRowSum = 0L;
        long[] suppressedNumericSums = new long[numericWidth];
        for (SuppressionCandidate1D<K> candidate : candidates) {
            if (candidate.rowCount() <= 0L) {
                continue;
            }
            if (violatesMinBucketCount(candidate.rowCount(), candidate.positiveNumericCounts(), effectiveMinBucketCount)) {
                suppressed.add(candidate.key());
                suppressedRowSum += candidate.rowCount();
                addAlignedNumericCounts(suppressedNumericSums, candidate.positiveNumericCounts());
            } else {
                visible.add(candidate);
            }
        }
        Comparator<K> safeComparator = keyComparator == null ? StatsDisclosureControlSupport::compareFallbackKeys : keyComparator;
        while (!suppressed.isEmpty()
                && !visible.isEmpty()
                && needsComplementaryPartner(
                        suppressed.size(),
                        suppressedRowSum,
                        suppressedNumericSums,
                        effectiveMinBucketCount,
                        enforcePartitionGuard)) {
            SuppressionCandidate1D<K> partner = visible.stream()
                    .min((left, right) -> {
                        int strengthCmp = Long.compare(left.effectiveStrength(), right.effectiveStrength());
                        if (strengthCmp != 0) {
                            return strengthCmp;
                        }
                        return safeComparator.compare(left.key(), right.key());
                    })
                    .orElse(null);
            if (partner == null) {
                break;
            }
            visible.remove(partner);
            suppressed.add(partner.key());
            suppressedRowSum += partner.rowCount();
            addAlignedNumericCounts(suppressedNumericSums, partner.positiveNumericCounts());
        }
        return suppressed;
    }

    /**
     * Aplica supressao anti-diferenciacao em tabelas/matrizes N-D protegendo todas as fatias
     * marginais {@code (d - 1)} e o universo global ate ponto fixo.
     */
    public static <K> Set<K> suppressCellsAntiDifferentiation(
            List<MultiDimCellSdcInput<K>> cells,
            int dimensionCount,
            int effectiveMinBucketCount,
            Comparator<K> keyComparator
    ) {
        if (effectiveMinBucketCount <= 0 || cells == null || cells.isEmpty()) {
            return Set.of();
        }
        Comparator<K> safeComparator = keyComparator == null ? StatsDisclosureControlSupport::compareFallbackKeys : keyComparator;
        if (dimensionCount <= 1) {
            List<SuppressionCandidate1D<K>> candidates = new ArrayList<>(cells.size());
            for (MultiDimCellSdcInput<K> cell : cells) {
                if (cell.rowCount() > 0L) {
                    candidates.add(new SuppressionCandidate1D<>(
                            cell.key(),
                            cell.rowCount(),
                            cell.positiveNumericCounts()
                    ));
                }
            }
            return apply1DComplementarySuppression(candidates, effectiveMinBucketCount, safeComparator, false);
        }

        List<MultiDimCellSdcInput<K>> nonEmptyEntries = new ArrayList<>(cells.size());
        Map<K, MultiDimCellSdcInput<K>> entryByKey = new LinkedHashMap<>(cells.size());
        Set<K> suppressed = new LinkedHashSet<>();
        int numericWidth = 0;
        long globalSuppressedRowSum = 0L;
        for (MultiDimCellSdcInput<K> cell : cells) {
            if (cell.rowCount() <= 0L) {
                continue;
            }
            List<Long> numericCounts = cell.positiveNumericCounts() == null ? List.of() : cell.positiveNumericCounts();
            numericWidth = Math.max(numericWidth, numericCounts.size());
            nonEmptyEntries.add(cell);
            entryByKey.put(cell.key(), cell);
            if (violatesMinBucketCount(cell.rowCount(), numericCounts, effectiveMinBucketCount)) {
                suppressed.add(cell.key());
            }
        }
        if (suppressed.isEmpty()) {
            return Set.of();
        }

        long[] globalSuppressedNumericSums = new long[numericWidth];
        for (K key : suppressed) {
            MultiDimCellSdcInput<K> c = entryByKey.get(key);
            if (c != null) {
                globalSuppressedRowSum += c.rowCount();
                addAlignedNumericCounts(globalSuppressedNumericSums, c.positiveNumericCounts());
            }
        }

        @SuppressWarnings("unchecked")
        Map<List<Object>, List<MultiDimCellSdcInput<K>>>[] slicesByAxis = new Map[dimensionCount];
        for (int axis = 0; axis < dimensionCount; axis++) {
            slicesByAxis[axis] = new LinkedHashMap<>();
        }
        for (MultiDimCellSdcInput<K> entry : nonEmptyEntries) {
            List<Object> coords = entry.coordinates();
            for (int axis = 0; axis < dimensionCount; axis++) {
                List<Object> marginalCoords = new ArrayList<>(dimensionCount - 1);
                for (int d = 0; d < dimensionCount; d++) {
                    if (d != axis) {
                        marginalCoords.add(coords.get(d));
                    }
                }
                slicesByAxis[axis]
                        .computeIfAbsent(marginalCoords, ignored -> new ArrayList<>())
                        .add(entry);
            }
        }

        boolean globalAdded;
        do {
            boolean changed;
            do {
                changed = false;
                for (int axis = 0; axis < dimensionCount; axis++) {
                    for (List<MultiDimCellSdcInput<K>> slice : slicesByAxis[axis].values()) {
                        int suppressedInSlice = 0;
                        long suppressedSliceRowSum = 0L;
                        long[] suppressedSliceNumericSums = new long[numericWidth];
                        MultiDimCellSdcInput<K> smallestAvailable = null;
                        for (MultiDimCellSdcInput<K> entry : slice) {
                            if (suppressed.contains(entry.key())) {
                                suppressedInSlice++;
                                suppressedSliceRowSum += entry.rowCount();
                                addAlignedNumericCounts(suppressedSliceNumericSums, entry.positiveNumericCounts());
                            } else if (smallestAvailable == null
                                    || compareMultiDimStrength(entry, smallestAvailable, safeComparator) < 0) {
                                smallestAvailable = entry;
                            }
                        }
                        if (suppressedInSlice > 0
                                && smallestAvailable != null
                                && (suppressedInSlice == 1
                                    || suppressedSliceRowSum < effectiveMinBucketCount
                                    || hasUnderprotectedNumericMetric(suppressedSliceNumericSums, effectiveMinBucketCount))) {
                            if (suppressed.add(smallestAvailable.key())) {
                                globalSuppressedRowSum += smallestAvailable.rowCount();
                                addAlignedNumericCounts(globalSuppressedNumericSums, smallestAvailable.positiveNumericCounts());
                                changed = true;
                            }
                        }
                    }
                }
            } while (changed);

            globalAdded = false;
            if (!suppressed.isEmpty()
                    && (suppressed.size() == 1
                        || globalSuppressedRowSum < effectiveMinBucketCount
                        || hasUnderprotectedNumericMetric(globalSuppressedNumericSums, effectiveMinBucketCount))) {
                MultiDimCellSdcInput<K> smallestGlobal = null;
                for (MultiDimCellSdcInput<K> entry : nonEmptyEntries) {
                    if (!suppressed.contains(entry.key())
                            && (smallestGlobal == null || compareMultiDimStrength(entry, smallestGlobal, safeComparator) < 0)) {
                        smallestGlobal = entry;
                    }
                }
                if (smallestGlobal != null && suppressed.add(smallestGlobal.key())) {
                    globalSuppressedRowSum += smallestGlobal.rowCount();
                    addAlignedNumericCounts(globalSuppressedNumericSums, smallestGlobal.positiveNumericCounts());
                    globalAdded = true;
                }
            }
        } while (globalAdded);

        return suppressed;
    }

    /**
     * Executa supressao complementar hierarquica bottom-up por grupo de irmaos
     * ({@code parent -> children}), fechando vazamentos por subtracao
     * ({@code parent.total - sum(visibleChildren)}), residuais proprios ({@code parent.ownCount < k})
     * e guarda de particao.
     */
    public static <K> HierarchySdcOutcome<K> suppressHierarchyTreeBottomUp(
            List<HierarchyNodeSdcInput<K>> nodes,
            int effectiveMinBucketCount,
            Comparator<K> keyComparator
    ) {
        if (nodes == null || nodes.isEmpty()) {
            return new HierarchySdcOutcome<>(Set.of(), 0, resolveSdcTotals(0L, 0L, 0, effectiveMinBucketCount));
        }

        Map<K, HierarchyNodeSdcInput<K>> nodeById = new LinkedHashMap<>(nodes.size());
        Map<K, List<K>> childrenByParent = new LinkedHashMap<>();
        List<K> rootIds = new ArrayList<>();
        for (HierarchyNodeSdcInput<K> node : nodes) {
            if (node == null || node.id() == null) {
                continue;
            }
            nodeById.put(node.id(), node);
        }
        for (HierarchyNodeSdcInput<K> node : nodeById.values()) {
            K parentId = node.parentId();
            if (parentId == null || !nodeById.containsKey(parentId) || Objects.equals(parentId, node.id())) {
                rootIds.add(node.id());
            } else {
                childrenByParent.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(node.id());
            }
        }

        long totalRootRows = 0L;
        for (K rootId : rootIds) {
            HierarchyNodeSdcInput<K> rootNode = nodeById.get(rootId);
            if (rootNode != null && rootNode.rolledUpCount() > 0L) {
                totalRootRows += rootNode.rolledUpCount();
            }
        }

        if (effectiveMinBucketCount <= 0) {
            return new HierarchySdcOutcome<>(Set.of(), 0, new SdcTotals(totalRootRows, null));
        }

        Comparator<K> safeComparator = keyComparator == null ? StatsDisclosureControlSupport::compareFallbackKeys : keyComparator;
        Set<K> suppressed = new LinkedHashSet<>();

        // Compute post-order traversal iteratively (cycle-safe) so children are always processed before parents.
        List<K> postOrder = computePostOrder(rootIds, childrenByParent);

        // 1. Primary suppression on every node whose rolled-up count violates k-anonymity.
        for (K nodeId : postOrder) {
            HierarchyNodeSdcInput<K> node = nodeById.get(nodeId);
            if (node == null || node.rolledUpCount() <= 0L) {
                continue;
            }
            if (violatesMinBucketCount(node.rolledUpCount(), node.rolledUpPositiveNumericCounts(), effectiveMinBucketCount)) {
                markSubtreeSuppressed(nodeId, childrenByParent, suppressed);
            }
        }

        // 2. Bottom-up sibling complementary suppression for each visible parent.
        boolean hideSuppressedCount = false;
        for (K parentId : postOrder) {
            if (suppressed.contains(parentId)) {
                continue;
            }
            HierarchyNodeSdcInput<K> parent = nodeById.get(parentId);
            List<K> rawChildren = childrenByParent.get(parentId);
            if (parent == null || rawChildren == null || rawChildren.isEmpty()) {
                continue;
            }
            List<K> nonEmptyChildren = new ArrayList<>();
            for (K childId : rawChildren) {
                HierarchyNodeSdcInput<K> child = nodeById.get(childId);
                if (child != null && child.rolledUpCount() > 0L) {
                    nonEmptyChildren.add(childId);
                }
            }
            if (nonEmptyChildren.isEmpty()) {
                continue;
            }

            if (applySiblingGroupSuppression(
                    parent,
                    nonEmptyChildren,
                    nodeById,
                    childrenByParent,
                    suppressed,
                    effectiveMinBucketCount,
                    safeComparator
            )) {
                hideSuppressedCount = true;
            }
        }

        // 3. Root-level complementary suppression across root siblings.
        List<K> nonEmptyRoots = new ArrayList<>();
        for (K rootId : rootIds) {
            HierarchyNodeSdcInput<K> rootNode = nodeById.get(rootId);
            if (rootNode != null && rootNode.rolledUpCount() > 0L) {
                nonEmptyRoots.add(rootId);
            }
        }
        applyRootGroupSuppression(
                nonEmptyRoots,
                nodeById,
                childrenByParent,
                suppressed,
                effectiveMinBucketCount,
                safeComparator
        );

        // 4. Compute safe root-level population & suppressed pool totals.
        int suppressedRootCount = 0;
        long suppressedRootRowSum = 0L;
        for (K rootId : nonEmptyRoots) {
            if (suppressed.contains(rootId)) {
                suppressedRootCount++;
                HierarchyNodeSdcInput<K> rootNode = nodeById.get(rootId);
                if (rootNode != null) {
                    suppressedRootRowSum += rootNode.rolledUpCount();
                }
            }
        }
        SdcTotals totals = resolveSdcTotals(
                totalRootRows,
                suppressedRootRowSum,
                suppressedRootCount,
                effectiveMinBucketCount
        );
        if (suppressedRootCount > 0 && totals.populationTotalCount() == null) {
            hideSuppressedCount = true;
        }
        return new HierarchySdcOutcome<>(suppressed, suppressedRootCount, totals, hideSuppressedCount);
    }

    /**
     * Calcula o limiar efetivo {@code minBucketCount} considerando descritores de dimensao e metricas.
     */
    public static int resolveMinBucketCount(
            List<StatsFieldDescriptor> dimensionDescriptors,
            List<ResolvedStatsMetric> resolvedMetrics,
            int defaultMinBucketCount
    ) {
        int effective = 0;
        if (dimensionDescriptors != null) {
            for (StatsFieldDescriptor descriptor : dimensionDescriptors) {
                if (descriptor != null) {
                    effective = Math.max(effective, descriptor.resolveMinBucketCount(defaultMinBucketCount));
                }
            }
        }
        if (resolvedMetrics != null) {
            for (ResolvedStatsMetric metric : resolvedMetrics) {
                if (metric != null && metric.descriptor() != null && metric.descriptor().minBucketCount() != null) {
                    effective = Math.max(effective, Math.max(0, metric.descriptor().minBucketCount()));
                }
            }
        }
        return effective;
    }

    public static int resolveMinBucketCount(
            StatsFieldDescriptor primaryDescriptor,
            StatsFieldDescriptor metricDescriptor,
            int defaultMinBucketCount
    ) {
        int effective = primaryDescriptor == null ? Math.max(0, defaultMinBucketCount) : primaryDescriptor.resolveMinBucketCount(defaultMinBucketCount);
        if (metricDescriptor != null && metricDescriptor.minBucketCount() != null) {
            effective = Math.max(effective, Math.max(0, metricDescriptor.minBucketCount()));
        }
        return effective;
    }

    private static <K> boolean applySiblingGroupSuppression(
            HierarchyNodeSdcInput<K> parent,
            List<K> nonEmptyChildren,
            Map<K, HierarchyNodeSdcInput<K>> nodeById,
            Map<K, List<K>> childrenByParent,
            Set<K> suppressed,
            int k,
            Comparator<K> keyComparator
    ) {
        int numericWidth = parent.ownPositiveNumericCounts() == null ? 0 : parent.ownPositiveNumericCounts().size();
        for (K childId : nonEmptyChildren) {
            HierarchyNodeSdcInput<K> child = nodeById.get(childId);
            if (child != null && child.rolledUpPositiveNumericCounts() != null) {
                numericWidth = Math.max(numericWidth, child.rolledUpPositiveNumericCounts().size());
            }
        }

        int suppressedParts = 0;
        long suppressedRowSum = 0L;
        long[] suppressedNumericSums = new long[numericWidth];
        List<SuppressionCandidate1D<K>> visibleChildren = new ArrayList<>();

        // Include parent's direct own records as a virtual residual part when ownCount > 0.
        boolean parentOwnViolates = parent.ownCount() > 0L
                && violatesMinBucketCount(parent.ownCount(), parent.ownPositiveNumericCounts(), k);
        if (parentOwnViolates) {
            suppressedParts++;
            suppressedRowSum += parent.ownCount();
            addAlignedNumericCounts(suppressedNumericSums, parent.ownPositiveNumericCounts());
        }

        for (K childId : nonEmptyChildren) {
            HierarchyNodeSdcInput<K> child = nodeById.get(childId);
            if (child == null || child.rolledUpCount() <= 0L) {
                continue;
            }
            if (suppressed.contains(childId)) {
                suppressedParts++;
                suppressedRowSum += child.rolledUpCount();
                addAlignedNumericCounts(suppressedNumericSums, child.rolledUpPositiveNumericCounts());
            } else {
                visibleChildren.add(new SuppressionCandidate1D<>(
                        childId,
                        child.rolledUpCount(),
                        child.rolledUpPositiveNumericCounts()
                ));
            }
        }

        if (suppressedParts == 0) {
            return false;
        }

        // If parent has ownCount >= k and some children are suppressed, the residual difference
        // parent.total - sum(visibleChildren) already includes parent.ownCount!
        // However, if a caller knows parent.ownCount == 0 (pure dimensional hierarchy),
        // or if parent.ownCount is small/known, we enforce full sibling complementary protection.
        while (!visibleChildren.isEmpty()
                && needsComplementaryPartner(suppressedParts, suppressedRowSum, suppressedNumericSums, k, true)) {
            SuppressionCandidate1D<K> partner = visibleChildren.stream()
                    .min((left, right) -> {
                        int strengthCmp = Long.compare(left.effectiveStrength(), right.effectiveStrength());
                        if (strengthCmp != 0) {
                            return strengthCmp;
                        }
                        return keyComparator.compare(left.key(), right.key());
                    })
                    .orElse(null);
            if (partner == null) {
                break;
            }
            visibleChildren.remove(partner);
            markSubtreeSuppressed(partner.key(), childrenByParent, suppressed);
            suppressedParts++;
            suppressedRowSum += partner.rowCount();
            addAlignedNumericCounts(suppressedNumericSums, partner.positiveNumericCounts());
        }

        // If the suppressed pool STILL cannot satisfy k-anonymity + partition guard while any
        // visible child remains, collapse the entire child breakdown of this parent (parent itself
        // stays visible because its own rolledUpCount >= k).
        if (!visibleChildren.isEmpty()
                && needsComplementaryPartner(suppressedParts, suppressedRowSum, suppressedNumericSums, k, true)) {
            for (SuppressionCandidate1D<K> remaining : visibleChildren) {
                markSubtreeSuppressed(remaining.key(), childrenByParent, suppressed);
                suppressedParts++;
                suppressedRowSum += remaining.rowCount();
                addAlignedNumericCounts(suppressedNumericSums, remaining.positiveNumericCounts());
            }
            visibleChildren.clear();
        }

        // Pigeonhole metadata guard (P2-1): if all children collapsed under a visible parent whose
        // total count is below suppressedParts + k - 1, exposing exact suppressedBucketCount leaks
        // that every collapsed child is < k (and bounds singleton counts).
        return visibleChildren.isEmpty()
                && suppressedParts > 0
                && parent.rolledUpCount() < (long) suppressedParts + k - 1L;
    }

    private static <K> void applyRootGroupSuppression(
            List<K> nonEmptyRoots,
            Map<K, HierarchyNodeSdcInput<K>> nodeById,
            Map<K, List<K>> childrenByParent,
            Set<K> suppressed,
            int k,
            Comparator<K> keyComparator
    ) {
        if (nonEmptyRoots.isEmpty()) {
            return;
        }
        int numericWidth = 0;
        for (K rootId : nonEmptyRoots) {
            HierarchyNodeSdcInput<K> root = nodeById.get(rootId);
            if (root != null && root.rolledUpPositiveNumericCounts() != null) {
                numericWidth = Math.max(numericWidth, root.rolledUpPositiveNumericCounts().size());
            }
        }

        int suppressedCount = 0;
        long suppressedRowSum = 0L;
        long[] suppressedNumericSums = new long[numericWidth];
        List<SuppressionCandidate1D<K>> visibleRoots = new ArrayList<>();

        for (K rootId : nonEmptyRoots) {
            HierarchyNodeSdcInput<K> root = nodeById.get(rootId);
            if (root == null || root.rolledUpCount() <= 0L) {
                continue;
            }
            if (suppressed.contains(rootId)) {
                suppressedCount++;
                suppressedRowSum += root.rolledUpCount();
                addAlignedNumericCounts(suppressedNumericSums, root.rolledUpPositiveNumericCounts());
            } else {
                visibleRoots.add(new SuppressionCandidate1D<>(
                        rootId,
                        root.rolledUpCount(),
                        root.rolledUpPositiveNumericCounts()
                ));
            }
        }

        if (suppressedCount == 0) {
            return;
        }

        while (!visibleRoots.isEmpty()
                && needsComplementaryPartner(suppressedCount, suppressedRowSum, suppressedNumericSums, k, true)) {
            SuppressionCandidate1D<K> partner = visibleRoots.stream()
                    .min((left, right) -> {
                        int strengthCmp = Long.compare(left.effectiveStrength(), right.effectiveStrength());
                        if (strengthCmp != 0) {
                            return strengthCmp;
                        }
                        return keyComparator.compare(left.key(), right.key());
                    })
                    .orElse(null);
            if (partner == null) {
                break;
            }
            visibleRoots.remove(partner);
            markSubtreeSuppressed(partner.key(), childrenByParent, suppressed);
            suppressedCount++;
            suppressedRowSum += partner.rowCount();
            addAlignedNumericCounts(suppressedNumericSums, partner.positiveNumericCounts());
        }
    }

    private static boolean needsComplementaryPartner(
            int suppressedCount,
            long suppressedRowSum,
            long[] suppressedNumericSums,
            int k,
            boolean enforcePartitionGuard
    ) {
        if (suppressedCount <= 0) {
            return false;
        }
        if (suppressedCount == 1
                || suppressedRowSum < k
                || hasUnderprotectedNumericMetric(suppressedNumericSums, k)) {
            return true;
        }
        return enforcePartitionGuard && suppressedRowSum < (long) suppressedCount + k - 1L;
    }

    private static <K> List<K> computePostOrder(List<K> rootIds, Map<K, List<K>> childrenByParent) {
        List<K> result = new ArrayList<>();
        Set<K> visited = new LinkedHashSet<>();
        Map<K, Integer> state = new HashMap<>(); // 1 = visiting, 2 = done
        for (K rootId : rootIds) {
            if (visited.contains(rootId)) {
                continue;
            }
            List<K> stack = new ArrayList<>();
            stack.add(rootId);
            while (!stack.isEmpty()) {
                K current = stack.get(stack.size() - 1);
                Integer st = state.get(current);
                if (st == null) {
                    state.put(current, 1);
                    visited.add(current);
                    List<K> children = childrenByParent.get(current);
                    if (children != null) {
                        for (int i = children.size() - 1; i >= 0; i--) {
                            K child = children.get(i);
                            if (!state.containsKey(child)) {
                                stack.add(child);
                            }
                        }
                    }
                } else {
                    stack.remove(stack.size() - 1);
                    if (st == 1) {
                        state.put(current, 2);
                        result.add(current);
                    }
                }
            }
        }
        return result;
    }

    private static <K> void markSubtreeSuppressed(
            K rootId,
            Map<K, List<K>> childrenByParent,
            Set<K> suppressed
    ) {
        List<K> stack = new ArrayList<>();
        stack.add(rootId);
        Set<K> localVisited = new LinkedHashSet<>();
        while (!stack.isEmpty()) {
            K current = stack.remove(stack.size() - 1);
            if (!localVisited.add(current)) {
                continue;
            }
            suppressed.add(current);
            List<K> children = childrenByParent.get(current);
            if (children != null) {
                for (K child : children) {
                    if (!localVisited.contains(child)) {
                        stack.add(child);
                    }
                }
            }
        }
    }

    private static <K> int compareMultiDimStrength(
            MultiDimCellSdcInput<K> left,
            MultiDimCellSdcInput<K> right,
            Comparator<K> keyComparator
    ) {
        long leftStrength = effectiveStrength(left.rowCount(), left.positiveNumericCounts());
        long rightStrength = effectiveStrength(right.rowCount(), right.positiveNumericCounts());
        int strengthCmp = Long.compare(leftStrength, rightStrength);
        if (strengthCmp != 0) {
            return strengthCmp;
        }
        return keyComparator.compare(left.key(), right.key());
    }

    private static long effectiveStrength(long rowCount, List<Long> positiveNumericCounts) {
        long strength = rowCount;
        if (positiveNumericCounts != null) {
            for (Long num : positiveNumericCounts) {
                if (num != null && num > 0L && num < strength) {
                    strength = num;
                }
            }
        }
        return strength;
    }

    private static <K> int compareFallbackKeys(K left, K right) {
        if (Objects.equals(left, right)) {
            return 0;
        }
        if (left == null) {
            return -1;
        }
        if (right == null) {
            return 1;
        }
        return String.valueOf(left).compareTo(String.valueOf(right));
    }
}

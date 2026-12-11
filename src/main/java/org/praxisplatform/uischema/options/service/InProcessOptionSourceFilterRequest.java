package org.praxisplatform.uischema.options.service;

import org.praxisplatform.uischema.options.LookupFilterRequest;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-process option-source filter request used by {@link InProcessOptionSourceService}.
 */
public record InProcessOptionSourceFilterRequest(
        Map<String, Object> filter,
        List<LookupFilterRequest> filters,
        String search,
        String searchStrategy,
        String sort,
        Collection<Object> includeIds
) {

    private static final InProcessOptionSourceFilterRequest EMPTY = new InProcessOptionSourceFilterRequest(
            Map.of(),
            List.of(),
            null,
            null,
            null,
            List.of()
    );

    public InProcessOptionSourceFilterRequest {
        filter = filter == null || filter.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(filter));
        filters = filters == null ? List.of() : List.copyOf(filters);
        includeIds = includeIds == null ? List.of() : List.copyOf(includeIds);
    }

    /** Returns an empty filter request. */
    public static InProcessOptionSourceFilterRequest empty() {
        return EMPTY;
    }

    /** Creates a fluent builder for {@link InProcessOptionSourceFilterRequest}. */
    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<String, Object> filter = new LinkedHashMap<>();
        private List<LookupFilterRequest> filters = List.of();
        private String search;
        private String searchStrategy;
        private String sort;
        private Collection<Object> includeIds = List.of();

        private Builder() {
        }

        public Builder filter(Map<String, Object> filter) {
            this.filter.clear();
            if (filter != null) {
                this.filter.putAll(filter);
            }
            return this;
        }

        public Builder filterParam(String key, Object value) {
            if (key != null && !key.isBlank()) {
                this.filter.put(key.trim(), value);
            }
            return this;
        }

        public Builder filters(List<LookupFilterRequest> filters) {
            this.filters = filters == null ? List.of() : List.copyOf(filters);
            return this;
        }

        public Builder search(String search) {
            this.search = search;
            return this;
        }

        public Builder searchStrategy(String searchStrategy) {
            this.searchStrategy = searchStrategy;
            return this;
        }

        public Builder sort(String sort) {
            this.sort = sort;
            return this;
        }

        public Builder includeIds(Collection<Object> includeIds) {
            this.includeIds = includeIds == null ? List.of() : List.copyOf(includeIds);
            return this;
        }

        public InProcessOptionSourceFilterRequest build() {
            return new InProcessOptionSourceFilterRequest(filter, filters, search, searchStrategy, sort, includeIds);
        }
    }
}

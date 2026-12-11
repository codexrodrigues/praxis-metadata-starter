package org.praxisplatform.uischema.options.service;

import org.praxisplatform.uischema.options.LookupFilterRequest;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-process option-source by-ids reload request used by {@link InProcessOptionSourceService}.
 */
public record InProcessOptionSourceByIdsRequest(
        Map<String, Object> filter,
        List<LookupFilterRequest> filters,
        Collection<Object> ids
) {

    public InProcessOptionSourceByIdsRequest {
        filter = filter == null || filter.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(filter));
        filters = filters == null ? List.of() : List.copyOf(filters);
        ids = ids == null ? List.of() : List.copyOf(ids);
    }

    /** Creates a by-ids request without additional filter constraints. */
    public static InProcessOptionSourceByIdsRequest ofIds(Collection<Object> ids) {
        return new InProcessOptionSourceByIdsRequest(Map.of(), List.of(), ids);
    }

    /** Creates a fluent builder for {@link InProcessOptionSourceByIdsRequest}. */
    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<String, Object> filter = new LinkedHashMap<>();
        private List<LookupFilterRequest> filters = List.of();
        private Collection<Object> ids = List.of();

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

        public Builder ids(Collection<Object> ids) {
            this.ids = ids == null ? List.of() : List.copyOf(ids);
            return this;
        }

        public InProcessOptionSourceByIdsRequest build() {
            return new InProcessOptionSourceByIdsRequest(filter, filters, ids);
        }
    }
}

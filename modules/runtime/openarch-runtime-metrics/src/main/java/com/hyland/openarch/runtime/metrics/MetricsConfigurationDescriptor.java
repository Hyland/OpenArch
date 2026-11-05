/*
 * (C) Copyright 2013-2026 Hyland (https://www.hyland.com/).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.hyland.openarch.runtime.metrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricAttribute;
import io.dropwizard.metrics5.MetricFilter;
import io.dropwizard.metrics5.MetricName;

public class MetricsConfigurationDescriptor implements MetricFilter {

    protected static final String ALL_METRICS = "ALL";

    protected boolean isEnabled = true;

    public MetricsConfigurationDescriptor() {
    }

    public MetricsConfigurationDescriptor(boolean enabled, List<InstrumentDescriptor> instruments,
            List<String> allowedPrefixes, List<String> deniedPrefixes, List<String> deniedExpansions) {
        isEnabled = enabled;
        this.instruments = List.copyOf(instruments);
        filter.allowedPrefix = List.copyOf(allowedPrefixes);
        filter.deniedPrefix = List.copyOf(deniedPrefixes);
        filter.deniedExpansions = List.copyOf(deniedExpansions);
    }

    public static class InstrumentDescriptor {

        public InstrumentDescriptor() {
        }

        public InstrumentDescriptor(String name, boolean enabled) {
            this.name = name;
            isEnabled = enabled;
        }

        protected String name;

        protected boolean isEnabled = true;

        public String getId() {
            return name;
        }

        public boolean isEnabled() {
            return isEnabled;
        }
    }

    protected List<InstrumentDescriptor> instruments = new ArrayList<>();

    public static class FilterDescriptor {

        protected List<String> allowedPrefix = new ArrayList<>();

        protected List<String> deniedPrefix = new ArrayList<>();

        protected List<String> deniedExpansions = new ArrayList<>();

        public List<String> getAllowedPrefix() {
            return Collections.unmodifiableList(allowedPrefix);
        }

        public List<String> getDeniedPrefix() {
            return Collections.unmodifiableList(deniedPrefix);
        }

        public Set<MetricAttribute> getDeniedExpansions() {
            if (deniedExpansions.isEmpty()) {
                return Collections.emptySet();
            }
            return deniedExpansions.stream()
                                   .map(expansion -> MetricAttribute.valueOf(expansion.toUpperCase().strip()))
                                   .collect(Collectors.toSet());
        }
    }

    protected FilterDescriptor filter = new FilterDescriptor();

    public static String expandName(MetricName metric) {
        if (metric.getTags().isEmpty()) {
            return metric.getKey();
        }
        String name = metric.getKey();
        for (Map.Entry<String, String> entry : metric.getTags().entrySet()) {
            String key = "." + entry.getKey() + ".";
            String keyAndValue = key + entry.getValue() + ".";
            name = name.replace(key, keyAndValue);
        }
        return name;
    }

    @Override
    public boolean matches(MetricName name, Metric metric) {
        String expandedName = expandName(name);
        return filter.allowedPrefix.stream().anyMatch(f -> ALL_METRICS.equals(f) || expandedName.startsWith(f))
                || filter.deniedPrefix.stream().noneMatch(f -> ALL_METRICS.equals(f) || expandedName.startsWith(f));
    }

    public Set<MetricAttribute> getDeniedExpansions() {
        return filter.getDeniedExpansions();
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    public List<InstrumentDescriptor> getInstruments() {
        return instruments;
    }

}

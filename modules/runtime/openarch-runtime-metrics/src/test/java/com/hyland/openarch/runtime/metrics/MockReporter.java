/*
 * (C) Copyright 2020-2026 Hyland (https://www.hyland.com/).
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

import java.util.Set;
import java.util.Map;

import io.dropwizard.metrics5.MetricAttribute;
import io.dropwizard.metrics5.MetricFilter;
import io.dropwizard.metrics5.MetricRegistry;

/**
 * @since 11.1
 */
public class MockReporter implements MetricsReporter {

    private MetricFilter testFilter;

    private long testPollInterval;

    private Set<MetricAttribute> deniedExpansions;

    private Map<String, String> options;

    private int starts;

    private int stops;

    @Override
    public void init(long pollInterval, Map<String, String> options) {
        testPollInterval = pollInterval;
        this.options = Map.copyOf(options);
    }

    @Override
    public void start(MetricRegistry registry, MetricFilter filter, Set<MetricAttribute> deniedExpansions) {
        testFilter = filter;
        this.deniedExpansions = Set.copyOf(deniedExpansions);
        starts++;
    }

    @Override
    public void stop() {
        stops++;
    }

    public MetricFilter getFilterForTesting() {
        return testFilter;
    }

    public long getPollIntervalForTesting() {
        return testPollInterval;
    }

    public Set<MetricAttribute> getDeniedExpansions() {
        return deniedExpansions;
    }

    public Map<String, String> getOptions() {
        return options;
    }

    public int getStarts() {
        return starts;
    }

    public int getStops() {
        return stops;
    }
}

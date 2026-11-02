/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.runtime.cluster;

import static org.apache.commons.lang3.StringUtils.defaultIfBlank;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.common.xmap.registry.SingleRegistry;
import com.hyland.openarch.runtime.api.Framework;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

public class BasicClusterService implements ClusterService {

    private static final Logger log = LogManager.getLogger(BasicClusterService.class);

    /** Very early as other services depend on us. */
    public static final int APPLICATION_STARTED_ORDER = -1000;

    protected boolean enabled;

    protected String nodeId;

    protected static final Random RANDOM = new Random(); // NOSONAR (doesn't need cryptographic strength)

    private final NodeConfiguration nativeConfiguration;

    public BasicClusterService() {
        nativeConfiguration = null;
    }

    public BasicClusterService(boolean enabled, String nodeId) {
        nativeConfiguration = new NodeConfiguration(enabled, nodeId);
    }

    public int getApplicationStartedOrder() {
        return APPLICATION_STARTED_ORDER;
    }

    public void start() {
        if (nativeConfiguration != null) {
            setupNode(nativeConfiguration.enabled(), nativeConfiguration.nodeId());
        } else {
            setupFromContribution(getClusterNodeRegistry().<ClusterNodeDescriptor> getContribution().orElse(null));
        }
    }

    private SingleRegistry getClusterNodeRegistry() {
        return Framework.getRuntime()
                .getComponentManager()
                .<SingleRegistry> getExtensionPointRegistry(COMPONENT_NAME, XP_CONFIG)
                .orElseThrow(() -> new IllegalArgumentException("Unknown registry for extension point '%s--%s'".formatted(COMPONENT_NAME, XP_CONFIG)));
    }

    protected ClusterNodeDescriptor getClusterNodeContribution() {
        Optional<ClusterNodeDescriptor> descriptor = getClusterNodeRegistry().getContribution();
        return descriptor.orElseThrow(() -> new RepositoryException("No Cluster Config has been defined"));
    }

    protected void setupFromContribution(ClusterNodeDescriptor descr) {
        Boolean enabledProp = descr == null ? null : descr.getEnabled();
        String id = descr == null ? null : defaultIfBlank(descr.getName(), null);
        setupNode(enabledProp == null ? Framework.isBooleanPropertyTrue(CLUSTERING_ENABLED_OLD_PROP) : enabledProp,
                id == null ? Framework.getProperty(NODE_ID_OLD_PROP) : id);
    }

    private void setupNode(boolean enabled, String id) {
        this.enabled = enabled;
        if (isNotBlank(id)) {
            nodeId = id.trim();
        } else {
            long l;
            do {
                l = RANDOM.nextLong();
            } while (l < 0);
            nodeId = String.valueOf(l);
            if (enabled) {
                log.warn("Missing cluster node id configuration, please define it explicitly. "
                        + "Using random cluster node id instead: {}", nodeId);
            } else {
                log.info("Using random cluster node id: {}", nodeId);
            }
        }
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public String getNodeId() {
        return nodeId;
    }

    @Override
    public Map<String, Long> getCachesStatusPerNode() {
        return Map.of();
    }

    @Override
    public void updateCachesStatusPerNode(String nodeId, Long timestamp) {
        // Nothing to do in this implementation
    }

    @Override
    public void runAtomically(String key, Duration duration, Duration pollDelay, Runnable runnable) {
        runnable.run();
    }

    private record NodeConfiguration(boolean enabled, String nodeId) {
    }
}

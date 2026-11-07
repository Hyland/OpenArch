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
package com.hyland.openarch.ecm.core.repository;

import java.util.List;

import com.hyland.openarch.ecm.core.api.UnrestrictedSessionRunner;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.common.utils.DurationUtils;

/** Provides Framework services for legacy repository-service construction. */
public class LegacyRepositoryService extends RepositoryService {

    public LegacyRepositoryService(RepositoryManager manager, ClusterService cluster) {
        super(manager, cluster, DurationUtils.parsePositive(Framework.getProperty(CLUSTER_START_DURATION_PROP),
                CLUSTER_START_DURATION_DEFAULT), List.of(), Framework::loginSystem);
    }

    @Override
    protected void doInitRepositories() {
        RepositoryInitializationHandler handler = RepositoryInitializationHandler.getInstance();
        if (handler == null) {
            return;
        }
        for (String name : getRepositoryNames()) {
            new UnrestrictedSessionRunner(name) {
                @Override
                public void run() {
                    handler.initializeRepository(session);
                }
            }.runUnrestricted();
        }
    }
}

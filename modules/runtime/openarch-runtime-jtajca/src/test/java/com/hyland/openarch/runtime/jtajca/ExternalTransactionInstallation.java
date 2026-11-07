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
package com.hyland.openarch.runtime.jtajca;

import io.dropwizard.metrics5.MetricRegistry;

/** Simulates a transaction facility installed outside Spring's lifecycle leases. */
public class ExternalTransactionInstallation {

    public void activate(int timeoutSeconds, MetricRegistry metrics) {
        synchronized (RepositoryContainer.class) {
            if (RepositoryContainer.tm != null) {
                return;
            }
            var manager = RepositoryContainer.createTransactionManager(timeoutSeconds);
            var transaction = new RepositoryContainer.UserTransactionImpl(manager, metrics);
            RepositoryContainer.tm = manager;
            RepositoryContainer.tmRecoverable = RepositoryContainer.wrapTransactionManager(manager);
            RepositoryContainer.tmSynchRegistry = manager;
            RepositoryContainer.ut = transaction;
        }
    }

    public void deactivate() {
        RepositoryContainer.uninstall();
    }
}

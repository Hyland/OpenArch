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

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.transaction.TransactionManager;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.UserTransaction;

import io.dropwizard.metrics5.MetricRegistry;

/** Lifecycle lease for the existing process-wide imperative facility; transaction behavior is unchanged. */
public final class ImperativeTransactionFacility implements AutoCloseable {

    private static final Map<TransactionManager, Integer> OWNERS = new IdentityHashMap<>();

    private final TransactionManager manager;

    private final UserTransaction userTransaction;

    private final TransactionSynchronizationRegistry synchronizationRegistry;

    private final boolean owned;

    private final AtomicBoolean closed = new AtomicBoolean();

    private ImperativeTransactionFacility(TransactionManager manager, boolean owned) {
        this.manager = manager;
        userTransaction = RepositoryContainer.getUserTransaction();
        synchronizationRegistry = RepositoryContainer.tmSynchRegistry;
        this.owned = owned;
    }

    public static ImperativeTransactionFacility open(int timeoutSeconds) {
        if (timeoutSeconds <= 0) {
            throw new IllegalArgumentException("Transaction timeout must be positive");
        }
        return open(timeoutSeconds, LegacyTransactionRuntimeServices.getMetricRegistry());
    }

    public static ImperativeTransactionFacility open(int timeoutSeconds, MetricRegistry metrics) {
        if (timeoutSeconds <= 0) {
            throw new IllegalArgumentException("Transaction timeout must be positive");
        }
        Objects.requireNonNull(metrics, "metrics");
        synchronized (RepositoryContainer.class) {
            var manager = RepositoryContainer.getTransactionManager();
            if (manager == null) {
                var created = RepositoryContainer.createTransactionManager(timeoutSeconds);
                RepositoryContainer.tm = created;
                RepositoryContainer.tmRecoverable = RepositoryContainer.wrapTransactionManager(created);
                RepositoryContainer.tmSynchRegistry = created;
                RepositoryContainer.ut = new RepositoryContainer.UserTransactionImpl(created, metrics);
                manager = created;
                OWNERS.put(manager, 0);
            }
            boolean owned = OWNERS.containsKey(manager);
            if (owned) {
                OWNERS.put(manager, OWNERS.get(manager) + 1);
            }
            return new ImperativeTransactionFacility(manager, owned);
        }
    }

    public TransactionManager transactionManager() {
        return manager;
    }

    public UserTransaction userTransaction() {
        return userTransaction;
    }

    public TransactionSynchronizationRegistry synchronizationRegistry() {
        return synchronizationRegistry;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true) || !owned) {
            return;
        }
        synchronized (RepositoryContainer.class) {
            int remaining = OWNERS.get(manager) - 1;
            if (remaining > 0) {
                OWNERS.put(manager, remaining);
                return;
            }
            OWNERS.remove(manager);
            if (RepositoryContainer.getTransactionManager() == manager) {
                RepositoryContainer.uninstall();
            } else {
                RepositoryContainer.log.warn("Preserving an externally replaced imperative transaction facility");
            }
        }
    }
}

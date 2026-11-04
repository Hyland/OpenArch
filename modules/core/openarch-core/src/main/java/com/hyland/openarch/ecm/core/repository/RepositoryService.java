/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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

import static jakarta.servlet.http.HttpServletResponse.SC_SERVICE_UNAVAILABLE;
import static jakarta.transaction.Status.STATUS_COMMITTED;
import static jakarta.transaction.Status.STATUS_ROLLEDBACK;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import jakarta.transaction.Synchronization;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.commons.pool2.BaseKeyedPooledObjectFactory;
import org.apache.commons.pool2.KeyedObjectPool;
import org.apache.commons.pool2.PoolUtils;
import org.apache.commons.pool2.PooledObject;
import org.apache.commons.pool2.impl.DefaultPooledObject;
import org.apache.commons.pool2.impl.GenericKeyedObjectPool;
import org.apache.commons.pool2.impl.GenericKeyedObjectPoolConfig;
import com.hyland.openarch.ecm.core.api.DocumentNotFoundException;
import com.hyland.openarch.ecm.core.api.UnrestrictedSessionRunner;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.model.InternalSession;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

/**
 * Owns low-level repository instances and transaction-bound session pools.
 */
public class RepositoryService implements AutoCloseable {

    /** @since 11.1 */
    public static final String CLUSTER_START_DURATION_PROP = "com.hyland.openarch.repository.cluster.start.duration";

    /** @since 11.1 */
    public static final Duration CLUSTER_START_DURATION_DEFAULT = Duration.ofMinutes(1);

    private static final Logger log = LogManager.getLogger(RepositoryService.class);

    public static final String XP_REPOSITORY = "repository";

    private final Map<String, com.hyland.openarch.ecm.core.model.Repository> repositories = new ConcurrentHashMap<>();

    // for monitoring
    protected GenericKeyedObjectPool<String, InternalSession> basePool;

    protected PoolConfiguration poolConfig;

    protected KeyedObjectPool<String, InternalSession> pool;

    private final RepositoryManager repositoryManager;

    private final ClusterService clusterService;

    private final Duration clusterStartDuration;

    private final List<RepositoryContentInitializer> initializers;

    private final Supplier<LoginContext> systemLogin;

    private boolean started;

    protected RepositoryService() {
        repositoryManager = null;
        clusterService = null;
        clusterStartDuration = null;
        initializers = null;
        systemLogin = null;
    }

    public RepositoryService(RepositoryManager repositoryManager, ClusterService clusterService,
            Duration clusterStartDuration, List<RepositoryContentInitializer> initializers,
            Supplier<LoginContext> systemLogin) {
        this.repositoryManager = Objects.requireNonNull(repositoryManager);
        this.clusterService = Objects.requireNonNull(clusterService);
        this.clusterStartDuration = Objects.requireNonNull(clusterStartDuration);
        if (clusterStartDuration.isNegative() || clusterStartDuration.isZero()) {
            throw new IllegalArgumentException("Repository cluster startup duration must be positive");
        }
        this.initializers = List.copyOf(initializers);
        this.systemLogin = Objects.requireNonNull(systemLogin);
    }

    public void shutdown() {
        log.debug("Shutting down repository manager");
        var owned = List.copyOf(repositories.values());
        RuntimeException failure = null;
        for (var repository : owned) {
            try {
                repository.shutdown();
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else if (e != failure) {
                    failure.addSuppressed(e);
                }
            }
            repositories.clear();
        }
        if (failure != null) {
            throw failure;
        }
    }

    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        try {
            initPool();
            TransactionHelper.runInTransaction(this::doCreateRepositories);
        } catch (RuntimeException | Error e) {
            try {
                stop();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != e) {
                    e.addSuppressed(cleanup);
                }
            }
            throw e;
        }
    }

    @Override
    public void close() {
        stop();
    }

    public synchronized void stop() {
        if (!started) {
            return;
        }
        started = false;
        try {
            TransactionHelper.runInTransaction(this::shutdown);
        } catch (RuntimeException | Error e) {
            try {
                shutdownPool();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != e) {
                    e.addSuppressed(cleanup);
                }
            }
            throw e;
        }
        shutdownPool();
    }

    private RepositoryManager getRepositoryManager() {
        return repositoryManager == null ? getLegacyRepositoryManager() : repositoryManager;
    }

    protected RepositoryManager getLegacyRepositoryManager() {
        return Objects.requireNonNull(repositoryManager, "Repository manager is not configured");
    }

    protected void initPoolConfig() {
        PoolConfiguration poolConfig = null; // NOSONAR
        RepositoryManager repositoryManager = getRepositoryManager();
        if (repositoryManager != null) {
            Repository repo = repositoryManager.getDefaultRepository();
            if (repo != null) {
                poolConfig = repo.getPoolConfig();
            }
        }
        if (poolConfig == null) {
            poolConfig = new PoolConfiguration();
        }
        this.poolConfig = poolConfig;
    }

    protected void initPool() {
        initPoolConfig();
        GenericKeyedObjectPoolConfig<InternalSession> config = new GenericKeyedObjectPoolConfig<>();
        config.setMaxTotal(poolConfig.getMaxPoolSize());
        config.setMaxTotalPerKey(poolConfig.getMaxPoolSize());
        config.setMaxIdlePerKey(poolConfig.getMaxPoolSize());
        config.setMinIdlePerKey(poolConfig.getMinPoolSize());
        config.setMaxWaitMillis(poolConfig.getBlockingTimeoutMillis());
        basePool = new GenericKeyedObjectPool<>(new SessionFactory(), config);
        // use an eroding pool to avoid keeping idle sessions too long
        pool = PoolUtils.erodingPool(basePool);
    }

    protected void shutdownPool() {
        if (pool != null) {
            pool.close();
        } else if (basePool != null) {
            basePool.close();
        }
    }

    public void resetPool() {
        basePool.clear();
    }

    // for monitoring
    public GenericKeyedObjectPool<String, ?> getPool() {
        return basePool;
    }

    /**
     * Start a transaction and initialize repository content. Native repository fixtures call this after setup or
     * cleanup.
     *
     * @since 8.4
     */
    public void initRepositories() {
        TransactionHelper.runInTransaction(this::doInitRepositories);
    }

    /**
     * Creates all the repositories. Requires an active transaction.
     *
     * @since 9.3
     */
    protected void doCreateRepositories() {
        repositories.clear();
        for (String repositoryName : getRepositoryNames()) {
            RepositoryFactory factory = getFactory(repositoryName);
            if (factory == null) {
                continue;
            }
            createRepository(repositoryName, factory);
        }
    }

    protected void createRepository(String repositoryName, RepositoryFactory factory) {
        ClusterService service = clusterService == null ? getLegacyClusterService() : clusterService;
        Duration duration = clusterStartDuration == null ? getLegacyClusterStartDuration() : clusterStartDuration;
        Duration pollDelay = Duration.ofSeconds(1);
        service.runAtomically("start-repository-" + repositoryName, duration, pollDelay, () -> {
            com.hyland.openarch.ecm.core.model.Repository repository = (com.hyland.openarch.ecm.core.model.Repository) factory.call();
            repositories.put(repositoryName, repository);
        });
    }

    protected ClusterService getLegacyClusterService() {
        return Objects.requireNonNull(clusterService, "Cluster service is not configured");
    }

    protected Duration getLegacyClusterStartDuration() {
        return Objects.requireNonNull(clusterStartDuration, "Cluster start duration is not configured");
    }

    /**
     * Initializes all the repositories. Requires an active transaction.
     *
     * @since 9.3
     */
    protected void doInitRepositories() {
        if (initializers != null) {
            if (!initializers.isEmpty()) {
                for (String name : getRepositoryNames()) {
                    try (var login = Objects.requireNonNull(systemLogin.get(), "System login context must not be null")) {
                        initializers.forEach(initializer -> initializer.initialize(name));
                    }
                }
            }
            return;
        }
        // give up if no handler configured
        RepositoryInitializationHandler handler = RepositoryInitializationHandler.getInstance();
        if (handler == null) {
            return;
        }
        // invoke handlers
        for (String name : getRepositoryNames()) {
            initializeRepository(handler, name);
        }
    }

    protected void initializeRepository(final RepositoryInitializationHandler handler, String name) {
        new UnrestrictedSessionRunner(name) {
            @Override
            public void run() {
                handler.initializeRepository(session);
            }
        }.runUnrestricted();
    }

    /**
     * Gets a repository given its name.
     * <p>
     * Null is returned if no repository with that name was registered.
     *
     * @param repositoryName the repository name
     * @return the repository instance or null if no repository with that name was registered
     */
    public com.hyland.openarch.ecm.core.model.Repository getRepository(String repositoryName) {
        return repositories.get(repositoryName);
    }

    protected RepositoryFactory getFactory(String repositoryName) {
        RepositoryManager repositoryManager = getRepositoryManager();
        if (repositoryManager == null) {
            // tests with no high-level repository manager
            return null;
        }
        Repository repo = repositoryManager.getRepository(repositoryName);
        if (repo == null) {
            return null;
        }
        RepositoryFactory repositoryFactory = (RepositoryFactory) repo.getRepositoryFactory();
        if (repositoryFactory == null) {
            throw new NullPointerException("Missing repositoryFactory for repository: " + repositoryName);
        }
        return repositoryFactory;
    }

    public List<String> getRepositoryNames() {
        RepositoryManager repositoryManager = getRepositoryManager();
        return repositoryManager.getRepositoryNames();
    }

    public int getActiveSessionsCount() {
        return pool.getNumActive();
    }

    public int getActiveSessionsCount(String repositoryName) {
        return pool.getNumActive(repositoryName);
    }

    /**
     * Thread-local sessions allocated, per repository.
     */
    protected final Map<String, ThreadLocal<InternalSession>> SESSIONS = new ConcurrentHashMap<>(1);

    /**
     * Gets a session.
     * <p>
     * The session is first looked up in the current transaction, otherwise fetched from a pool.
     *
     * @param repositoryName the repository name
     * @return the session
     * @since 11.1
     */
    public InternalSession getSession(String repositoryName) {
        if (!TransactionHelper.isTransactionActiveOrMarkedRollback()) {
            throw new RepositoryException("Cannot use a session outside a transaction");
        }
        TransactionHelper.checkTransactionTimeout();
        ThreadLocal<InternalSession> threadSessions = SESSIONS.computeIfAbsent(repositoryName, r -> new ThreadLocal<>());
        InternalSession session = threadSessions.get();
        if (session == null) {
            if (!TransactionHelper.isTransactionActive()) {
                throw new RepositoryException("Cannot use a session when transaction is marked rollback-only");
            }
            session = getSessionFromPool(repositoryName, threadSessions::remove);
            threadSessions.set(session);
        }
        return session;
    }

    protected InternalSession getSessionFromPool(String repositoryName, Runnable cleanup) {
        InternalSession session;
        try {
            session = pool.borrowObject(repositoryName);
        } catch (NoSuchElementException e) {
            String err = String.format(
                    "Connection pool is fully used,"
                            + " consider increasing nuxeo.dbs.blocking-timeout-millis (currently %s)"
                            + " or nuxeo.dbs.max-pool-size (currently %s)",
                    poolConfig.getBlockingTimeoutMillis(), poolConfig.getMaxPoolSize());
            log.warn(err);
            throw new RepositoryException("Too many connections", e, SC_SERVICE_UNAVAILABLE);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            if (e instanceof InterruptedException) { // NOSONAR
                Thread.currentThread().interrupt();
            }
            throw new RepositoryException(e);
        }
        // register synchronization for transaction commit/rollback
        // and to return to pool and remove from thread-local at end of transaction
        TransactionHelper.registerSynchronization(new SessionSynchronization(session, cleanup));
        session.start();
        return session;
    }

    /** @since 11.1 */
    protected class SessionSynchronization implements Synchronization {

        protected final InternalSession session;

        protected final Runnable cleanup;

        protected SessionSynchronization(InternalSession session, Runnable cleanup) {
            this.session = session;
            this.cleanup = cleanup;
        }

        @Override
        public void beforeCompletion() {
            session.end();
        }

        @Override
        public void afterCompletion(int status) {
            boolean completedAbruptly = true;
            try {
                if (status == STATUS_COMMITTED) {
                    session.commit();
                } else if (status == STATUS_ROLLEDBACK) {
                    session.rollback();
                } else {
                    log.error("Unexpected afterCompletion status: {}", status);
                }
                completedAbruptly = false;
            } finally {
                try {
                    String repositoryName = session.getRepositoryName();
                    if (status == STATUS_COMMITTED && !completedAbruptly) {
                        pool.returnObject(repositoryName, session);
                    } else {
                        pool.invalidateObject(repositoryName, session);
                    }
                } catch (Exception e) {
                    if (e instanceof InterruptedException) { // NOSONAR
                        Thread.currentThread().interrupt();
                    }
                    log.error(e, e);
                } finally {
                    cleanup.run();
                }
            }
        }
    }

    /** @since 11.1 */
    protected class SessionFactory extends BaseKeyedPooledObjectFactory<String, InternalSession> {

        @Override
        public InternalSession create(String repositoryName) throws Exception {
            com.hyland.openarch.ecm.core.model.Repository repository = getRepository(repositoryName);
            if (repository == null) {
                throw new DocumentNotFoundException("No such repository: " + repositoryName);
            }
            return repository.getInternalSession();
        }

        @Override
        public PooledObject<InternalSession> wrap(InternalSession session) {
            return new DefaultPooledObject<>(session);
        }

        @Override
        public void destroyObject(String repositoryName, PooledObject<InternalSession> p) throws Exception {
            p.getObject().destroy();
        }
    }

}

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
package com.hyland.openarch.runtime.mongodb.quartz;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.SchedulerFactory;
import org.quartz.impl.DefaultThreadExecutor;
import org.quartz.impl.DirectSchedulerFactory;
import org.quartz.simpl.SimpleInstanceIdGenerator;
import org.quartz.simpl.SimpleThreadPool;
import org.quartz.spi.JobStore;
import org.quartz.spi.SchedulerPlugin;

import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.mongodb.WriteConcern;
import com.mongodb.client.MongoDatabase;
import com.novemberain.quartz.mongodb.MongoDBJobStore;
import com.novemberain.quartz.mongodb.db.ExternalMongoConnector;

/**
 * Builds the Mongo-backed Quartz store with the application's configured Mongo client. The store uses an external
 * connector so Quartz shutdown does not close the Spring-owned Mongo client.
 */
public class NativeMongoSchedulerFactory implements SchedulerFactory {

    private static final String SCHEDULER_PREFIX = "org.quartz.scheduler.";

    private static final String THREAD_POOL_PREFIX = "org.quartz.threadPool.";

    private static final String JOB_STORE_PREFIX = "org.quartz.jobStore.";

    private final Supplier<MongoDatabase> database;

    private final Properties properties;

    private final String schedulerName;

    private Scheduler scheduler;

    public NativeMongoSchedulerFactory(MongoDBConnectionService mongo, Properties properties, String schedulerName) {
        this(Objects.requireNonNull(mongo, "MongoDB connection service must not be null")::getDatabase,
                properties, schedulerName);
    }

    public NativeMongoSchedulerFactory(Supplier<MongoDatabase> database, Properties properties, String schedulerName) {
        this.database = Objects.requireNonNull(database, "MongoDB database supplier must not be null");
        this.properties = new Properties();
        this.properties.putAll(Objects.requireNonNull(properties, "Quartz properties must not be null"));
        this.schedulerName = Objects.requireNonNull(schedulerName, "Scheduler name must not be null");
    }

    @Override
    public synchronized Scheduler getScheduler() throws SchedulerException {
        if (scheduler == null) {
            createScheduler();
        }
        return scheduler;
    }

    @Override
    public Scheduler getScheduler(String name) throws SchedulerException {
        Scheduler current = getScheduler();
        return current.getSchedulerName().equals(name) ? current : null;
    }

    @Override
    public synchronized List<Scheduler> getAllSchedulers() throws SchedulerException {
        return scheduler == null ? List.of() : List.of(scheduler);
    }

    private void createScheduler() throws SchedulerException {
        int threadCount = intProperty(THREAD_POOL_PREFIX + "threadCount", 4);
        var threadPool = new SimpleThreadPool(threadCount, intProperty(THREAD_POOL_PREFIX + "threadPriority", 4));
        threadPool.setMakeThreadsDaemons(booleanProperty(THREAD_POOL_PREFIX + "makeThreadsDaemons", true));

        var ownedDatabase = Objects.requireNonNull(database.get(), "MongoDB connection service is not started");
        var jobStore = new MongoDBJobStore(new ExternalMongoConnector(
                WriteConcern.MAJORITY.withWTimeout(
                        intProperty(SCHEDULER_PREFIX + "mongoOptionWriteConcernTimeoutMillis", 5000),
                        TimeUnit.MILLISECONDS).withJournal(true),
                ownedDatabase));
        jobStore.setIsClustered(booleanProperty(JOB_STORE_PREFIX + "isClustered", true));
        jobStore.setCollectionPrefix(stringProperty(JOB_STORE_PREFIX + "collectionPrefix", "quartz"));
        jobStore.setJobDataAsBase64(booleanProperty(JOB_STORE_PREFIX + "jobDataAsBase64", false));
        jobStore.setCheckInErrorHandler(stringProperty(JOB_STORE_PREFIX + "checkInErrorHandler",
                "com.novemberain.quartz.mongodb.cluster.NoOpErrorHandler"));

        String instanceId = stringProperty(SCHEDULER_PREFIX + "instanceId", "AUTO");
        if ("AUTO".equalsIgnoreCase(instanceId)) {
            instanceId = new SimpleInstanceIdGenerator().generateInstanceId();
        }

        var schedulerThreads = new ArrayList<Thread>();
        try {
            DirectSchedulerFactory.getInstance().createScheduler(schedulerName, instanceId, threadPool,
                    new DefaultThreadExecutor() {
                        @Override
                        public void execute(Thread thread) {
                            schedulerThreads.add(thread);
                            String name = properties.getProperty(SCHEDULER_PREFIX + "threadName");
                            if (name != null) {
                                thread.setName(name);
                            }
                            if (properties.containsKey(SCHEDULER_PREFIX + "makeSchedulerThreadDaemon")) {
                                thread.setDaemon(booleanProperty(SCHEDULER_PREFIX + "makeSchedulerThreadDaemon", false));
                            }
                        }
                    }, jobStore, Map.<String, SchedulerPlugin>of(), null, 0, -1, -1, false,
                    null, 1, 0);
            scheduler = DirectSchedulerFactory.getInstance().getScheduler(schedulerName);
            // Quartz otherwise starts this thread before initializing its job store.
            schedulerThreads.forEach(Thread::start);
        } catch (SchedulerException | RuntimeException e) {
            if (scheduler == null) {
                shutdown(jobStore, threadPool, e);
            } else {
                try {
                    scheduler.shutdown(true);
                } catch (SchedulerException | RuntimeException closeFailure) {
                    e.addSuppressed(closeFailure);
                }
                scheduler = null;
            }
            if (e instanceof SchedulerException schedulerException) {
                throw schedulerException;
            }
            throw new SchedulerException("Could not initialize the native MongoDB Quartz scheduler", e);
        }
    }

    private void shutdown(JobStore jobStore, SimpleThreadPool threadPool, Throwable originalFailure) {
        try {
            jobStore.shutdown();
        } catch (RuntimeException closeFailure) {
            originalFailure.addSuppressed(closeFailure);
        }
        try {
            threadPool.shutdown(true);
        } catch (RuntimeException closeFailure) {
            originalFailure.addSuppressed(closeFailure);
        }
    }

    private String stringProperty(String key, String defaultValue) {
        return properties.getProperty(key, defaultValue);
    }

    private int intProperty(String key, int defaultValue) {
        String value = properties.getProperty(key);
        return value == null ? defaultValue : Integer.parseInt(value);
    }

    private boolean booleanProperty(String key, boolean defaultValue) {
        String value = properties.getProperty(key);
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }
}

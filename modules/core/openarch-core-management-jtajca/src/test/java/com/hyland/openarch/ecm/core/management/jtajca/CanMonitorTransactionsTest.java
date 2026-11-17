/*
 * (C) Copyright 2011-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.management.jtajca;

import static java.lang.Boolean.TRUE;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.MatcherAssert.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import jakarta.transaction.TransactionManager;
import javax.management.JMX;
import javax.management.MBeanServer;
import javax.management.ObjectName;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import com.hyland.openarch.runtime.transaction.TransactionHelper;

/**
 * @author matic
 */
@SpringJUnitConfig(JtajcaManagementTestConfiguration.class)
@TestPropertySource(properties = "spring.jmx.enabled=true")
// Release the process-wide transaction facility so later contexts use their own metrics registry.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class CanMonitorTransactionsTest {

    protected TransactionMonitor monitor;

    @Autowired
    protected TransactionManager tm;

    @Autowired
    protected MBeanServer server;

    protected ExecutorService executor;

    @BeforeEach
    public void injectExectutor() throws Exception {
        monitor = JMX.newMXBeanProxy(server, new ObjectName(TransactionMonitor.NAME), TransactionMonitor.class);
        executor = Executors.newSingleThreadExecutor();
        tm.begin();
    }

    @AfterEach
    public void shudownExecutor() throws Exception {
        try {
            if (executor != null) {
                executor.shutdownNow();
                assertThat(executor.awaitTermination(5, TimeUnit.SECONDS), is(true));
            }
        } finally {
            if (TransactionHelper.isTransactionActive()) {
                tm.rollback();
            }
        }
        assertThat(monitor.getActiveCount(), is(0L));
    }

    protected void begin() {
        try {
            tm.begin();
        } catch (Exception cause) {
            throw new RuntimeException("Cannot start new transacton", cause);
        }
    }

    protected void rollback() {
        try {
            tm.rollback();
        } catch (Exception cause) {
            throw new RuntimeException("Cannot rollback transaction", cause);
        }
    }

    protected void commit() {
        try {
            tm.commit();
        } catch (Exception cause) {
            throw new RuntimeException("Cannot commit transaction", cause);
        }
    }

    @Test
    public void isMonitorInstalled() {
        assertThat(monitor, notNullValue());
        monitor.getTotalCommits(); // throw exception is monitor not present
    }

    protected class TestTotalRollbacks implements Callable<Boolean> {

        @Override
        public Boolean call() {
            long activeCount = monitor.getActiveCount();
            long totalRollbacks = monitor.getTotalRollbacks();
            begin();
            try {
                assertThat(monitor.getActiveCount(), is(activeCount + 1));
            } finally {
                rollback();
            }
            assertThat(monitor.getActiveCount(), is(activeCount));
            assertThat(monitor.getTotalRollbacks(), is(totalRollbacks + 1));

            return TRUE;
        }

    }

    @Test
    public void isTotalRollbacksCorrect() throws InterruptedException, ExecutionException {
        assertThat(monitor.getActiveCount(), is(1L));
        FutureTask<Boolean> rollback = new FutureTask<>(new TestTotalRollbacks());
        executor.execute(rollback);
        assertThat(rollback.get(), is(TRUE));
    }

    protected class TestTotalCommits implements Callable<Boolean> {

        @Override
        public Boolean call() {
            long totalCommits = monitor.getTotalCommits();
            begin();
            try {
                commit();
            } finally {
                if (TransactionHelper.isTransactionActive()) {
                    rollback();
                }
            }
            assertThat(monitor.getTotalCommits(), is(totalCommits + 1));
            return TRUE;
        }

    }

    @Test
    public void isTotalCommitsCorrect() throws InterruptedException, ExecutionException {
        FutureTask<Boolean> commit = new FutureTask<>(new TestTotalCommits());
        executor.execute(commit);
        assertThat(commit.get(), is(TRUE));
    }

    protected class TestCollectStatistics implements Callable<Boolean> {

        @Override
        public Boolean call() {
            List<TransactionStatistics> stats = monitor.getActiveStatistics();
            long count = stats.size();
            begin();
            try {
                stats = monitor.getActiveStatistics();
                assertThat((long) stats.size(), is(count + 1));
                commit();
                stats = monitor.getActiveStatistics();
                assertThat((long) stats.size(), is(count));
            } finally {
                if (TransactionHelper.isTransactionActive()) {
                    rollback();
                }
            }

            return TRUE;
        }

    }

    @Test
    public void isActiveStatisticsCollected() throws InterruptedException, ExecutionException {
        FutureTask<Boolean> task = new FutureTask<>(new TestCollectStatistics());
        executor.execute(task);
        assertThat(task.get(), is(TRUE));
    }

}

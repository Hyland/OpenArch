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
package com.hyland.openarch.ecm.core.management.jtajca;

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import javax.management.MBeanServer;
import javax.management.JMX;
import javax.management.MBeanServerFactory;
import javax.management.ObjectName;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jmx.export.MBeanExporter;

import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.management.jtajca.config.CoreManagementAutoConfiguration;
import com.hyland.openarch.ecm.core.management.jtajca.internal.DefaultCoreSessionMonitor;
import com.hyland.openarch.ecm.core.management.jtajca.internal.DefaultTransactionMonitor;
import com.hyland.openarch.ecm.core.management.jtajca.internal.RepositoryPoolMonitoring;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

class CoreManagementTest {

    @Test
    void repeatedLifecycleCallsKeepSingleRegistrationsAndRestartMonitoring() throws Exception {
        var server = MBeanServerFactory.newMBeanServer("integration");
        var sessionName = new ObjectName(CoreSessionMonitor.NAME);
        var transactionName = new ObjectName(TransactionMonitor.NAME);
        var poolName = Defaults.instance.objectName(ConnectionPoolMonitor.class, "repository/integration");
        var registry = new MetricRegistry();
        runner(server).withBean(MetricRegistry.class, () -> registry).run(context -> {
            assertThat(context).hasNotFailed();
            var sessions = context.getBean(DefaultCoreSessionMonitor.class);
            var transactions = context.getBean(DefaultTransactionMonitor.class);
            var pools = context.getBean(RepositoryPoolMonitoring.class);
            var gaugeName = MetricName.build("nuxeo.repositories.sessions");
            var gauge = registry.getGauges().get(gaugeName);
            sessions.install();
            transactions.install();
            pools.start();
            assertThat(registry.getGauges().get(gaugeName)).isSameAs(gauge);
            assertThat(transactions.getEnabled()).isTrue();
            sessions.uninstall();
            transactions.uninstall();
            pools.stop();
            sessions.stop();
            transactions.stop();
            pools.stop();
            assertThat(server.isRegistered(sessionName)).isFalse();
            assertThat(server.isRegistered(transactionName)).isFalse();
            assertThat(server.isRegistered(poolName)).isFalse();
            assertThat(registry.getGauges()).doesNotContainKey(gaugeName);
            assertThat(transactions.getEnabled()).isFalse();
            sessions.start();
            transactions.start();
            pools.start();
            assertThat(server.isRegistered(sessionName)).isTrue();
            assertThat(server.isRegistered(transactionName)).isTrue();
            assertThat(server.isRegistered(poolName)).isTrue();
            assertThat(registry.getGauges().get(gaugeName)).isNotSameAs(gauge);
            assertThat(transactions.getEnabled()).isTrue();
        });
        assertThat(server.isRegistered(sessionName)).isFalse();
        assertThat(server.isRegistered(transactionName)).isFalse();
        assertThat(server.isRegistered(poolName)).isFalse();
    }

    @Test
    void springJmxExportsRealSessionPoolAndTransactionMonitorsAndReleasesThem() throws Exception {
        var server = MBeanServerFactory.newMBeanServer("integration");
        var sessionName = new ObjectName(CoreSessionMonitor.NAME);
        var transactionName = new ObjectName(TransactionMonitor.NAME);
        var poolName = Defaults.instance.objectName(ConnectionPoolMonitor.class, "repository/integration");
        var registry = new MetricRegistry();
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            runner(server).withBean(MetricRegistry.class, () -> registry).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBean(MBeanServer.class)).isSameAs(server);
                assertThat(server.isRegistered(sessionName)).isTrue();
                assertThat(server.isRegistered(transactionName)).isTrue();
                assertThat(server.isRegistered(poolName)).isTrue();
                assertThat(server.queryNames(new ObjectName("com.hyland.openarch.ecm.core.management.jtajca:*"), null))
                        .containsExactlyInAnyOrder(sessionName, transactionName, poolName);
                var sessions = context.getBean(CoreSessionService.class);
                int baseline = sessions.getNumberOfOpenCoreSessions();
                var session = sessions.createCoreSession("integration", new SystemPrincipal());
                var sessionsProxy = JMX.newMXBeanProxy(server, sessionName, CoreSessionMonitor.class);
                assertThat(sessionsProxy.getCount()).isEqualTo(baseline);
                var transactions = context.getBean(TransactionMonitor.class);
                long commits = transactions.getTotalCommits();
                try (var login = context.getBean(LoginService.class).loginSystem()) {
                    TransactionHelper.runInTransaction(() -> {
                        assertThat(transactions.getActiveCount()).isEqualTo(1);
                        assertThat(transactions.getActiveStatistics()).hasSize(1);
                        session.createDocumentModel("/", "managed", "SysFolder").create();
                        session.save();
                        assertThat(sessionsProxy.getCount()).isEqualTo(baseline + 1);
                        assertThat(registry.getGauges().get(MetricName.build("nuxeo.repositories.sessions")).getValue())
                                .isEqualTo(baseline + 1);
                    });
                    assertThat(transactions.getTotalCommits()).isEqualTo(commits + 1);
                    assertThat(server.getAttribute(transactionName, "TotalCommits")).isEqualTo(commits + 1);
                    assertThat(transactions.getLastCommittedStatistics()).isNotNull();
                    long rollbacks = transactions.getTotalRollbacks();
                    TransactionHelper.runInTransaction(TransactionHelper::setTransactionRollbackOnly);
                    assertThat(transactions.getTotalRollbacks()).isEqualTo(rollbacks + 1);
                    assertThat(transactions.getLastRollbackedStatistics()).isNotNull();
                    assertThat(server.getAttribute(poolName, "ConnectionCount")).isInstanceOf(Integer.class);
                }
            });
            assertThat(server.isRegistered(sessionName)).isFalse();
            assertThat(server.isRegistered(transactionName)).isFalse();
            assertThat(server.isRegistered(poolName)).isFalse();
            assertThat(registry.getGauges()).doesNotContainKey(MetricName.build("nuxeo.repositories.sessions"));
            assertThat(registry.getGauges().keySet()).noneSatisfy(name ->
                    assertThat(name.getKey()).startsWith("nuxeo.repositories.repository.connection."));
            shared.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void failedSessionMonitorStartPreservesForeignGaugeAndCanBeRetried(boolean jmxEnabled) throws Exception {
        var server = MBeanServerFactory.newMBeanServer("retry");
        var exporter = new MBeanExporter();
        exporter.setServer(server);
        var registry = new MetricRegistry();
        var name = MetricName.build("nuxeo.repositories.sessions");
        Gauge<Integer> supplied = () -> 42;
        registry.register(name, supplied);
        var monitor = new DefaultCoreSessionMonitor(
                mock(CoreSessionService.class), registry, jmxEnabled ? exporter : null);
        assertThatThrownBy(monitor::start).isInstanceOf(IllegalArgumentException.class);
        monitor.stop();
        assertThat(server.isRegistered(new ObjectName(CoreSessionMonitor.NAME))).isFalse();
        assertThat(registry.getGauges().get(name)).isSameAs(supplied);
        registry.remove(name);
        monitor.start();
        assertThat(server.isRegistered(new ObjectName(CoreSessionMonitor.NAME))).isEqualTo(jmxEnabled);
        monitor.stop();
        assertThat(registry.getGauges()).doesNotContainKey(name);
    }

    @Test
    void startupMetricConflictUnregistersOnlyTheAttemptedMBean() throws Exception {
        var server = MBeanServerFactory.newMBeanServer("integration");
        var registry = new MetricRegistry();
        Gauge<Integer> supplied = () -> 42;
        var name = MetricName.build("nuxeo.repositories.sessions");
        registry.register(name, supplied);
        runner(server).withBean(MetricRegistry.class, () -> registry).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .hasStackTraceContaining("nuxeo.repositories.sessions");
        });
        assertThat(server.isRegistered(new ObjectName(CoreSessionMonitor.NAME))).isFalse();
        assertThat(registry.getGauges().get(name)).isSameAs(supplied);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "false")
    void repositoryAndTransactionMetricsRemainLiveWithoutJmx(String jmxEnabled) {
        var registry = new MetricRegistry();
        var runner = runner().withBean(MetricRegistry.class, () -> registry);
        if (jmxEnabled != null) {
            runner = runner.withPropertyValues("spring.jmx.enabled=" + jmxEnabled);
        }
        var sessionGauge = MetricName.build("nuxeo.repositories.sessions");
        var countGauge = MetricName.build("nuxeo", "repositories", "repository", "connection", "count")
                .tagged("repository", "repository/integration");
        var idleGauge = MetricName.build("nuxeo", "repositories", "repository", "connection", "idle")
                .tagged("repository", "repository/integration");
        var killedGauge = MetricName.build("nuxeo", "repositories", "repository", "connection", "killed")
                .tagged("repository", "repository/integration");
        runner.run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(MBeanServer.class)
                    .doesNotHaveBean(MBeanExporter.class).doesNotHaveBean(TransactionMonitor.class);
            assertThat(registry.getGauges()).containsOnlyKeys(sessionGauge, countGauge, idleGauge, killedGauge);
            var sessions = context.getBean(CoreSessionService.class);
            int baseline = sessions.getNumberOfOpenCoreSessions();
            var session = sessions.createCoreSession("integration", new SystemPrincipal());
            var concurrency = registry.getCounters().get(MetricName.build("nuxeo", "transactions", "concurrency"));
            var rollbacks = registry.getCounters().get(MetricName.build("nuxeo", "transactions", "rollbacks"));
            var timer = registry.getTimers().get(MetricName.build("nuxeo", "transactions", "timer"));
            long initialTransactions = timer.getCount();
            long initialRollbacks = rollbacks.getCount();
            try (var login = context.getBean(LoginService.class).loginSystem()) {
                TransactionHelper.runInTransaction(() -> {
                    session.createDocumentModel("/", "without-jmx", "SysFolder").create();
                    session.save();
                    assertThat(registry.getGauges().get(sessionGauge).getValue()).isEqualTo(baseline + 1);
                    assertThat(((Number) registry.getGauges().get(countGauge).getValue()).intValue())
                            .isGreaterThanOrEqualTo(1);
                    assertThat(concurrency.getCount()).isEqualTo(1);
                });
                assertThat(concurrency.getCount()).isZero();
                assertThat(timer.getCount()).isEqualTo(initialTransactions + 1);
                assertThat(registry.getGauges().get(sessionGauge).getValue()).isEqualTo(baseline);
                assertThat(registry.getGauges().get(idleGauge).getValue())
                        .isEqualTo(registry.getGauges().get(countGauge).getValue());
                TransactionHelper.runInTransaction(TransactionHelper::setTransactionRollbackOnly);
                assertThat(rollbacks.getCount()).isEqualTo(initialRollbacks + 1);
                assertThat(timer.getCount()).isEqualTo(initialTransactions + 2);
            }
        });
        assertThat(registry.getGauges()).doesNotContainKeys(sessionGauge, countGauge, idleGauge, killedGauge);
    }

    @Test
    void disabledJmxDoesNotUseAnExplicitExporter() {
        var exporter = mock(MBeanExporter.class);
        runner().withBean(MBeanExporter.class, () -> exporter).withPropertyValues("spring.jmx.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(CoreSessionMonitor.class)
                        .hasSingleBean(RepositoryPoolMonitoring.class).doesNotHaveBean(MBeanServer.class));
        verify(exporter, never()).addExcludedBean(anyString());
        verify(exporter, never()).registerManagedResource(any(), any(ObjectName.class));
        verify(exporter, never()).unregisterManagedResource(any(ObjectName.class));
    }

    @Test
    void explicitBootServerSelectionDoesNotPublishToAnotherAvailableServer() throws Exception {
        var first = MBeanServerFactory.newMBeanServer("first");
        var selected = MBeanServerFactory.newMBeanServer("selected");
        var name = new ObjectName(CoreSessionMonitor.NAME);
        runner(first).withBean("selectedServer", MBeanServer.class, () -> selected)
                .withPropertyValues("spring.jmx.server=selectedServer").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(MBeanExporter.class).getServer()).isSameAs(selected);
                    assertThat(selected.isRegistered(name)).isTrue();
                    assertThat(first.isRegistered(name)).isFalse();
                });
        assertThat(selected.isRegistered(name)).isFalse();
    }

    private ApplicationContextRunner runner(MBeanServer server) {
        return runner().withBean("mbeanServer", MBeanServer.class, () -> server)
                .withPropertyValues("spring.jmx.enabled=true");
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(ImperativeTransactionAutoConfiguration.class, SpringRepositoryTestConfiguration.class,
                        Storage.class)
                .withConfiguration(AutoConfigurations.of(CoreManagementAutoConfiguration.class));
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new DBSRepositoryConfiguration();
                descriptor.name = "integration";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("integration", "Integration managed repository", true, false, factory, new PoolConfiguration());
        }
    }
}

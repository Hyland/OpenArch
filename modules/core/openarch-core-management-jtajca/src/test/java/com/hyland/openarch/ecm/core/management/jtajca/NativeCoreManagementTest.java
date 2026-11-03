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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import javax.management.MBeanServer;
import javax.management.JMX;
import javax.management.MBeanServerDelegate;
import javax.management.MBeanServerFactory;
import javax.management.ObjectName;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.management.jtajca.config.NativeCoreManagementAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.storage.mem.MemRepositoryDescriptor;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.management.ServerLocator;
import com.hyland.openarch.runtime.management.MBeanServerLocator;
import com.hyland.openarch.runtime.management.ManagementRuntimeException;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

class NativeCoreManagementTest {

    @BeforeEach
    void initializeExistingImperativeFacilityClassBeforeGlobalGuards() {
        assertThat(Framework.isInitialized()).isFalse();
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
    }

    @Test
    void nativeSpringJmxExportsRealSessionPoolAndTransactionMonitorsAndReleasesThem() throws Exception {
        var server = MBeanServerFactory.newMBeanServer("native");
        var sessionName = new ObjectName(CoreSessionMonitor.NAME);
        var transactionName = new ObjectName(TransactionMonitor.NAME);
        var poolName = Defaults.instance.objectName(ConnectionPoolMonitor.class, "repository/native");
        var registry = new MetricRegistry();
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            runner(server).withBean(MetricRegistry.class, () -> registry).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBean(ServerLocator.class).lookupServer()).isSameAs(server);
                assertThat(server.isRegistered(sessionName)).isTrue();
                assertThat(server.isRegistered(transactionName)).isTrue();
                assertThat(server.isRegistered(poolName)).isTrue();
                assertThat(server.queryNames(new ObjectName("com.hyland.openarch.ecm.core.management.jtajca:*"), null))
                        .containsExactlyInAnyOrder(sessionName, transactionName, poolName);
                var sessions = context.getBean(CoreSessionService.class);
                int baseline = sessions.getNumberOfOpenCoreSessions();
                var session = sessions.createCoreSession("native", new SystemPrincipal());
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
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
    }

    @Test
    void startupMetricConflictUnregistersOnlyTheAttemptedNativeMBean() throws Exception {
        var server = MBeanServerFactory.newMBeanServer("native");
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

    @Test
    void disabledJmxDoesNotConstructServersExportersOrMonitors() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(NativeCoreManagementAutoConfiguration.class))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(MBeanServer.class)
                        .doesNotHaveBean(MBeanExporter.class).doesNotHaveBean(CoreSessionMonitor.class));
    }

    @Test
    void explicitBootServerSelectionDoesNotPublishToAnotherAvailableServer() throws Exception {
        var first = MBeanServerFactory.newMBeanServer("first");
        var selected = MBeanServerFactory.newMBeanServer("selected");
        var name = new ObjectName(CoreSessionMonitor.NAME);
        runner(first).withBean("selectedServer", MBeanServer.class, () -> selected)
                .withPropertyValues("spring.jmx.server=selectedServer").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(ServerLocator.class).lookupServer()).isSameAs(selected);
                    assertThat(selected.isRegistered(name)).isTrue();
                    assertThat(first.isRegistered(name)).isFalse();
                });
        assertThat(selected.isRegistered(name)).isFalse();
    }

    @Test
    void scopedLocatorCannotResolveAnotherContextsMBean() throws Exception {
        var first = MBeanServerFactory.createMBeanServer("first");
        try {
            var second = MBeanServerFactory.newMBeanServer("second");
            var name = new ObjectName("native:type=Peer");
            first.registerMBean(new MBeanServerDelegate(), name);
            var firstLocator = new MBeanServerLocator(first);
            var secondLocator = new MBeanServerLocator(second);
            assertThat(firstLocator.lookupServer(name)).isSameAs(first);
            assertThat(secondLocator.lookupServer("first")).isSameAs(second);
            assertThatThrownBy(() -> secondLocator.lookupServer(name)).isInstanceOf(ManagementRuntimeException.class);
        } finally {
            MBeanServerFactory.releaseMBeanServer(first);
        }
    }

    private ApplicationContextRunner runner(MBeanServer server) {
        return new ApplicationContextRunner().withUserConfiguration(ImperativeTransactionAutoConfiguration.class,
                NativeRepositoryTestConfiguration.class, Storage.class)
                .withConfiguration(AutoConfigurations.of(NativeCoreManagementAutoConfiguration.class))
                .withBean("mbeanServer", MBeanServer.class, () -> server).withPropertyValues("spring.jmx.enabled=true");
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "native";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("native", "Native managed repository", true, false, factory, new PoolConfiguration());
        }
    }
}

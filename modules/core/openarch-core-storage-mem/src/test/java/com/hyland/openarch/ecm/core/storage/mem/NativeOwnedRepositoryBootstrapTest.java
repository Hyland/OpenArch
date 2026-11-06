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
package com.hyland.openarch.ecm.core.storage.mem;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.concurrent.atomic.AtomicReference;
import java.util.Map;
import java.io.IOException;
import javax.security.auth.login.LoginException;

import jakarta.transaction.TransactionManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.core.io.DefaultResourceLoader;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.config.NativeCoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobProvider;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeOwnedRepositoryBootstrapTest {

    @Test
    void contextBootstrapsOwnsAndStopsARealRepositoryAndImperativeFacilityWithoutLegacyTestActivation() {
        assertThat(Framework.isInitialized()).isFalse();
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
        try (var legacy = mockStatic(Framework.class)) {
            new ApplicationContextRunner().withUserConfiguration(ImperativeTransactionAutoConfiguration.class,
                    NativeRepositoryTestConfiguration.class, Storage.class).run(context -> {
                        assertThat(context).hasNotFailed().hasBean("imperativeTransactionFacility");
                        assertThat(context).doesNotHaveBean("existingImperativeTransactionManager");
                        assertThat(context.getBean(TransactionManager.class))
                                .isSameAs(RepositoryContainer.getTransactionManager());
                        try (var login = context.getBean(LoginService.class).loginSystem()) {
                            var session = context.getBean(CoreSessionAccess.class).getSession("native");
                            var id = new AtomicReference<String>();
                            TransactionHelper.runInTransaction(() -> {
                                var document = session.createDocumentModel("/", "owned-bootstrap", "SysFolder");
                                document.create();
                                document.setPropertyValue(SYS_TITLE, "committed");
                                session.save();
                                id.set(document.getId());
                            });
                            var ref = new IdRef(id.get());
                            TransactionHelper.startTransaction();
                            try {
                                session.getDocument(ref).setPropertyValue(SYS_TITLE, "rolled back");
                                session.save();
                            } finally {
                                TransactionHelper.setTransactionRollbackOnly();
                                TransactionHelper.commitOrRollbackTransaction();
                            }
                            TransactionHelper.runInTransaction(() -> assertThat(
                                    session.getDocument(ref).getPropertyValue(SYS_TITLE)).isEqualTo("committed"));
                        }
                    });
            assertThat(RepositoryContainer.getTransactionManager()).isNull();
            legacy.verifyNoInteractions();
        }
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void standardSpringApplicationBootsTheProductionCoreAssemblyAndStoresRealDocumentBlobsWithoutTestInfrastructure()
            throws Exception {
        assertThat(Framework.isInitialized()).isFalse();
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
            try (var runtimeFilteredClassLoader = new FilteredClassLoader("org.osgi", "com.hyland.openarch.osgi",
                    "com.hyland.openarch.runtime.osgi", "com.hyland.openarch.runtime.api.Framework",
                    "com.hyland.openarch.runtime.api.ServiceProvider",
                    "com.hyland.openarch.runtime.api.DefaultServiceProvider",
                    "com.hyland.openarch.runtime.api.login.LegacyLoginServiceComponent",
                    "com.hyland.openarch.runtime.api.login.PrincipalFactoryDescriptor",
                    "com.hyland.openarch.runtime.springboot", "com.hyland.openarch.runtime.model");
                    var legacy = mockStatic(Framework.class);
                    var context = new SpringApplicationBuilder(Application.class)
                            .resourceLoader(new DefaultResourceLoader(runtimeFilteredClassLoader))
                            .web(WebApplicationType.NONE)
                            .registerShutdownHook(false).run()) {
                assertThat(context.containsBean("openArchRuntimeApplication")).isFalse();
                assertThat(context.containsBean("springRuntimeServiceProvider")).isFalse();
                assertThat(context.containsBean("bootstrapModel")).isTrue();
            assertThat(context.containsBean("imperativeTransactionFacility")).isTrue();
            assertThat(context.containsBean("existingImperativeTransactionManager")).isFalse();
            try (var login = context.getBean(LoginService.class).loginSystem()) {
                var session = context.getBean(CoreSessionAccess.class).getSession("default");
                var id = new AtomicReference<String>();
                TransactionHelper.runInTransaction(() -> {
                    var document = session.createDocumentModel("/", "boot-file", "SysFile");
                    document.create();
                    document.setPropertyValue(SYSFILE_BLOB, new StringBlob("native Spring Boot content"));
                    session.save();
                    id.set(document.getId());
                });
                TransactionHelper.runInTransaction(() -> {
                    Blob blob = (Blob) session.getDocument(new IdRef(id.get())).getPropertyValue(SYSFILE_BLOB);
                    try {
                        assertThat(blob.getString()).isEqualTo("native Spring Boot content");
                    } catch (IOException e) {
                        throw new AssertionError(e);
                    }
                });
            }
            context.close();
            legacy.verifyNoInteractions();
        }
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
        assertThat(Framework.isInitialized()).isFalse();
    }

    @SpringBootConfiguration(proxyBeanMethods = false)
    @ImportAutoConfiguration(NativeCoreServicesAutoConfiguration.class)
    static class Application {
        @Bean
        PrincipalFactory principalFactory() {
            return name -> {
                throw new LoginException("Only system login is enabled in this boot fixture");
            };
        }

        @Bean
        LoginServiceImpl loginService(PrincipalFactory principals) {
            return new LoginServiceImpl(principals);
        }

        @Bean
        BlobProviderConfiguration documentBlobs(BlobStoreServices stores) {
            return new BlobProviderConfiguration("default", () -> new InMemoryBlobProvider(stores), Map.of());
        }

        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "default";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("default", "Native Boot application repository", true, false, factory,
                    new PoolConfiguration());
        }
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
            return new Repository("native", "Native owned bootstrap repository", true, false, factory,
                    new PoolConfiguration());
        }
    }
}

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
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.concurrent.atomic.AtomicReference;

import jakarta.transaction.TransactionManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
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

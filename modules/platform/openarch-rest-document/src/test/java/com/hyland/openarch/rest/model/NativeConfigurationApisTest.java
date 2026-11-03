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
package com.hyland.openarch.rest.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mockStatic;

import java.util.Map;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.NativeCoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.storage.mem.MemRepositoryDescriptor;
import com.hyland.openarch.rest.security.ExternalUserRelationsSecurityPolicyAPI;
import com.hyland.openarch.rest.model.validation.ModelValidator;
import com.hyland.openarch.rest.security.SecurityPolicyAPI;
import com.hyland.openarch.rest.security.SecurityPolicyConfigMapper;
import com.hyland.openarch.rest.security.SecurityPolicyManager;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import tools.jackson.databind.ObjectMapper;

class NativeConfigurationApisTest {

    @Test
    void modelPatchAndSecurityReadsWritesUseNativeServicesAndKeepRepositoryChecksAndHiddenPolicies() {
        try (var legacy = mockStatic(Framework.class)) {
            new ApplicationContextRunner().withUserConfiguration(Storage.class, ModelManager.class, ModelAPI.class,
                    ModelValidator.class, SecurityPolicyManager.class, SecurityPolicyAPI.class,
                    SecurityPolicyConfigMapper.class, ExternalUserRelationsSecurityPolicyAPI.class)
                    .withConfiguration(AutoConfigurations.of(NativeCoreServicesAutoConfiguration.class))
                    .withBean(ObjectMapper.class, ObjectMapper::new).run(context -> {
                        assertThat(context).hasNotFailed();
                        var model = context.getBean(ModelAPI.class);
                        assertThat(model.doGet("native").getStatusCode().value()).isEqualTo(200);
                        assertThat(model.doGetV2("native").getBody()).isNotNull();
                        var manager = context.getBean(ModelManager.class);
                        String patch = "[{\"op\":\"add\",\"path\":\"/primaryTypes/NativeNote\","
                                + "\"value\":{\"extends\":\"SysFolder\"}}]";
                        manager.applyPatch("native", patch, true);
                        assertThat(manager.getContentModel("native").primaryTypes()).doesNotContainKey("NativeNote");
                        manager.applyPatch("native", patch, false);
                        assertThat(manager.getContentModel("native").primaryTypes()).containsKey("NativeNote");
                        try (var login = context.getBean(LoginService.class).loginSystem()) {
                            TransactionHelper.runInTransaction(() -> {
                                var session = context.getBean(CoreSessionAccess.class).getSession("native");
                                var document = session.createDocumentModel("/", "native-note", "NativeNote");
                                document.create();
                                session.save();
                                assertThat(document.getType()).isEqualTo("NativeNote");
                            });
                        }
                        var security = context.getBean(SecurityPolicyAPI.class);
                        assertThat(security.doGet("native")).doesNotContainKeys("acl", "lock", "retention");
                        assertThat(security.doGetV2("native")).isNotNull();
                        context.getBean(SecurityPolicyManager.class).put("native", false, Map.of());
                        assertThat(security.doGet("native")).doesNotContainKeys("acl", "lock", "retention");
                        assertThat(assertThrows(RepositoryException.class, () -> model.doGet("missing")).getStatusCode())
                                .isEqualTo(404);
                        var relations = context.getBean(ExternalUserRelationsSecurityPolicyAPI.class);
                        assertThat(assertThrows(RepositoryException.class,
                                () -> relations.doGet("native", "missing")).getStatusCode()).isEqualTo(404);
                    });
            legacy.verifyNoInteractions();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        PrincipalFactory principalFactory() {
            return name -> {
                throw new LoginException("Only system login is enabled in this fixture");
            };
        }

        @Bean
        LoginServiceImpl loginService(PrincipalFactory principals) {
            return new LoginServiceImpl(principals);
        }

        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "native";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("native", "Native configuration API repository", true, false, factory,
                    new PoolConfiguration());
        }
    }
}

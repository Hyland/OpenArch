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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.impl.ACLImpl;
import com.hyland.openarch.ecm.core.config.NativeCoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.RepositoryPrincipalImpl;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.acl.ACEMapper;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.acl.DocumentPermissionsAPI;
import com.hyland.openarch.rest.acl.PermissionsManager;
import com.hyland.openarch.rest.acl.PermissionsMapper;
import com.hyland.openarch.rest.document.DocumentManager;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeDocumentPermissionsTest {

    @Test
    void nativePermissionApisRetainInheritedAclEffectivePermissionsUserSanitizationAndAuthorization() {
        var users = mock(UserManager.class);
        when(users.getPrincipals(anyList())).thenAnswer(invocation -> {
            List<String> names = invocation.getArgument(0);
            return names.stream().map(RepositoryPrincipalImpl::new).toList();
        });
        try (var legacy = mockStatic(Framework.class)) {
            new ApplicationContextRunner().withUserConfiguration(NativeConfigurationApisTest.Storage.class,
                    DocumentPermissionsAPI.class, PermissionsManager.class, PermissionsMapper.class,
                    ACEMapper.class, ACLMapper.class)
                    .withConfiguration(AutoConfigurations.of(NativeCoreServicesAutoConfiguration.class))
                    .withPropertyValues("openarch.runtime.mode=native")
                    .withBean(DocumentManager.class, () -> mock(DocumentManager.class))
                    .withBean(UserManager.class, () -> users).run(context -> {
                        assertThat(context).hasNotFailed();
                        var logins = context.getBean(LoginService.class);
                        var api = context.getBean(DocumentPermissionsAPI.class);
                        var sessions = context.getBean(CoreSessionAccess.class);
                        try (var system = logins.loginSystem()) {
                            TransactionHelper.runInTransaction(() -> {
                                var session = sessions.getSession("native");
                                var acl = new ACLImpl();
                                acl.add(ACE.builder().user("reader").permission("Read").build());
                                session.getRootDocument().setACL(acl, true);
                                var document = session.createDocumentModel("/", "protected", "SysFolder");
                                document.create();
                                session.save();
                                var permissions = api.getDocumentFullEffectivePermissions(document.getId(),
                                        List.of("reader"), "native");
                                assertThat(permissions.fullEffectivePermissions()).hasSize(1);
                                assertThat(permissions.fullEffectivePermissions().getFirst().permissions()).contains("Read");
                                var effective = api.getDocumentFullEffectiveACL(document.getId(), List.of("reader"), "native");
                                assertThat(effective.effectiveAcl()).hasSize(1);
                                assertThat(effective.effectiveAcl().getFirst().acl()).isNotEmpty();
                                api.getDocumentFullEffectivePermissions(document.getId(), List.of("line\nbreak", " "), "native");
                                verify(users).getPrincipals(List.of("line_break"));
                                assertThat(assertThrows(RepositoryException.class,
                                        () -> api.getDocumentFullEffectiveACL(document.getId(), List.of(), "missing"))
                                                .getStatusCode()).isEqualTo(404);
                                try (var reader = logins.loginPrincipal(new RepositoryPrincipalImpl("reader"))) {
                                    assertThat(assertThrows(RepositoryException.class,
                                            () -> api.getDocumentFullEffectivePermissions(document.getId(),
                                                    List.of("reader"), "native")).getStatusCode()).isEqualTo(401);
                                }
                            });
                        }
                    });
            legacy.verifyNoInteractions();
        }
    }
}

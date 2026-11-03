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
package com.hyland.openarch.ecm.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.CREATE_CHILD;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.CREATE_VERSION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.DELETE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.DELETE_CHILD;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.EVERYONE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.EVERYTHING;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ_VERSION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ_WRITE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE_VERSION;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.config.SecurityServiceAutoConfiguration;

/**
 * @author <a href="mailto:gracinet@nuxeo.com">Georges Racinet</a>
 * @author <a href="mailto:ogrisel@nuxeo.com">Olivier Grisel</a>
 */
public class TestSecurityService {

    private static final String CUSTOM_COMPOUND_PERM = "CustomCompoundPerm";

    private static final String CUSTOM_ATOMIC_PERM = "CustomAtomicPerm";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SecurityServiceAutoConfiguration.class,
                    ConfigurationPersistenceAutoConfiguration.class))
            .withBean(TypeService.class, () -> mock(TypeService.class));

    @Test
    public void testDefaultPermissions() {
        runner.run(context -> assertDefaultPermissions(context.getBean(SecurityService.class)));
    }

    private void assertDefaultPermissions(SecurityService service) {
        assertEquals(Set.of(READ, READ_WRITE, EVERYTHING), service.getAllPermissionsContaining(READ));
    }

    @Test
    public void testOverridedPermissions1() {
        runner.withBean("atomic", PermissionConfiguration.class,
                () -> new PermissionConfiguration(CUSTOM_ATOMIC_PERM))
              .withBean("compound", PermissionConfiguration.class,
                      () -> new PermissionConfiguration(CUSTOM_COMPOUND_PERM, List.of(READ_WRITE, CUSTOM_ATOMIC_PERM)))
              .run(context -> {
                  var service = context.getBean(SecurityService.class);
                  assertEquals(Set.of(READ, CUSTOM_COMPOUND_PERM, READ_WRITE, EVERYTHING),
                          service.getAllPermissionsContaining(READ));
                  assertEquals(Set.of(CUSTOM_COMPOUND_PERM, EVERYTHING),
                          service.getAllPermissionsContaining(CUSTOM_COMPOUND_PERM));
                  assertEquals(Set.of(CUSTOM_ATOMIC_PERM, CUSTOM_COMPOUND_PERM, EVERYTHING),
                          service.getAllPermissionsContaining(CUSTOM_ATOMIC_PERM));
              });
    }

    @Test
    public void testOverriddenPermissions2() {
        runner.withBean("atomic", PermissionConfiguration.class,
                () -> new PermissionConfiguration(CUSTOM_ATOMIC_PERM))
              .withBean("writeOverride", PermissionConfiguration.class,
                      () -> new PermissionConfiguration(WRITE, List.of(CUSTOM_ATOMIC_PERM)))
              .run(context -> {
                  var service = context.getBean(SecurityService.class);
                  assertDefaultPermissions(service);
                  assertEquals(Set.of(CUSTOM_ATOMIC_PERM, READ_WRITE, WRITE, EVERYTHING),
                          service.getAllPermissionsContaining(CUSTOM_ATOMIC_PERM));
              });
    }

    @Test
    public void testGetPrincipalsToCheck() {
        runner.run(context -> {
            RepositoryPrincipal principal = new UserPrincipal("bob", List.of("vps", "males"), false);
            assertEquals(Set.of("u:bob", "g:vps", "g:males", EVERYONE),
                    context.getBean(SecurityService.class).expandPrincipal(principal));
        });
    }

    @Test
    public void testAllPermissionsContainedIn() {
        runner.run(context -> {
            var service = context.getBean(SecurityService.class);
            assertEquals(Set.of(READ), service.getAllPermissionsContainedIn(READ));
            assertEquals(Set.of(WRITE, WRITE_VERSION, READ, READ_VERSION, DELETE, CREATE_VERSION, DELETE_CHILD, READ_WRITE,
                    CREATE_CHILD), service.getAllPermissionsContainedIn(READ_WRITE));
        });
    }

}

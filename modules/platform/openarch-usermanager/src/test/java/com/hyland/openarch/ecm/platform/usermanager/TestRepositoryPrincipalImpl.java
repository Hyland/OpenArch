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

package com.hyland.openarch.ecm.platform.usermanager;

import java.util.Collections;
import java.util.Map;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.InvalidObjectException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

/**
 * @author Florent Guillaume
 */
public class TestRepositoryPrincipalImpl {

    @Test
    void transferableReferencesResolveAgainstReceivingOwnersAndRestoreTheCaller() throws Exception {
        var source = new RepositoryPrincipalImpl("owner", true);
        source.setGroups(java.util.List.of("stale-source-group"));
        source.setOriginatingPrincipal("origin");
        Object reference = transferred(source);
        var firstUsers = mock(UserManager.class);
        var secondUsers = mock(UserManager.class);
        var first = new RepositoryPrincipalImpl("owner");
        var second = new RepositoryPrincipalImpl("owner");
        first.setGroups(java.util.List.of("first-context"));
        second.setGroups(java.util.List.of("second-context"));
        when(firstUsers.getPrincipal("owner")).thenAnswer(invocation -> {
            assertThat(RepositoryPrincipal.isCurrentAdministrator()).isTrue();
            return first;
        });
        when(secondUsers.getPrincipal("owner")).thenAnswer(invocation -> {
            assertThat(RepositoryPrincipal.isCurrentAdministrator()).isTrue();
            return second;
        });
        var runner = new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withBean(LoginService.class, () -> new LoginServiceImpl(RepositoryPrincipalImpl::new));
        runner.withBean(UserManager.class, () -> firstUsers).run(left ->
                runner.withBean(UserManager.class, () -> secondUsers).run(right -> {
                    assertThat(left).hasNotFailed();
                    assertThat(right).hasNotFailed();
                    try (var caller = left.getBean(LoginService.class).loginUser("caller")) {
                        var receivedFirst = RepositoryPrincipalImpl.resolveTransferable(reference,
                                left.getBean(UserManager.class), left.getBean(LoginService.class));
                        var receivedSecond = RepositoryPrincipalImpl.resolveTransferable(reference,
                                right.getBean(UserManager.class), right.getBean(LoginService.class));
                        assertThat(receivedFirst).isSameAs(first);
                        assertThat(receivedSecond).isSameAs(second);
                        assertThat(receivedFirst.isAdministrator()).isFalse();
                        assertThat(receivedFirst.getGroups()).containsExactly("first-context");
                        assertThat(receivedSecond.getGroups()).containsExactly("second-context");
                        assertThat(receivedFirst.getOriginatingId()).isEqualTo("origin");
                        assertThat(receivedSecond.getOriginatingId()).isEqualTo("origin");
                        assertThat(RepositoryPrincipal.getCurrent().getId()).isEqualTo("caller");
                    }
                }));
        assertThat(LoginContext.getPrincipalStack()).isEmpty();
    }

    @Test
    void missingAndInvalidTransferReferencesFailWithoutLeakingSystemLogin() throws Exception {
        Object reference = transferred(new RepositoryPrincipalImpl("missing"));
        var users = mock(UserManager.class);
        var logins = new LoginServiceImpl(RepositoryPrincipalImpl::new);
        assertThatThrownBy(() -> RepositoryPrincipalImpl.resolveTransferable(reference, users, logins))
                .isInstanceOf(InvalidObjectException.class).hasMessage("No principal: missing");
        assertThatThrownBy(() -> RepositoryPrincipalImpl.resolveTransferable("not-a-reference", users, logins))
                .isInstanceOf(InvalidObjectException.class).hasMessage("Expected a transferable principal reference");
        assertThat(LoginContext.getPrincipalStack()).isEmpty();
        when(users.getPrincipal("missing")).thenThrow(new IllegalStateException("directory unavailable"));
        assertThatThrownBy(() -> RepositoryPrincipalImpl.resolveTransferable(reference, users, logins))
                .isInstanceOf(IllegalStateException.class).hasMessage("directory unavailable");
        assertThat(LoginContext.getPrincipalStack()).isEmpty();
    }

    private Object transferred(RepositoryPrincipalImpl principal) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var output = new ObjectOutputStream(bytes)) {
            output.writeObject(principal.cloneTransferable());
        }
        try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return input.readObject();
        }
    }

    @Test
    public void testEquals() {
        RepositoryPrincipalImpl a = new RepositoryPrincipalImpl("foo");
        RepositoryPrincipalImpl b = new RepositoryPrincipalImpl("foo");
        RepositoryPrincipalImpl c = new RepositoryPrincipalImpl("bar");
        assertEquals(a, b);
        assertEquals(b, a);
        assertNotEquals(a, c);
        assertNotEquals(c, a);
        assertNotNull(a);
        assertNotNull(c);
    }

    @Test
    public void testHasCode() {
        RepositoryPrincipalImpl a = new RepositoryPrincipalImpl("foo");
        RepositoryPrincipalImpl b = new RepositoryPrincipalImpl("foo");
        assertEquals(a.hashCode(), b.hashCode());
        // we don't assert that hash codes are different for principals with
        // different names, as that doesn't have to be true
    }

    @Test
    public void testUserProperties() {
        RepositoryPrincipalImpl principal = new RepositoryPrincipalImpl("foo");
        principal.setUserAttributes(Collections.singletonMap("PROPERTY1", "VALUE1"));
        principal.setEmail("foo@example.com");
        assertEquals("VALUE1", principal.getProperties().get("PROPERTY1"));
        assertThat(principal.getProperties()).hasSize(3).containsAllEntriesOf(Map.of(
            principal.getConfig().idKey, "foo",
            "PROPERTY1", "VALUE1",
            "email", "foo@example.com"
        ));
        assertThat(principal.getUserAttributes()).hasSize(1).containsEntry("PROPERTY1", "VALUE1");
    }

    @Test
    public void testDoNotReturnThePassword() {
        RepositoryPrincipalImpl principal = new RepositoryPrincipalImpl("foo");
        principal.setPassword("secret");
        assertThat(principal.getProperties()).hasSize(1).containsEntry(principal.getConfig().idKey, "foo").doesNotContainValue("secret");
    }

    @Test
    public void testGetUsername() {
        RepositoryPrincipalImpl principal = new RepositoryPrincipalImpl("foo");
        assertThat(principal.getUsername()).isNull();
        principal.setUsername("john.doe");
        assertThat(principal.getUsername()).isEqualTo("john.doe");
    }

    @Test
    public void userAttributesCannotOverwriteInternalFields() {
        RepositoryPrincipalImpl principal = new RepositoryPrincipalImpl("foo");
        principal.setEmail("foo@example.com");
        principal.setUserAttributes(Map.of(
            principal.getConfig().idKey, "maliciousUser",
            principal.getConfig().passwordKey, "maliciousPassword",
            principal.getConfig().emailKey, "maliciousUser@evil.com",
                "USERPROPERTY", "someValue"));
        assertThat(principal.getProperties()).hasSize(3).containsAllEntriesOf(Map.of(
            principal.getConfig().idKey, "foo",
            principal.getConfig().emailKey, "foo@example.com",
                "USERPROPERTY", "someValue"));
        assertThat(principal.getUserAttributes()).hasSize(4).containsAllEntriesOf(Map.of(
            principal.getConfig().idKey, "maliciousUser",
            principal.getConfig().passwordKey, "maliciousPassword",
            principal.getConfig().emailKey, "maliciousUser@evil.com",
                "USERPROPERTY", "someValue"));
    }

}

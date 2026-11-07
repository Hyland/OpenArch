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
package com.hyland.openarch.ecm.platform.vocabulary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.security.Principal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.platform.vocabulary.model.VocabularyEntryWrapper;
import com.hyland.openarch.ecm.platform.vocabulary.model.VocabularyWrapper;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginContext;

class VocabularyEntryResolverLoginTest {

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void configurationChecksAndEntryFetchShareAClosedPrivilegedScope(String mode) {
        assertNull(RepositoryPrincipal.getCurrent());
        var principals = new ArrayList<Principal>();
        var service = mock(VocabularyService.class);
        var entry = mock(VocabularyEntryWrapper.class);
        when(service.getVocabulary("test", "reference")).thenAnswer(invocation -> {
            principals.add(privilegedPrincipal());
            return mock(VocabularyWrapper.class);
        });
        when(service.getVocabularyEntry("test", "reference", "123")).thenAnswer(invocation -> {
            principals.add(privilegedPrincipal());
            return entry;
        });
        var logins = new LoginServiceImpl(name -> new UserPrincipal(name, List.of(), false));
        try (var legacy = mockStatic(Framework.class); var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("test", Map.of("openarch.runtime.mode", mode)));
            context.registerBean(VocabularyService.class, () -> service);
            context.registerBean(LoginService.class, () -> logins);
            context.register(VocabularyAutoConfiguration.class);
            context.refresh();
            assertEquals(1, context.getBeansOfType(VocabularyService.class).size());
            assertSame(service, context.getBean(VocabularyService.class));
            var factory = context.getBean("vocabularyResolver", ObjectResolverFactory.class);
            var resolver = factory.factory().get();
            resolver.configure(Map.of("repository", "test", "vocabulary", "reference"));
            assertSame(entry, resolver.fetch("123"));
            assertNull(RepositoryPrincipal.getCurrent());
            assertSame(entry, resolver.fetch(VocabularyEntryWrapper.class, "123"));
            assertNull(RepositoryPrincipal.getCurrent());
            assertEquals(4, principals.size());
            assertSame(principals.get(0), principals.get(1));
            assertSame(principals.get(2), principals.get(3));
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void failedVocabularyResolutionRestoresTheReceivingCaller() throws Exception {
        var service = mock(VocabularyService.class);
        var failure = new IllegalStateException("directory unavailable");
        when(service.getVocabulary("test", "reference")).thenThrow(failure);
        var logins = new LoginServiceImpl(name -> new UserPrincipal(name, List.of(), false));
        try (var legacy = mockStatic(Framework.class); var caller = logins.loginUser("caller")) {
            var principal = RepositoryPrincipal.getCurrent();
            var resolver = new VocabularyEntryResolver(() -> service, () -> logins);
            resolver.configure(Map.of("repository", "test", "vocabulary", "reference"));
            assertSame(failure, assertThrows(IllegalStateException.class, () -> resolver.fetch("123")));
            assertSame(principal, RepositoryPrincipal.getCurrent());
            legacy.verifyNoInteractions();
        }
        assertNull(RepositoryPrincipal.getCurrent());
    }

    private Principal privilegedPrincipal() {
        var principal = RepositoryPrincipal.getCurrent();
        assertNotNull(principal);
        assertTrue(principal.isAdministrator());
        return LoginContext.getCurrentPrincipal();
    }
}

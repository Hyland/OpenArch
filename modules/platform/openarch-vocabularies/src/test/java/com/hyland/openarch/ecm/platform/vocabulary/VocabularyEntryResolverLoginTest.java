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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.security.Principal;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.ecm.platform.vocabulary.model.VocabularyEntryWrapper;
import com.hyland.openarch.ecm.platform.vocabulary.model.VocabularyWrapper;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.LoginContext;

class VocabularyEntryResolverLoginTest {

    @Test
    void configurationChecksAndEntryFetchShareAClosedPrivilegedScope() {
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
        try (var legacy = mockStatic(Framework.class)) {
            var resolver = new VocabularyEntryResolver(() -> service, () -> logins);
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

    private Principal privilegedPrincipal() {
        var principal = RepositoryPrincipal.getCurrent();
        assertNotNull(principal);
        assertTrue(principal.isAdministrator());
        return LoginContext.getCurrentPrincipal();
    }
}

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.platform.vocabulary.model.CreateVocabulary;
import com.hyland.openarch.runtime.api.Framework;

class VocabularyServiceBoundaryTest {

    @Test
    void nativeServiceRequiresContextOwnedSessionAccess() {
        var beans = new StaticListableBeanFactory();
        var service = new VocabularyService(mock(InternalVocabularyMapper.class),
                beans.getBeanProvider(CoreSessionAccess.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));

        try (var legacy = mockStatic(Framework.class)) {
            var exception = assertThrows(IllegalStateException.class,
                    () -> service.createVocabulary("repository", new CreateVocabulary("vocabulary")));
            assertEquals("CoreSessionAccess bean is required in native mode", exception.getMessage());
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void runtimeModeParsingIsCaseInsensitiveAndRejectsUnsupportedValues() {
        var beans = new StaticListableBeanFactory();
        var uppercaseNative = new VocabularyService(mock(InternalVocabularyMapper.class),
                beans.getBeanProvider(CoreSessionAccess.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "NATIVE"));
        try (var legacy = mockStatic(Framework.class)) {
            var nativeFailure = assertThrows(IllegalStateException.class,
                    () -> uppercaseNative.createVocabulary("repository", new CreateVocabulary("vocabulary")));
            assertEquals("CoreSessionAccess bean is required in native mode", nativeFailure.getMessage());

            var unsupported = assertThrows(IllegalStateException.class,
                    () -> new VocabularyService(mock(InternalVocabularyMapper.class),
                            beans.getBeanProvider(CoreSessionAccess.class),
                            new MockEnvironment().withProperty("openarch.runtime.mode", "hybrid")));
            assertEquals("openarch.runtime.mode must be 'native' or 'legacy'", unsupported.getMessage());
            legacy.verifyNoInteractions();
        }
    }
}

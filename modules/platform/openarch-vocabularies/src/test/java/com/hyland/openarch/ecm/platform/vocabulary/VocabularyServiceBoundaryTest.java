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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.VocabularyConstants;
import com.hyland.openarch.ecm.platform.vocabulary.model.CreateVocabulary;
import com.hyland.openarch.ecm.platform.vocabulary.model.VocabularyWrapper;
import com.hyland.openarch.runtime.api.Framework;

class VocabularyServiceBoundaryTest {

    @Test
    void nativeServiceRequiresContextOwnedSessionAccess() {
        var beans = new StaticListableBeanFactory();
        var service = new VocabularyService(mock(InternalVocabularyMapper.class),
                beans.getBeanProvider(CoreSessionAccess.class));

        try (var legacy = mockStatic(Framework.class)) {
            assertThrows(NoSuchBeanDefinitionException.class,
                    () -> service.createVocabulary("repository", new CreateVocabulary("vocabulary")));
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void serviceResolvesOnlyLateSuppliedVocabularyRepositorySessions() {
        var beans = new StaticListableBeanFactory();
        var mapper = mock(InternalVocabularyMapper.class);
        var service = new VocabularyService(mapper, beans.getBeanProvider(CoreSessionAccess.class));
        try (var legacy = mockStatic(Framework.class)) {
            assertThrows(NoSuchBeanDefinitionException.class, () -> service.getVocabulary("repository", "reference"));
            var access = mock(CoreSessionAccess.class);
            var session = mock(CoreSession.class);
            var document = mock(DocumentModel.class);
            var vocabulary = mock(VocabularyWrapper.class);
            when(access.getSession("repository" + VocabularyConstants.VOCABULARY_REPOSITORY_SUFFIX)).thenReturn(session);
            when(session.getDocument(any(DocumentRef.class))).thenReturn(document);
            when(mapper.toVocabularyWrapper(document)).thenReturn(vocabulary);
            beans.addBean("sessions", access);
            assertSame(vocabulary, service.getVocabulary("repository", "reference"));
            legacy.verifyNoInteractions();
        }
    }
}

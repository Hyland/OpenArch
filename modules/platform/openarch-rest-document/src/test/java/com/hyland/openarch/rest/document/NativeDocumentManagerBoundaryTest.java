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
package com.hyland.openarch.rest.document;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.rest.document.utils.ACLChangesHandler;
import com.hyland.openarch.rest.upload.UploadService;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.api.Framework;

import tools.jackson.databind.ObjectMapper;

class NativeDocumentManagerBoundaryTest {

    @Test
    void nativeDocumentManagerRequiresContextOwnedSessionAccess() {
        var services = new StaticListableBeanFactory();
        var manager = new DocumentManager(mock(DocumentMapper.class), mock(ACLChangesHandler.class),
                mock(UploadHandler.class), new ObjectMapper(), mock(UploadService.class),
                services.getBeanProvider(CoreSessionAccess.class), services.getBeanProvider(EventService.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));

        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> manager.getSession("repository"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("CoreSessionAccess bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }
}

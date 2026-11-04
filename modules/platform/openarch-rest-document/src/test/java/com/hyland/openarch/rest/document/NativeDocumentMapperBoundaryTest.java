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

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATOR;
import static com.hyland.openarch.ecm.core.schema.types.FieldCharacteristics.Representation.REST;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.SystemPropertyValues;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.upload.UploadHandlerCleaner;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.api.Framework;

class NativeDocumentMapperBoundaryTest {

    @Test
    void nativeDocumentMappingRequiresContextOwnedUserManager() {
        var services = new StaticListableBeanFactory();
        var document = mock(DocumentModel.class);
        var mapper = new DocumentMapper(mock(UploadHandler.class), mock(ACLMapper.class),
                services.getBeanProvider(UserManager.class), services.getBeanProvider(EventService.class),
                services.getBeanProvider(UploadHandlerCleaner.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));

        try (var system = mockStatic(SystemPropertyValues.class); var legacy = mockStatic(Framework.class)) {
            system.when(() -> SystemPropertyValues.forOutput(document, REST)).thenReturn(Map.of(SYS_CREATOR, "user"));
            assertThatThrownBy(() -> mapper.documentModelToDocumentDTO(document))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("UserManager bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }
}

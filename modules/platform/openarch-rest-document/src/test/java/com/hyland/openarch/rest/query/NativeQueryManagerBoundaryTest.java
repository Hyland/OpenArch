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
package com.hyland.openarch.rest.query;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.rest.document.DocumentMapper;
import com.hyland.openarch.rest.query.io.DocumentQueryDTO;
import com.hyland.openarch.rest.query.spec.NamedQueryRegistry;
import com.hyland.openarch.runtime.api.Framework;

class NativeQueryManagerBoundaryTest {

    @Test
    void nativeQueryManagerRequiresContextOwnedSessionAccess() {
        var services = new StaticListableBeanFactory();
        var manager = new RepositoryQueryManager(new QueryConfig(null, null, null, null, null),
                mock(NamedQueryRegistry.class), mock(DocumentMapper.class),
                services.getBeanProvider(CoreSessionAccess.class),
                services.getBeanProvider(RepositoryManager.class), services.getBeanProvider(TypeService.class),
                services.getBeanProvider(EventService.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));

        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> manager.getResults(
                    new DocumentQueryDTO("repository", "SELECT * FROM SysFolder", 10L, 0, List.of())))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("CoreSessionAccess bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }
}

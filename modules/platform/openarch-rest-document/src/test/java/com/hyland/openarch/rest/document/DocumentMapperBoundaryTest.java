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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.malware.UploadMalwareScanGate;

class DocumentMapperBoundaryTest {

    @Test
    void documentMappingRequiresContextOwnedUserManager() {
        new ApplicationContextRunner()
                .withBean(DocumentMapper.class)
                .withBean(UploadHandler.class, () -> mock(UploadHandler.class))
                .withBean(UploadMalwareScanGate.class, () -> mock(UploadMalwareScanGate.class))
                .withBean(ACLMapper.class, () -> mock(ACLMapper.class))
                .withBean(EventService.class, () -> mock(EventService.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class).hasMessageContaining("UserManager"));
    }
}

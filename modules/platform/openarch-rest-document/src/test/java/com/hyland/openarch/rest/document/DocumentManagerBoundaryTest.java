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
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.rest.document.utils.ACLChangesHandler;
import com.hyland.openarch.rest.upload.UploadService;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.malware.UploadMalwareScanGate;
import com.hyland.openarch.rest.upload.malware.UploadReadinessWaiter;

import tools.jackson.databind.ObjectMapper;

class DocumentManagerBoundaryTest {

    @Test
    void documentManagerRequiresContextOwnedSessionAccess() {
        var runner = new ApplicationContextRunner()
                .withBean(DocumentManager.class)
                .withBean(DocumentMapper.class, () -> mock(DocumentMapper.class))
                .withBean(ACLChangesHandler.class, () -> mock(ACLChangesHandler.class))
                .withBean(UploadHandler.class, () -> mock(UploadHandler.class))
                .withBean(UploadMalwareScanGate.class, () -> mock(UploadMalwareScanGate.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(UploadService.class, () -> mock(UploadService.class))
                .withBean(UploadReadinessWaiter.class, () -> mock(UploadReadinessWaiter.class))
                .withBean(EventService.class, () -> mock(EventService.class));
        runner.run(context -> assertThat(context).hasFailed().getFailure()
                .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class).hasMessageContaining("CoreSessionAccess"));
        var supplied = mock(CoreSessionAccess.class);
        var session = mock(CoreSession.class);
        when(supplied.getSession("repository")).thenReturn(session);
        runner.withBean(CoreSessionAccess.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(DocumentManager.class).getSession("repository")).isSameAs(session);
        });
    }
}

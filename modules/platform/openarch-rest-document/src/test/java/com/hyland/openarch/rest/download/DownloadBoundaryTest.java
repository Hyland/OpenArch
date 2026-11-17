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
package com.hyland.openarch.rest.download;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.aop.scope.ScopedObject;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.event.EventService;

class DownloadBoundaryTest {

    @Test
    void downloadManagerRequiresContextOwnedTypeServiceWhenTheRequestBeanIsCreated() {
        new WebApplicationContextRunner()
                .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class))
                .withBean(BlobService.class, () -> mock(BlobService.class))
                .withBean(EventService.class, () -> mock(EventService.class))
                .withBean(DownloadManager.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var request = new ServletRequestAttributes(new MockHttpServletRequest());
                    RequestContextHolder.setRequestAttributes(request);
                    try {
                        var manager = (ScopedObject) context.getBean(DownloadManager.class);
                        assertThatThrownBy(manager::getTargetObject)
                                .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                                .hasStackTraceContaining("TypeService");
                    } finally {
                        RequestContextHolder.resetRequestAttributes();
                        request.requestCompleted();
                    }
                });
    }
}

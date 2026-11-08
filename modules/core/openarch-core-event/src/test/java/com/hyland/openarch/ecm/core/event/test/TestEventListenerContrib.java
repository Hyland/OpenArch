/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.event.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.PostCommitEventListener;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistration;

public class TestEventListenerContrib {

    @Test
    public void rejectsInvalidListenerDefinitionsAtConstruction() {
        assertThatThrownBy(() -> new EventListenerRegistration("", 0, null, event -> { }))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Event listener name must be nonblank");
        assertThatThrownBy(() -> new EventListenerRegistration("inline", 0, null, (EventListener) null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new EventListenerRegistration("postcommit", 0, null,
                (PostCommitEventListener) null, null, null, false))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    public void conflictingListenerBeansFailContextStartupRatherThanLoggingAnIncompleteRuntime() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(EventServiceAutoConfiguration.class))
                .withBean("first", EventListenerRegistration.class,
                        () -> new EventListenerRegistration("duplicate", 0, null, event -> { }))
                .withBean("second", EventListenerRegistration.class,
                        () -> new EventListenerRegistration("duplicate", 0, null, event -> { }))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                            .hasStackTraceContaining("Duplicate event listener: duplicate");
                });
    }
}

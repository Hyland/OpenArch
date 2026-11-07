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
package com.hyland.openarch.runtime.springboot.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.support.GenericApplicationContext;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.services.event.Event;
import com.hyland.openarch.runtime.services.event.EventService;
import com.hyland.openarch.runtime.services.event.ListenerDescriptor;
import com.hyland.openarch.runtime.springboot.framework.SpringRuntimeServiceProvider;
import com.hyland.openarch.runtime.trackers.concurrent.ThreadEvent;
import com.hyland.openarch.runtime.trackers.files.FileEvent;

class LegacyRuntimeEventsOwnershipTest {

    @TempDir
    Path directory;

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner().withUserConfiguration(LegacyRuntimeServicesConfiguration.class);
    }

    @Test
    void suppliedListenersRetainOrderingAndFailuresAreNotSuppressed() {
        var received = new ArrayList<String>();
        runner().withBean(ListenerDescriptor.class,
                () -> new ListenerDescriptor(List.of("topic"), event -> received.add("configured")))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var events = context.getBean(EventService.class);
                    assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(events);
                    assertThat(context.getBean(SpringRuntimeServiceProvider.class).getService(EventService.class))
                            .isSameAs(events);
                    events.addListener("topic", event -> received.add("programmatic"));
                    events.sendEvent(new Event("topic", "test", this, null));
                    assertThat(received).containsExactly("configured", "programmatic");
                    events.addListener("topic", event -> { throw new IllegalStateException("listener failed"); });
                    assertThatThrownBy(() -> events.sendEvent(new Event("topic", "test", this, null)))
                            .isInstanceOf(IllegalStateException.class).hasMessage("listener failed");
                });
    }

    @Test
    void suppliedEventServiceOverridesTheDefault() {
        var events = new EventService();
        runner().withBean(EventService.class, () -> events).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean("legacyRuntimeEventService");
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(events);
        });
    }

    @Test
    void springReadyAndCloseOwnStartupAndThreadFileCleanup() throws Exception {
        var startup = Files.createTempFile(directory, "startup", ".tmp");
        var thread = Files.createTempFile(directory, "thread", ".tmp");
        var afterClose = Files.createTempFile(directory, "after", ".tmp");
        var events = new EventService();
        runner().withPropertyValues("openarch.runtime.files.track-threads=true")
                .withBean(EventService.class, () -> events).run(context -> {
                    events.sendEvent(FileEvent.onFile(this, startup.toFile(), this));
                    try (var child = new GenericApplicationContext()) {
                        child.refresh();
                        context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0],
                                child, Duration.ZERO));
                        assertThat(startup).exists();
                    }
                    context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0],
                            context.getSourceApplicationContext(), Duration.ZERO));
                    assertThat(startup).doesNotExist();
                    events.sendEvent(ThreadEvent.onEnter(this, false));
                    events.sendEvent(FileEvent.onFile(this, thread.toFile(), this));
                    events.sendEvent(ThreadEvent.onLeave(this));
                    assertThat(thread).doesNotExist();
                });
        events.sendEvent(ThreadEvent.onEnter(this, false));
        events.sendEvent(FileEvent.onFile(this, afterClose.toFile(), this));
        assertThat(afterClose).exists();
    }

    @Test
    void infrastructureHasNoXmlRegistriesOrComponentOwnership() throws Exception {
        var runtime = Path.of("../openarch-runtime/src/main");
        assertThat(Files.readString(runtime.resolve("resources/META-INF/MANIFEST.MF")))
                .doesNotContain("Repository-Component");
        assertThat(runtime.resolve("resources/OSGI-INF/EventService.xml")).doesNotExist();
        assertThat(runtime.resolve("resources/OSGI-INF/FileEventTracker.xml")).doesNotExist();
        assertThat(runtime.resolve("resources/OSGI-INF/FileEventTrackerConfig.xml")).doesNotExist();
        assertThat(EventService.class.getSuperclass()).isEqualTo(Object.class);
        assertThat(ListenerDescriptor.class.isRecord()).isTrue();
    }
}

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
package com.hyland.openarch.runtime.springboot;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.ContextRefreshedEvent;

class OpenArchApplicationLifecycleTest {

    @Test
    void compatibilityBootstrapDoesNotPublishGlobalContextsOrReinjectSpringServices() throws Exception {
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/runtime/springboot/OpenArchApplication.java")))
                .doesNotContain("ApplicationContextHelper", "ApplicationContextAware", "Framework.getService",
                        "setApplicationContexts", "getComponentManager().getServices()");
    }

    @Test
    void closesTheRuntimeBeforeSpringServicesAndOnlyOnce() {
        var events = new ArrayList<String>();
        var application = new RecordingApplication(events);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean("runtime", RecordingApplication.class, () -> application);
            context.registerBean("springService", AutoCloseable.class, () -> () -> events.add("service-close"));
            context.refresh();
        }
        assertThat(events).containsExactly("runtime-start", "runtime-stop", "service-close");
    }

    @Test
    void childContextEventsDoNotStopTheOwningRuntime() {
        var events = new ArrayList<String>();
        var application = new RecordingApplication(events);
        try (var parent = new AnnotationConfigApplicationContext();
                var child = new AnnotationConfigApplicationContext()) {
            parent.refresh();
            child.setParent(parent);
            child.refresh();
            application.onStart(new ContextRefreshedEvent(parent));
            application.onContextClosed(new ContextClosedEvent(child));
            assertThat(events).containsExactly("runtime-start");
            application.onContextClosed(new ContextClosedEvent(parent));
            application.onStop();
            assertThat(events).containsExactly("runtime-start", "runtime-stop");
        }
    }

    static class RecordingApplication extends OpenArchApplication {
        private final List<String> events;

        RecordingApplication(List<String> events) {
            this.events = events;
        }

        @Override
        void start(ApplicationContext context) {
            events.add("runtime-start");
            status = STATUS_STARTED;
        }

        @Override
        public void stop() {
            events.add("runtime-stop");
            status = STATUS_STOPPED;
        }
    }
}

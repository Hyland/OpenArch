/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.async.tasks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.hyland.openarch.async.tasks.message.AbstractTask;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.kv.KeyValueServiceImpl;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.format.EventFormat;
import io.cloudevents.core.provider.EventFormatProvider;
import io.cloudevents.jackson.JsonFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Tests the CloudEvent built by {@link TaskServiceImpl#submitTask} before the message is handed over to the runner.
 */
class TaskServiceImplCloudEventTest {

    private static final String TASK_NAME = "cloud-event-test";

    private static final class TestTask extends AbstractTask {

        TestTask(String repository) {
            // null taskId lets AbstractTask generate one in the "<taskName>:<uuid>" format used in production
            super(null, TASK_NAME, repository, "Administrator", "node1", null);
        }
    }

    private static final class UnserializableTask extends AbstractTask {

        UnserializableTask() {
            super(null, TASK_NAME, null, "Administrator", "node1", null);
        }

        // picked up by Jackson as a property, and fails when serializing the task
        public String getBroken() {
            throw new IllegalStateException("cannot be serialized");
        }
    }

    private final Map<String, String> properties = new HashMap<>();

    private KeyValueServiceImpl keyValueService;

    private TaskServiceImpl taskService;

    @BeforeEach
    void setUp() {
        CapturingTaskRunner.reset();
        TaskProcessor<TestTask> processor = new TaskProcessor<>() {
            @Override
            public String getName() {
                return TASK_NAME;
            }

            @Override
            public Class<TestTask> getTaskClass() {
                return TestTask.class;
            }

            @Override
            public void process(TestTask task) {
            }
        };
        keyValueService = new KeyValueServiceImpl(
                List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        TaskRunnerFactory runnerFactory = new TaskRunnerFactory() {
            @Override
            public <T extends com.hyland.openarch.async.tasks.message.Task> TaskRunner<T> createRunner(
                    TaskService service) {
                return new CapturingTaskRunner<>();
            }
        };
        taskService = new TaskServiceImpl(List.of(new TaskProcessorConfiguration<>(processor)), runnerFactory,
                keyValueService, () -> null, null, properties::get);
        taskService.start();
    }

    @AfterEach
    void closeService() {
        taskService.stop();
        keyValueService.stop();
        CapturingTaskRunner.reset();
    }

    private CloudEvent submitAndCaptureEvent(TestTask task) {
        taskService.submitTask(task, true);
        assertThat(CapturingTaskRunner.MESSAGES).hasSize(1);
        EventFormat format = EventFormatProvider.getInstance().resolveFormat(JsonFormat.CONTENT_TYPE);
        assertThat(format).isNotNull();
        return format.deserialize(CapturingTaskRunner.MESSAGES.get(0).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldPublishTheTaskAsAValidCloudEvent() {
        // given a task submitted through the service
        var task = new TestTask(null);

        // when
        CloudEvent event = submitAndCaptureEvent(task);

        // then the message is a structured CloudEvent carrying the mandatory attributes
        assertThat(event.getSpecVersion()).hasToString("1.0");
        assertThat(event.getType()).isEqualTo(TaskServiceImpl.TASK_TYPE);
        assertThat(event.getDataContentType()).isEqualTo("application/json");
        assertThat(event.getSource()).isNotNull();
        assertThat(CapturingTaskRunner.KEYS).containsExactly(task.getTaskId());
    }

    @Test
    void shouldGenerateAUniqueUuidIdForEachEvent() {
        // given two submissions of two different tasks
        CloudEvent first = submitAndCaptureEvent(new TestTask(null));
        CapturingTaskRunner.reset();
        CloudEvent second = submitAndCaptureEvent(new TestTask(null));

        // then each event has its own id and it is a valid UUID
        assertThat(first.getId()).isNotEqualTo(second.getId());
        assertThat(UUID.fromString(first.getId())).isNotNull();
        assertThat(UUID.fromString(second.getId())).isNotNull();
    }

    @Test
    void shouldCarryTheSerializedTaskAsJsonData() {
        // given a task
        var task = new TestTask(null);

        // when
        CloudEvent event = submitAndCaptureEvent(task);

        // then the data is the JSON serialization of the task
        assertThat(event.getData()).isNotNull();
        String data = new String(event.getData().toBytes(), StandardCharsets.UTF_8);
        assertThat(data).contains(task.getTaskId())
                        .contains(TASK_NAME)
                        .contains("Administrator");
    }

    @Test
    void shouldBuildTheSourceFromTheEnvironmentIdAndTheRepository() {
        // given a configured environment identifier and a task without repository
        properties.put(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY, "env-42");

        // when
        CloudEvent event = submitAndCaptureEvent(new TestTask(null));

        // then the repository falls back to the default one
        assertThat(event.getSource())
                .isEqualTo(URI.create("/hxp/repository/env-42/" + TaskServiceImpl.DEFAULT_REPOSITORY + "/"));
    }

    @Test
    void shouldAbortTheTaskAndPublishNothingWhenTheTaskCannotBeSerialized() {
        // given a task that cannot be serialized
        var task = new UnserializableTask();
        // when / then the submission fails and no message reaches the runner
        assertThatThrownBy(() -> taskService.submitTask(task, true)).isInstanceOf(RepositoryException.class);
        assertThat(CapturingTaskRunner.MESSAGES).isEmpty();
        assertThat(taskService.getStatus(task.getTaskId()).getState()).isEqualTo(TaskStatus.State.ABORTED);
    }

    @Test
    void shouldFallBackToUnknownEnvironmentWhenNoEnvironmentIdIsConfigured() {
        // given no environment identifier
        properties.remove(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY);

        // when
        CloudEvent event = submitAndCaptureEvent(new TestTask(null));

        // then
        assertThat(event.getSource()).isEqualTo(
                URI.create("/hxp/repository/" + TaskServiceImpl.UNKNOWN_ENVIRONMENT + "/"
                        + TaskServiceImpl.DEFAULT_REPOSITORY + "/"));
    }

    @Test
    void shouldFallBackToUnknownEnvironmentWhenEnvironmentIdIsBlank() {
        // given a blank environment identifier
        properties.put(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY, "  ");

        // when
        CloudEvent event = submitAndCaptureEvent(new TestTask(null));

        // then
        assertThat(event.getSource()).isEqualTo(
                URI.create("/hxp/repository/" + TaskServiceImpl.UNKNOWN_ENVIRONMENT + "/"
                        + TaskServiceImpl.DEFAULT_REPOSITORY + "/"));
    }
}

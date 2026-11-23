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

import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import com.hyland.openarch.async.tasks.message.AbstractTask;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.test.runner.Deploy;
import com.hyland.openarch.runtime.test.runner.Features;
import com.hyland.openarch.runtime.test.runner.FeaturesExtension;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.format.EventFormat;
import io.cloudevents.core.provider.EventFormatProvider;
import io.cloudevents.jackson.JsonFormat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Tests the CloudEvent built by {@link TaskServiceImpl#submitTask} before the message is handed over to the runner.
 * <p>
 * A {@link CapturingTaskRunner} is injected in {@link TaskServiceImpl}'s internal runner registry (via reflection) to
 * capture the serialized message, which is then parsed back with the CloudEvents JSON format.
 */
@ExtendWith(FeaturesExtension.class)
@Features(AsyncTasksFeature.class)
@Deploy("com.hyland.openarch.async.tasks.tests:OSGI-INF/test-async-tasks-contrib.xml")
class TaskServiceImplCloudEventTest {

    private static final class TestTask extends AbstractTask {

        TestTask(String repository) {
            // null taskId lets AbstractTask generate one in the "<taskName>:<uuid>" format used in production
            super(null, DummyBatchTaskProcessor.DUMMY_TASK_NAME, repository, "Administrator", "node1", null);
        }
    }

    private static final class UnserializableTask extends AbstractTask {

        UnserializableTask() {
            super(null, DummyBatchTaskProcessor.DUMMY_TASK_NAME, null, "Administrator", "node1", null);
        }

        // picked up by Jackson as a property, and fails when serializing the task
        public String getBroken() {
            throw new IllegalStateException("cannot be serialized");
        }
    }

    private String initialEnvironmentId;

    @BeforeEach
    void injectCapturingRunner() throws ReflectiveOperationException {
        var service = (TaskServiceImpl) Framework.getService(TaskService.class);
        Field runnersField = TaskServiceImpl.class.getDeclaredField("runners");
        runnersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        var runners = (Map<String, TaskRunner<?>>) runnersField.get(service);
        runners.put(DummyBatchTaskProcessor.DUMMY_TASK_NAME, new CapturingTaskRunner<>());
        CapturingTaskRunner.reset();
        initialEnvironmentId = Framework.getProperties().getProperty(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY);
    }

    @AfterEach
    void restoreEnvironmentId() {
        if (initialEnvironmentId == null) {
            Framework.getProperties().remove(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY);
        } else {
            Framework.getProperties().setProperty(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY, initialEnvironmentId);
        }
        CapturingTaskRunner.reset();
    }

    private CloudEvent submitAndCaptureEvent(TestTask task) {
        TaskService taskService = Framework.getService(TaskService.class);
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
                        .contains(DummyBatchTaskProcessor.DUMMY_TASK_NAME)
                        .contains("Administrator");
    }

    @Test
    void shouldBuildTheSourceFromTheEnvironmentIdAndTheRepository() {
        // given a configured environment identifier and a task without repository
        Framework.getProperties().setProperty(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY, "env-42");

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
        TaskService taskService = Framework.getService(TaskService.class);

        // when / then the submission fails and no message reaches the runner
        assertThatThrownBy(() -> taskService.submitTask(task, true)).isInstanceOf(RepositoryException.class);
        assertThat(CapturingTaskRunner.MESSAGES).isEmpty();
        assertThat(taskService.getStatus(task.getTaskId()).getState()).isEqualTo(TaskStatus.State.ABORTED);
    }

    @Test
    void shouldFallBackToUnknownEnvironmentWhenNoEnvironmentIdIsConfigured() {
        // given no environment identifier
        Framework.getProperties().remove(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY);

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
        Framework.getProperties().setProperty(TaskServiceImpl.HXP_ENVIRONMENT_ID_KEY, "  ");

        // when
        CloudEvent event = submitAndCaptureEvent(new TestTask(null));

        // then
        assertThat(event.getSource()).isEqualTo(
                URI.create("/hxp/repository/" + TaskServiceImpl.UNKNOWN_ENVIRONMENT + "/"
                        + TaskServiceImpl.DEFAULT_REPOSITORY + "/"));
    }
}

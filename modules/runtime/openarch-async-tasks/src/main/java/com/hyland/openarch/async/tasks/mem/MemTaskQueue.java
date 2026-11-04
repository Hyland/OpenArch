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
package com.hyland.openarch.async.tasks.mem;

import static com.hyland.openarch.async.tasks.TaskStatus.State.COMPLETED;
import static io.cloudevents.core.v1.CloudEventV1.DATACONTENTTYPE;
import static io.cloudevents.core.v1.CloudEventV1.ID;
import static io.cloudevents.core.v1.CloudEventV1.SOURCE;
import static io.cloudevents.core.v1.CloudEventV1.SPECVERSION;
import static io.cloudevents.core.v1.CloudEventV1.TYPE;
import static jakarta.servlet.http.HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
import static java.util.Locale.ROOT;

import tools.jackson.core.JacksonException;

import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskServiceImpl;
import com.hyland.openarch.async.tasks.LegacyAsyncTasksRuntimeServices;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.message.Task;

public class MemTaskQueue<T extends Task> implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(MemTaskQueue.class);

    private static final ObjectMapper MAPPER = TaskServiceImpl.MAPPER;

    private static final long INACTIVITY_BREAK_MS = 100;

    private final Queue<Message> partition = new ConcurrentLinkedQueue<>();

    private final TaskProcessor<T> processor;

    private final TaskService taskService;

    protected volatile boolean stop;

    private boolean recordActivity;

    private long counter;

    public MemTaskQueue(TaskProcessor<T> processor) {
        this.processor = processor;
        taskService = null;
    }

    public MemTaskQueue(TaskProcessor<T> processor, TaskService taskService) {
        this.processor = Objects.requireNonNull(processor);
        this.taskService = Objects.requireNonNull(taskService);
    }

    @Override
    public void run() {
        var interrupted = false;
        try {
            processLoop();
        } catch (InterruptedException e) {
            interrupted = true; // Thread.currentThread().interrupt() in finally
            var msg = "Queue of task " + processor.getClass().getName() + " interrupted";
            // this is expected when the pool is shutdownNow
            if (log.isTraceEnabled()) {
                log.debug(msg, e);
            } else {
                log.debug(msg);
            }
        } catch (Exception e) {
            if (Thread.interrupted()) {

            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void processLoop() throws InterruptedException {
        boolean timerActivity = false;
        while (continueLoop()) {
            recordActivity = processRecord();
            counter++;
            if (!timerActivity && !recordActivity) {
                // no activity take a break
                Thread.sleep(INACTIVITY_BREAK_MS);
            }
        }
    }

    private boolean continueLoop() {
        if (stop || Thread.currentThread().isInterrupted()) {
            log.debug("{}: Stop processing interrupted", processor.getClass().getName());
            return false;
        }
        return true;
    }

    private boolean processRecord() {
        Message message;
        if (!partition.isEmpty()) {
            message = partition.peek();
            T task = deserializeMessage(message, processor.getTaskClass());
            if (task == null) {
                return true;
            }
            // Call the taskName compute method
            processTask(task);
            partition.remove(message);
            return true;
        }
        return false;
    }

    private T deserializeMessage(Message message, Class<T> klass) {
        log.debug("Received message from In Memory queue: {}", message);
        String json = message.message();
        try {
            // CloudEvents are unwrapped to their data, legacy messages are left untouched
            json = unwrap(json);
            if (json == null) {
                log.error("Message has no payload: {}", message.key);
                return null;
            }
            return MAPPER.readValue(json, klass);
        } catch (JacksonException | ClassCastException | NullPointerException | IllegalArgumentException e) {
            log.error("Error deserializing: {}", json, e);
        }
        return null;
    }

    private static String unwrap(String message) {
        JsonNode event = parseCloudEvent(message);
        if (event == null) {
            return message;
        }
        JsonNode data = event.get("data");
        if (data == null) {
            return null;
        }
        JsonNode contentType = event.get(DATACONTENTTYPE);
        if (contentType != null && contentType.isString()) {
            String mediaType = contentType.asString().split(";", 2)[0].trim().toLowerCase(ROOT);
            if ("application/json".equals(mediaType) || mediaType.endsWith("+json")) {
                return data.toString();
            }
        }
        return data.isNull() ? null : data.isString() ? data.asString() : data.toString();
    }

    private static JsonNode parseCloudEvent(String message) {
        if (message == null || !message.contains(SPECVERSION)) { // cheap check before parsing
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(message);
            if (node.isObject() && node.hasNonNull(SPECVERSION)
                    && node.hasNonNull(ID) && node.hasNonNull(SOURCE)
                    && node.hasNonNull(TYPE)) {
                return node;
            }
        } catch (JacksonException e) {
            // not JSON, so not a CloudEvent
            log.error("Error parsing CloudEvent message", e);
        }
        return null;
    }

    private void processTask(T task) {
        var retryCount = task.getRetryCount();
        RuntimeException suppressed = null;
        for (int i = 0; i <= retryCount; i++) {
            if (i != 0) {
                log.debug("Retry executing task {} {} (number of retries {})",task.getTaskName(), task.getTaskId(), i);
            }
            try {
                this.processor.process(task);
                break;
            } catch (RuntimeException e) {
                log.debug("Exception thrown when executing task {} {}", task.getTaskName(), task.getTaskId(), e);
                if (suppressed == null) {
                    suppressed = e;
                } else if (e != suppressed) {
                    suppressed.addSuppressed(e);
                }
            }
        }
        if (suppressed != null) {
            log.error("Error when processing the task {} after {} retries", processor.getName(), retryCount, suppressed);
            // Update the status of the task
            var asyncTasksService = taskService == null
                    ? LegacyAsyncTasksRuntimeServices.getService(TaskService.class)
                    : taskService;
            var status = asyncTasksService.getStatus(task.getTaskId());
            status.setState(COMPLETED);
            status.setErrorMessage(suppressed.getMessage());
            status.setErrorCode(SC_INTERNAL_SERVER_ERROR);
            asyncTasksService.setStatus(status);
        }
    }

    public void publishMessageToQueue(String key, String message) {
        var newMessage = new Message(key, message);
        partition.add(newMessage);
    }

    public void stop() {
        log.debug("{}: Receives Stop signal", processor.getName());
        stop = true;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        MemTaskQueue<?> other = (MemTaskQueue<?>) obj;
        if (!processor.equals(other.processor)) {
            return false;
        }
        return partition.equals(other.partition);
    }

    @Override
    public String toString() {
        return "MemTaskQueue{" + "taskName=" + processor.toString() + ", partition=" + ArrayUtils.toString(partition)
                + "}";
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        var result = 1;
        result = prime * result + ((processor == null) ? 0 : processor.hashCode());
        result = prime * result + ((partition.isEmpty()) ? 0 : ArrayUtils.hashCode(partition));
        return result;
    }

    private record Message(String key, String message) {

        @Override
        public boolean equals(Object o) {
            if (this == o)
                return true;
            if (o == null || getClass() != o.getClass())
                return false;
            Message other = (Message) o;
            return StringUtils.equals(key, other.key) && StringUtils.equals(message, other.message);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(key);
            result = 31 * result + Objects.hash(message);
            return result;
        }

        @Override
        public String toString() {
            return "Message{" + "key=" + key + ", message=" + message + '}';
        }
    }
}

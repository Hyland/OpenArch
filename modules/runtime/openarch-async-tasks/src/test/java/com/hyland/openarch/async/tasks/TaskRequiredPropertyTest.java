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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.util.StringUtils;

/**
 * Verifies that a task is only activated when its required configuration property resolves to a non-blank value, so a task
 * can ship disabled by default and be turned on purely by configuration.
 */
public class TaskRequiredPropertyTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RequiredPropertyTasksTestConfiguration.class);

    @Test
    public void activatesTaskWhenRequiredPropertyIsPresent() {
        runner.withPropertyValues(RequiredPropertyTasksTestConfiguration.PRESENT_PROPERTY
                + "=content-lake-test-evStoreWrite")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(TaskServiceImpl.class).isTaskAvailable("gatedPresentTask")).isTrue();
                });
    }

    @Test
    public void disablesTaskWhenRequiredPropertyIsMissing() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(TaskServiceImpl.class).isTaskAvailable("gatedAbsentTask")).isFalse();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "\t", "false", "topic-arn", "queue'with-quotes" })
    void retainsNonblankPropertySemanticsRatherThanBooleanFlagSemantics(String value) {
        runner.withPropertyValues(RequiredPropertyTasksTestConfiguration.PRESENT_PROPERTY + "=" + value)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(TaskServiceImpl.class).isTaskAvailable("gatedPresentTask"))
                            .isEqualTo(StringUtils.hasText(value));
                });
    }
}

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
package com.hyland.openarch.ecm.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;

class CoreTaskProcessorsAutoConfigurationTest {

    @Test
    void compatibilityCoreTasksKeepTheirTypedNamesSizesAndLegacyProcessors() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CoreTaskProcessorsAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(TaskProcessorConfiguration.class).values())
                            .extracting(TaskProcessorConfiguration::name).containsExactlyInAnyOrder(
                                    "deletion", "cleanupOrphans", "computeDigest", "updateAceStatus",
                                    "blobGarbageCollector", "retentionExpired");
                    assertThat(context.getBeansOfType(TaskProcessorConfiguration.class).values())
                            .allSatisfy(definition -> {
                                assertThat(definition.bucketSize()).isEqualTo(100);
                                assertThat(definition.batchSize()).isEqualTo(25);
                                if (definition.name().equals("deletion") || definition.name().equals("retentionExpired")) {
                                    assertThat(definition.processor().getClass().getSimpleName()).doesNotStartWith("Legacy");
                                } else {
                                    assertThat(definition.processor().getClass().getSimpleName()).startsWith("Legacy");
                                }
                            });
                });
    }
}

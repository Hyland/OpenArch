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
package com.hyland.openarch.springboot.server;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class ServerInfoContributorTest {

    @Test
    void contributesServerApplicationInformation() {
        new ApplicationContextRunner().withUserConfiguration(InfoConfiguration.class)
                .withPropertyValues("springboot.app.name=App", "springboot.app.version=1.2",
                        "springboot.app.product-version=3.4")
                .run(context -> {
                    Info.Builder builder = new Info.Builder();
                    context.getBean(ServerInfoContributor.class).contribute(builder);

                    assertThat(builder.build().get("name")).isEqualTo("App");
                    assertThat(builder.build().get("version")).isEqualTo("1.2");
                    assertThat(builder.build().get("productVersion")).isEqualTo("3.4");
                    assertThat(builder.build().get("springVersion")).isNotNull();
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ServerApplicationInfo.class)
    @Import(ServerInfoContributor.class)
    static class InfoConfiguration {
    }
}

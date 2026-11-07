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
package com.hyland.openarch.ecm.core.storage.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.storage.FulltextExtractionSupport;
import com.hyland.openarch.ecm.core.storage.FulltextSupport;
import com.hyland.openarch.ecm.core.storage.TestStubFulltextSupport;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

public class TestFulltextSpringContext {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner();

    @Test
    public void getFulltextSupport_withoutSupportBean_failsExplicitly() {
        contextRunner.withUserConfiguration(OnlySpringContextConfiguration.class).run(context -> {
            assertThrows(NoSuchBeanDefinitionException.class, () -> context.getBean(FulltextSupport.class));
        });
    }

    @Test
    public void getFulltextSupport_withDefaultSupportBean_returnsConfiguredBean() {
        contextRunner.withUserConfiguration(OnlySpringContextConfiguration.class, FulltextSupportConfiguration.class)
                .run(context -> {
                    FulltextSupport expected = context.getBean(FulltextSupport.class);
                    FulltextSupport actual = context.getBean(FulltextSupport.class);

                    assertSame(expected, actual);
                    assertInstanceOf(FulltextExtractionSupport.class, actual);
                });
    }

    @Test
    public void getFulltextSupport_withCustomSupportBean_returnsCustomBean() {
        contextRunner.withUserConfiguration(OnlySpringContextConfiguration.class, CustomSupportConfiguration.class)
                .run(context -> {
                    FulltextSupport expected = context.getBean("dummyStubFulltextSupport", FulltextSupport.class);
                    FulltextSupport actual = context.getBean(FulltextSupport.class);

                    assertEquals(1, context.getBeansOfType(FulltextSupport.class).size());
                    assertSame(expected, actual);
                    assertInstanceOf(TestStubFulltextSupport.class, actual);
                });
    }

    @Test
    public void getFulltextSupport_withMultipleBeansAndPrimary_returnsPrimaryBean() {
        contextRunner.withUserConfiguration(OnlySpringContextConfiguration.class, MultipleSupportWithPrimaryConfiguration.class)
                .run(context -> {
                    FulltextSupport expected = context.getBean("primaryFulltextSupport", FulltextSupport.class);
                    FulltextSupport actual = context.getBean(FulltextSupport.class);

                    assertSame(expected, actual);
                    assertInstanceOf(PrimaryStubFulltextSupport.class, actual);
                });
    }

    @Test
    public void getFulltextSupport_withMultipleBeansWithoutPrimary_throwsNoUniqueBeanDefinitionException() {
        contextRunner.withUserConfiguration(OnlySpringContextConfiguration.class,
                MultipleSupportWithoutPrimaryConfiguration.class).run(context -> {
                    assertThrows(NoUniqueBeanDefinitionException.class, () -> context.getBean(FulltextSupport.class));
                });
    }

    @TestConfiguration
    static class OnlySpringContextConfiguration {
    }

    @Test
    public void defaultSupportBelongsToItsOriginatingContext() {
        contextRunner.withUserConfiguration(FulltextSupportConfiguration.class).run(first ->
                contextRunner.withUserConfiguration(FulltextSupportConfiguration.class).run(second ->
                        assertNotSame(first.getBean(FulltextSupport.class), second.getBean(FulltextSupport.class))));
    }

    @Test
    public void singletonProviderAndFallbackWrappersAreRetired() {
        for (String path : new String[] { "FulltextSupportProvider.java", "LegacyFulltextExtractionSupport.java",
                "config/FulltextSpringContext.java" }) {
            assertFalse(Files.exists(Path.of(
                    "src/main/java/com/hyland/openarch/ecm/core/storage", path)));
        }
    }

    @TestConfiguration
    static class CustomSupportConfiguration {

        @Bean
        public FulltextSupport dummyStubFulltextSupport() {
            return new TestStubFulltextSupport();
        }
    }

    @TestConfiguration
    static class MultipleSupportWithPrimaryConfiguration {

        @Bean
        @Primary
        public FulltextSupport primaryFulltextSupport() {
            return new PrimaryStubFulltextSupport();
        }

        @Bean
        public FulltextSupport secondaryFulltextSupport() {
            return new SecondaryStubFulltextSupport();
        }
    }

    @TestConfiguration
    static class MultipleSupportWithoutPrimaryConfiguration {

        @Bean
        public FulltextSupport firstFulltextSupport() {
            return new TestStubFulltextSupport();
        }

        @Bean
        public FulltextSupport secondFulltextSupport() {
            return new SecondaryStubFulltextSupport();
        }
    }

    static class PrimaryStubFulltextSupport extends TestStubFulltextSupport {
    }

    static class SecondaryStubFulltextSupport extends TestStubFulltextSupport {
    }
}

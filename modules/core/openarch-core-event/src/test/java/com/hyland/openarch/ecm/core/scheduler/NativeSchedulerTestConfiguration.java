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
package com.hyland.openarch.ecm.core.scheduler;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import javax.security.auth.login.LoginException;
import java.util.Map;

import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.scheduler.config.SchedulerAutoConfiguration;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;

@Configuration(proxyBeanMethods = false)
@Import(ImperativeTransactionAutoConfiguration.class)
@ImportAutoConfiguration({ ClusterNodeAutoConfiguration.class, SchedulerAutoConfiguration.class })
public class NativeSchedulerTestConfiguration {

    @Bean
    CoreSessionAccess sessions() throws LoginException {
        var sessions = mock(CoreSessionAccess.class);
        var login = new LoginServiceImpl(name -> new SystemPrincipal());
        when(sessions.loginUserOrSystem(anyString())).thenAnswer(invocation ->
                login.loginUserOrSystem(invocation.getArgument(0)));
        return sessions;
    }

    @Bean
    DummyScheduledJob job() {
        return new DummyScheduledJob();
    }

    @Bean
    @ConditionalOnProperty(name = "test.schedule.enabled", havingValue = "true", matchIfMissing = true)
    ScheduleDefinition schedule(Environment environment, DummyScheduledJob job) {
        return new ScheduleDefinition(environment.getProperty("test.schedule.id", "testing"),
                environment.getProperty("test.schedule.cron", "*/1 * * * * ?"), null, "Administrator", () -> job, Map.of());
    }
}

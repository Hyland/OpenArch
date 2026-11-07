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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.config.CoreSessionAccessAutoConfiguration;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.trash.TrashServiceImpl;
import com.hyland.openarch.runtime.api.login.LoginService;

@AutoConfiguration(after = CoreSessionAccessAutoConfiguration.class)
public class TrashServiceAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(TrashService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public TrashServiceImpl trashService(EventService events, ObjectProvider<TaskService> tasks, CoreSessionAccess sessions) {
        return new TrashServiceImpl(events, tasks::getObject, sessions);
    }

    @Bean
    @Lazy
    @ConditionalOnMissingBean(TrashService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    TrashServiceImpl legacyTrashService(ObjectProvider<CoreSessionService> sessions, ObjectProvider<LoginService> logins,
            ObjectProvider<EventService> events, ObjectProvider<TaskService> tasks) {
        var access = new CoreSessionAccess(sessions::getObject, logins::getObject);
        return new TrashServiceImpl(events::getObject, tasks::getObject, access);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<TrashService> legacyTrashServiceBinding(ObjectProvider<TrashService> service) {
        return new LegacyServiceBinding<>(TrashService.class, service::getObject);
    }
}

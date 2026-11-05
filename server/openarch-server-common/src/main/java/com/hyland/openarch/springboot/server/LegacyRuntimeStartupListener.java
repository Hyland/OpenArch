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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationListener;

import com.hyland.openarch.runtime.RuntimeService;
import com.hyland.openarch.runtime.api.Framework;

@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacyRuntimeStartupListener implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(LegacyRuntimeStartupListener.class);

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        boolean strict = event.getApplicationContext().getEnvironment()
                .getProperty(Framework.STRICT_STARTUP_SYSTEM_PROP, Boolean.class, true);
        if (strict) {
            RuntimeService runtime = Framework.getRuntime();
            if (runtime == null) {
                log.error("Shutting down because OpenArch Runtime is not initialized");
                SpringApplication.exit(event.getApplicationContext(), () -> 1);
            } else if (runtime.hasErrors()) {
                log.error("Shutting down because of OpenArch Runtime errors at startup in strict mode");
                SpringApplication.exit(event.getApplicationContext(), () -> 1);
            }
        }
    }
}

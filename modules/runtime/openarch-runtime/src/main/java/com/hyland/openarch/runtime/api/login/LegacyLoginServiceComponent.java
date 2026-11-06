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
package com.hyland.openarch.runtime.api.login;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.hyland.openarch.runtime.model.DefaultComponent;

/** Legacy principal-factory registration adapter. */
public class LegacyLoginServiceComponent extends DefaultComponent {

    private static final Logger log = LogManager.getLogger(LegacyLoginServiceComponent.class);

    private LoginServiceImpl service = new LoginServiceImpl();

    @Override
    public void start() {
        this.<PrincipalFactoryDescriptor> getRegistryContribution("principalFactory").ifPresent(descriptor -> {
            try {
                service = new LoginServiceImpl(descriptor.klass.getDeclaredConstructor().newInstance());
            } catch (ReflectiveOperationException e) {
                log.error("Unable to instantiate LoginAs implementation", e);
            }
        });
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}

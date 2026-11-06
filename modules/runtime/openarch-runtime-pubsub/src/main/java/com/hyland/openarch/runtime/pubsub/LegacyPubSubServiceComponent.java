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
package com.hyland.openarch.runtime.pubsub;

import java.util.List;

import com.hyland.openarch.runtime.RuntimeServiceException;
import com.hyland.openarch.runtime.model.DefaultComponent;

/** Legacy lifecycle and XML provider-selection adapter. */
public class LegacyPubSubServiceComponent extends DefaultComponent {

    private final PubSubServiceImpl service = new PubSubServiceImpl(this::createProvider);

    private PubSubProvider createProvider() {
        List<PubSubProviderDescriptor> descriptors = getRegistryContributions(PubSubServiceImpl.XP_CONFIG);
        if (descriptors.isEmpty()) {
            return new MemPubSubProvider();
        }
        String className = descriptors.getLast().klass;
        try {
            return Class.forName(className).asSubclass(PubSubProvider.class).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | ClassCastException e) {
            throw new RuntimeServiceException("Cannot create PubSub provider: " + className, e);
        }
    }

    @Override
    public int getApplicationStartedOrder() {
        return -490;
    }

    @Override
    public void start() {
        service.start();
    }

    @Override
    public void stop() {
        service.stop();
    }

    @Override
    public void deactivate() {
        service.close();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}

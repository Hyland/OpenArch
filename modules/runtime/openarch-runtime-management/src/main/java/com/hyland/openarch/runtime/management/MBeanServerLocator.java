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
package com.hyland.openarch.runtime.management;

import java.util.Objects;

import javax.management.MBeanServer;
import javax.management.ObjectName;

/** Resolves management resources only in the server selected by the owning Spring context. */
public final class MBeanServerLocator implements ServerLocator {

    private final MBeanServer server;

    public MBeanServerLocator(MBeanServer server) {
        this.server = Objects.requireNonNull(server);
    }

    @Override
    public MBeanServer lookupServer() {
        return server;
    }

    @Override
    public MBeanServer lookupServer(String domainName) {
        return server;
    }

    @Override
    public MBeanServer lookupServer(ObjectName name) {
        if (!server.isRegistered(name)) {
            throw new ManagementRuntimeException(name + " is not registered");
        }
        return server;
    }
}

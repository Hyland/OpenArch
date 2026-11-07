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
package com.hyland.openarch.ecm.core.test;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;

public final class ApplicationArchiveAssertions {

    private static final String RUNTIME = "com/hyland/openarch/runtime/";

    private static final Set<String> RETIRED_CLASSES = Set.of("RuntimeService", "RuntimeMessage",
            "RuntimeMessageHandler", "RuntimeMessageHandlerImpl", "api/Framework", "api/BindingException",
            "api/DefaultServiceProvider", "api/ServiceProvider", "api/SharedResourceLoader");

    private static final Set<String> RETIRED_COMPONENT_OWNERS = Set.of(
            "com/hyland/openarch/runtime/mongodb/MongoDBComponent.class",
            "com/hyland/openarch/ecm/core/transientstore/TransientStorageComponent.class",
            "com/hyland/openarch/ecm/core/DocumentEnrichmentComponent.class",
            "com/hyland/openarch/ecm/core/event/raiser/DocumentEventRaiserComponent.class",
            "com/hyland/openarch/ecm/core/event/raiser/DocumentEventSenderComponent.class",
            "com/hyland/hxpr/transform/TransformComponent.class");

    private ApplicationArchiveAssertions() {
    }

    public static void assertNoLegacyRuntime(Path archive) throws IOException {
        try (var jar = new JarFile(archive.toFile())) {
            for (var attribute : jar.getManifest().getMainAttributes().keySet()) {
                assertFalse(attribute.toString().startsWith("Bundle-")
                        || attribute.toString().equals("Repository-Component"),
                        () -> archive + " publishes retired manifest attribute " + attribute);
            }
            for (var library : jar.stream().filter(entry -> entry.getName().startsWith("BOOT-INF/lib/")
                    && entry.getName().endsWith(".jar")).toList()) {
                boolean repositoryLibrary = library.getName().startsWith("BOOT-INF/lib/openarch-")
                        || library.getName().startsWith("BOOT-INF/lib/hxpr-");
                assertFalse(Set.of("openarch-runtime-api-", "openarch-runtime-osgi-", "org.osgi.core-", "/guice-")
                        .stream().anyMatch(library.getName()::contains),
                        () -> archive + " contains retired runtime library " + library.getName());
                try (var nested = new JarInputStream(jar.getInputStream(library))) {
                    var manifest = nested.getManifest();
                    if (manifest != null) {
                        assertFalse(manifest.getMainAttributes().containsKey(
                                new java.util.jar.Attributes.Name("Repository-Component")),
                                () -> library.getName() + " publishes component registrations");
                        if (repositoryLibrary) {
                            assertFalse(manifest.getMainAttributes().keySet().stream()
                                    .anyMatch(key -> key.toString().startsWith("Bundle-")),
                                    () -> library.getName() + " publishes retired bundle metadata");
                        }
                    }
                    for (var entry = nested.getNextJarEntry(); entry != null; entry = nested.getNextJarEntry()) {
                        var name = entry.getName();
                        boolean retired = name.startsWith(RUNTIME + "model/")
                                || name.startsWith("com/hyland/openarch/common/xmap/registry/")
                                || name.equals("com/hyland/openarch/common/utils/BundleUtils.class")
                                || name.startsWith(RUNTIME + "osgi/")
                                || name.startsWith(RUNTIME + "test/runner/")
                                || name.startsWith(RUNTIME + "mockito/")
                                || RETIRED_CLASSES.stream().anyMatch(type -> name.equals(RUNTIME + type + ".class"))
                                || name.equals("com/hyland/openarch/common/RuntimeMode.class")
                                || RETIRED_COMPONENT_OWNERS.contains(name)
                                || name.equals("com/hyland/openarch/ecm/core/schema/types/resolver/"
                                        + "ObjectResolverServiceImpl.class")
                                || (repositoryLibrary && !library.getName().endsWith("-tests.jar")
                                        && name.endsWith(".class") && name.substring(name.lastIndexOf('/') + 1)
                                        .startsWith("Legacy") && !name.startsWith("com/hyland/hxpr/rest/graph/model/"));
                        assertFalse(retired, () -> library.getName() + " contains retired runtime entry " + name);
                    }
                }
            }
        }
    }
}

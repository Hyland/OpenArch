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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyFeatureDeploymentArchitectureTest {

    private static final Pattern LEGACY_TEST_RUNTIME = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.test\\.runner\\.(?:Deploys?|Feature|Features|FeaturesExtension);"
                    + "|@(?>Deploys?|Feature|Features)(?:\\s*\\(|\\b)"
                    + "|@ExtendWith\\s*\\(\\s*FeaturesExtension\\.class\\b)");

    private static final Pattern LEGACY_RUNTIME_ACCESS = Pattern.compile("(?:Framework|CoreInstance)\\s*\\.");

    private static final Pattern RETIRED_RUNTIME_IMPORT = Pattern.compile(
            "(?m)^\\s*import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\."
                    + "(?:model\\.|osgi\\.|api\\.(?:Framework|BindingException|DefaultServiceProvider|ServiceProvider|SharedResourceLoader)[;.]"
                    + "|Runtime(?:Service|Message(?:Handler(?:Impl)?)?)[;.])");

    private static final Pattern RETIRED_COMPONENT_XML = Pattern.compile(
            "(?m)^\\s*<(?:component|extension-point|extension)(?:\\s|>)");

    private static final Pattern RETIRED_ENGINE_IMPORT = Pattern.compile(
            "(?m)^\\s*import\\s+(?:static\\s+)?(?:org\\.osgi\\.|com\\.google\\.inject\\."
                    + "|com\\.hyland\\.openarch\\.common\\.xmap\\.registry\\.)");

    @Test
    void runtimeHarnessDependenciesAreConfinedToTheirOwnModule() throws Exception {
        Path repository = findRepositoryRoot();
        for (Path modules : List.of(repository.resolve("community/modules"), repository.resolve("modules"))) {
            try (var files = Files.walk(modules)) {
                for (Path file : files.filter(path -> path.getFileName().toString().equals("pom.xml"))
                        .filter(path -> !path.getParent().getFileName().toString().equals("openarch-runtime-test"))
                        .toList()) {
                    assertThat(Files.readString(file)).as(repository.relativize(file).toString())
                            .doesNotContain("<artifactId>openarch-runtime-test</artifactId>");
                }
            }
        }
        assertThat(Files.readString(repository.resolve(
                "community/modules/runtime/openarch-runtime-springboot/pom.xml")))
                .doesNotContain("<artifactId>guice</artifactId>");
    }

    @Test
    void sharedNativeFixtureGuardsDoNotLinkToFramework() throws Exception {
        var repository = findRepositoryRoot();
        for (String source : List.of(
                "community/modules/core/openarch-core-test/src/main/java/com/hyland/openarch/ecm/core/test/NativeRepositoryTest.java",
                "community/modules/platform/openarch-usermanager-test/src/main/java/com/hyland/openarch/ecm/platform/usermanager/AbstractUserManagerResolverTestCase.java")) {
            assertThat(Files.readString(repository.resolve(source)))
                    .doesNotContain("import com.hyland.openarch.runtime.api.Framework;", "Framework.isInitialized()")
                    .contains("RuntimeFreeContextInitializer", "ClassNotFoundException.class", "new FilteredClassLoader(");
        }
    }

    @Test
    void migratedUtilitiesDoNotPublishBundleMetadata() throws Exception {
        Path communityModules = findRepositoryRoot().resolve("community/modules");
        for (String module : List.of("core/openarch-core-io", "core/openarch-core-query",
                "core/openarch-core-management-jtajca", "runtime/openarch-common")) {
            Path root = communityModules.resolve(module);
            assertThat(root.resolve("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
            assertThat(Files.readString(root.resolve("pom.xml")))
                    .doesNotContain("<manifest.file>", "<manifestFile>", "<Bundle-")
                    .contains("<archive combine.self=\"override\" />");
        }
    }

    @Test
    void featureDeploymentIsRetiredFromAllJavaSources() throws Exception {
        Path repository = findRepositoryRoot();
        List<String> violations = new ArrayList<>();

        for (Path modules : List.of(repository.resolve("community/modules"), repository.resolve("modules"))) {
            try (var files = Files.walk(modules)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> isJavaTestSource(path) || isJavaMainSource(path))
                        .toList()) {
                    if (LEGACY_TEST_RUNTIME.matcher(Files.readString(file)).find()) {
                        violations.add(repository.relativize(file).toString());
                    }
                }
            }
        }

        assertThat(violations).as("Tests must use ordinary Spring/JUnit fixtures, not the retired Features/Deploy engine")
                .isEmpty();
    }

    @Test
    void testHarnessAndMockitoPluginAreRetiredWithoutDeletingUtilityCoverage() throws Exception {
        var module = findRepositoryRoot().resolve("community/modules/runtime/openarch-runtime-test");
        var sources = module.resolve("src/main/java");
        if (Files.isDirectory(sources)) {
            try (var files = Files.walk(sources)) {
                assertThat(files.filter(path -> path.toString().endsWith(".java")).toList()).isEmpty();
            }
        }
        assertThat(module.resolve("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(module.resolve("src/test/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(module.resolve("src/main/resources/loader.properties")).doesNotExist();
        assertThat(module.resolve("src/main/resources/mockito-extensions/org.mockito.plugins.AnnotationEngine"))
                .doesNotExist();
        assertThat(Files.readString(module.resolve("pom.xml")))
                .doesNotContain("<artifactId>guice</artifactId>", "<artifactId>classgraph</artifactId>",
                        "<artifactId>openarch-runtime-osgi</artifactId>", "<manifest.file>", "<manifestFile>")
                .contains("<archive combine.self=\"override\" />");
        assertThat(module.resolve("src/test/java/com/hyland/openarch/runtime/metrics/TestMetricsService.java"))
                .isRegularFile();
        assertThat(module.resolve("src/test/java/com/hyland/openarch/runtime/TestEventService.java")).isRegularFile();
        assertThat(module.resolve("src/test/java/com/hyland/openarch/runtime/management/TestMBeanInfoFactory.java"))
                .isRegularFile();
    }

    @Test
    void standaloneOsgiAdapterAndItsBuildRegistrationAreRetired() throws Exception {
        var repository = findRepositoryRoot();
        assertThat(repository.resolve("community/modules/runtime/openarch-runtime-osgi/pom.xml")).doesNotExist();
        assertThat(Files.readString(repository.resolve("community/modules/runtime/pom.xml")))
                .doesNotContain("<module>openarch-runtime-osgi</module>");
        for (String pom : List.of("pom.xml", "community/pom.xml", "community/sonarcloud/report-aggregate/pom.xml")) {
            assertThat(Files.readString(repository.resolve(pom)))
                    .doesNotContain("<artifactId>openarch-runtime-osgi</artifactId>");
        }
    }

    @Test
    void frameworkRuntimeAccessIsRetiredFromAllProductionSources() throws Exception {
        Path repository = findRepositoryRoot();
        List<String> violations = new ArrayList<>();

        for (Path modules : List.of(repository.resolve("community/modules"), repository.resolve("modules"))) {
            try (var files = Files.walk(modules)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java"))
                        .filter(LegacyFeatureDeploymentArchitectureTest::isJavaMainSource)
                        .toList()) {
                    if (LEGACY_RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                        violations.add(repository.relativize(file).toString());
                    }
                }
            }
        }

        assertThat(violations).as("Production code must use supplied Spring owners, not Framework/CoreInstance")
                .isEmpty();
    }

    @Test
    void retiredRuntimeTypesAreAbsentFromTheReceivingClasspath() {
        var loader = getClass().getClassLoader();
        for (String type : List.of("RuntimeService", "RuntimeMessage", "api.Framework", "api.ServiceProvider",
                "api.SharedResourceLoader", "model.DefaultComponent", "model.ComponentManager",
                "model.impl.ComponentRegistry", "model.impl.XMapContext", "osgi.OSGiRuntimeService")) {
            var name = "com.hyland.openarch.runtime." + type;
            assertThatExceptionOfType(ClassNotFoundException.class).as(name)
                    .isThrownBy(() -> loader.loadClass(name));
        }
    }

    @Test
    void retiredRuntimeImportsAreAbsentFromProductionAndTestSources() throws Exception {
        var repository = findRepositoryRoot();
        List<String> violations = new ArrayList<>();
        for (String root : List.of("community/modules", "modules", "community/server", "server")) {
            try (var files = Files.walk(repository.resolve(root))) {
                for (var file : files.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> isJavaMainSource(path) || isJavaTestSource(path)).toList()) {
                    var source = Files.readString(file);
                    if (RETIRED_RUNTIME_IMPORT.matcher(source).find() || RETIRED_ENGINE_IMPORT.matcher(source).find()) {
                        violations.add(repository.relativize(file).toString());
                    }
                }
            }
        }
        assertThat(violations).as("The retired Framework/component engine must not be reintroduced").isEmpty();
    }

    @Test
    void runtimeUtilityArchiveDoesNotPublishComponentMetadata() throws Exception {
        var module = findRepositoryRoot().resolve("community/modules/runtime/openarch-runtime");
        assertThat(module.resolve("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(module.resolve("src/test/resources/ListenerExtension.xml")).doesNotExist();
        assertThat(Files.readString(module.resolve("pom.xml")))
                .doesNotContain("<manifest.file>", "<manifestFile>", "<groupId>org.osgi</groupId>")
                .contains("<archive combine.self=\"override\" />");
    }

    @Test
    void parentBuildsAndNormalApplicationsDoNotPublishOrMaskRuntimeMetadata() throws Exception {
        var repository = findRepositoryRoot();
        for (String pom : List.of("pom.xml", "community/pom.xml")) {
            assertThat(Files.readString(repository.resolve(pom)))
                    .doesNotContain("<manifestFile>", "<manifest.file", "<Bundle-", "<artifactId>org.osgi.core</artifactId>",
                            "<artifactId>guice</artifactId>", "<guice.version>", "<osgi.version>")
                    .contains("<archive combine.self=\"override\" />");
        }
        for (String pom : List.of("community/server/openarch-app/pom.xml", "server/hxpr-app/pom.xml")) {
            assertThat(Files.readString(repository.resolve(pom)))
                    .doesNotContain("native-runtime-implementation-free");
        }
        assertThat(Files.readString(repository.resolve(".github/workflows/test-and-scan.yml")))
                .doesNotContain("native-runtime-implementation-free");
    }

    @Test
    void xmlContributionRegistriesAreRetiredWithoutRemovingOrdinaryXmlMapping() {
        var loader = getClass().getClassLoader();
        assertThatExceptionOfType(ClassNotFoundException.class)
                .isThrownBy(() -> loader.loadClass("com.hyland.openarch.common.utils.BundleUtils"));
        for (String type : List.of("Registry", "MapRegistry", "SingleRegistry", "XRegistry", "XRegistryId",
                "XMerge", "XEnable", "XRemove")) {
            var name = "com.hyland.openarch.common.xmap.registry." + type;
            assertThatExceptionOfType(ClassNotFoundException.class).as(name)
                    .isThrownBy(() -> loader.loadClass(name));
        }
        assertThat(com.hyland.openarch.common.xmap.XMap.class.getName())
                .isEqualTo("com.hyland.openarch.common.xmap.XMap");
    }

    @Test
    void componentXmlAndBundleManifestsAreRetiredFromProductionAndTestResources() throws Exception {
        var repository = findRepositoryRoot();
        List<String> violations = new ArrayList<>();
        for (String root : List.of("community/modules", "modules", "community/server", "server")) {
            try (var files = Files.walk(repository.resolve(root))) {
                for (var file : files.filter(Files::isRegularFile)
                        .filter(path -> path.toString().contains("/src/"))
                        .filter(path -> path.toString().endsWith(".xml")
                                || path.getFileName().toString().equals("MANIFEST.MF")).toList()) {
                    var source = Files.readString(file);
                    if (RETIRED_COMPONENT_XML.matcher(source).find()
                            || file.getFileName().toString().equals("MANIFEST.MF")
                                    && (source.contains("Bundle-") || source.contains("Repository-Component"))) {
                        violations.add(repository.relativize(file).toString());
                    }
                }
            }
        }
        assertThat(violations).as("Spring/JUnit composition must not revive component XML or bundle manifests").isEmpty();
    }

    private static Path findRepositoryRoot() {
        Path candidate = Path.of("").toAbsolutePath();
        while (candidate != null) {
            if (Files.isRegularFile(candidate.resolve("community/pom.xml"))
                    && Files.isDirectory(candidate.resolve("modules"))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        throw new IllegalStateException("Cannot locate repository root from " + Path.of("").toAbsolutePath());
    }

    private static boolean isJavaTestSource(Path path) {
        for (int index = 0; index <= path.getNameCount() - 4; index++) {
            if (path.getName(index).toString().equals("src") && path.getName(index + 1).toString().equals("test")
                    && path.getName(index + 2).toString().equals("java")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isJavaMainSource(Path path) {
        for (int index = 0; index <= path.getNameCount() - 4; index++) {
            if (path.getName(index).toString().equals("src") && path.getName(index + 1).toString().equals("main")
                    && path.getName(index + 2).toString().equals("java")) {
                return true;
            }
        }
        return false;
    }

}

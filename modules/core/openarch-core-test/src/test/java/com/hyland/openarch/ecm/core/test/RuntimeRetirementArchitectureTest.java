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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;

class RuntimeRetirementArchitectureTest {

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
    void runtimeHarnessDependenciesAreRetired() throws Exception {
        Path repository = findRepositoryRoot();
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var parser = factory.newDocumentBuilder();
        for (Path modules : List.of(repository.resolve("community/modules"), repository.resolve("modules"),
                repository.resolve("community/server"), repository.resolve("server"))) {
            try (var files = Files.walk(modules)) {
                for (Path file : files.filter(path -> path.getFileName().toString().equals("pom.xml"))
                        .toList()) {
                    var dependencies = parser.parse(file.toFile()).getElementsByTagName("dependency");
                    for (int index = 0; index < dependencies.getLength(); index++) {
                        var children = dependencies.item(index).getChildNodes();
                        for (int child = 0; child < children.getLength(); child++) {
                            var node = children.item(child);
                            if ("artifactId".equals(node.getNodeName())) {
                                assertThat(node.getTextContent().trim())
                                        .as(repository.relativize(file).toString())
                                        .isNotIn("openarch-runtime-test", "openarch-runtime-api",
                                                "openarch-runtime-osgi", "org.osgi.core", "guice");
                            }
                        }
                    }
                }
            }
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
    void frameworkRuntimeAccessIsRetiredFromAllProductionSources() throws Exception {
        Path repository = findRepositoryRoot();
        List<String> violations = new ArrayList<>();

        for (Path modules : List.of(repository.resolve("community/modules"), repository.resolve("modules"))) {
            try (var files = Files.walk(modules)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java"))
                        .filter(RuntimeRetirementArchitectureTest::isJavaMainSource)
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

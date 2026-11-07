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
package com.hyland.openarch.ecm.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyCoreRuntimeArchitectureTest {

    @Test
    void cachedRepositoriesHaveNoRuntimeOwnerOrReflectiveInvalidatorFallback() throws Exception {
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/storage/dbs/LegacyDBSCachingRepository.java"))
                .doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/storage/dbs/DBSCachingRepository.java")))
                .doesNotContain("LegacyDBSRuntimeServices", "legacyClusterService", "getDeclaredConstructor");
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/storage/dbs/DBSPubSubInvalidator.java")))
                .doesNotContain("public DBSPubSubInvalidator()");
    }

    private static final Set<String> LEGACY_ADAPTERS = Set.of();

    private static final Set<String> LEGACY_COMPONENTS = Set.of();

    private static final Pattern RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\.api\\.Framework;|"
                    + "import\\s+io\\.dropwizard\\.metrics5\\.SharedMetricRegistries;|"
                    + "Framework\\.|CoreInstance\\.|SharedMetricRegistries\\.)");

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void runtimeAccessIsConfinedToLegacyAdapters() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/ecm/core");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                    assertThat(file.getFileName().toString()).as("Runtime access in %s", file)
                            .isIn(LEGACY_ADAPTERS);
                }
                if (COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                    assertThat(file.getFileName().toString()).as("Component runtime access in %s", file)
                            .isIn(LEGACY_COMPONENTS);
                }
            }
        }
    }

    @Test
    void coreSessionXmlAndNativeFallbackAreRetired() throws Exception {
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/LegacyCoreSessionServices.java")).doesNotExist();
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/api/LegacyCoreSessionService.java"))
                .doesNotExist();
        for (var name : List.of("SessionImpl", "DocumentImpl")) {
            assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core", name + ".java")))
                    .doesNotContain("LegacyCoreSessionServices", "services == null", "services = null");
        }
        assertThat(Files.notExists(Path.of("src/main/resources/OSGI-INF/CoreSessionService.xml"))).isTrue();
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/api/CoreSessionServiceImpl.java")))
                .doesNotContain("LegacyCoreSessionServices", "services == null", "CoreSessionServiceImpl()");
    }

    @Test
    void documentBlobAndTrashXmlOwnershipIsRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/documentblob-service.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/OSGI-INF/trash-service.xml")).doesNotExist();
    }

    @Test
    void securityXmlAndImplicitServiceAcquisitionAreRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/SecurityService.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/OSGI-INF/permissions-contrib.xml")).doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/security/SecurityServiceImpl.java")))
                .doesNotContain("LegacySecurityServices", "services == null", "SecurityServiceImpl()");
    }

    @Test
    void repositoryPoliciesAndAclDenormalizationRequireExplicitOwnership() throws Exception {
        for (var name : List.of("SecurityPolicyServiceImpl", "ACLDenormalizer", "AbstractSecurityPolicy")) {
            assertThat(Files.readString(Path.of(
                    "src/main/java/com/hyland/openarch/ecm/core/security/" + name + ".java")))
                    .doesNotContain("LegacySecurityServices", "services == null", "taskService == null");
        }
    }

    @Test
    void trashRequiresItsSuppliedSessionAndDeferredEventTaskOwners() throws Exception {
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/trash/TrashServiceImpl.java")))
                .doesNotContain("CoreInstance", "LegacyTrash", "TrashServiceImpl()", "sessions = null");
    }

    @Test
    void documentEnrichmentXmlAndExtensionRegistryAreRetired() throws Exception {
        for (var descriptor : java.util.List.of("document-enrichment-service.xml",
                "system-properties-enricher-contrib.xml", "chunks-version-enricher-contrib.xml")) {
            assertThat(Files.notExists(Path.of("src/main/resources/OSGI-INF", descriptor))).isTrue();
            assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        }
        assertThat(Files.notExists(Path.of("src/main/java/com/hyland/openarch/ecm/core/DocumentEnricherRegistry.java")))
                .isTrue();
        assertThat(Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .contains("com.hyland.openarch.ecm.core.config.CoreDocumentEnrichersAutoConfiguration",
                        "com.hyland.openarch.ecm.core.config.DocumentEnrichmentAutoConfiguration");
    }

    @Test
    void repositoryServiceXmlAndImplicitCollaboratorsAreRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/RepositoryService.xml")).doesNotExist();
        for (String name : List.of("LegacyRepositoryRuntimeServices", "LegacyRepositoryService",
                "RepositoryInitializationHandler")) {
            assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/repository/" + name + ".java")).doesNotExist();
        }
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/repository/RepositoryService.java")))
                .doesNotContain("getLegacy", "RepositoryService()", "repositoryManager == null",
                        "clusterService == null", "initializers == null");
    }

    @Test
    void dbsRuntimeAccessAndOwnerlessFallbacksAreRetired() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/ecm/core/storage/dbs");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                assertThat(RUNTIME_ACCESS.matcher(Files.readString(file)).find()).as("Runtime access in %s", file)
                        .isFalse();
                assertThat(Files.readString(file)).as("Ownerless fallback in %s", file)
                        .doesNotContain("LegacyDBSRuntimeServices", "LegacyDBSInvalidations", "services == null");
            }
        }
    }

    @Test
    void repositoryBackendXmlRegistriesAndReflectiveFactoriesAreRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/dbs-repository-service.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        for (var name : Set.of("DBSRepositoryService", "DBSRepositoryRegistry", "DBSRepositoryContributor",
                "AbstractDBSRepositoryDescriptorRegistry", "DBSRepositoryFactory", "DBSCachingRepositoryFactory")) {
            assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/storage/dbs", name + ".java"))
                    .doesNotExist();
        }

        for (var source : List.of("storage/dbs/LegacyDBSRuntimeServices.java",
                "storage/dbs/LegacyDBSInvalidations.java", "storage/LegacyDeltaConfiguration.java")) {
            assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core", source)).doesNotExist();
        }
    }

    @Test
    void deletionAndRetentionWorkersHaveNoCompatibilityAcquisitionAdapters() {
        for (var name : List.of("LegacyDeleteBatchTaskProcessor", "LegacyRetentionExpiredBatchTaskProcessor")) {
            assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/async/tasks", name + ".java"))
                    .doesNotExist();
        }
    }

    @Test
    void nativeRepositoryServiceDoesNotDependOnLegacyInitializationHandler() throws Exception {
        var source = Path.of("src/main/java/com/hyland/openarch/ecm/core/repository/RepositoryService.java");
        assertThat(Files.readString(source)).doesNotContain("RepositoryInitializationHandler");
    }

    @Test
    void nativeCoreSessionTestsDoNotUseFrameworkDirectly() throws Exception {
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/model/LegacyDocumentModelResolver.java"))
                .doesNotExist();
        var source = Files.readString(Path.of("src/test/java/com/hyland/openarch/ecm/core/NativeCoreSessionTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeDigestHelperTestsDoNotMockFramework() throws Exception {
        var source = Files.readString(
                Path.of("src/test/java/com/hyland/openarch/ecm/core/blob/NativeComputeDigestHelperTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void digestSubmissionDoesNotLinkToTheLegacyEventEngine() throws Exception {
        var source = Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/blob/AsyncDigestListener.java"));
        assertThat(source).doesNotContain("com.hyland.openarch.runtime.services.event", "Framework.");
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/blob/LegacyAsyncDigestListener.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/resources/OSGI-INF/asyncdigest-listener-contrib.xml")).doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/config/BlobStoreServicesAutoConfiguration.java")))
                .doesNotContain("LegacyBlobRuntimeServices", "com.hyland.openarch.runtime.services.event");
    }

    @Test
    void nativeSecurityPolicyConstructionTestsDoNotMockFramework() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/security/NativeSecurityPolicyConstructionTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeBlobGarbageCollectorTaskTestsDoNotMockFramework() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/blob/NativeBlobGarbageCollectorTaskProcessorTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeMaintenanceTaskTestsDoNotMockFramework() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/async/tasks/NativeMaintenanceTaskProcessorTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeTrashServiceTestsDoNotMockFramework() throws Exception {
        var source = Files.readString(
                Path.of("src/test/java/com/hyland/openarch/ecm/core/trash/NativeTrashServiceTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeDbsConstructionTestsDoNotMockFramework() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/storage/dbs/NativeDBSConstructionTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeDbsCachingRepositoryTestsDoNotMockFramework() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/storage/dbs/NativeDBSCachingRepositoryTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeSecurityServiceContextsHideFrameworkInsteadOfMockingIt() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/security/SecurityServiceAutoConfigurationTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
    }
}

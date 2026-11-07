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
package com.hyland.openarch.ecm.core.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyCoreApiRuntimeArchitectureTest {

    @Test
    void atomicLockHelpersRequireTheirSuppliedStore() throws Exception {
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/api/LockHelper.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "doAtomically(String key");
    }

    @Test
    void queryDateMathDoesNotReadGlobalTestProperties() throws Exception {
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/query/sql/HXQL.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "TEST_HXQL_NOW");
    }

    @Test
    void aclBlockingRequiresSuppliedAdministratorGroups() throws Exception {
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/api/security/impl/ACLImpl.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "getAdminEverythingACES",
                        "blockInheritance(String username)");
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/api/security/ACL.java")))
                .doesNotContain("blockInheritance(String userId);");
        for (var source : java.util.List.of("api/security/TestACL.java", "query/sql/HXQLClockTest.java")) {
            assertThat(Files.readString(Path.of("src/test/java/com/hyland/openarch/ecm/core", source)))
                    .doesNotContain("Framework", "mockStatic");
        }
    }

    @Test
    void globalSessionAndRetentionEntryPointsAreRetired() throws Exception {
        for (var name : Set.of("CoreInstance.java", "UnrestrictedSessionRunner.java")) {
            assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/api", name)).doesNotExist();
        }
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/model/InternalSession.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "canDeleteUndeletable(");
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/api/LegacyCoreApiRuntimeServices.java"))
                .doesNotExist();
    }

    @Test
    void zipHelpersRequireCallerOwnedFilesAndEncoding() throws Exception {
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/utils/BlobUtils.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "public static Blob zip(Blob blob, String filename)");
    }

    @Test
    void closeableBlobFilesHaveNoRuntimeTrackingOrDefaultDirectory() throws Exception {
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/api/impl/blob/AbstractBlob.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "getCloseableFile()", "getCloseableFile(String ext)");
    }

    @Test
    void fileBlobsRequireReceivingDirectoriesWithoutRuntimeTracking() throws Exception {
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/api/impl/blob/FileBlob.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "IOUtils.closeQuietly", "File.createTempFile");
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/api/Blobs.java")))
                .doesNotContain("createBlob(InputStream in)", "createBlobWithExtension(String ext)");
    }

    private static final Set<String> LEGACY_ADAPTERS = Set.of();

    private static final Set<String> LEGACY_COMPONENTS = Set.of();

    private static final Pattern LEGACY_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\.api\\.Framework;|"
                    + "import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.ecm\\.core\\.api\\.CoreInstance;|"
                    + "Framework\\.|CoreInstance\\.)");

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void frameworkAccessIsConfinedToTheLegacyRuntimeAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/ecm/core");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (LEGACY_RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                    assertThat(file.getFileName().toString()).as("Legacy runtime access in %s", file)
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
    void validationXmlAndActivationDescriptorAreRetired() throws Exception {
        for (var descriptor : java.util.List.of("DocumentValidationService.xml",
                "DocumentValidationService-activation.xml")) {
            assertThat(Files.notExists(Path.of("src/main/resources/OSGI-INF", descriptor))).isTrue();
            assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        }
        assertThat(Files.notExists(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/api/validation/DocumentValidationDescriptor.java"))).isTrue();
    }

    @Test
    void repositoryManagerXmlOwnershipIsRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/RepositoryManager.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .contains("com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration");
    }

    @Test
    void blobServiceAndProviderXmlAreRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/blob-service.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/OSGI-INF/blobprovider-config.xml")).doesNotExist();
        assertThat(Path.of("src/test/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/blob/BlobProviderDescriptor.java")))
                .doesNotContain("XNode", "XRegistry", "XObject", "newInstance");
        assertThat(Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .contains("com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration");
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/blob/BlobServiceImpl.java")))
                .doesNotContain("LegacyCoreApiRuntimeServices", "LegacyBlobRuntimeServices", "MapRegistry",
                        "configurations == null", "public BlobServiceImpl()");
    }

    @Test
    void nativeBlobStoreTestsHideFrameworkInsteadOfMockingIt() throws Exception {
        var source = Files.readString(
                Path.of("src/test/java/com/hyland/openarch/ecm/core/blob/NativeBlobStoreTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService")
                .contains("context.setClassLoader(new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\"))");
    }

    @Test
    void nativeBlobProviderTestsDoNotMockFramework() throws Exception {
        for (var name : Set.of("NativeLocalBlobProviderTest.java", "NativeFilesystemBlobProviderTest.java",
                "NativeInMemoryBlobProviderTest.java")) {
            var source = Files.readString(Path.of("src/test/java/com/hyland/openarch/ecm/core/blob", name));
            assertThat(source).as(name).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                    "mockStatic(Framework.class)", "Framework.getService");
            if (!name.equals("NativeFilesystemBlobProviderTest.java")) {
                assertThat(source).as(name)
                        .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
            }

        }
    }

    @Test
    void blobProvidersAndLocalConfigurationRequireSuppliedOwners() throws Exception {
        for (var name : Set.of("LocalBlobProvider.java", "InMemoryBlobProvider.java", "BlobStoreBlobProvider.java",
                "LocalBlobStoreConfiguration.java")) {
            var source = Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/blob", name));
            assertThat(source).as(name).doesNotContain("services == null", "dataDirectory == null",
                    "LegacyCoreApiRuntimeServices", "Environment.getDefault()");
            String type = name.substring(0, name.length() - ".java".length());
            assertThat(source).as(name).doesNotContain(type + "()");
        }
    }

    @Test
    void blobPropertyHelpersDoNotAcquireRuntimePropertiesOrTemporaryDirectories() throws Exception {
        for (var name : Set.of("PropertyBasedConfiguration.java", "AbstractBlobStoreConfiguration.java",
                "DigestConfiguration.java", "CachingConfiguration.java")) {
            var source = Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/blob", name));
            assertThat(source).as(name).doesNotContain("LegacyCoreApiRuntimeServices", "Framework",
                    "Environment.getDefault()");
        }
    }

    @Test
    void standaloneBlobStoresAndGarbageCollectorsHaveNoImplicitRuntimeOwner() throws Exception {
        for (var name : Set.of("AbstractBlobStore.java", "AbstractBlobGarbageCollector.java",
                "AbstractPathBlobStore.java", "LocalBlobStore.java", "InMemoryBlobStore.java",
                "EmptyBlobStore.java", "CachingBlobStore.java", "TransactionalBlobStore.java")) {
            var source = Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/blob", name));
            assertThat(source).as(name).doesNotContain("LegacyBlobRuntimeServices", "LegacyCoreApiRuntimeServices",
                    "services == null", "services != null");
        }
    }

    @Test
    void managedBlobContentAccessRequiresAnExplicitProvider() throws Exception {
        for (var name : Set.of("ManagedBlob.java", "SimpleManagedBlob.java", "FilesystemBlobProvider.java")) {
            var source = Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/blob", name));
            assertThat(source).as(name).doesNotContain("LegacyBlobRuntimeServices", "ManagedBlob.super.",
                    "configuredRoot == null", "public FilesystemBlobProvider()");
        }
    }
}

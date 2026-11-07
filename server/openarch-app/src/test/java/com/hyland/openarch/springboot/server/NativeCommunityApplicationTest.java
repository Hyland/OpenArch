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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mockStatic;

import java.net.URI;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.bson.Document;
import org.quartz.Scheduler;
import org.quartz.SchedulerFactory;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.core.io.DefaultResourceLoader;

import com.mongodb.client.MongoClients;
import com.novemberain.quartz.mongodb.MongoDBJobStore;
import com.hyland.openarch.ecm.core.cache.CacheService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.ecm.platform.vocabulary.VocabularyService;
import com.hyland.openarch.ecm.core.mongodb.kv.MongoDBKeyValueStore;
import com.hyland.openarch.ecm.platform.vocabulary.model.CreateVocabulary;
import com.hyland.openarch.ecm.platform.vocabulary.model.CreateVocabularyEntry;
import com.hyland.openarch.ecm.platform.vocabulary.model.VocabularyEntryWrapper;
import com.hyland.openarch.rest.upload.UploadService;

import tools.jackson.databind.ObjectMapper;

class NativeCommunityApplicationTest {

    @Test
    void nativeApplicationDoesNotManuallyImportModuleDiscoverableAutoConfigurations() throws Exception {
        var source = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/springboot/server/NativeCommunityApplicationConfiguration.java"));
        assertThat(source).doesNotContain("VocabularyAutoConfiguration.class", "CacheServiceAutoConfiguration.class",
                "PubSubAutoConfiguration.class", "NativeLoginAutoConfiguration.class",
                "UserManagerLoginAutoConfiguration.class", "FileStoreUserManagerAutoConfiguration.class",
                "TaskServiceAutoConfiguration.class", "DefaultTaskProcessorsAutoConfiguration.class",
                "CoreTaskProcessorsAutoConfiguration.class", "SchedulerAutoConfiguration.class",
                "DefaultLocalBlobProviderAutoConfiguration.class",
                "DocumentEventTasksAutoConfiguration.class",
                "CoreSchedulesAutoConfiguration.class", "NativeCoreManagementAutoConfiguration.class",
                "NativeMongoQuartzAutoConfiguration.class", "NativeOpenSearchAutoConfiguration.class",
                "DefaultOpenSearchIndexesAutoConfiguration.class", "NativeSearchIndexingAutoConfiguration.class",
                "DefaultMongoDBRepositoriesAutoConfiguration.class", "FulltextBlobProviderAutoConfiguration.class");
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    @EnabledIfSystemProperty(named = "native.community.packaged.jar", matches = ".+")
    void runtimeFreeCommunityArchiveStartsServesAuthenticatedDocumentsAndShutsDown(String mode, @TempDir Path directory)
            throws Exception {
        Path archive = Path.of(System.getProperty("native.community.packaged.jar"));
        assertThat(archive).isAbsolute();
        assertRuntimeImplementationsExcluded(archive);
        String mongo = System.getProperty("native.community.mongodb.server");
        Assumptions.assumeTrue(mongo != null && !mongo.isBlank(),
                "Set native.community.mongodb.server to run the packaged application test");
        String search = System.getProperty("native.opensearch.endpoint", "http://localhost:9200");
        String database = "native_community_packaged_" + UUID.randomUUID().toString().replace("-", "");
        String prefix = "native-community-packaged-" + UUID.randomUUID();
        List<String> indexes = List.of(prefix, prefix + "-vocab", prefix + "-config", prefix + "-embeddings");
        Path users = directory.resolve("users.yml");
        Path log = directory.resolve("packaged-community-app.log");
        Files.writeString(users, """
                administratorsGroups: [administrators]
                groups:
                  - id: native-administrators
                    name: administrators
                users:
                  - id: native-admin
                    username: native-admin
                    password: "{noop}native-test-password"
                    groups: [administrators]
                """);
        Process process = null;
        try {
            int port;
            try (var socket = new ServerSocket(0)) {
                port = socket.getLocalPort();
            }
            List<String> command = List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-jar", archive.toString(), "--server.port=" + port, "--openarch.runtime.mode=" + mode,
                    "--spring.profiles.active=native", "--spring.quartz.auto-startup=false",
                    "--nuxeo.mongodb.server=" + mongo, "--nuxeo.mongodb.dbname=" + database,
                    "--nuxeo.data.dir=" + directory.resolve("data"), "--nuxeo.tmp.dir=" + directory.resolve("tmp"),
                    "--nuxeo.binarystores.root=" + directory.resolve("blobs"), "--openarch.users.file=file:" + users,
                    "--nuxeo.dbs.fulltext.disabled=true", "--opensearch.addressList=" + search,
                    "--opensearch.indexName=" + indexes.get(0), "--opensearch.vocabularies.indexName=" + indexes.get(1),
                    "--opensearch.configuration.indexName=" + indexes.get(2),
                    "--opensearch.embeddings.indexName=" + indexes.get(3), "--info.pages.debug.enabled=false",
                    "--springdoc.api-docs.enabled=false", "--springdoc.swagger-ui.enabled=false",
                    "--spring.jmx.enabled=false", "--metrics.enabled=false",
                    "--nuxeo.core.binarymanager=com.hyland.openarch.ecm.core.blob.LocalBlobProvider",
                    "--hxpr.ace.scheduler.enabled=false", "--hxpr.blob.gc.scheduler.enabled=false",
                    "--hxpr.blob.delete.scheduler.enabled=false", "--nuxeo.transientstore.gc.enabled=false");
            process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            int appPort = port;
            boolean serving = false;
            long deadline = System.nanoTime() + java.time.Duration.ofSeconds(90).toNanos();
            try (var client = HttpClient.newHttpClient()) {
                while (process.isAlive() && System.nanoTime() < deadline) {
                    try {
                        var response = client.send(
                                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + appPort + "/hello")).GET()
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                        if (response.statusCode() == 200 && response.body().contains("Application status is: started")) {
                            serving = true;
                            break;
                        }
                    } catch (IOException e) {
                        Thread.sleep(250);
                        continue;
                    }
                    Thread.sleep(250);
                }
                assertThat(serving).withFailMessage("Packaged community application did not serve HTTP:\n"
                        + Files.readString(log)).isTrue();
                String root = "http://127.0.0.1:" + appPort;
                String auth = "Basic " + Base64.getEncoder().encodeToString(
                        "native-admin:native-test-password".getBytes(StandardCharsets.UTF_8));
                var create = client.send(HttpRequest.newBuilder(
                        URI.create(root + "/api/documents/00000000-0000-0000-0000-000000000000"))
                        .header("Authorization", auth).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "{\"sys_name\":\"packaged-native-http\",\"sys_primaryType\":\"SysFolder\","
                                        + "\"sys_title\":\"Packaged Native HTTP\"}"))
                        .build(), HttpResponse.BodyHandlers.ofString());
                assertThat(create.statusCode()).withFailMessage("Document creation failed:\n" + create.body() + "\n"
                        + Files.readString(log)).isEqualTo(200);
                String id = new ObjectMapper().readTree(create.body()).get("sys_id").asString();
                var read = client.send(HttpRequest.newBuilder(URI.create(root + "/api/documents/" + id))
                        .header("Authorization", auth).GET().build(), HttpResponse.BodyHandlers.ofString());
                assertThat(read.statusCode()).withFailMessage(read.body()).isEqualTo(200);
                assertThat(read.body()).contains("Packaged Native HTTP");
            }
            process.destroy();
            assertThat(process.waitFor(30, TimeUnit.SECONDS))
                    .withFailMessage("Packaged community application did not shut down gracefully:\n"
                            + Files.readString(log))
                    .isTrue();
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
                process.waitFor();
            }
            try (var admin = new OpenSearchRestClientFactory(Map.of("opensearch.addressList", search)::get).create()) {
                for (String index : indexes) {
                    if (admin.indexExists(index)) {
                        admin.deleteIndex(index, 30);
                    }
                }
            }
            try (var client = MongoClients.create(mongo)) {
                client.getDatabase(database).drop();
            }
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "native.community.packaged.jar", matches = ".+")
    void nativeCommunityArchiveExcludesRuntimeImplementations() throws Exception {
        Path archive = Path.of(System.getProperty("native.community.packaged.jar"));
        assertThat(archive).isAbsolute();
        assertRuntimeImplementationsExcluded(archive);
    }

    private static void assertRuntimeImplementationsExcluded(Path archive) throws IOException {
        try (var jar = new JarFile(archive.toFile())) {
            assertThat(jar.getManifest().getMainAttributes().getValue("Bundle-SymbolicName")).isNull();
            assertThat(jar.getManifest().getMainAttributes().getValue("Bundle-ManifestVersion")).isNull();
            assertThat(jar.stream().map(JarEntry::getName).filter(name -> name.startsWith("BOOT-INF/lib/"))
                    .filter(name -> name.matches("BOOT-INF/lib/openarch-runtime-[0-9].*\\.jar")
                            || name.contains("openarch-runtime-api") || name.contains("openarch-runtime-osgi")
                            || name.contains("org.osgi.core")
                            || name.matches("BOOT-INF/lib/guice-[0-9].*\\.jar")))
                    .isEmpty();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "native.community.mongodb.server", matches = ".+")
    void realCommunityApplicationBootsServesAuthenticatedDocumentsAndShutsDownWithoutRuntime(@TempDir Path directory)
            throws Exception {
        String mongo = System.getProperty("native.community.mongodb.server");
        String search = System.getProperty("native.opensearch.endpoint", "http://localhost:9200");
        String database = "native_community_" + UUID.randomUUID().toString().replace("-", "");
        String prefix = "native-community-" + UUID.randomUUID();
        List<String> indexes = List.of(prefix, prefix + "-vocab", prefix + "-config", prefix + "-embeddings");
        Path users = directory.resolve("users.yml");
        Files.writeString(users, """
                administratorsGroups: [administrators]
                groups:
                  - id: native-administrators
                    name: administrators
                users:
                  - id: native-admin
                    username: native-admin
                    password: "{noop}native-test-password"
                    groups: [administrators]
                """);
        var properties = new ArrayList<>(List.of("--server.port=0",
                "--spring.profiles.active=native", "--spring.quartz.auto-startup=false",
                "--nuxeo.mongodb.server=" + mongo, "--nuxeo.mongodb.dbname=" + database,
                "--nuxeo.data.dir=" + directory.resolve("data"), "--nuxeo.tmp.dir=" + directory.resolve("tmp"),
                "--nuxeo.binarystores.root=" + directory.resolve("blobs"), "--openarch.users.file=file:" + users,
                "--nuxeo.dbs.fulltext.disabled=true", "--opensearch.addressList=" + search,
                "--opensearch.indexName=" + indexes.get(0), "--opensearch.vocabularies.indexName=" + indexes.get(1),
                "--opensearch.configuration.indexName=" + indexes.get(2),
                "--opensearch.embeddings.indexName=" + indexes.get(3), "--info.pages.debug.enabled=false",
                "--springdoc.api-docs.enabled=false", "--springdoc.swagger-ui.enabled=false"));
        String previousDatabaseProperty = System.getProperty("nuxeo.mongodb.dbname");
        var previousTransactionManager = RepositoryContainer.getTransactionManager();
        try (var legacy = mockStatic(Framework.class);
                var admin = new OpenSearchRestClientFactory(Map.of("opensearch.addressList", search)::get).create()) {
            try (var context = new SpringApplicationBuilder(OpenArchApplication.class)
                    .run(properties.toArray(String[]::new))) {
                assertThat(context.containsBean("openArchRuntimeApplication")).isFalse();
                assertThat(context.containsBean("springRuntimeServiceProvider")).isFalse();
                assertThat(context.getBeansOfType(UploadService.class)).hasSize(1);
                assertThat(context.getBeansOfType(VocabularyService.class)).hasSize(1);
                assertThat(context.getBeansOfType(CacheService.class)).hasSize(1);
                assertThat(context.getBeansOfType(MongoDBConnectionService.class)).hasSize(1);
                var defaultKeyValueStore = context.getBean(KeyValueService.class).getKeyValueStore("default");
                assertThat(defaultKeyValueStore).isInstanceOf(MongoDBKeyValueStore.class);
                String key = "native-key-value-" + UUID.randomUUID();
                defaultKeyValueStore.put(key, "mongo-backed");
                assertThat(defaultKeyValueStore.getString(key)).isEqualTo("mongo-backed");
                assertThat(context.getBeansOfType(SchedulerFactory.class)).containsKey("nativeMongoSchedulerFactory");
                var scheduler = context.getBean(Scheduler.class);
                assertThat(scheduler.getMetaData().isJobStoreSupportsPersistence()).isTrue();
                assertThat(scheduler.getMetaData().isJobStoreClustered()).isTrue();
                assertThat(scheduler.getMetaData().getJobStoreClass()).isEqualTo(MongoDBJobStore.class);
                try (var login = context.getBean(LoginService.class).loginSystem()) {
                    TransactionHelper.runInTransaction(() -> {
                        var vocabularies = context.getBean(VocabularyService.class);
                        vocabularies.createVocabulary("default", new CreateVocabulary("native-colors"));
                        vocabularies.createVocabularyEntry("default", new CreateVocabularyEntry("native-colors", "blue", "Blue"));
                        var resolver = context.getBean(ObjectResolverService.class)
                                .getResolver("vocabularyResolver", Map.of("vocabulary", "native-colors", "repository", "default"));
                        var entry = (VocabularyEntryWrapper) resolver.fetch("blue");
                        assertThat(entry.getLabel()).isEqualTo("Blue");
                        assertThat(resolver.fetch("missing")).isNull();
                    });
                }
                int port = ((WebServerApplicationContext) context).getWebServer().getPort();
                String root = "http://127.0.0.1:" + port;
                try (var client = HttpClient.newHttpClient()) {
                    var hello = client.send(HttpRequest.newBuilder(URI.create(root + "/hello")).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertThat(hello.statusCode()).isEqualTo(200);
                    assertThat(hello.body()).contains("Application status is: started");
                    String auth = "Basic " + Base64.getEncoder().encodeToString(
                            "native-admin:native-test-password".getBytes(StandardCharsets.UTF_8));
                    var create = client.send(HttpRequest.newBuilder(URI.create(root + "/api/documents/00000000-0000-0000-0000-000000000000"))
                            .header("Authorization", auth).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"sys_name\":\"native-http\",\"sys_primaryType\":\"SysFolder\",\"sys_title\":\"Native HTTP\"}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(create.statusCode()).withFailMessage(create.body()).isEqualTo(200);
                    String id = new ObjectMapper().readTree(create.body()).get("sys_id").asString();
                    var read = client.send(HttpRequest.newBuilder(URI.create(root + "/api/documents/" + id))
                            .header("Authorization", auth).GET().build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(read.statusCode()).withFailMessage(read.body()).isEqualTo(200);
                    assertThat(read.body()).contains("Native HTTP");
                    var query = client.send(HttpRequest.newBuilder(URI.create(root + "/api/query?sync=true"))
                            .header("Authorization", auth).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"repositoryId\":\"default\",\"query\":\"SELECT * FROM SysFolder\"}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(query.statusCode()).withFailMessage(query.body()).isEqualTo(200);
                    assertThat(query.body()).contains(id);
                    var missing = client.send(HttpRequest.newBuilder(URI.create(root + "/api/documents/absent"))
                            .header("Authorization", auth).GET().build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(missing.statusCode()).isEqualTo(404);
                    assertThat(missing.body()).contains("\"entity-type\":\"exception\"");
                    for (String path : List.of("/api/user/native-admin", "/api/group/native-administrators")) {
                        var identity = client.send(HttpRequest.newBuilder(URI.create(root + path))
                                .header("Authorization", auth).GET().build(), HttpResponse.BodyHandlers.ofString());
                        assertThat(identity.statusCode()).withFailMessage(identity.body()).isEqualTo(200);
                    }
                    var upload = client.send(HttpRequest.newBuilder(URI.create(root + "/api/upload?fileName=native.txt"))
                            .header("Authorization", auth).header("Content-Type", "text/plain")
                            .POST(HttpRequest.BodyPublishers.ofString("native HTTP blob bytes")).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertThat(upload.statusCode()).withFailMessage(upload.body()).isEqualTo(201);
                    String uploadId = new ObjectMapper().readTree(upload.body()).get("id").asString();
                    var attached = client.send(HttpRequest.newBuilder(URI.create(root + "/api/documents/" + id))
                            .header("Authorization", auth).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"sys_name\":\"native-file\",\"sys_primaryType\":\"SysFile\","
                                            + "\"sysfile_blob\":{\"uploadId\":\"" + uploadId + "\"}}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(attached.statusCode()).withFailMessage(attached.body()).isEqualTo(200);
                    String fileId = new ObjectMapper().readTree(attached.body()).get("sys_id").asString();
                    var download = client.send(HttpRequest.newBuilder(URI.create(
                            root + "/api/download/" + fileId + "/sysfile_blob/native.txt"))
                            .header("Authorization", auth).GET().build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(download.statusCode()).withFailMessage(download.body()).isEqualTo(200);
                    assertThat(download.body()).isEqualTo("native HTTP blob bytes");
                    var health = client.send(HttpRequest.newBuilder(URI.create(root + "/actuator/health"))
                            .header("Authorization", auth).GET().build(), HttpResponse.BodyHandlers.ofString());
                    assertThat(health.statusCode()).withFailMessage(health.body()).isEqualTo(200);
                }
                scheduler.shutdown(true);
                assertThatCode(() -> context.getBean(MongoDBConnectionService.class).getClient()
                        .getDatabase("admin").runCommand(new Document("ping", 1))).doesNotThrowAnyException();
            } finally {
                for (String index : indexes) {
                    if (admin.indexExists(index)) {
                        admin.deleteIndex(index, 30);
                    }
                }
                try (var client = MongoClients.create(mongo)) {
                    client.getDatabase(database).drop();
                }
            }
            legacy.verifyNoInteractions();
        }
        assertThat(RepositoryContainer.getTransactionManager()).isSameAs(previousTransactionManager);
        assertThat(Framework.isInitialized()).isFalse();
        assertThat(System.getProperty("nuxeo.mongodb.dbname")).isEqualTo(previousDatabaseProperty);
    }

    @Test
    @EnabledIfSystemProperty(named = "native.community.mongodb.server", matches = ".+")
    void nativeCommunityContextStartsAndServesWithoutRuntimeImplementationClasses(@TempDir Path directory)
            throws Exception {
        assertThat(getClass().getClassLoader().getResource("com/hyland/openarch/osgi/OSGiAdapter.class")).isNull();
        String mongo = System.getProperty("native.community.mongodb.server");
        String search = System.getProperty("native.opensearch.endpoint", "http://localhost:9200");
        String database = "native_community_filtered_" + UUID.randomUUID().toString().replace("-", "");
        String prefix = "native-community-filtered-" + UUID.randomUUID();
        List<String> indexes = List.of(prefix, prefix + "-vocab", prefix + "-config", prefix + "-embeddings");
        var properties = List.of("--server.port=0", "--spring.profiles.active=native",
                "--spring.quartz.auto-startup=false", "--nuxeo.mongodb.server=" + mongo,
                "--nuxeo.mongodb.dbname=" + database, "--nuxeo.data.dir=" + directory.resolve("data"),
                "--nuxeo.tmp.dir=" + directory.resolve("tmp"), "--nuxeo.binarystores.root=" + directory.resolve("blobs"),
                "--nuxeo.dbs.fulltext.disabled=true", "--opensearch.addressList=" + search,
                "--opensearch.indexName=" + indexes.get(0), "--opensearch.vocabularies.indexName=" + indexes.get(1),
                "--opensearch.configuration.indexName=" + indexes.get(2),
                "--opensearch.embeddings.indexName=" + indexes.get(3), "--info.pages.debug.enabled=false",
                "--springdoc.api-docs.enabled=false", "--springdoc.swagger-ui.enabled=false",
                "--metrics.enabled=false", "--hxpr.ace.scheduler.enabled=false",
                "--hxpr.blob.gc.scheduler.enabled=false", "--hxpr.blob.delete.scheduler.enabled=false",
                "--nuxeo.transientstore.gc.enabled=false");
        try (var runtimeFilteredClassLoader = new FilteredClassLoader("org.osgi", "com.hyland.openarch.osgi",
                "com.hyland.openarch.runtime.osgi", "com.hyland.openarch.runtime.api.Framework",
                "com.hyland.openarch.runtime.api.ServiceProvider",
                "com.hyland.openarch.runtime.api.DefaultServiceProvider",
                "com.hyland.openarch.runtime.api.login.LegacyLoginServiceComponent",
                "com.hyland.openarch.runtime.api.login.PrincipalFactoryDescriptor",
                "com.hyland.openarch.runtime.springboot",
                "com.hyland.openarch.rest.config.ApplicationContextProvider",
                "com.hyland.openarch.runtime.model");
                var legacy = mockStatic(Framework.class);
                var admin = new OpenSearchRestClientFactory(Map.of("opensearch.addressList", search)::get).create();
                var context = new SpringApplicationBuilder(OpenArchApplication.class)
                        .resourceLoader(new DefaultResourceLoader(runtimeFilteredClassLoader))
                        .run(properties.toArray(String[]::new))) {
            assertThat(context.containsBean("openArchRuntimeApplication")).isFalse();
            assertThat(context.containsBean("springRuntimeServiceProvider")).isFalse();
            assertThat(context.containsBean("applicationContextProvider")).isFalse();
            assertThat(context.getBeansOfType(MongoDBConnectionService.class)).hasSize(1);
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            try (var client = HttpClient.newHttpClient()) {
                var hello = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/hello"))
                        .GET().build(), HttpResponse.BodyHandlers.ofString());
                assertThat(hello.statusCode()).isEqualTo(200);
                assertThat(hello.body()).contains("Application status is: started");
            } finally {
                for (String index : indexes) {
                    if (admin.indexExists(index)) {
                        admin.deleteIndex(index, 30);
                    }
                }
                try (var client = MongoClients.create(mongo)) {
                    client.getDatabase(database).drop();
                }
            }
            legacy.verifyNoInteractions();
        }
        assertThat(Framework.isInitialized()).isFalse();
    }
}

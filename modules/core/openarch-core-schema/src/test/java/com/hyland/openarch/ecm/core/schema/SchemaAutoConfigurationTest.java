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
package com.hyland.openarch.ecm.core.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.config.SchemaAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.config.ObjectResolverAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.dto.ContentModelDTO;
import com.hyland.openarch.ecm.core.schema.dto.FieldDTO;
import com.hyland.openarch.ecm.core.schema.dto.SchemaDTO;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverServiceImpl;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.TestingColorResolver;

class SchemaAutoConfigurationTest {

    @TempDir
    Path directory;

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(ConfigurationPersistenceAutoConfiguration.class, SchemaAutoConfiguration.class,
                    ObjectResolverAutoConfiguration.class));

    @Test
    void repeatedStartPreservesSchemaManagersAndRestartRebuildsTheBootstrap() throws Exception {
        var model = resource(directory.resolve("lifecycle.json"), """
                {"primaryTypes":{"SysContent":{}}}
                """, "lifecycle", false, 0);
        runner.withBean(ContentModelResource.class, () -> model).run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(TypeServiceImpl.class);
            var bootstrap = service.getDefaultSchemaManager();
            service.setSchemaManager("repository", bootstrap);
            var configured = service.getSchemaManager("repository");
            service.start();
            assertThat(service.getDefaultSchemaManager()).isSameAs(bootstrap);
            assertThat(service.getSchemaManager("repository")).isSameAs(configured);
            service.stop();
            service.stop();
            assertThat(service.getDefaultSchemaManager()).isNull();
            assertThat(service.getSchemaManager("repository")).isNull();
            service.start();
            assertThat(service.getDefaultSchemaManager()).isNotSameAs(bootstrap);
            assertThat(service.getSchemaManager("repository")).isNotSameAs(configured);
            assertThat(service.getSchemaManager("repository").toContentModel()).isEqualTo(configured.toContentModel());
        });
    }

    @Test
    void moduleDiscoversTheSchemaOwnerAndSharedResolverCatalog() throws Exception {
        assertThat(Files.readAllLines(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .containsExactly(SchemaAutoConfiguration.class.getName(), ObjectResolverAutoConfiguration.class.getName());
        var model = resource(directory.resolve("bootstrap.json"), """
                {"primaryTypes":{"SysContent":{}}}
                """, "bootstrap", false, 0);
        runner.withBean(ContentModelResource.class, () -> model).run(context ->
                assertThat(context).hasNotFailed().hasSingleBean(TypeService.class)
                        .hasSingleBean(ObjectResolverService.class));
    }

    @Test
    void preservesOriginsAndOrdersPatchesBeforeStartingTheService() throws Exception {
        var firstDirectory = Files.createDirectory(directory.resolve("first-module"));
        var secondDirectory = Files.createDirectory(directory.resolve("second-module"));
        var first = resource(firstDirectory.resolve("shared.json"), """
                {"primaryTypes":{"SysContent":{}},"mixinTypes":{"First":{}}}
                """, "first-module", false, 0);
        var second = resource(secondDirectory.resolve("shared.json"), """
                {"mixinTypes":{"Second":{}}}
                """, "second-module", false, 0);
        var patch = resource(directory.resolve("add.json"), """
                [{"op":"add","path":"/mixinTypes/Patched","value":{}}]
                """, "add-marker", true, 10);
        var verifyPatch = resource(directory.resolve("verify.json"), """
                [{"op":"test","path":"/mixinTypes/Patched","value":{}}]
                """, "verify-marker", true, 20);
        var service = new AtomicReference<TypeServiceImpl>();
        runner.withBean("verifyPatch", ContentModelResource.class, () -> verifyPatch)
              .withBean("secondModule", ContentModelResource.class, () -> second)
              .withBean("addPatch", ContentModelResource.class, () -> patch)
              .withBean("firstModule", ContentModelResource.class, () -> first)
              .run(context -> {
                  assertThat(context).hasNotFailed().hasSingleBean(TypeService.class);
                  service.set(context.getBean(TypeServiceImpl.class));
                  assertThat(service.get()).isNotInstanceOf(AutoCloseable.class);
                  var manager = service.get().getDefaultSchemaManager();
                  assertThat(manager.getMixin("First")).isNotNull();
                  assertThat(manager.getMixin("Second")).isNotNull();
                  assertThat(manager.getMixin("Patched")).isNotNull();
                  service.get().setSchemaManager("repository", manager);
                  assertThat(service.get().getModelWithVersion("repository").model())
                          .isEqualTo(service.get().getSchemaManager("repository").toContentModel());
              });
        assertThat(service.get().getDefaultSchemaManager()).isNull();
    }

    @Test
    void createsSchemaAssembly() throws Exception {
        var model = resource(directory.resolve("runtime-api-free.json"), """
                {"primaryTypes":{"SysContent":{}},"mixinTypes":{"RuntimeApiFree":{}}}
                """, "runtime-api-free", false, 0);
        runner
              .withBean(ContentModelResource.class, () -> model)
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(context.getBean(TypeService.class).getDefaultSchemaManager()
                          .getMixin("RuntimeApiFree")).isNotNull();
              });
    }

    @Test
    void suppliesResolverFactoriesThroughTheSameContext() throws Exception {
        var model = resource(directory.resolve("model.json"), """
                {"types":{"color":{"extends":"string",
                  "constraints":{"resolver":{"name":"colors","mode":"PRIMARY"}}}},
                 "primaryTypes":{"SysContent":{}}}
                """, "model", false, 0);
        runner.withBean(ContentModelResource.class, () -> model)
              .withBean(ObjectResolverFactory.class, () -> new ObjectResolverFactory("colors", TestingColorResolver::new))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  var service = context.getBean(TypeService.class);
                  var manager = service.getDefaultSchemaManager();
                  assertThat(manager.getType("color").getObjectResolver().validate("RED")).isTrue();
                  service.setSchemaManager("repository", manager);
                  assertThat(service.getSchemaManager("repository").getType("color")
                                    .getObjectResolver().validate("VIOLET")).isFalse();
              });
    }

    @Test
    void skipsUnconfigurableBootstrapResolversWithoutDroppingOtherConstraints() throws Exception {
        var model = resource(directory.resolve("stale-resolver.json"), """
                {"types":{"color":{"extends":"string",
                  "constraints":{"minLength":1,"resolver":{"name":"colors","mode":"REMOVED"}}}},
                 "primaryTypes":{"SysContent":{}}}
                """, "stale-resolver", false, 0);
        runner.withBean(ContentModelResource.class, () -> model)
              .withBean(ObjectResolverFactory.class, () -> new ObjectResolverFactory("colors", TestingColorResolver::new))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  var type = context.getBean(TypeService.class).getDefaultSchemaManager().getType("color");
                  assertThat(type.getObjectResolver()).isNull();
                  assertThat(type.getConstraints()).anySatisfy(constraint -> {
                      assertThat(constraint.validate("")).isFalse();
                      assertThat(constraint.validate("RED")).isTrue();
                  });
              });
    }

    @Test
    void rejectsDuplicateContributionIdentities() throws Exception {
        var root = resource(directory.resolve("root.json"), """
                {"primaryTypes":{"SysContent":{}}}
                """, "duplicate", false, 0);
        runner.withBean("first", ContentModelResource.class, () -> root)
              .withBean("second", ContentModelResource.class, () -> root).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("duplicate contribution id");
              });
    }

    @Test
    void rejectsMissingBootstrapResourcesInsteadOfCreatingAnEmptyModel() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("the composed model must retain SysContent");
        });
    }

    @Test
    void settingSchemaManagerPreservesFieldsAcrossDuplicateFieldWarnings() throws Exception {
        var root = resource(directory.resolve("root.json"), """
                {"primaryTypes":{"SysContent":{}}}
                """, "root", false, 0);
        var schema = new SchemaDTO(null, Map.of("duplicate", FieldDTO.ofType("string")), false, null);
        var model = new ContentModelDTO(Map.of("first", schema, "second", schema), null, null, null);
        var manager = new SchemaManagerDTO(model, new ArrayList<>(), false);
        runner.withBean(ContentModelResource.class, () -> root).run(context -> {
            assertThat(context).hasNotFailed();
            TypeService service = context.getBean(TypeService.class);
            service.setSchemaManager("unversioned", manager);
            service.setSchemaManager("versioned", manager, 0L);

            for (String repository : List.of("unversioned", "versioned")) {
                SchemaManager stored = service.getSchemaManager(repository);
                assertThat(stored.getSchema("first").getField("duplicate")).isNotNull();
                assertThat(stored.getSchema("second").getField("duplicate")).isNotNull();
            }
        });
    }

    @Test
    void resolverCatalogRejectsDuplicatesAndCreatesIndependentConfiguredInstances() {
        var factory = new ObjectResolverFactory("colors", TestingColorResolver::new);
        assertThrows(IllegalArgumentException.class, () -> new ObjectResolverServiceImpl(List.of(factory, factory)));
        var service = new ObjectResolverServiceImpl(List.of(factory));
        var parameters = Map.of("mode", "PRIMARY");
        var first = service.getResolver("colors", parameters);
        var second = service.getResolver("colors", parameters);
        assertThat(first).isNotSameAs(second);
        assertThat(parameters).doesNotContainKey("name");
        assertThat(service.getResolver("missing", Map.of())).isNull();
        assertThat(service.getResolver(null, Map.of())).isNull();
    }

    private ContentModelResource resource(Path path, String content, String id, boolean patch, int order)
            throws Exception {
        return new ContentModelResource(id, Files.writeString(path, content).toUri().toURL(), patch, order);
    }
}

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

import static java.lang.reflect.Modifier.isStatic;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_CONTENT;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import java.lang.reflect.Field;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import com.hyland.openarch.ecm.core.api.DocumentConstants;
import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.schema.SchemaManagerDTO;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.CoreContentModelAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.config.SchemaAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;

@SpringJUnitConfig(SystemPropertyCatalogTest.ModelConfiguration.class)
public class SystemPropertyCatalogTest {

    @Inject
    protected TypeService typeService;

    @Inject
    ObjectResolverService resolvers;

    @Configuration(proxyBeanMethods = false)
    @Import({ ConfigurationPersistenceAutoConfiguration.class, CoreContentModelAutoConfiguration.class,
            SchemaAutoConfiguration.class })
    static class ModelConfiguration {
    }

    @Test
    public void testAllSystemConstantsAreRepositoryManaged() throws IllegalAccessException {
        SchemaManager schemaManager = typeService.getDefaultSchemaManager();
        for (Field constant : DocumentConstants.class.getFields()) {
            String constantName = constant.getName();
            if (!isStatic(constant.getModifiers()) || constantName.endsWith("_PREFIX")
                    || !isSystemPropertyConstant(constantName)) {
                continue;
            }
            String propertyName = (String) constant.get(null);
            com.hyland.openarch.ecm.core.schema.types.Field field = schemaManager.getField(propertyName);
            assertNotNull(field, propertyName);
            assertTrue(field.isRepositoryManaged(), propertyName);
        }
    }

    @Test
    public void testSystemSchemaIsInheritedFromSysContent() {
        SchemaManager schemaManager = typeService.getDefaultSchemaManager();
        assertTrue(schemaManager.getDocumentType(SYS_CONTENT).hasSchema("system"));
        assertTrue(schemaManager.getDocumentType(SYS_FILE).hasSchema("system"));
        assertEquals(SYS_CONTENT, schemaManager.getDocumentType("SysRelation").getSuperType().getName());
        assertTrue(schemaManager.getDocumentType("SysRelation").hasSchema("system"));
    }

    @Test
    public void testCompatibilityTypes() {
        SchemaManager schemaManager = typeService.getDefaultSchemaManager();
        assertNotNull(schemaManager.getType("system#contributorList"));
    }

    @Test
    public void testBootstrapModelRoundTrip() {
        var model = typeService.getDefaultSchemaManager().toContentModel();
        assertEquals(model, new SchemaManagerDTO(model, null, false, resolvers).toContentModel());
        assertEquals("binary", model.types().get("blob").fields().get("key").typeRef());
        assertTrue(model.schemas().get("system").fields().get("sys_acl").characteristics().noAutoCheckout());
        assertTrue(model.mixinTypes().get("SysFolderish").noPerDocumentQuery());
        assertEquals("SysContent", model.primaryTypes().get("SysFile").extend());
    }

    @Test
    public void testParentPathCharacteristics() {
        var characteristics = typeService.getDefaultSchemaManager()
                                         .getField("sys_parentPath")
                                         .getCharacteristics();
        assertFalse(characteristics.notQueryable());
        assertFalse(characteristics.notProjectable());
    }

    protected static boolean isSystemPropertyConstant(String name) {
        return name.startsWith("SYS_") || name.startsWith("SYSGOV_") || name.startsWith("SYSVER_");
    }
}

/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ContextConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

@ContextConfiguration(classes = TestAnyType.Model.class)
public class TestAnyType extends SpringRepositoryTest {

    private static final String MY_ANY = "MyAny";

    @TestConfiguration(proxyBeanMethods = false)
    static class Model {
        @Bean
        ContentModelResource anySchemas() {
            return NativeRepositoryValueModelTestConfiguration.model("test-anytype-contrib-schemas.json", false);
        }

        @Bean
        ContentModelResource anyTypes() {
            return NativeRepositoryValueModelTestConfiguration.model("test-anytype-contrib-types.json", false);
        }
    }

    protected void reopenSession() {
        session = reopenCoreSession();
    }

    protected void nextTransaction() {
        TransactionHelper.commitOrRollbackTransaction();
        TransactionHelper.startTransaction();
    }

    @Test
    public void test() {
        DocumentModel doc = session.createDocumentModel("/", "doc", MY_ANY);
        Object obj = Map.of( //
                "foo", "bar", //
                "baz", List.of(1, 2, 3));
        doc.setPropertyValue("any_obj", obj);
        doc.create();
        session.save();

        reopenSession();
        doc.refresh();

        Map<String, Object> expected = Map.of( //
                "foo", "bar", //
                "baz", List.of(1L, 2L, 3L));
        assertEquals(expected, doc.getPropertyValue("any_obj"));
    }

}

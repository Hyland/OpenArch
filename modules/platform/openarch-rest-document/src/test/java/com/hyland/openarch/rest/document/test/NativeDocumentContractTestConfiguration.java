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
package com.hyland.openarch.rest.document.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;

import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.ecm.core.test.NativeVocabularyRepositoryTestConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.ecm.platform.vocabulary.VocabularyAutoConfiguration;
import com.hyland.openarch.rest.query.test.NativeQueryDocumentModelConfiguration;
import com.hyland.openarch.rest.upload.test.NativeUploadStoreTestConfiguration;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;

@TestConfiguration(proxyBeanMethods = false)
@Import({ DocumentAPITestConfiguration.class, NativeQueryDocumentModelConfiguration.class,
        NativeUploadStoreTestConfiguration.class, NativeVocabularyRepositoryTestConfiguration.class })
@ImportAutoConfiguration(VocabularyAutoConfiguration.class)
public class NativeDocumentContractTestConfiguration {

    @Bean
    @Primary
    PrincipalFactory documentContractPrincipals(UserManager users) {
        return name -> {
            var principal = users.getPrincipal(name);
            String id = principal == null ? name : principal.getId();
            return new UserPrincipal(id, null,
                    NativeRepositoryTest.ADMIN_USER.equals(id) || "Administrator".equals(name));
        };
    }

    @Bean
    ContentModelResource customFacetSchemas() {
        return model("test-custom-facet-contrib-schemas.json", 900);
    }

    @Bean
    ContentModelResource customFacetTypes() {
        return model("test-custom-facet-contrib-types.json", 1000);
    }

    @Bean
    ContentModelResource documentConstraintSchemas() {
        return model("test-doc-constraints-contrib-schemas.json", 1100);
    }

    @Bean
    ContentModelResource documentConstraintTypes() {
        return model("test-doc-constraints-contrib-types.json", 1200);
    }

    @Bean
    ContentModelResource primaryTypeUpdateSchemas() {
        return model("test-update-primary-type-contrib-schemas.json", 1300);
    }

    @Bean
    ContentModelResource primaryTypeUpdateTypes() {
        return model("test-update-primary-type-contrib-types.json", 1400);
    }

    private static ContentModelResource model(String name, int order) {
        return new ContentModelResource("document-contract:" + name,
                NativeDocumentContractTestConfiguration.class.getResource("/model/" + name), false, order);
    }
}

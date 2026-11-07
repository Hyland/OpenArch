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
package com.hyland.openarch.ecm.core.config;

import java.util.Objects;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.SessionImpl;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.model.DocumentModelResolver;
import com.hyland.openarch.ecm.core.model.LegacyDocumentModelResolver;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.config.SchemaAutoConfiguration;

@AutoConfiguration(before = SchemaAutoConfiguration.class)
public class CoreContentModelAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "documentResolver")
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public ObjectResolverFactory documentResolver(ObjectProvider<CoreSessionAccess> sessions) {
        return new ObjectResolverFactory("documentResolver", () -> new DocumentModelResolver(sessions::getObject));
    }

    @Bean(name = "documentResolver")
    @ConditionalOnMissingBean(name = "documentResolver")
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    ObjectResolverFactory legacyDocumentResolver() {
        return new ObjectResolverFactory("documentResolver", LegacyDocumentModelResolver::new);
    }

    @Bean
    @ConditionalOnMissingBean(name = "bootstrapModel")
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public ContentModelResource bootstrapModel() {
        return new ContentModelResource("openarch-core:bootstrap-model",
                Objects.requireNonNull(SessionImpl.class.getResource("/model/bootstrap-model.json")), false, 0);
    }
}

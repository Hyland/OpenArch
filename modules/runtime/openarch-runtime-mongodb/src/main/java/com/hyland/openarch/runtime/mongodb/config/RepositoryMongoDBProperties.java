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
package com.hyland.openarch.runtime.mongodb.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import com.hyland.openarch.runtime.mongodb.MongoDBConnectionConfig;

@ConfigurationProperties("nuxeo.mongodb")
@Validated
public record RepositoryMongoDBProperties(@DefaultValue("localhost:27017") @NotBlank String server,
        @DefaultValue("nuxeo") @NotBlank String dbname, @DefaultValue("false") boolean ssl,
        @DefaultValue @Valid StoreProperties truststore, @DefaultValue @Valid StoreProperties keystore,
        @DefaultValue("600") @Min(0) long maxConnectionIdleTimeSec,
        @DefaultValue("3600") @Min(0) long maxConnectionLifeTimeSec) {

    public MongoDBConnectionConfig toConnectionConfig() {
        var config = new MongoDBConnectionConfig();
        config.server = server;
        config.dbname = dbname;
        config.ssl = Boolean.toString(ssl);
        config.trustStorePath = truststore.path();
        config.trustStorePassword = truststore.password();
        config.trustStoreType = truststore.type();
        config.keyStorePath = keystore.path();
        config.keyStorePassword = keystore.password();
        config.keyStoreType = keystore.type();
        config.maxConnectionIdleTimeSec = maxConnectionIdleTimeSec;
        config.maxConnectionLifeTimeSec = maxConnectionLifeTimeSec;
        return config;
    }

    @Override
    public String toString() {
        return "RepositoryMongoDBProperties[dbname=" + dbname + ", ssl=" + ssl + "]";
    }

    public record StoreProperties(@DefaultValue("") String path, @DefaultValue("") String password,
            @DefaultValue("JKS") @NotBlank String type) {

        @Override
        public String toString() {
            return "StoreProperties[type=" + type + "]";
        }
    }
}

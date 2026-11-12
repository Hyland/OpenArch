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
package com.hyland.openarch.ecm.platform.usermanager;

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import java.util.Map;
import java.util.Objects;

import javax.security.auth.login.LoginException;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobProvider;
import com.hyland.openarch.ecm.core.config.CoreServicesConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.platform.usermanager.config.UserManagerResolverAutoConfiguration;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;

@Configuration(proxyBeanMethods = false)
@Import(CoreServicesConfiguration.class)
@ImportAutoConfiguration(UserManagerResolverAutoConfiguration.class)
public class UserManagerResolverTestConfiguration {

    @Bean
    ContentModelResource resolverSchemas() {
        return model("test-usermanager-resolver-schemas.json");
    }

    @Bean
    ContentModelResource resolverTypes() {
        return model("test-usermanager-resolver-types.json");
    }

    private ContentModelResource model(String name) {
        return new ContentModelResource(name,
                Objects.requireNonNull(UserManagerResolver.class.getResource("/model/" + name)), false);
    }

    @Bean
    PrincipalFactory principalFactory() {
        return name -> {
            throw new LoginException("This resolver fixture only enables system logins");
        };
    }

    @Bean
    LoginServiceImpl loginService(PrincipalFactory principals) {
        return new LoginServiceImpl(principals);
    }

    @Bean
    BlobProviderConfiguration documentBlobs(BlobStoreServices services) {
        return new BlobProviderConfiguration("default", () -> new InMemoryBlobProvider(services), Map.of());
    }

    @Bean
    Repository repository(ObjectProvider<DBSRepositoryServices> services) {
        RepositoryFactory factory = () -> {
            var descriptor = new DBSRepositoryConfiguration();
            descriptor.name = "default";
            descriptor.isFulltextDisabled = true;
            return new MemRepository(descriptor, services.getObject());
        };
        return new Repository("default", "Resolver test repository", true, false, factory, new PoolConfiguration());
    }
}

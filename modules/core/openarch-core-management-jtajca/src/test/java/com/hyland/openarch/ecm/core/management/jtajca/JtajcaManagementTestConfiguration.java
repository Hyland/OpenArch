/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.management.jtajca;

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import javax.management.MBeanServer;
import javax.management.MBeanServerFactory;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.management.jtajca.config.CoreManagementAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;

@Configuration(proxyBeanMethods = false)
@Import({ ImperativeTransactionAutoConfiguration.class, SpringRepositoryTestConfiguration.class })
@ImportAutoConfiguration(CoreManagementAutoConfiguration.class)
public class JtajcaManagementTestConfiguration {

    @Bean
    MBeanServer mbeanServer() {
        return MBeanServerFactory.newMBeanServer("integration-management-fixture");
    }

    @Bean
    Repository repository(ObjectProvider<DBSRepositoryServices> services) {
        RepositoryFactory factory = () -> {
            var descriptor = new DBSRepositoryConfiguration();
            descriptor.name = "integration";
            descriptor.isFulltextDisabled = true;
            return new MemRepository(descriptor, services.getObject());
        };
        return new Repository("integration", "Integration management fixture", true, false, factory, new PoolConfiguration());
    }
}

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

import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.async.tasks.config.DefaultTaskProcessorsAutoConfiguration;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration;
import com.hyland.openarch.ecm.core.cache.config.CacheServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.CoreSchedulesAutoConfiguration;
import com.hyland.openarch.ecm.core.config.CoreTaskProcessorsAutoConfiguration;
import com.hyland.openarch.ecm.core.config.NativeCoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.mongodb.kv.config.MongoDBKeyValueAutoConfiguration;
import com.hyland.openarch.ecm.core.management.jtajca.config.NativeCoreManagementAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventTasksAutoConfiguration;
import com.hyland.openarch.ecm.core.scheduler.config.SchedulerAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.mongodb.config.DefaultMongoDBRepositoriesAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.mongodb.config.FulltextBlobProviderAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreTasksAutoConfiguration;
import com.hyland.openarch.ecm.platform.vocabulary.VocabularyAutoConfiguration;
import com.hyland.openarch.ecm.platform.login.config.NativeLoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.login.config.UserManagerLoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.login.filestore.FileStoreUserManagerAutoConfiguration;
import com.hyland.openarch.opensearch.NativeOpenSearchAutoConfiguration;
import com.hyland.openarch.opensearch.NativeSearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.config.DefaultOpenSearchIndexesAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.quartz.config.NativeMongoQuartzAutoConfiguration;
import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;
import com.hyland.openarch.autoconfiguration.NativeUploadStoreAutoConfiguration;
import com.hyland.openarch.web.auth.RepositoryLoginFilter;
import com.hyland.openarch.web.transaction.TransactionFilter;

/** Explicit native community distribution assembly; no manifest/component discovery is performed. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
@Import({ RepositoryLoginFilter.class, TransactionFilter.class })
@ImportAutoConfiguration({ NativeCoreServicesAutoConfiguration.class, DefaultMongoDBRepositoriesAutoConfiguration.class,
        DefaultLocalBlobProviderAutoConfiguration.class, FileStoreUserManagerAutoConfiguration.class,
        UserManagerLoginAutoConfiguration.class, NativeLoginAutoConfiguration.class, TaskServiceAutoConfiguration.class,
        DefaultTaskProcessorsAutoConfiguration.class,
        CoreTaskProcessorsAutoConfiguration.class, DocumentEventTasksAutoConfiguration.class,
        VocabularyAutoConfiguration.class,
        TransientStoreAutoConfiguration.class, TransientStoreTasksAutoConfiguration.class,
        NativeOpenSearchAutoConfiguration.class, DefaultOpenSearchIndexesAutoConfiguration.class,
        NativeSearchIndexingAutoConfiguration.class, NativeMongoQuartzAutoConfiguration.class,
        MongoDBKeyValueAutoConfiguration.class,
        SchedulerAutoConfiguration.class, CoreSchedulesAutoConfiguration.class,
        FulltextBlobProviderAutoConfiguration.class, NativeCoreManagementAutoConfiguration.class,
        NativeUploadStoreAutoConfiguration.class, PubSubAutoConfiguration.class, CacheServiceAutoConfiguration.class })
public class NativeCommunityApplicationConfiguration {
}

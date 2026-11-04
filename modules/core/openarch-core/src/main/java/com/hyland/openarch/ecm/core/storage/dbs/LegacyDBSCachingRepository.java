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
package com.hyland.openarch.ecm.core.storage.dbs;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.cluster.ClusterService;

/** Provides the Framework service lookup for repository instances created by the legacy component runtime. */
public class LegacyDBSCachingRepository extends DBSCachingRepository {

    public LegacyDBSCachingRepository(DBSRepository repository, DBSRepositoryDescriptor descriptor) {
        super(repository, descriptor, null, () -> Framework.getService(ClusterService.class));
    }
}

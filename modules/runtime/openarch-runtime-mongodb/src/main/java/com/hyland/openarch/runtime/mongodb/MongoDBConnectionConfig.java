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
package com.hyland.openarch.runtime.mongodb;

/**
 * Descriptor to retrieve connection information to MongoDB.
 *
 * @since 9.1
 */
public class MongoDBConnectionConfig {

    public String id;

    public String server;

    /** @since 10.3 */
    public String ssl;

    /** @since 10.3 */
    public String trustStorePath;

    /** @since 10.3 */
    public String trustStorePassword;

    /** @since 10.3 */
    public String trustStoreType;

    /** @since 10.3 */
    public String keyStorePath;

    /** @since 10.3 */
    public String keyStorePassword;

    /** @since 10.3 */
    public String keyStoreType;

    public String dbname;

    public long maxConnectionIdleTimeSec;

    public long maxConnectionLifeTimeSec;

    public String getId() {
        return id;
    }

}

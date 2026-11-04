/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.blob;

import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;

/**
 * Configuration for the digest.
 *
 * @since 11.1
 */
public class DigestConfiguration extends PropertyBasedConfiguration {

    public static final String DIGEST_ALGORITHM_PROPERTY = "digest";

    /** @since 11.5 */
    public static final String DIGEST_ASYNC_PROPERTY = "digestAsync";

    public static final String DEFAULT_DIGEST_ALGORITHM = "SHA-256";

    public final String digestAlgorithm;

    /** @since 11.5 */
    public final boolean digestAsync;

    public DigestConfiguration(String digestAlgorithm) {
        super(null, null);
        this.digestAlgorithm = digestAlgorithm;
        digestAsync = false;
    }

    public DigestConfiguration(String systemPropertyPrefix, Map<String, String> properties) {
        this(systemPropertyPrefix, properties, LegacyCoreApiRuntimeServices::property);
    }

    public DigestConfiguration(String systemPropertyPrefix, Map<String, String> properties,
            Function<String, String> deploymentProperties) {
        super(systemPropertyPrefix, properties, deploymentProperties);
        digestAlgorithm = getDigestAlgorithm();
        digestAsync = getBooleanProperty(DIGEST_ASYNC_PROPERTY);
    }

    protected String getDigestAlgorithm() {
        return getProperty(DIGEST_ALGORITHM_PROPERTY, DEFAULT_DIGEST_ALGORITHM).toUpperCase(Locale.ENGLISH);
    }

}

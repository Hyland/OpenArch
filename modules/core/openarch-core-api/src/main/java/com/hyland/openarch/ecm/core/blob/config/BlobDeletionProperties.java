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
package com.hyland.openarch.ecm.core.blob.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import com.hyland.openarch.common.utils.DurationUtils;

@ConfigurationProperties("nuxeo.blobmanager.delete")
public final class BlobDeletionProperties {

    private final Duration delay;

    public BlobDeletionProperties(@DefaultValue("1h") String delay) {
        // Keep the existing compound duration syntax, such as "1h30m", without changing global Spring conversion.
        this.delay = DurationUtils.parse(delay);
        if (this.delay.isNegative()) {
            throw new IllegalArgumentException("Blob deletion delay must not be negative");
        }
    }

    public Duration getDelay() {
        return delay;
    }
}

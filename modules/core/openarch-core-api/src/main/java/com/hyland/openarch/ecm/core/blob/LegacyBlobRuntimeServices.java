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
package com.hyland.openarch.ecm.core.blob;

import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.services.event.EventService;
import com.hyland.openarch.runtime.services.event.Event;
import java.util.HashMap;
import com.hyland.openarch.runtime.kv.KeyValueService;

/** Provides Framework services for blob APIs and stores on their legacy construction paths. */
public final class LegacyBlobRuntimeServices {

    private LegacyBlobRuntimeServices() {
    }

    public static BlobService blobs() {
        return Framework.getService(BlobService.class);
    }

    public static KeyValueService keyValues() {
        return LegacyCoreApiRuntimeServices.keyValues();
    }

    public static EventService events() {
        return Framework.getService(EventService.class);
    }

    public static void requestDigest(String provider, String key) {
        var data = new HashMap<String, String>();
        data.put("blobProviderId", provider);
        data.put("key", key);
        events().sendEvent(new Event("asyncDigest", null, null, data));
    }
}

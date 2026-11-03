/*
 * (C) Copyright 2019-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

public class TestLocalBlobStoreRecord extends NativeBlobStoreTest {

    @Override
    protected BlobProvider newProvider(BlobStoreServices services) {
        return new LocalBlobProvider(services, directory);
    }

    @Override
    protected Map<String, String> providerProperties(String name) {
        return Map.of("path", name, "record", "true");
    }

    @Test
    public void testFlags() {
        assertTrue(bp.isTransactional());
        assertTrue(bp.isRecordMode());
        assertFalse(bs.getKeyStrategy().useDeDuplication());
    }

}

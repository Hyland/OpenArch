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
package com.hyland.openarch.ecm.core.version.test;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.springframework.test.context.ContextConfiguration;
import com.hyland.openarch.ecm.core.NativeRepositoryValueModelTestConfiguration;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;

/**
 * @since 9.1
 */
@ContextConfiguration(classes = NativeRepositoryValueModelTestConfiguration.class)
public abstract class AbstractTestVersioning extends SpringRepositoryTest {

    protected static final String MY_FILE = "MyFile";

    protected void maybeSleepToNextSecond() {
        try {
            Thread.sleep(10);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RepositoryException("Interrupted waiting for the next document timestamp", e);
        }
    }

    protected void waitForAsyncCompletion() {
        nextTransaction();
    }

    protected void assertVersion(long expected, DocumentModel doc) {
        assertEquals(expected, (long) doc.getVersion());
    }

}

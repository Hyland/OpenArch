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
package com.hyland.openarch.rest.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.common.RetryAfterHint;

class UploadNotReadyExceptionTest {

    private static UploadNotReadyException exception(Duration retryAfter) {
        return new UploadNotReadyException("u1", "PROCESSING", "/api/upload/u1", retryAfter);
    }

    @Test
    void testAnswersAcceptedWithTheUploadToPoll() {
        UploadNotReadyException e = exception(Duration.ofSeconds(5));

        assertEquals(202, e.getStatusCode());
        assertEquals("Upload not ready yet, malware scan in progress: u1", e.getMessage());
        assertEquals("u1", e.getUploadId());
        assertEquals("PROCESSING", e.getUploadStatus());
        assertEquals("/api/upload/u1", e.getLocation());
        assertEquals(5, e.getRetryAfterSeconds());
        assertInstanceOf(RetryAfterHint.class, e);
    }

    @Test
    void testRetryAfterIsRoundedUpToWholeSeconds() {
        assertEquals(2, exception(Duration.ofMillis(1001)).getRetryAfterSeconds());
        assertEquals(2, exception(Duration.ofMillis(1500)).getRetryAfterSeconds());
        assertEquals(3, exception(Duration.ofMillis(3000)).getRetryAfterSeconds());
        assertEquals(5, exception(Duration.ofMillis(4500)).getRetryAfterSeconds());
    }

    @Test
    void testRetryAfterIsAtLeastOneSecond() {
        assertEquals(1, exception(Duration.ofMillis(1)).getRetryAfterSeconds());
        assertEquals(1, exception(Duration.ZERO).getRetryAfterSeconds());
    }

    @Test
    void testCollectsNoStackTrace() {
        // common and expected, not an error: the costly stack walk is skipped
        assertEquals(0, exception(Duration.ofSeconds(5)).getStackTrace().length);
    }

    @Test
    void testIsFinalSoThatNoSubclassInheritsTheMissingStackTrace() {
        assertTrue(Modifier.isFinal(UploadNotReadyException.class.getModifiers()));
    }

}

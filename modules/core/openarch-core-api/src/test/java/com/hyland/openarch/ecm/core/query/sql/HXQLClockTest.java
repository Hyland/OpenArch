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
package com.hyland.openarch.ecm.core.query.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

class HXQLClockTest {

    @Test
    void nullClockUsesUtcSystemClock() {
        var before = Instant.now();
        var value = HXQL.nowPlusPeriodAndDuration(null, null);
        var after = Instant.now();
        assertEquals(ZoneOffset.UTC, value.getZone());
        assertTrue(!value.toInstant().isBefore(before));
        assertTrue(!value.toInstant().isAfter(after));
    }

    @Test
    void explicitClockRetainsCalendarPeriodDurationAndInvalidInputSemantics() {
        Clock clock = Clock.fixed(Instant.parse("2024-01-31T12:00:00Z"), ZoneOffset.UTC);
        assertEquals(ZonedDateTime.parse("2024-01-31T12:00:00Z"), HXQL.nowPlusPeriodAndDuration(null, clock));
        assertEquals(ZonedDateTime.parse("2024-02-29T12:00:00Z"), HXQL.nowPlusPeriodAndDuration("P1M", clock));
        assertEquals(ZonedDateTime.parse("2024-01-31T13:00:00Z"), HXQL.nowPlusPeriodAndDuration("PT1H", clock));
        assertEquals(ZonedDateTime.parse("2024-01-31T11:00:00Z"), HXQL.nowPlusPeriodAndDuration("-PT1H", clock));
        assertThrows(IllegalArgumentException.class, () -> HXQL.nowPlusPeriodAndDuration("invalid", clock));
    }
}

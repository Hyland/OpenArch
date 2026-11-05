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
package com.hyland.openarch.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class RuntimeModeTest {

    @Test
    void defaultsToNativeAndAcceptsCaseInsensitiveValues() {
        assertThat(RuntimeMode.parse(null)).isEqualTo(RuntimeMode.NATIVE);
        assertThat(RuntimeMode.parse("NATIVE")).isEqualTo(RuntimeMode.NATIVE);
        assertThat(RuntimeMode.parse("Legacy")).isEqualTo(RuntimeMode.LEGACY);
    }

    @Test
    void rejectsUnsupportedModes() {
        assertThatThrownBy(() -> RuntimeMode.parse("unknown"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("openarch.runtime.mode must be 'native' or 'legacy'");
        assertThatThrownBy(() -> RuntimeMode.parse(" legacy "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("openarch.runtime.mode must be 'native' or 'legacy'");
    }
}

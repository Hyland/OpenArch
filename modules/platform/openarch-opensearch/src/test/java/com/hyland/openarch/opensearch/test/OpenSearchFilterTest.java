/*
 * (C) Copyright 2021-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.opensearch.test;

import static org.hamcrest.CoreMatchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.hyland.openarch.opensearch.OpenSearchFilter;
import com.hyland.openarch.opensearch.listener.OpenSearchInlineListener;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unit tests for {@link OpenSearchFilter}.
 */
class OpenSearchFilterTest {

    MockMvc mvc;

    @RestController
    @RequestMapping("/es")
    public static class ExceptionTestResource {
        @GetMapping("/sync")
        public Boolean sync() {
            return OpenSearchInlineListener.useSyncIndexing.get();
        }

    }

    @Test
    void testESSyncHeader() throws Exception {
        mvc.perform(get("/es/sync")).andExpectAll(status().isOk(), content().string(is("false")));

        mvc.perform(get("/es/sync").header(OpenSearchFilter.OPENSEARCH_SYNC_FLAG, "true"))
           .andExpectAll(status().isOk(), content().string(is("true")));

        mvc.perform(get("/es/sync")).andExpectAll(status().isOk(), content().string(is("false")));
    }

    @BeforeEach
    public void setup() {
        mvc = MockMvcBuilders.standaloneSetup(new ExceptionTestResource())
                             .addFilters(new OpenSearchFilter())
                             .build();
    }
}

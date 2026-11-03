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
package com.hyland.openarch.rest.query.test;

import static com.hyland.openarch.rest.query.io.DocumentQueryDTO.QUERY_STRING_PROP;
import static com.hyland.openarch.rest.utils.Headers.HXCS_REPOSITORY;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import jakarta.ws.rs.core.Response.StatusType;
import tools.jackson.databind.ObjectMapper;

final class QueryTestRequests {

    private QueryTestRequests() {
    }

    static ResultActions checkResponse(MockMvc mvc, ObjectMapper mapper, String repository, StatusType expected,
            String path, HttpMethod method, HttpHeaders headers, Map<String, Object> parameters) throws Exception {
        var builder = request(method, path).headers(headers).with(csrf());
        if (POST.equals(method)) {
            builder.contentType(MediaType.APPLICATION_JSON);
            if (parameters != null) {
                Map<String, Object> body = new HashMap<>();
                body.put("repositoryId", repository);
                parameters.forEach((key, value) -> body.put(QUERY_STRING_PROP.equals(key) ? "query" : key, value));
                builder.content(mapper.writeValueAsString(body));
            }
        } else {
            builder.header(HXCS_REPOSITORY, repository);
            if (GET.equals(method) && parameters != null) {
                parameters.forEach((key, value) -> {
                    if (value instanceof List<?> list) {
                        list.forEach(item -> builder.param(key, item.toString()));
                    } else {
                        builder.queryParam(key, value.toString());
                    }
                });
            }
        }
        return mvc.perform(builder).andExpect(status().is(expected.getStatusCode()));
    }
}

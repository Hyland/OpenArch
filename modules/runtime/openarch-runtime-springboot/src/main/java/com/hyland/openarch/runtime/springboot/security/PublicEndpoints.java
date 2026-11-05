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
package com.hyland.openarch.runtime.springboot.security;

import java.util.List;

/** @deprecated Use {@link com.hyland.openarch.common.security.PublicEndpoints}. */
@Deprecated(forRemoval = true)
public final class PublicEndpoints {

    public static final String ROOT = com.hyland.openarch.common.security.PublicEndpoints.ROOT;

    public static final String HELLO = com.hyland.openarch.common.security.PublicEndpoints.HELLO;

    public static final String VERSION = com.hyland.openarch.common.security.PublicEndpoints.VERSION;

    public static final String SLO = com.hyland.openarch.common.security.PublicEndpoints.SLO;

    public static final String ACTUATOR_INFO = com.hyland.openarch.common.security.PublicEndpoints.ACTUATOR_INFO;

    public static final String ACTUATOR_HEALTH = com.hyland.openarch.common.security.PublicEndpoints.ACTUATOR_HEALTH;

    public static final String SWAGGER_UI = com.hyland.openarch.common.security.PublicEndpoints.SWAGGER_UI;

    public static final String API_DOCS = com.hyland.openarch.common.security.PublicEndpoints.API_DOCS;

    public static final String API_DOCS_YAML = com.hyland.openarch.common.security.PublicEndpoints.API_DOCS_YAML;

    public static final List<String> ALL = com.hyland.openarch.common.security.PublicEndpoints.ALL;

    private PublicEndpoints() {
    }
}

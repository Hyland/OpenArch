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
package com.hyland.openarch.rest.swagger.annotation;

import io.swagger.v3.oas.annotations.Parameter;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Parameter(description = ParameterWaitBlobReady.DESCRIPTION)
public @interface ParameterWaitBlobReady {
    String DESCRIPTION = "Wait for blob ready: when true (the default) and malware scanning of uploads is enabled, the"
            + " request waits until the uploads it references have been scanned. When false, a 202 is returned"
            + " immediately if an upload has not been scanned yet, with a Location header to poll the upload and a"
            + " Retry-After header: once the upload is scanned, send the request again. Ignored for multipart requests,"
            + " which always wait for the files they upload.";
}

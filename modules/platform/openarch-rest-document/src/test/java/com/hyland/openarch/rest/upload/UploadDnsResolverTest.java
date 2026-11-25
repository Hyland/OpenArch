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
package com.hyland.openarch.rest.upload;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.apache.http.impl.conn.SystemDefaultDnsResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UploadDnsResolverTest {

    private final UploadDnsResolver resolver = new UploadDnsResolver();

    @Test
    void shouldResolveHostUsingSystemResolver() throws UnknownHostException {
        assertArrayEquals(SystemDefaultDnsResolver.INSTANCE.resolve("localhost"), resolver.resolve("localhost"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "127.0.0.1", "169.254.169.254", "192.0.2.1", "::1", "fc00::1", "2001:db8::1" })
    void shouldReturnIpAddressesWithoutFiltering(String host) throws UnknownHostException {
        assertArrayEquals(new InetAddress[] { InetAddress.getByName(host) }, resolver.resolve(host));
    }

    @Test
    void shouldPropagateResolutionFailures() {
        assertThrows(UnknownHostException.class, () -> resolver.resolve("[invalid]"));
    }
}

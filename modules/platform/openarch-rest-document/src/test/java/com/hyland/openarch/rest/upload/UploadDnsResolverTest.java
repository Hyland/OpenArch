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

import org.apache.http.conn.DnsResolver;
import org.apache.http.impl.conn.SystemDefaultDnsResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UploadDnsResolverTest {

    private final UploadDnsResolver resolver = new UploadDnsResolver();

    @Test
    void shouldResolveHostUsingSystemResolver() throws UnknownHostException {
        assertArrayEquals(SystemDefaultDnsResolver.INSTANCE.resolve("1.1.1.1"), resolver.resolve("1.1.1.1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0.1.2.3",
            "10.0.0.1",
            "100.64.0.1",
            "127.0.0.1",
            "localhost",
            "169.254.169.254",
            "172.16.0.1",
            "192.0.2.1",
            "192.168.0.1",
            "198.18.0.1",
            "198.51.100.1",
            "203.0.113.1",
            "224.0.0.1",
            "240.0.0.1",
            "255.255.255.255",
            "::",
            "::1",
            "::ffff:10.0.0.1",
            "::ffff:127.0.0.1",
            "2001::1",
            "fc00::1",
            "fe80::1",
            "fec0::1",
            "ff02::1",
            "::2",
            "100::1",
            "2001:2::1",
            "2001:db8::1",
            "2002:0a00:0001::1",
            "3fff::1",
            "64:ff9b::a00:1",
            "64:ff9b::6440:1",
            "64:ff9b::c000:201",
            "64:ff9b::c612:1"
    })
    void shouldRejectLocalAndSpecialPurposeAddresses(String host) {
        assertThrows(UnknownHostException.class, () -> resolver.resolve(host));
    }

    @Test
    void shouldAllowPublicIpv6Address() throws UnknownHostException {
        assertArrayEquals(
                SystemDefaultDnsResolver.INSTANCE.resolve("2001:4860:4860::8888"),
                resolver.resolve("2001:4860:4860::8888"));
    }

    @Test
    void shouldAllowNat64AddressForPublicIpv4() throws UnknownHostException {
        assertArrayEquals(SystemDefaultDnsResolver.INSTANCE.resolve("64:ff9b::101:101"), resolver.resolve("64:ff9b::101:101"));
    }

    @Test
    void shouldRejectAllAddressesWhenDnsReturnsForbiddenAddressAlongsidePublicAddress() {
        DnsResolver delegate = host -> new InetAddress[] {
                InetAddress.getByAddress(new byte[] { 1, 1, 1, 1 }),
                InetAddress.getByAddress(new byte[] { 10, 0, 0, 1 })
        };
        UploadDnsResolver resolverWithStubDns = new UploadDnsResolver(delegate);

        assertThrows(UnknownHostException.class, () -> resolverWithStubDns.resolve("example.com"));
    }

    @Test
    void shouldFailOnInvalidAddress() {
        assertThrows(UnknownHostException.class, () -> resolver.resolve("[invalid]"));
    }
}

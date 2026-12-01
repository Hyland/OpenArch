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

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

import org.apache.http.conn.DnsResolver;
import org.apache.http.impl.conn.SystemDefaultDnsResolver;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.security.util.matcher.InetAddressMatcher;
import org.springframework.security.util.matcher.InetAddressMatchers;

/**
 * Upload-specific DNS hook used by HttpClient when opening a connection.
 * Rejects hosts that resolve to local or special-purpose addresses before returning the addresses to HttpClient.
 * Loopback, link-local, private, unique-local and NAT64-wrapped private addresses are covered by Spring Security's
 * {@link InetAddressMatchers#matchExternal()}; the remaining special-purpose ranges come from the IANA registries.
 *
 * @see <a href="https://www.iana.org/assignments/iana-ipv4-special-registry/">IANA IPv4 Special-Purpose Registry</a>
 * @see <a href="https://www.iana.org/assignments/iana-ipv6-special-registry/">IANA IPv6 Special-Purpose Registry</a>
 */
public final class UploadDnsResolver implements DnsResolver {

    private static Logger log = LogManager.getLogger(UploadDnsResolver.class);

    @SuppressWarnings("java:S1313") // Standard NAT64 prefix used to inspect the embedded IPv4 address
    private static final InetAddressMatcher NAT64 = InetAddressMatchers.fromIpAddress("64:ff9b::/96");

    // Spring's CIDR matcher does not check the address family, so IPv4 and IPv6 ranges must stay separate.
    @SuppressWarnings("java:S1313") // IANA special-purpose ranges to block, not addresses to connect to
    private static final InetAddressMatcher ALLOWED_IPV4 = InetAddressMatchers.matchExternal()
            .excludeAddresses(List.of(
                    "0.0.0.0/8", // "this network"
                    "100.64.0.0/10", // carrier-grade NAT
                    "192.0.0.0/24", // IETF protocol assignments
                    "192.0.2.0/24", // documentation Test net 1
                    "192.88.99.0/24", // 6to4 relay anycast
                    "198.18.0.0/15", // benchmarking
                    "198.51.100.0/24", // documentation Test net 2
                    "203.0.113.0/24", // documentation test net 3
                    "224.0.0.0/3")) // multicast, reserved and broadcast
            .build();

    @SuppressWarnings("java:S1313") // IANA special-purpose ranges to block, not addresses to connect to
    private static final InetAddressMatcher ALLOWED_IPV6 = InetAddressMatchers.matchExternal()
            .excludeAddresses(List.of(
                    "::/96", // unspecified and IPv4-compatible
                    "100::/64", // discard-only
                    "2001::/23", // IETF protocol assignments, incl. Teredo
                    "2001:db8::/32", // documentation
                    "2002::/16", // 6to4
                    "3fff::/20", // documentation
                    "fec0::/10", // deprecated site-local
                    "ff00::/8")) // multicast
            .build();

    private final DnsResolver delegate;

    public UploadDnsResolver() {
        this(SystemDefaultDnsResolver.INSTANCE);
    }

    UploadDnsResolver(DnsResolver delegate) {
        this.delegate = delegate;
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        InetAddress[] addresses = delegate.resolve(host);
        if (addresses == null || addresses.length == 0) {
            throw new UnknownHostException("Host has no resolved addresses");
        }
        for (InetAddress address : addresses) {
            if (!isAllowed(address)) {
                log.warn("Blocked external URI upload to {} resolving to {}", host, address);
                throw new UnknownHostException("Host resolves to a local or special-purpose address");
            }
        }
        return addresses;
    }

    private static boolean isAllowed(InetAddress address) {
        if (address instanceof Inet4Address) {
            return ALLOWED_IPV4.matches(address);
        }
        return ALLOWED_IPV6.matches(address) && (!NAT64.matches(address) || ALLOWED_IPV4.matches(embeddedIpv4(address)));
    }

    private static InetAddress embeddedIpv4(InetAddress address) {
        try {
            return InetAddress.getByAddress(Arrays.copyOfRange(address.getAddress(), 12, 16));
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e); // cannot happen for a 4-byte array
        }
    }
}

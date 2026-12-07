/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.upload.config;

import com.hyland.openarch.rest.upload.UploadDnsResolver;
import com.hyland.openarch.rest.upload.UploadService;
import com.hyland.openarch.rest.upload.UploadServiceImpl;
import com.hyland.openarch.rest.upload.malware.UploadMalwareScanGate;
import org.apache.http.conn.DnsResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;

@Configuration(proxyBeanMethods = false)
public class UploadServiceConfiguration {

    /**
     * Name of an optional {@link DnsResolver} bean replacing {@link UploadDnsResolver} for external URI downloads.
     * Selected by name so that an unrelated {@link DnsResolver} bean cannot disable the SSRF protection.
     */
    public static final String UPLOAD_DNS_RESOLVER_BEAN = "uploadDnsResolver";

    @Bean
    @ConditionalOnMissingBean(UploadService.class)
    public UploadService uploadService(Environment environment, UploadMalwareScanGate malwareScanGate,
            @Qualifier(UPLOAD_DNS_RESOLVER_BEAN) ObjectProvider<DnsResolver> dnsResolver) {
        return new UploadServiceImpl(environment, malwareScanGate, dnsResolver.getIfAvailable(UploadDnsResolver::new));
    }
}

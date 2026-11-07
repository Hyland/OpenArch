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
package com.hyland.openarch.ecm.platform.usermanager.test;

import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Spring {@link TestConfiguration} that registers {@link UserManagerMock} as the {@code UserManager} bean.
 * <p>
 * Import into a Spring test context that needs a {@code UserManager}.
 *
 * <pre>{@code
 * @SpringBootTest(classes = { MyController.class, UserManagerMockTestConfiguration.class })
 * class MyControllerTest { ... }
 * }</pre>
 *
 * <p>
 * This configuration also provides a {@link SecurityFilterChain} that requires authentication for every request.
 * Unauthenticated requests receive a {@code 401 Unauthorized} response. Use Spring Security's
 * {@code @WithMockUser} for authenticated requests.
 */
@TestConfiguration(proxyBeanMethods = false)
@EnableWebSecurity
public class UserManagerMockTestConfiguration {

    @Bean
    public UserManager userManagerMock() {
        return new UserManagerMock();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                   .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                   .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                   .build();
    }
}

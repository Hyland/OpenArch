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
package com.hyland.openarch.ecm.platform.login.filestore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.platform.login.config.UserManagerLoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.login.filestore.config.FileStoreUsersProperties;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.springboot.auth.RepositoryLoginFilter;
import com.hyland.openarch.runtime.springboot.config.NativeLoginAutoConfiguration;
import com.hyland.openarch.runtime.springboot.config.RuntimeModeProperties;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Verifies that {@link FileStoreSecurityConfiguration} enforces HTTP Basic Auth end-to-end: valid credentials are
 * accepted, missing or wrong credentials are rejected with 401. Uses the bundled {@code test-users.yml} test fixture
 * (alice / secret via test-users.yml).
 */
@SpringBootTest(classes = {
        BasicAuthSecurityTest.TestApp.class }, properties = {
                "openarch.runtime.mode=native", "openarch.users.file=classpath:test-users.yml" })
class BasicAuthSecurityTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @Autowired
    private RepositoryLoginFilter repositoryLoginFilter;

    @Autowired
    private UserStoreLoader userStoreLoader;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                                      .apply(SecurityMockMvcConfigurers.springSecurity())
                                      .addFilters(repositoryLoginFilter)
                                      .build();
    }

    private static String basicAuth(String username, String password) {
        String credentials = username + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void authenticatedRequest_withValidCredentials_returns200() throws Exception {
        // alice / secret are defined in test-users.yml
        mockMvc.perform(get("/ping").header(HttpHeaders.AUTHORIZATION, basicAuth("alice", "secret")))
               .andExpect(status().isOk());
    }

    @Test
    @WithAnonymousUser
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(get("/ping")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPassword_returns401() throws Exception {
        mockMvc.perform(get("/ping").header(HttpHeaders.AUTHORIZATION, basicAuth("alice", "wrong")))
               .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownUser_returns401() throws Exception {
        mockMvc.perform(get("/ping").header(HttpHeaders.AUTHORIZATION, basicAuth("nobody", "secret")))
               .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedRequestHasARepositoryPrincipalOnlyForItsScope() throws Exception {
        String id = userStoreLoader.getStore().findByUsername("alice").getId();
        mockMvc.perform(get("/principal").header(HttpHeaders.AUTHORIZATION, basicAuth("alice", "secret")))
               .andExpect(status().isOk()).andExpect(content().string(id));
        assertThat(LoginContext.getCurrentPrincipal()).isNull();
    }

    @Test
    void requestFailureDoesNotLeakTheRepositoryPrincipal() {
        assertThatThrownBy(() ->
                mockMvc.perform(get("/failing").header(HttpHeaders.AUTHORIZATION, basicAuth("alice", "secret"))))
                .hasRootCauseInstanceOf(IllegalStateException.class).hasStackTraceContaining("request failed");
        assertThat(LoginContext.getCurrentPrincipal()).isNull();
    }

    /** Streamed downloads need the security headers in place before the body is written from another thread. */
    @Test
    void securityHeadersAreWrittenBeforeTheHandlerRuns() throws Exception {
        mockMvc.perform(get("/security-headers").header(HttpHeaders.AUTHORIZATION, basicAuth("alice", "secret")))
               .andExpect(status().isOk())
               .andExpect(content().string("nosniff"));
    }

    @Test
    void cacheControlSetByTheHandlerReplacesTheSecurityDefault() throws Exception {
        mockMvc.perform(get("/cached").header(HttpHeaders.AUTHORIZATION, basicAuth("alice", "secret")))
               .andExpect(status().isOk())
               .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, "max-age=15, must-revalidate"));
    }

    @SpringBootConfiguration
    @EnableWebMvc
    @EnableConfigurationProperties({ FileStoreUsersProperties.class, RuntimeModeProperties.class })
    @Import({ FileStoreSecurityConfiguration.class, FileStoreUserManagerAutoConfiguration.class,
            UserManagerLoginAutoConfiguration.class, NativeLoginAutoConfiguration.class, RepositoryLoginFilter.class })
    static class TestApp {

        @Bean
        UserStoreLoader userStoreLoader(FileStoreUsersProperties properties) {
            return new UserStoreLoader(properties, new DefaultResourceLoader());
        }

        @RestController
        static class PingController {
            @GetMapping("/ping")
            String ping() {
                return "pong";
            }

            @GetMapping("/principal")
            String principal() {
                return ((RepositoryPrincipal) LoginContext.getCurrentPrincipal()).getId();
            }

            @GetMapping("/failing")
            String failing() {
                throw new IllegalStateException("request failed");
            }

            @GetMapping("/security-headers")
            String securityHeaders(HttpServletResponse response) {
                return String.valueOf(response.getHeader("X-Content-Type-Options"));
            }

            @GetMapping("/cached")
            ResponseEntity<String> cached() {
                return ResponseEntity.ok()
                                     .cacheControl(CacheControl.maxAge(15, TimeUnit.SECONDS).mustRevalidate())
                                     .body("cached");
            }
        }
    }
}

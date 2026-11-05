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
package com.hyland.openarch.web.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.springboot.auth.test.config.OpenArchLoginTestEndpointConfig;
import com.hyland.openarch.runtime.springboot.config.OpenArchRuntimeSpringbootAutoConfiguration;
import com.hyland.openarch.web.auth.LegacyRepositoryLoginRuntimeServices;
import com.hyland.openarch.web.auth.RepositoryLoginFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@SpringBootTest(
        classes = { OpenArchRuntimeSpringbootAutoConfiguration.class, OpenArchLoginTestEndpointConfig.class },
        properties = "openarch.runtime.mode=legacy")
public class RepositoryLoginFilterTest {

    protected static final String USER = "user";

    @MockitoSpyBean
    RepositoryLoginFilter repositoryLoginFilter;

    MockMvc mvc;

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @BeforeEach
    public void setup(@Autowired WebApplicationContext context, @Autowired RepositoryLoginFilter interceptor) {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                             .apply(SecurityMockMvcConfigurers.springSecurity())
                             .addFilters(interceptor)
                             .build();
    }

    @Test
    @WithMockUser(username = USER)
    void testAuthenticated() throws Exception {
        try (MockedStatic<LegacyRepositoryLoginRuntimeServices> frameworkMock =
                mockStatic(LegacyRepositoryLoginRuntimeServices.class)) {
            frameworkMock.when(LegacyRepositoryLoginRuntimeServices::isInitialized).thenReturn(true);
            frameworkMock.when(() -> LegacyRepositoryLoginRuntimeServices.loginUser(USER))
                         .thenAnswer(invocation -> new LoginContext(new UserPrincipal(USER, null, false)));
            mvc.perform(get("/test/hello")).andExpect(status().isOk()).andExpect(content().string("Hello user"));
            verify(repositoryLoginFilter).doFilterWithLogin(any(), any(), any());
        }
    }

    @Test
    void testAnonymous() throws Exception {
        mvc.perform(get("/test/hello")).andExpect(status().isOk()).andExpect(content().string("Hello Anonymous"));
        verify(repositoryLoginFilter).doFilterInternal(any(), any(), any()); // Filter is called even for anonymous
        verify(repositoryLoginFilter, times(0)).doFilterWithLogin(any(), any(), any()); // but login is not called
    }

    @Test
    void testNotAuthenticated() throws Exception {
        mvc.perform(get("/test/secured")).andExpect(status().isUnauthorized());
        verifyNoInteractions(repositoryLoginFilter); // Spring Security should block the request before the filter is called
    }

    @Test
    @WithMockUser(username = USER)
    void testUserWithRepositoryException() throws Exception {
        MockedStatic<LegacyRepositoryLoginRuntimeServices> frameworkMock =
                mockStatic(LegacyRepositoryLoginRuntimeServices.class);
        frameworkMock.when(LegacyRepositoryLoginRuntimeServices::isInitialized).thenReturn(true);
        frameworkMock.when(() -> LegacyRepositoryLoginRuntimeServices.loginUser(any()))
                     .thenThrow(new RepositoryException("Subscription Token Exchange fail!", 429));
        mvc.perform(get("/test/exception")).andExpect(status().isTooManyRequests());
        frameworkMock.close();
    }

    @Test
    @WithMockUser(username = USER)
    void testUserWithLoginException() throws Exception {
        MockedStatic<LegacyRepositoryLoginRuntimeServices> frameworkMock =
                mockStatic(LegacyRepositoryLoginRuntimeServices.class);
        frameworkMock.when(LegacyRepositoryLoginRuntimeServices::isInitialized).thenReturn(true);
        frameworkMock.when(() -> LegacyRepositoryLoginRuntimeServices.loginUser(any()))
                     .thenThrow(new LoginException("principal " + USER + " does not exist"));
        mvc.perform(get("/test/exception")).andExpect(status().isUnauthorized());
        frameworkMock.close();
    }

    @Test
    void nativeModeDoesNotFallBackToFrameworkWhenLoginServiceIsUnavailable() throws Exception {
        RepositoryLoginFilter nativeFilter = new RepositoryLoginFilter(mock(ObjectProvider.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain filterChain = mock(FilterChain.class);

        try (MockedStatic<LegacyRepositoryLoginRuntimeServices> frameworkMock =
                mockStatic(LegacyRepositoryLoginRuntimeServices.class)) {
            nativeFilter.doFilterInternal(request, response, filterChain);

            verify(filterChain).doFilter(request, response);
            frameworkMock.verifyNoInteractions();
        }
    }

    @Test
    void rejectsUnknownRuntimeModeInsteadOfUsingLegacyFallback() {
        RepositoryLoginFilter filter = new RepositoryLoginFilter(mock(ObjectProvider.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "unknown"));

        assertThatThrownBy(() -> filter.doFilterInternal(mock(HttpServletRequest.class), mock(HttpServletResponse.class),
                mock(FilterChain.class))).isInstanceOf(IllegalStateException.class)
                        .hasMessage("openarch.runtime.mode must be 'native' or 'legacy'");
    }

    @Test
    void nativeModeUsesTheInjectedLoginService() throws Exception {
        ObjectProvider<LoginService> loginServices = mock(ObjectProvider.class);
        LoginService loginService = mock(LoginService.class);
        LoginContext loginContext = mock(LoginContext.class);
        when(loginServices.getIfAvailable()).thenReturn(loginService);
        when(loginService.loginUser(USER)).thenReturn(loginContext);
        RepositoryLoginFilter nativeFilter = new RepositoryLoginFilter(loginServices,
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(USER, "", java.util.List.of()));
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain filterChain = mock(FilterChain.class);

        try (MockedStatic<LegacyRepositoryLoginRuntimeServices> frameworkMock =
                mockStatic(LegacyRepositoryLoginRuntimeServices.class)) {
            nativeFilter.doFilterInternal(request, response, filterChain);

            verify(loginService).loginUser(USER);
            verify(request).setAttribute(RepositoryLoginFilter.AUTHENTICATED_ATTRIBUTE, Boolean.TRUE);
            verify(filterChain).doFilter(request, response);
            frameworkMock.verifyNoInteractions();
        }
    }

}

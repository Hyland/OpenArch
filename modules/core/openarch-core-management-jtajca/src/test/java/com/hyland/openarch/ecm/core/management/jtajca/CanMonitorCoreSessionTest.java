/*
 * (C) Copyright 2011-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.management.jtajca;

import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import javax.management.JMX;
import javax.management.MBeanServer;
import javax.management.ObjectName;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

/**
 * @author matic
 */
@SpringJUnitConfig(JtajcaManagementTestConfiguration.class)
@TestPropertySource(properties = "spring.jmx.enabled=true")
// Release the process-wide transaction facility so later contexts use their own metrics registry.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class CanMonitorCoreSessionTest {

    @Autowired
    MBeanServer server;

    @Autowired
    CoreSessionService sessions;

    @Autowired
    LoginService login;

    @Test
    public void isMonitorInstalled() throws Exception {
        var monitor = JMX.newMXBeanProxy(server, new ObjectName(CoreSessionMonitor.NAME), CoreSessionMonitor.class);
        assertThat(monitor, notNullValue());
        try (var scope = login.loginSystem()) {
            TransactionHelper.runInTransaction(() -> {
                var session = sessions.createCoreSession("integration", new SystemPrincipal());
                session.getRootDocument();
                assertThat(monitor.getCount(), is(1));
            });
        }
        assertThat(monitor.getCount(), is(0));
    }

}

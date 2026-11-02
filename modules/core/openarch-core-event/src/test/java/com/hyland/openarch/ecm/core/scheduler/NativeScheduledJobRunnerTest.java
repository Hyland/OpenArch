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
package com.hyland.openarch.ecm.core.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;
import org.quartz.JobBuilder;
import org.quartz.JobExecutionContext;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeScheduledJobRunnerTest {

    @Test
    void executesTheInjectedJobInTheExistingTransactionAndLoginScope() throws Exception {
        var fixture = new Fixture();
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        ClassLoader caller = new ClassLoader(original) { };
        Thread.currentThread().setContextClassLoader(caller);
        doAnswer(_ -> {
            assertThat(Thread.currentThread().getContextClassLoader())
                    .isSameAs(ScheduledJobRunner.class.getClassLoader());
            return null;
        }).when(fixture.job).run();
        try (var legacy = mockStatic(Framework.class); var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(eq(1800), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        Runnable work = invocation.getArgument(1);
                        work.run();
                        return null;
                    });
            fixture.runner.execute(fixture.context);
            verify(fixture.sessions).loginUserOrSystem("scheduled-user");
            verify(fixture.job).run();
            verify(fixture.login).close();
            transactions.verify(() -> TransactionHelper.runInTransaction(eq(1800), any(Runnable.class)));
            assertThat(Thread.currentThread().getContextClassLoader()).isSameAs(caller);
            legacy.verifyNoInteractions();
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }
    }

    @Test
    void jobFailureStillClosesLoginAndRestoresTheCallerClassLoader() throws Exception {
        var fixture = new Fixture();
        var failure = new IllegalStateException("job failed");
        doAnswer(_ -> {
            throw failure;
        }).when(fixture.job).run();
        ClassLoader caller = Thread.currentThread().getContextClassLoader();
        try (var legacy = mockStatic(Framework.class); var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(eq(1800), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        Runnable work = invocation.getArgument(1);
                        work.run();
                        return null;
                    });
            assertThatThrownBy(() -> fixture.runner.execute(fixture.context)).isSameAs(failure);
            verify(fixture.login).close();
            assertThat(Thread.currentThread().getContextClassLoader()).isSameAs(caller);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void doesNotStartWorkBeforeTheOwningSchedulerHasStarted() throws Exception {
        var fixture = new Fixture();
        when(fixture.scheduler.hasApplicationStarted()).thenReturn(false);
        try (var legacy = mockStatic(Framework.class); var transactions = mockStatic(TransactionHelper.class)) {
            fixture.runner.execute(fixture.context);
            verifyNoInteractions(fixture.sessions, fixture.job, fixture.login);
            verify(fixture.context, never()).getJobDetail();
            transactions.verifyNoInteractions();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void loginFailureNeverFallsBackToExecutingWithoutAPrincipal() throws Exception {
        var fixture = new Fixture();
        when(fixture.sessions.loginUserOrSystem("scheduled-user")).thenThrow(new LoginException("denied"));
        try (var legacy = mockStatic(Framework.class); var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(eq(1800), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        Runnable work = invocation.getArgument(1);
                        work.run();
                        return null;
                    });
            fixture.runner.execute(fixture.context);
            verifyNoInteractions(fixture.job);
            legacy.verifyNoInteractions();
        }
    }

    private static class Fixture {

        final SchedulerService scheduler = mock(SchedulerService.class);

        final ScheduledJob job = mock(ScheduledJob.class);

        final CoreSessionAccess sessions = mock(CoreSessionAccess.class);

        final LoginContext login = mock(LoginContext.class);

        final JobExecutionContext context = mock(JobExecutionContext.class);

        final ScheduledJobRunner runner = new ScheduledJobRunner(() -> scheduler, job, sessions);

        Fixture() throws LoginException {
            when(scheduler.hasApplicationStarted()).thenReturn(true);
            when(sessions.loginUserOrSystem("scheduled-user")).thenReturn(login);
            when(context.getJobDetail()).thenReturn(JobBuilder.newJob(ScheduledJobRunner.class)
                    .withIdentity("native-job")
                    .usingJobData(ScheduledJobRunner.SCHEDULE_ID, "native-job")
                    .usingJobData(ScheduledJobRunner.USER_ID, "scheduled-user")
                    .usingJobData(ScheduledJobRunner.CLASS_NAME, "not.a.reflectively.constructed.Class")
                    .build());
        }
    }
}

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
package com.hyland.openarch.ecm.core.event.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.event.EventBundle;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;

class NativePostCommitEventExecutorTest {

    private final CoreSessionAccess sessions = mock(CoreSessionAccess.class);

    @Test
    void usesInjectedTimeoutsWithoutFrameworkProperties() throws Exception {
        var observed = new ArrayList<String>();
        var executor = new PostCommitEventExecutor(42, 43000, () -> sessions) {
            @Override
            public void run(List<EventListenerDescriptor> listeners, EventBundle bundle, long timeout, boolean bulk) {
                observed.add(timeout + ":" + bulk);
            }
        };
        try {
            executor.run(List.of(), new EventBundleImpl());
            executor.runBulk(List.of(), new EventBundleImpl());
            assertThat(observed).containsExactly("42:false", "43000:true");
        } finally {
            executor.shutdown(0);
        }
    }

    @Test
    void restartsWithFreshWorkersAfterShutdown() throws Exception {
        var executor = new PostCommitEventExecutor(42, 43000, () -> sessions);
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                var previous = executor.executor;
                assertThat(previous.submit(() -> "processed").get(2, TimeUnit.SECONDS)).isEqualTo("processed");
                executor.shutdown(2000);
                assertThat(previous.isTerminated()).isTrue();
                executor.start();
                assertThat(executor.executor).isNotSameAs(previous);
                executor.start();
                assertThat(executor.executor.submit(() -> "restarted").get(2, TimeUnit.SECONDS))
                        .isEqualTo("restarted");
            }
        } finally {
            executor.shutdown(2000);
        }
    }

    @Test
    void refusesRestartUntilPreviousWorkersTerminate() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var executor = new PostCommitEventExecutor(42, 43000, () -> sessions);
        var previous = executor.executor;
        previous.submit(() -> {
            entered.countDown();
            boolean interrupted = false;
            while (release.getCount() != 0) {
                try {
                    release.await();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            executor.shutdown(0);
            assertThatThrownBy(executor::start).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Previous post-commit event executor has not terminated");
            assertThat(executor.executor).isSameAs(previous);
            release.countDown();
            assertThat(previous.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
            executor.start();
            assertThat(executor.executor.submit(() -> "restarted").get(2, TimeUnit.SECONDS))
                    .isEqualTo("restarted");
        } finally {
            release.countDown();
            executor.shutdown(2000);
        }
    }

    @Test
    void interruptsWorkersIfShutdownIsInterrupted() throws Exception {
        var entered = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        var executor = new PostCommitEventExecutor(42, 43000, () -> sessions);
        executor.executor.submit(() -> {
            entered.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                interrupted.countDown();
            }
        });
        try {
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> executor.shutdown(1000)).isInstanceOf(InterruptedException.class);
            assertThat(interrupted.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(executor.executor.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            Thread.interrupted();
            executor.shutdown(0);
        }
    }
}

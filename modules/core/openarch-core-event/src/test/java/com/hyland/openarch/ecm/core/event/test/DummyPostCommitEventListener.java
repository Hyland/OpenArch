/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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

package com.hyland.openarch.ecm.core.event.test;

import java.io.Serializable;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import com.hyland.openarch.ecm.core.api.ConcurrentUpdateException;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.event.EventBundle;
import com.hyland.openarch.ecm.core.event.PostCommitEventListener;

public class DummyPostCommitEventListener implements PostCommitEventListener {

    private final AtomicInteger handledCount = new AtomicInteger(0);

    private final AtomicInteger eventCount = new AtomicInteger(0);

    private final AtomicInteger interruptCount = new AtomicInteger(0);

    public volatile Map<String, Serializable> properties;

    private final CountDownLatch release = new CountDownLatch(1);

    private final CountDownLatch started = new CountDownLatch(1);

    private final Semaphore completed = new Semaphore(0);

    @Override
    public void handleEvent(EventBundle events) {
        try {
            handledCount.incrementAndGet();
            eventCount.addAndGet(events.size());
            properties = events.peek().getContext().getProperties();
            started.countDown();
            if (properties.get("throw") != null) {
                throw new RepositoryException("testing error case");
            }
            if (properties.get("block") != null) {
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Test did not release post-commit listener");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    interruptCount.incrementAndGet();
                }
            }
            if (properties.get("concurrentexception") != null && handledCount() == 1) {
                throw new ConcurrentUpdateException();
            }
        } finally {
            completed.release();
        }
    }

    public int handledCount() {
        return handledCount.get();
    }

    public int eventCount() {
        return eventCount.get();
    }

    public int interruptCount() {
        return interruptCount.get();
    }

    public void releaseProcessing() {
        release.countDown();
    }

    public boolean awaitCompleted(int callbacks) throws InterruptedException {
        return completed.tryAcquire(callbacks, 5, TimeUnit.SECONDS);
    }

    public boolean awaitStarted() throws InterruptedException {
        return started.await(5, TimeUnit.SECONDS);
    }

}

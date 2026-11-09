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
package com.hyland.openarch.ecm.core.event.impl;

import static org.apache.commons.lang3.StringUtils.isBlank;

import java.util.Objects;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventBundle;
import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.PostCommitEventListener;
import com.hyland.openarch.ecm.core.event.PostCommitFilteringEventListener;

/**
 * An event listener and its dispatch registration metadata.
 */
public class EventListenerRegistration {

    public static final Logger log = LogManager.getLogger(EventListenerRegistration.class);

    protected String name;

    protected Integer transactionTimeOut;

    /**
     * The priority to be used to order listeners.
     */
    protected Integer priority;

    protected boolean isEnabled = true;

    protected Integer retryCount;

    protected boolean singleThreaded = false;

    protected Set<String> events;

    protected EventListener inLineListener;

    protected PostCommitEventListener postCommitEventListener;

    public EventListenerRegistration(String name, int priority, Set<String> events, EventListener listener) {
        this(name, priority, events);
        inLineListener = Objects.requireNonNull(listener);
    }

    public EventListenerRegistration(String name, int priority, Set<String> events, PostCommitEventListener listener,
            Integer retryCount, Integer transactionTimeout, boolean singleThreaded) {
        this(name, priority, events);
        postCommitEventListener = Objects.requireNonNull(listener);
        this.retryCount = retryCount;
        transactionTimeOut = transactionTimeout;
        this.singleThreaded = singleThreaded;
    }

    protected EventListenerRegistration(String name, int priority, Set<String> events) {
        if (isBlank(name)) {
            throw new IllegalArgumentException("Event listener name must be nonblank");
        }
        this.name = name;
        this.priority = priority;
        this.events = events == null ? null : Set.copyOf(events);
    }

    public int getPriority() {
        return priority == null ? 0 : priority.intValue();
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public Set<String> getEvents() {
        return events;
    }

    public EventListener asEventListener() {
        return inLineListener;
    }

    public PostCommitEventListener asPostCommitListener() {
        return postCommitEventListener;
    }

    public String getName() {
        return name;
    }

    public Integer getTransactionTimeout() {
        return transactionTimeOut;
    }

    public final boolean acceptEvent(String eventName) {
        return events == null || events.contains(eventName);
    }

    public boolean isSingleThreaded() {
        return singleThreaded;
    }

    /**
     * Filters the event bundle to only keep events of interest to this listener.
     *
     * @since 5.7
     */
    public EventBundle filterBundle(EventBundle bundle) {
        EventBundle filtered = new EventBundleImpl();

        for (Event event : bundle) {
            if (!acceptEvent(event.getName())) {
                continue;
            }
            PostCommitEventListener pcl = asPostCommitListener();
            if (pcl instanceof PostCommitFilteringEventListener pclCasted
                    && !pclCasted.acceptEvent(event)) {
                continue;
            }
            filtered.push(event);
        }
        return filtered;
    }

    /**
     * Checks if there's at least one event of interest in the bundle.
     *
     * @since 5.7
     */
    public boolean acceptBundle(EventBundle bundle) {
        for (Event event : bundle) {
            if (!acceptEvent(event.getName())) {
                continue;
            }
            PostCommitEventListener pcl = asPostCommitListener();
            if (pcl instanceof PostCommitFilteringEventListener pclCasted
                    && !pclCasted.acceptEvent(event)) {
                continue;
            }
            return true;
        }
        return false;
    }

    @Override
    public String toString() {
        return "EventListenerRegistration [name=" + name + "]";
    }

}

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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.PostCommitEventListener;
import com.hyland.openarch.runtime.api.Framework;

class NativeEventListenerListTest {

    @Test
    void categorizesInjectedListenersAndPreservesPriorityAndTieOrder() {
        EventListener inline = event -> { };
        PostCommitEventListener postCommit = bundle -> { };
        var later = new EventListenerDescriptor("later", 20, null, inline);
        var earlier = new EventListenerDescriptor("earlier", 10, null, inline);
        var tied = new EventListenerDescriptor("tied", 10, null, inline);
        var post = new EventListenerDescriptor("post", 0, null, postCommit, 2, 60, true);
        var listeners = new EventListenerList(List.of(later, earlier, tied, post));
        assertThat(listeners.getInlineListenersDescriptors()).containsExactly(earlier, tied, later);
        assertThat(listeners.getSyncPostCommitListenersDescriptors()).containsExactly(post);
        assertThat(post.asPostCommitListener()).isSameAs(postCommit);
        assertThat(post.getRetryCount()).isEqualTo(2);
        assertThat(post.getTransactionTimeout()).isEqualTo(60);
        assertThat(post.isSingleThreaded()).isTrue();
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void snapshotsEventFiltersAndRejectsDuplicateNames() {
        var events = new HashSet<>(Set.of("created"));
        var descriptor = new EventListenerDescriptor("listener", 0, events, event -> { });
        events.add("changed");
        assertThat(descriptor.acceptEvent("created")).isTrue();
        assertThat(descriptor.acceptEvent("changed")).isFalse();
        assertThatThrownBy(() -> new EventListenerList(List.of(descriptor, descriptor)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Duplicate event listener: listener");
    }

    @Test
    void preservesDynamicEnablementAndProgrammaticRegistration() {
        var configured = new EventListenerDescriptor("configured", 10, null, event -> { });
        var programmatic = new EventListenerDescriptor("programmatic", 0, null, event -> { });
        var listeners = new EventListenerList(List.of(configured));
        listeners.add(programmatic);
        listeners.setListenerEnabledFlag("configured", false);
        assertThat(listeners.getContribution("configured")).isEmpty();
        assertThat(listeners.getInlineListenersDescriptors()).containsExactly(programmatic);
        listeners.setListenerEnabledFlag("configured", true);
        assertThat(listeners.getInlineListenersDescriptors()).containsExactly(programmatic, configured);
        listeners.removeDescriptor(programmatic);
        assertThat(listeners.getInlineListenersDescriptors()).containsExactly(configured);
    }

    @Test
    void legacyDefinitionRefreshRetainsProgrammaticListeners() {
        var programmatic = new EventListenerDescriptor("programmatic", 0, null, event -> { });
        var configured = new EventListenerDescriptor("configured", 10, null, event -> { });
        var listeners = new EventListenerList();
        listeners.add(programmatic);
        listeners.setDefinitions(List.of(configured), Set.of("configured"));
        assertThat(listeners.getInlineListenersDescriptors()).containsExactly(programmatic);
        listeners.setDefinitions(List.of(configured), Set.of());
        assertThat(listeners.getInlineListenersDescriptors()).containsExactly(programmatic, configured);
    }
}

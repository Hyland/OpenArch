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
package com.hyland.openarch.ecm.core.storage.dbs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.storage.State;
import com.hyland.openarch.ecm.core.storage.State.StateDiff;
import com.hyland.openarch.ecm.core.storage.dbs.DBSTransactionState.DirtyPathsFinder;

public class DirtyPathsFinderTest {

    private static State file(String name, String blobKey) {
        State blob = new State();
        blob.put("key", blobKey);
        State file = new State();
        file.put("name", name);
        file.put("blob", blob);
        return file;
    }

    @Test
    public void testShrinkingComplexListOnlyReportsChangedEntriesOfRetainedElement() {
        State base = new State();
        base.put("files", new ArrayList<>(List.<Object> of(file("a.pdf", "K1"), file("b.pdf", "K2"))));

        StateDiff diff = new StateDiff();
        diff.put("files", new ArrayList<>(List.<Object> of(file("a2.pdf", "K1"))));

        Set<String> paths = new TreeSet<>();
        new DirtyPathsFinder(paths).findDirtyPaths(diff, base);

        assertEquals(Set.of("files/0/name"), paths);
    }
}

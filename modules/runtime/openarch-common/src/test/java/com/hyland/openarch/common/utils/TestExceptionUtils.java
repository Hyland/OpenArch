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

package com.hyland.openarch.common.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

public class TestExceptionUtils {

    @Test
    public void testExceptionCause() {
        Exception e1 = new Exception("root");
        Exception e2 = new Exception("child1", e1);
        Exception e3 = new Exception("child2", e2);

        assertEquals("root", ExceptionUtils.getRootCause(e3).getMessage());
    }

    @Test
    public void testRunCleanupPreservesFailureAndAttemptsEveryAction() {
        RuntimeException failure = new RuntimeException("initialization");
        RuntimeException cleanupFailure = new RuntimeException("first cleanup");
        Error secondCleanupFailure = new AssertionError("second cleanup");
        List<Integer> attempts = new ArrayList<>();

        ExceptionUtils.runCleanup(failure, () -> {
            attempts.add(1);
            throw cleanupFailure;
        }, () -> {
            attempts.add(2);
            throw secondCleanupFailure;
        }, () -> attempts.add(3));

        assertEquals(List.of(1, 2, 3), attempts);
        assertSame(cleanupFailure, failure.getSuppressed()[0]);
        assertSame(secondCleanupFailure, failure.getSuppressed()[1]);
    }

    @Test
    public void testRunCleanupDoesNotSuppressFailureOnItself() {
        RuntimeException failure = new RuntimeException("initialization");

        ExceptionUtils.runCleanup(failure, () -> {
            throw failure;
        });

        assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    public void testRunCleanupSuppressesCheckedFailuresAndContinues() {
        RuntimeException failure = new RuntimeException("initialization");
        Exception cleanupFailure = new Exception("checked cleanup");
        List<Integer> attempts = new ArrayList<>();

        ExceptionUtils.runCleanup(failure, () -> {
            attempts.add(1);
            throw cleanupFailure;
        }, () -> attempts.add(2));

        assertEquals(List.of(1, 2), attempts);
        assertSame(cleanupFailure, failure.getSuppressed()[0]);
    }

    @Test
    public void testAccumulateKeepsFirstFailureAndSuppressesDistinctSubsequentFailures() {
        RuntimeException first = new RuntimeException("first");
        RuntimeException second = new RuntimeException("second");
        RuntimeException same = first;

        assertSame(first, ExceptionUtils.accumulate(null, first));
        assertSame(first, ExceptionUtils.accumulate(first, same));
        assertSame(first, ExceptionUtils.accumulate(first, second));
        assertEquals(1, first.getSuppressed().length);
        assertSame(second, first.getSuppressed()[0]);
    }

    @Test
    public void testRunAllCompletesSuccessfulActionsInOrder() {
        List<Integer> attempts = new ArrayList<>();

        ExceptionUtils.runAll(() -> attempts.add(1), () -> attempts.add(2));

        assertEquals(List.of(1, 2), attempts);
    }

    @Test
    public void testRunAllPreservesFirstUncheckedFailureAndAttemptsEveryAction() {
        for (Throwable failure : List.of(new IllegalStateException("first"), new AssertionError("first"))) {
            Runnable fail = () -> {
                if (failure instanceof Error error) {
                    throw error;
                }
                throw (RuntimeException) failure;
            };
            Error laterFailure = new AssertionError("later");
            List<Integer> attempts = new ArrayList<>();

            assertSame(failure, assertThrows(failure.getClass(), () -> ExceptionUtils.runAll(fail, () -> {
                attempts.add(1);
                throw laterFailure;
            }, fail, () -> attempts.add(2))));

            assertEquals(List.of(1, 2), attempts);
            assertEquals(List.of(laterFailure), List.of(failure.getSuppressed()));
        }
    }

    @Test
    public void testRunAllUsesIterableOrderAndContinuesAfterFailures() {
        List<Integer> attempts = new ArrayList<>();
        RuntimeException failure = new IllegalStateException("first");
        Error laterFailure = new AssertionError("later");

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> ExceptionUtils.runAll(List.of(1, 2, 3).reversed(), item -> {
                    attempts.add(item);
                    if (item == 3) {
                        throw failure;
                    }
                    if (item == 2) {
                        throw laterFailure;
                    }
                })));

        assertEquals(List.of(3, 2, 1), attempts);
        assertEquals(List.of(laterFailure), List.of(failure.getSuppressed()));
    }

    @Test
    public void testRunAllWrapsOnlyTheFirstFailureWithoutChangingItsCause() {
        RuntimeException cause = new IllegalArgumentException("close");
        RuntimeException existing = new IllegalStateException("existing");
        cause.addSuppressed(existing);
        Error laterFailure = new AssertionError("later");
        List<String> wrappedItems = new ArrayList<>();

        var failure = assertThrows(IllegalStateException.class,
                () -> ExceptionUtils.runAll(List.of("first", "second"), item -> {
                    if (item.equals("first")) {
                        throw cause;
                    }
                    throw laterFailure;
                }, (item, error) -> {
                    wrappedItems.add(item);
                    return new IllegalStateException("Cannot close " + item, error);
                }));

        assertEquals("Cannot close first", failure.getMessage());
        assertSame(cause, failure.getCause());
        assertEquals(List.of(laterFailure), List.of(failure.getSuppressed()));
        assertEquals(List.of(existing), List.of(cause.getSuppressed()));
        assertEquals(List.of("first"), wrappedItems);
    }

    @Test
    public void testRunAllDoesNotWrapAnErrorOrLaterRuntimeFailures() {
        Error failure = new AssertionError("first");
        RuntimeException laterFailure = new IllegalStateException("later");

        assertSame(failure, assertThrows(AssertionError.class,
                () -> ExceptionUtils.runAll(List.of(1, 2), item -> {
                    if (item == 1) {
                        throw failure;
                    }
                    throw laterFailure;
                }, (item, error) -> {
                    throw new AssertionError("Only a first RuntimeException should be wrapped");
                })));

        assertEquals(List.of(laterFailure), List.of(failure.getSuppressed()));
    }

    @Test
    public void testSuccessfulOperationsDoNotRunCleanup() {
        List<String> actions = new ArrayList<>();

        ExceptionUtils.runWithCleanup(() -> actions.add("work"), () -> actions.add("cleanup"));
        String result = ExceptionUtils.callWithCleanup(() -> "result", () -> actions.add("cleanup"));

        assertEquals(List.of("work"), actions);
        assertEquals("result", result);
    }

    @Test
    public void testRunWithCleanupPreservesCheckedFailureAndAttemptsEveryAction() {
        IOException failure = new IOException("work");
        IOException cleanupFailure = new IOException("cleanup");
        List<Integer> attempts = new ArrayList<>();

        IOException caught = assertThrows(IOException.class, () -> runFailingOperation(failure, () -> {
            attempts.add(1);
            throw cleanupFailure;
        }, () -> {
            attempts.add(2);
            throw failure;
        }, () -> attempts.add(3)));

        assertSame(failure, caught);
        assertEquals(List.of(1, 2, 3), attempts);
        assertEquals(List.of(cleanupFailure), List.of(caught.getSuppressed()));
    }

    // Compilation verifies that the helper doesn't widen IOException to Exception.
    private void runFailingOperation(IOException failure, AutoCloseable... cleanup) throws IOException {
        ExceptionUtils.runWithCleanup(() -> {
            throw failure;
        }, cleanup);
    }

    @Test
    public void testCallWithCleanupPreservesCheckedFailure() {
        IOException failure = new IOException("work");
        IOException caught = assertThrows(IOException.class, () -> callFailingOperation(failure));

        assertSame(failure, caught);
        assertEquals("cleanup", caught.getSuppressed()[0].getMessage());
    }

    private String callFailingOperation(IOException failure) throws IOException {
        return ExceptionUtils.callWithCleanup(() -> {
            throw failure;
        }, () -> {
            throw new IOException("cleanup");
        });
    }

    @Test
    public void testWithCleanupPreservesUncheckedFailures() {
        for (Throwable failure : List.of(new IllegalStateException("work"), new AssertionError("work"))) {
            List<String> actions = new ArrayList<>();
            IOException cleanupFailure = new IOException("cleanup");
            assertSame(failure, assertThrows(failure.getClass(), () -> ExceptionUtils.runWithCleanup(() -> {
                if (failure instanceof Error error) {
                    throw error;
                }
                throw (RuntimeException) failure;
            }, () -> {
                actions.add("cleanup");
                throw cleanupFailure;
            })));
            assertEquals(List.of("cleanup"), actions);
            assertEquals(List.of(cleanupFailure), List.of(failure.getSuppressed()));
        }
    }

    @Test
    public void testInterruptedOperationRestoresStatusBeforeCleanupAndRethrows() {
        InterruptedException failure = new InterruptedException("work");
        List<Boolean> cleanupInterruptStatus = new ArrayList<>();
        try {
            assertSame(failure, assertThrows(InterruptedException.class, () -> ExceptionUtils.runWithCleanup(() -> {
                throw failure;
            }, () -> cleanupInterruptStatus.add(Thread.currentThread().isInterrupted()))));

            assertEquals(List.of(true), cleanupInterruptStatus);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    public void testInterruptedCleanupRestoresStatusAndContinues() {
        InterruptedException cleanupFailure = new InterruptedException("cleanup");
        RuntimeException failure = new RuntimeException("work");
        List<Boolean> cleanupInterruptStatus = new ArrayList<>();
        try {
            ExceptionUtils.runCleanup(failure, () -> {
                throw cleanupFailure;
            }, () -> cleanupInterruptStatus.add(Thread.currentThread().isInterrupted()));

            assertEquals(List.of(true), cleanupInterruptStatus);
            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(List.of(cleanupFailure), List.of(failure.getSuppressed()));
        } finally {
            Thread.interrupted();
        }
    }
}

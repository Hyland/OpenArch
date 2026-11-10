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

import java.nio.channels.ClosedByInterruptException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Provides utility methods for manipulating and examining exceptions in a generic way.
 *
 * @author DM
 */
public final class ExceptionUtils {

    /** An operation whose checked exception type is preserved by {@link #runWithCleanup}. */
    @FunctionalInterface
    public interface ThrowingRunnable<E extends Exception> {

        void run() throws E;
    }

    /** A value-returning operation whose checked exception type is preserved by {@link #callWithCleanup}. */
    @FunctionalInterface
    public interface ThrowingSupplier<T, E extends Exception> {

        T get() throws E;
    }

    // This is an utility class.
    private ExceptionUtils() {
    }

    /**
     * Gets the root cause of the given <code>Throwable</code>.
     * <p>
     * This method walks through the exception chain up to the root of the exceptions tree using
     * {@link Throwable#getCause()}, and returns the root exception.
     *
     * @param throwable the throwable to get the root cause for, may be null - this is to avoid throwing other
     *            un-interesting exception when handling a business-important exception
     * @return the root cause of the <code>Throwable</code>, <code>null</code> if none found or null throwable input
     */
    public static Throwable getRootCause(Throwable throwable) {
        // This code is taken from Apache commons utils org.apache.commons.lang3.exception.ExceptionUtils
        final List<Throwable> list = getThrowableList(throwable);
        return list.size() < 2 ? null : list.get(list.size() - 1);
    }

    public static List<Throwable> getThrowableList(Throwable throwable) {
        final List<Throwable> list = new ArrayList<>();
        while (throwable != null && !list.contains(throwable)) {
            list.add(throwable);
            throwable = getCause(throwable);
        }
        return list;
    }

    protected static Throwable getCause(Throwable throwable) {
        if (throwable != null) {
            return throwable.getCause();
        }
        return null;
    }

    /**
     * DON'T USE THIS METHOD - INTERNAL API.
     * <p>
     * This helper method is used to detect if an exception is caused by an {@link InterruptedException} or something
     * equivalent (for example {@link ClosedByInterruptException}. This is a temporary method, we should rely on the
     * {@link Thread#isInterrupted()} status in the future.
     *
     * @since 9.3
     */
    public static boolean hasInterruptedCause(Throwable e) {
        Throwable t = e;
        while (t != null) {
            if (isInterrupted(t)) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    /**
     * @since 9.3
     */
    public static boolean isInterrupted(Throwable t) {
        return t instanceof InterruptedException || t instanceof ClosedByInterruptException;
    }

    /**
     * Keeps the first failure and adds later distinct failures as suppressed exceptions.
     *
     * @param failure the first failure collected so far, or {@code null}
     * @param nextFailure the next failure to collect
     * @return the first failure, or {@code nextFailure} if this is the first
     */
    public static <T extends Throwable> T accumulate(T failure, T nextFailure) {
        Objects.requireNonNull(nextFailure);
        if (failure == null) {
            return nextFailure;
        }
        if (failure != nextFailure) {
            failure.addSuppressed(nextFailure);
        }
        return failure;
    }

    /**
     * Runs every action in order, rethrowing the first unchecked failure with later distinct failures suppressed.
     * Actions that throw checked exceptions must wrap them before passing them to this method.
     */
    public static void runAll(Runnable... actions) {
        runAll(List.of(actions), Runnable::run);
    }

    /**
     * Applies an action to every item in iteration order, rethrowing the first unchecked failure with later distinct
     * failures suppressed.
     */
    public static <T> void runAll(Iterable<T> items, Consumer<? super T> action) {
        runAll(items, action, (item, failure) -> failure);
    }

    /**
     * Applies an action to every item, wrapping the first failure if it is a {@link RuntimeException}.
     * Later failures are suppressed on the wrapper, not its cause. Errors are never wrapped.
     *
     * @param failureWrapper creates the exception to throw from the failed item and its original exception
     */
    public static <T> void runAll(Iterable<T> items, Consumer<? super T> action,
            BiFunction<? super T, ? super RuntimeException, ? extends RuntimeException> failureWrapper) {
        Objects.requireNonNull(items);
        Objects.requireNonNull(action);
        Objects.requireNonNull(failureWrapper);
        Throwable failure = null;
        for (T item : items) {
            try {
                action.accept(item);
            } catch (RuntimeException | Error e) {
                if (failure == null && e instanceof RuntimeException runtime) {
                    failure = Objects.requireNonNull(failureWrapper.apply(item, runtime));
                } else {
                    failure = accumulate(failure, e);
                }
            }
        }
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    /**
     * Runs an operation, attempting cleanup only if it throws an exception or error.
     * Cleanup failures are suppressed on the original failure, which is rethrown unchanged.
     * The operation's checked exception type is preserved; cleanup may throw any {@link Exception}.
     * Interruption failures restore the current thread's interrupted status.
     *
     * @param operation the operation to run
     * @param cleanupActions cleanup actions to run in order on failure
     */
    public static <E extends Exception> void runWithCleanup(ThrowingRunnable<E> operation,
            AutoCloseable... cleanupActions) throws E {
        Objects.requireNonNull(operation);
        callWithCleanup(() -> {
            operation.run();
            return null;
        }, cleanupActions);
    }

    /**
     * Runs an operation and returns its result, attempting cleanup only if it throws an exception or error.
     * All cleanup actions are attempted, and their failures are suppressed on the original failure.
     * The original failure is rethrown unchanged, preserving the operation's checked exception type.
     * Interruption failures restore the current thread's interrupted status.
     *
     * @param operation the operation to run
     * @param cleanupActions cleanup actions to run in order on failure
     * @return the operation's result
     */
    public static <T, E extends Exception> T callWithCleanup(ThrowingSupplier<T, E> operation,
            AutoCloseable... cleanupActions) throws E {
        Objects.requireNonNull(operation);
        Objects.requireNonNull(cleanupActions);
        try {
            return operation.get();
        } catch (Exception | Error failure) {
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            runCleanup(failure, cleanupActions);
            throw failure;
        }
    }

    /**
     * Runs cleanup actions that may throw checked exceptions after an operation has failed,
     * attaching cleanup failures to the original failure.
     * All cleanup actions are attempted even if an earlier one fails.
     * An {@link InterruptedException} restores the current thread's interrupted status.
     *
     * @param failure the original failure to preserve
     * @param cleanupActions cleanup actions to run in order
     */
    public static void runCleanup(Throwable failure, AutoCloseable... cleanupActions) {
        Objects.requireNonNull(failure);
        Objects.requireNonNull(cleanupActions);
        for (AutoCloseable cleanupAction : cleanupActions) {
            runCleanupAction(failure, cleanupAction);
        }
    }

    private static void runCleanupAction(Throwable failure, AutoCloseable cleanupAction) {
        Objects.requireNonNull(cleanupAction);
        try {
            cleanupAction.close();
        } catch (Exception | Error cleanupFailure) {
            if (cleanupFailure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            accumulate(failure, cleanupFailure);
        }
    }

}

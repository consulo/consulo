/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.util.lang.function;

import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A {@link Runnable} that allows invocation of code that throws a checked exception.
 *
 * Unlike {@link Callable} it can be run synchronously and specifies exception type.
 *
 * @param <E> the type of checked exception
 *
 * @author mike
 * @author UNV
 */
@FunctionalInterface
public interface ThrowingRunnable<E extends Throwable> extends Runnable {
    /**
     * Runs operation returning no result, possibly throwing a checked exception.
     *
     * @throws E on error
     */
    void runWithException() throws E;

    /**
     * Default {@link Runnable#run()} that wraps any thrown checked exceptions into a {@link RuntimeException}.
     *
     * @see Runnable#run()
     */
    @Override
    default void run() {
        run(RuntimeException::new);
    }

    /**
     * Runs operation returning no result, wrapping any thrown checked exceptions using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the given checked exception into a runtime exception
     */
    @SuppressWarnings("unchecked")
    default void run(Function<E, RuntimeException> exceptionWrapper) {
        try {
            runWithException();
        }
        catch (Error | RuntimeException e) {
            throw e;
        }
        catch (Throwable e) {
            throw exceptionWrapper.apply((E) e);
        }
    }

    /**
     * Return a new {@link Runnable} where the {@link #run()} method catches and consumes any thrown checked exceptions
     * using the given {@code exceptionConsumer}.
     *
     * @param exceptionConsumer {@link Consumer} that consumes the checked exception
     * @return the replacement {@link Runnable} instance
     */
    @SuppressWarnings("unchecked")
    default Runnable catching(Consumer<E> exceptionConsumer) {
        return () -> {
            try {
                runWithException();
            }
            catch (Error | RuntimeException e) {
                throw e;
            }
            catch (Throwable e) {
                exceptionConsumer.accept((E) e);
            }
        };
    }

    /**
     * Return a new {@link ThrowingRunnable} where the {@link #runWithException()} method
     * wraps any thrown checked exceptions using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the given checked exception into a new exception
     * @return the replacement {@link ThrowingRunnable} instance
     */
    @SuppressWarnings("unchecked")
    default <E2 extends Throwable> ThrowingRunnable<E2> throwing(Function<E, E2> exceptionWrapper) {
        return () -> {
            try {
                runWithException();
            }
            catch (Error | RuntimeException e) {
                throw e;
            }
            catch (Throwable e) {
                throw exceptionWrapper.apply((E) e);
            }
        };
    }

    /**
     * Lambda friendly convenience method that can be used to create a {@link ThrowingRunnable} where the {@link #run()} method
     * wraps any checked exception thrown by the supplied lambda expression or method reference.
     *
     * <p>This method can be especially useful when working with method references. It allows you to easily convert a method
     * that throws a checked exception into an instance compatible with a regular {@link Runnable}.</p>
     *
     * <p>For example:
     * <pre class="code">
     * list.forEach(ThrowingRunnable.of(Example::methodThatCanThrowCheckedException));
     * </pre></p>
     *
     * @param <E> the type of checked exception
     * @param runnable the source runnable
     * @return a new {@link ThrowingRunnable} instance
     */
    static <E extends Throwable> ThrowingRunnable<E> of(ThrowingRunnable<E> runnable) {
        return runnable;
    }
}

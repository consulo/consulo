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

import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A {@link Consumer} that allows invocation of code that throws a checked exception.
 *
 * @param <T> the type of the input to the operation
 * @param <E> the type of checked exception
 * @author Stephane Nicoll
 * @author Phillip Webb
 * @author VISTALL
 * @author UNV
 * @since 2022-08-01
 */
@FunctionalInterface
public interface ThrowingConsumer<T extends @Nullable Object, E extends Throwable> extends Consumer<T> {
    /**
     * Performs this operation on the given argument, possibly throwing a
     * checked exception.
     *
     * @param t the input argument
     * @throws E on error
     */
    void acceptWithException(T t) throws E;

    /**
     * Default {@link Consumer#accept(Object)} that wraps any thrown checked exceptions into a {@link RuntimeException}.
     *
     * @see Consumer#accept(Object)
     */
    @Override
    default void accept(T t) {
        accept(t, RuntimeException::new);
    }

    /**
     * Performs this operation on the given argument, wrapping any thrown checked exceptions using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the given checked exception into a runtime exception
     */
    @SuppressWarnings("unchecked")
    default void accept(T t, Function<E, RuntimeException> exceptionWrapper) {
        try {
            acceptWithException(t);
        }
        catch (Error | RuntimeException e) {
            throw e;
        }
        catch (Throwable e) {
            throw exceptionWrapper.apply((E) e);
        }
    }

    /**
     * Return a new {@link Consumer} where the {@link #accept(Object)} method catches and consumes any thrown checked exceptions
     * using the given {@code exceptionConsumer}.
     *
     * @param exceptionConsumer {@link Consumer} that consumes the checked exception
     * @return the replacement {@link Consumer} instance
     */
    @SuppressWarnings("unchecked")
    default Consumer<T> catching(Consumer<E> exceptionConsumer) {
        return t -> {
            try {
                acceptWithException(t);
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
     * Return a new {@link ThrowingConsumer} where the {@link #acceptWithException(Object)} method
     * wraps any thrown checked exceptions using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the given checked exception into a new exception
     * @return the replacement {@link ThrowingConsumer} instance
     */
    @SuppressWarnings("unchecked")
    default <E2 extends Throwable> ThrowingConsumer<T, E2> throwing(Function<E, E2> exceptionWrapper) {
        return t -> {
            try {
                acceptWithException(t);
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
     * Lambda friendly convenience method that can be used to create a {@link ThrowingConsumer} where the {@link #accept(Object)} method
     * wraps any checked exception thrown by the supplied lambda expression or method reference.
     *
     * <p>This method can be especially useful when working with method references. It allows you to easily convert a method
     * that throws a checked exception into an instance compatible with a regular {@link Consumer}.</p>
     *
     * <p>For example:
     * <pre class="code">
     * list.forEach(ThrowingConsumer.of(Example::methodThatCanThrowCheckedException));
     * </pre></p>
     *
     * @param <T> the type of the input to the operation
     * @param <E> the type of checked exception
     * @param consumer the source consumer
     * @return a new {@link ThrowingConsumer} instance
     */
    static <T extends @Nullable Object, E extends Throwable> ThrowingConsumer<T, E> of(ThrowingConsumer<T, E> consumer) {
        return consumer;
    }
}

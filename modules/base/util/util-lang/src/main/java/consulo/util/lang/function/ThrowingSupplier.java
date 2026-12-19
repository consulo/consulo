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

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A {@link Supplier} that allows invocation of code that throws a checked exception.
 *
 * Note: implementation is taken from Spring and updated for our specifics (exception type parameter).
 *
 * @param <T> the type of results supplied by this supplier
 * @param <E> the type of checked exception
 *
 * @author Stephane Nicoll
 * @author Phillip Webb
 * @author VISTALL
 * @author UNV
 * @since 2021-12-29
 */
@FunctionalInterface
public interface ThrowingSupplier<T extends @Nullable Object, E extends Throwable> extends Supplier<T> {
    /**
     * Gets a result, possibly throwing a checked exception.
     *
     * @return a result
     * @throws E on error
     */
    T getWithException() throws E;

    /**
     * Default {@link Supplier#get()} that wraps any thrown checked exceptions into a {@link RuntimeException}.
     *
     * @see Supplier#get()
     */
    @Override
    default T get() {
        return get(RuntimeException::new);
    }

    /**
     * Gets a result, wrapping any thrown checked exceptions using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the given checked exception into a runtime exception
     * @return a result
     */
    @SuppressWarnings("unchecked")
    default T get(Function<E, RuntimeException> exceptionWrapper) {
        try {
            return getWithException();
        }
        catch (Error | RuntimeException e) {
            throw e;
        }
        catch (Throwable e) {
            throw exceptionWrapper.apply((E) e);
        }
    }

    /**
     * Return a new {@link Supplier} where the {@link #get()} method catches and processes any thrown checked exceptions
     * using the given {@code exceptionProcessor}.
     *
     * @param exceptionProcessor {@link Function} that processes the checked exception and returns result
     * @return the replacement {@link Supplier} instance
     */
    @SuppressWarnings("unchecked")
    default Supplier<T> catching(Function<E, T> exceptionProcessor) {
        return () -> {
            try {
                return getWithException();
            }
            catch (Error | RuntimeException e) {
                throw e;
            }
            catch (Throwable e) {
                return exceptionProcessor.apply((E) e);
            }
        };
    }

    /**
     * Return a new {@link ThrowingSupplier} where the {@link #getWithException()} method
     * wraps any thrown checked exceptions using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the given checked exception into a new exception
     * @return the replacement {@link ThrowingSupplier} instance
     */
    @SuppressWarnings("unchecked")
    default <E2 extends Throwable> ThrowingSupplier<T, E2> throwing(Function<E, E2> exceptionWrapper) {
        return () -> {
            try {
                return getWithException();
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
     * Lambda friendly convenience method that can be used to create a {@link ThrowingSupplier} where the {@link #get()} method
     * wraps any checked exception thrown by the supplied lambda expression or method reference.
     *
     * <p>This method can be especially useful when working with method references. It allows you to easily convert a method
     * that throws a checked exception into an instance compatible with a regular {@link Supplier}.</p>
     *
     * <p>For example:
     * <pre class="code">
     * optional.orElseGet(ThrowingSupplier.of(Example::methodThatCanThrowCheckedException));
     * </pre></p>
     *
     * @param <T> the type of results supplied by this supplier
     * @param <E> the type of checked exception
     * @param supplier the source supplier
     * @return a new {@link ThrowingSupplier} instance
     */
    static <T extends @Nullable Object, E extends Throwable> ThrowingSupplier<T, E> of(ThrowingSupplier<T, E> supplier) {
        return supplier;
    }
}

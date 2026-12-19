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

/**
 * A {@link Function} that allows invocation of code that throws a checked exception.
 *
 * Note: implementation is taken from Spring and updated for our specifics (exception type parameter).
 *
 * @param <T> the type of the input to the function
 * @param <R> the type of the result of the function
 * @param <E> the type of checked exception
 *
 * @author Stephane Nicoll
 * @author Phillip Webb
 * @author VISTALL
 * @author UNV
 * @since 2022-08-01
 */
@FunctionalInterface
public interface ThrowingFunction<T extends @Nullable Object, R extends @Nullable Object, E extends Throwable> extends Function<T, R> {
    /**
     * Applies this function to the given argument, possibly throwing a checked exception.
     *
     * @param t the function argument
     * @return the function result
     * @throws E on error
     */
    R applyWithException(T t) throws E;

    /**
     * Default {@link Function#apply(Object)} that wraps any thrown checked exceptions into a {@link RuntimeException}.
     *
     * @see Function#apply(Object)
     */
    @Override
    default R apply(T t) {
        return apply(t, RuntimeException::new);
    }

    /**
     * Applies this function to the given argument, wrapping any thrown checked exceptions using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the given checked exception into a runtime exception
     * @return a result
     */
    @SuppressWarnings("unchecked")
    default R apply(T t, Function<E, RuntimeException> exceptionWrapper) {
        try {
            return applyWithException(t);
        }
        catch (Error | RuntimeException e) {
            throw e;
        }
        catch (Throwable e) {
            throw exceptionWrapper.apply((E) e);
        }
    }

    /**
     * Return a new {@link Function} where the {@link #apply(Object)} method catches and processes any thrown checked exceptions
     * using the given {@code exceptionProcessor}.
     *
     * @param exceptionProcessor {@link Function} that processes the checked exception and returns result
     * @return the replacement {@link Function} instance
     */
    @SuppressWarnings("unchecked")
    default Function<T, R> catching(Function<E, R> exceptionProcessor) {
        return t -> {
            try {
                return applyWithException(t);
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
     * Return a new {@link ThrowingFunction} where the {@link #applyWithException(Object)} method wraps any thrown checked exceptions
     * using the given {@code exceptionWrapper}.
     *
     * @param exceptionWrapper {@link Function} that wraps the checked exception into a new exception
     * @return the replacement {@link ThrowingFunction} instance
     */
    @SuppressWarnings("unchecked")
    default <E2 extends Throwable> ThrowingFunction<T, R, E2> throwing(Function<E, E2> exceptionWrapper) {
        return t -> {
            try {
                return applyWithException(t);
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
     * Lambda friendly convenience method that can be used to create a {@link ThrowingFunction} where the {@link #apply(Object)} method
     * wraps any checked exception thrown by the supplied lambda expression or method reference.
     *
     * <p>This method can be especially useful when working with method references. It allows you to easily convert a method
     * that throws a checked exception into an instance compatible with a regular {@link Function}.</p>
     *
     * <p>For example:
     * <pre class="code">
     * stream.map(ThrowingFunction.of(Example::methodThatCanThrowCheckedException));
     * </pre></p>
     *
     * @param <T> the type of the input to the function
     * @param <R> the type of the result of the function
     * @param <E> the type of checked exception
     * @param function the source function
     * @return a new {@link ThrowingFunction} instance
     */
    static <T extends @Nullable Object, R extends @Nullable Object, E extends Throwable>
    ThrowingFunction<T, R, E> of(ThrowingFunction<T, R, E> function) {
        return function;
    }
}

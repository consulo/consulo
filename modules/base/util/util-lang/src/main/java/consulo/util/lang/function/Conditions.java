/*
 * Copyright 2000-2015 JetBrains s.r.o.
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

import consulo.annotation.DeprecationInfo;

import java.util.Collection;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * @author max
 */
@SuppressWarnings("unchecked")
@Deprecated
@DeprecationInfo("Use Predicates")
public class Conditions {
    private Conditions() {
    }

    public final static Predicate<Object> TRUE = Predicates.TRUE;
    public final static Predicate<Object> FALSE = Predicates.FALSE;

    public static <T> Predicate<T> alwaysTrue() {
        return Predicates.alwaysTrue();
    }

    public static <T> Predicate<T> alwaysFalse() {
        return Predicates.alwaysFalse();
    }

    public static <T> Predicate<T> notNull() {
        return Predicates.notNull();
    }

    public static <T> Predicate<T> constant(boolean value) {
        return Predicates.constant(value);
    }

    public static <T> Predicate<T> instanceOf(Class<?> clazz) {
        return Predicates.instanceOf(clazz);
    }

    public static <T> Predicate<T> notInstanceOf(Class<?> clazz) {
        return Predicates.notInstanceOf(clazz);
    }

    public static Predicate<Class> assignableTo(Class clazz) {
        return Predicates.assignableTo(clazz);
    }

    public static <T> Predicate<T> instanceOf(Class<?>... clazz) {
        return Predicates.instanceOf(clazz);
    }

    public static <T> Predicate<T> is(T option) {
        return Predicates.is(option);
    }

    public static <T> Predicate<T> equalTo(Object option) {
        return Predicates.equalTo(option);
    }

    public static <T> Predicate<T> notEqualTo(Object option) {
        return Predicates.notEqualTo(option);
    }

    public static <T> Predicate<T> oneOf(T... options) {
        return Predicates.oneOf(options);
    }

    public static <T> Predicate<T> oneOf(Collection<? extends T> options) {
        return Predicates.oneOf(options);
    }

    public static <T> Predicate<T> not(Predicate<T> c) {
        return Predicates.not(c);
    }

    public static <T> Predicate<T> and(Predicate<T> p1, Predicate<T> p2) {
        return Predicates.and(p1, p2);
    }

    public static <T> Predicate<T> and2(Predicate<? super T> p1, Predicate<? super T> p2) {
        return Predicates.and2(p1, p2);
    }

    public static <T> Predicate<T> or(Predicate<T> p1, Predicate<T> p2) {
        return Predicates.or(p1, p2);
    }

    public static <T> Predicate<T> or2(Predicate<? super T> p1, Predicate<? super T> p2) {
        return Predicates.or2(p1, p2);
    }

    public static <A, B> Predicate<A> compose(Function<? super A, B> fun, Predicate<? super B> predicate) {
        return Predicates.compose(fun, predicate);
    }

    public static <T> Predicate<T> cached(Predicate<T> p) {
        return Predicates.cached(p);
    }
}
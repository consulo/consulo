/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package consulo.util.lang;

import consulo.util.lang.function.ThrowingRunnable;
import consulo.util.lang.function.ThrowingSupplier;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

public class ClassLoaderUtil {
  private ClassLoaderUtil() {
  }

  public static void runWithClassLoader(ClassLoader classLoader, Runnable runnable) {
    ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();
    try {
      Thread.currentThread().setContextClassLoader(classLoader);
      runnable.run();
    }
    finally {
      Thread.currentThread().setContextClassLoader(oldClassLoader);
    }
  }

  public static <T> T runWithClassLoader(ClassLoader classLoader, Supplier<T> computable) {
    ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();
    try {
      Thread.currentThread().setContextClassLoader(classLoader);
      return computable.get();
    }
    finally {
      Thread.currentThread().setContextClassLoader(oldClassLoader);
    }
  }

  public static <E extends Throwable> void runWithClassLoader(ClassLoader classLoader, ThrowingRunnable<E> runnable) throws E {
    ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();
    try {
      Thread.currentThread().setContextClassLoader(classLoader);
      runnable.runWithException();
    }
    finally {
      Thread.currentThread().setContextClassLoader(oldClassLoader);
    }
  }

  public static <T, E extends Throwable> @Nullable T runWithClassLoader(ClassLoader classLoader, ThrowingSupplier<T, E> computable) throws E {
    ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();
    try {
      Thread.currentThread().setContextClassLoader(classLoader);
      return computable.getWithException();
    }
    finally {
      Thread.currentThread().setContextClassLoader(oldClassLoader);
    }
  }
}

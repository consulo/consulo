/*
 * Copyright 2013-2023 consulo.io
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
package consulo.component.internal;

import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2023-01-26
 */
public class ExtensionInstanceRef {
  public static ThreadLocal<ExtensionInstanceRef> CURRENT_CREATION = new ThreadLocal<>();

  /**
   * the class of the extension being created - a static field of another class initialized during the creation must not bind to it
   */
  public final Class<?> implClass;

  public @Nullable Consumer<Object> setter = null;

  public ExtensionInstanceRef(Class<?> implClass) {
    this.implClass = implClass;
  }
}

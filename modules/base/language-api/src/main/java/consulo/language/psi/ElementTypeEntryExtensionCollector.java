/*
 * Copyright 2013-2016 consulo.io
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
package consulo.language.psi;

import consulo.application.Application;
import consulo.language.ast.IElementType;
import consulo.logging.Logger;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * TODO rewrite using ExtensionCacheKey
 *
 * @author VISTALL
 * @since 2013-04-02
 */
public class ElementTypeEntryExtensionCollector<E extends Predicate<IElementType>> {
  
  private static final Logger LOG = Logger.getInstance(ElementTypeEntryExtensionCollector.class);

  private static final Set<ElementTypeEntryExtensionCollector<?>> ourCollectors = ConcurrentHashMap.newKeySet();

  /**
   * The classes of the element types not registered which a collector was asked about: each is warned about once.
   */
  private static final Set<Class<?>> ourWarnedClasses = ConcurrentHashMap.newKeySet();

  public static <E extends Predicate<IElementType>> ElementTypeEntryExtensionCollector<E> create(Class<E> clazz) {
    ElementTypeEntryExtensionCollector<E> collector = new ElementTypeEntryExtensionCollector<>(clazz);
    ourCollectors.add(collector);
    return collector;
  }

  /**
   * Drops the cached values, for example when a plugin is unloaded and its element types or extensions are gone.
   */
  public static void clearAll() {
    for (ElementTypeEntryExtensionCollector<?> collector : ourCollectors) {
      collector.myMap.clear();
    }
  }

  private final Class<E> myExtensionClass;

  private ElementTypeEntryExtensionCollector(Class<E> clazz) {
    myExtensionClass = clazz;
  }

  private final Map<IElementType, E> myMap = new ConcurrentHashMap<>();

  
  public E getValue(IElementType elementType) {
    if (elementType.getIndex() == -1) {
      // an element type not registered - created per use, like a ForeignLeafType of every token of an expansion - would
      // stay in the cache for good, one entry per instance: it is looked up anew instead
      if (ourWarnedClasses.add(elementType.getClass())) {
        LOG.warn("Element type " + elementType.getClass().getName() + " is not registered: its " + myExtensionClass.getSimpleName() +
          " is not cached and is looked up on every use. Register the type, or let it build its node itself");
      }
      return find(elementType);
    }
    return myMap.computeIfAbsent(elementType, this::find);
  }

  private E find(IElementType elementType) {
    E factory = Application.get().getExtensionPoint(myExtensionClass).findFirstSafe(e -> e.test(elementType));
    if (factory == null) {
      throw new IllegalArgumentException("ElementType " + elementType + " is not handled in " + myExtensionClass);
    }
    return factory;
  }
}

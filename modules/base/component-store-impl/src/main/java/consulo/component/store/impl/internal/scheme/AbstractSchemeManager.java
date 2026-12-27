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
package consulo.component.store.impl.internal.scheme;

import consulo.component.persist.scheme.ExternalizableScheme;
import consulo.component.persist.scheme.SchemeManager;
import consulo.component.util.text.UniqueNameGenerator;
import consulo.logging.Logger;
import consulo.util.collection.Lists;

import org.jspecify.annotations.Nullable;
import java.util.*;

public abstract class AbstractSchemeManager<T, E extends ExternalizableScheme> extends SchemeManager<T, E> {
  private static final Logger LOG = Logger.getInstance(AbstractSchemeManager.class);

  // read by a save, by highlighting, while the user changes them
  protected final List<T> mySchemes = Lists.newLockFreeCopyOnWriteList();
  private volatile T myCurrentScheme;
  private String myCurrentSchemeName;

  @Override
  public void addNewScheme(T scheme, boolean replaceExisting) {
    int toReplace = -1;
    for (int i = 0; i < mySchemes.size(); i++) {
      T existingScheme = mySchemes.get(i);
      if (getName(existingScheme).equals(getName(scheme))) {
        toReplace = i;
        break;
      }
    }
    if (toReplace == -1) {
      mySchemes.add(scheme);
    }
    else if (replaceExisting || !(scheme instanceof ExternalizableScheme)) {
      T replaced = mySchemes.set(toReplace, scheme);
      if (replaced != scheme) {
        schemeReplaced(replaced, scheme);
      }
    }
    else {
      //noinspection unchecked
      renameScheme((ExternalizableScheme)scheme, UniqueNameGenerator.generateUniqueName(getName(scheme), collectExistingNames(mySchemes)));
      mySchemes.add(scheme);
    }
    schemeAdded(scheme);
    checkCurrentScheme(scheme);
  }

  protected void checkCurrentScheme(T scheme) {
    if (myCurrentScheme == null && Objects.equals(getName(scheme), myCurrentSchemeName)) {
      //noinspection unchecked
      myCurrentScheme = (T)scheme;
    }
  }

  
  protected abstract String getName(T value);

  
  private Collection<String> collectExistingNames(Collection<T> schemes) {
    Set<String> result = new HashSet<String>(schemes.size());
    for (T scheme : schemes) {
      result.add(getName(scheme));
    }
    return result;
  }

  @Override
  public void setSchemes(Collection<? extends T> schemes) {
    // not cleared: a save which runs now must not find a moment without the schemes, it would delete their files
    Map<String, T> schemesByName = new LinkedHashMap<>();
    for (T scheme : schemes) {
      schemesByName.put(getName(scheme), scheme);
    }
    for (T scheme : schemesByName.values()) {
      addNewScheme(scheme, true);
    }
    for (T scheme : List.copyOf(mySchemes)) {
      if (!schemesByName.containsKey(getName(scheme))) {
        removeScheme(scheme);
      }
    }

    if (mySchemes.size() == schemesByName.size()) {
      int index = 0;
      for (T scheme : schemesByName.values()) {
        mySchemes.set(index++, scheme);
      }
    }
  }

  @Override
  
  public List<T> getAllSchemes() {
    return Collections.unmodifiableList(mySchemes);
  }

  @Override
  public @Nullable T findSchemeByName(String schemeName) {
    for (T scheme : mySchemes) {
      if (getName(scheme).equals(schemeName)) {
        return scheme;
      }
    }
    return null;
  }

  @Override
  public void setCurrentSchemeName(@Nullable String schemeName) {
    myCurrentSchemeName = schemeName;
    myCurrentScheme = schemeName == null ? null : findSchemeByName(schemeName);
  }

  @Override
  public @Nullable T getCurrentScheme() {
    T currentScheme = myCurrentScheme;
    return currentScheme == null ? null : findSchemeByName(getName(currentScheme));
  }

  @Override
  public void removeScheme(T scheme) {
    for (int i = 0, n = mySchemes.size(); i < n; i++) {
      T s = mySchemes.get(i);
      if (getName(scheme).equals(getName(s))) {
        // in this order: a save which runs now looks if the scheme is still there
        mySchemes.remove(i);
        schemeDeleted(s);
        break;
      }
    }
  }

  protected void schemeDeleted(T scheme) {
    if (myCurrentScheme == scheme) {
      myCurrentScheme = null;
    }
  }

  /**
   * Another scheme with the same name took the place of the replaced one.
   */
  protected void schemeReplaced(T replaced, T scheme) {
  }

  @Override
  
  public Collection<String> getAllSchemeNames() {
    List<String> names = new ArrayList<String>(mySchemes.size());
    for (T scheme : mySchemes) {
      names.add(getName(scheme));
    }
    return names;
  }

  protected abstract void schemeAdded(T scheme);

  protected static void renameScheme(ExternalizableScheme scheme, String newName) {
    if (!newName.equals(scheme.getName())) {
      scheme.setName(newName);
      LOG.assertTrue(newName.equals(scheme.getName()));
    }
  }
}

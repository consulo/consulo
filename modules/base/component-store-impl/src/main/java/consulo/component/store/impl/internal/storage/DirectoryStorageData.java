/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.component.store.impl.internal.storage;

import consulo.component.persist.StateSplitterEx;
import consulo.logging.Logger;
import consulo.util.jdom.JDOMUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.io.FileUtil;
import org.jdom.Element;

import org.jspecify.annotations.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import static consulo.component.store.impl.internal.storage.StateMap.getNewByteIfDiffers;

public class DirectoryStorageData extends StorageDataBase {
  private static final Logger LOG = Logger.getInstance(DirectoryStorageData.class);

  public static final String DEFAULT_EXT = ".xml";

  private final Map<String, StateMap> myStates;

  private final Map<String, byte[]> myUnresolvedJson;

  private final Set<String> myUnreadableFiles;

  private @Nullable String myJsonComponentName;

  public DirectoryStorageData() {
    this(new HashMap<>(), new LinkedHashMap<>(), new HashSet<>(), null);
  }

  private DirectoryStorageData(Map<String, StateMap> states,
                               Map<String, byte[]> unresolvedJson,
                               Set<String> unreadableFiles,
                               @Nullable String jsonComponentName) {
    myStates = states;
    myUnresolvedJson = unresolvedJson;
    myUnreadableFiles = unreadableFiles;
    myJsonComponentName = jsonComponentName;
  }

  /**
   * Content of a {@code .json} file, kept until the component reading this storage converts it to its sub state.
   */
  public void addUnresolvedJson(String fileName, byte[] content) {
    myUnresolvedJson.put(fileName, content);
  }

  public Map<String, byte[]> getUnresolvedJson() {
    return myUnresolvedJson;
  }

  /**
   * A file which is broken, by the marks of a merge conflict for example.
   */
  public void addUnreadableFile(String fileName) {
    myUnreadableFiles.add(fileName);
  }

  /**
   * @return whether there is something in the file which would be lost if it were written
   */
  public boolean isUnreadable(String fileName) {
    return containsFile(myUnreadableFiles, fileName) || containsFile(myUnresolvedJson.keySet(), fileName);
  }

  private static boolean containsFile(Set<String> fileNames, String fileName) {
    return ContainerUtil.exists(fileNames, name -> FileUtil.PATH_HASHING_STRATEGY.equals(name, fileName));
  }

  public @Nullable String getJsonComponentName() {
    return myJsonComponentName;
  }

  public void setJsonComponentName(@Nullable String jsonComponentName) {
    myJsonComponentName = jsonComponentName;
  }

  private boolean hasUnresolvedJson(String componentName) {
    return !myUnresolvedJson.isEmpty() && (myJsonComponentName == null || myJsonComponentName.equals(componentName));
  }

  @Override
  
  public Set<String> getComponentNames() {
    return myStates.keySet();
  }

  public boolean isEmpty() {
    return myStates.isEmpty() && myUnresolvedJson.isEmpty() && myUnreadableFiles.isEmpty();
  }

  public static @Nullable DirectoryStorageData setStateAndCloneIfNeed(String componentName,
                                                            @Nullable String fileName,
                                                            @Nullable Element newState,
                                                            DirectoryStorageData storageData) {
    StateMap fileToState = storageData.myStates.get(componentName);
    Object oldState = fileToState == null || fileName == null ? null : fileToState.get(fileName);
    if (fileName == null || newState == null || JDOMUtil.isEmpty(newState)) {
      if (fileName == null) {
        if (fileToState == null) {
          return null;
        }
      }
      else if (oldState == null) {
        return null;
      }

      DirectoryStorageData newStorageData = storageData.clone();
      if (fileName == null) {
        newStorageData.myStates.remove(componentName);
      }
      else {
        StateMap clonedFileToState = newStorageData.myStates.get(componentName);
        if (clonedFileToState.size() == 1) {
          newStorageData.myStates.remove(componentName);
        }
        else {
          clonedFileToState.remove(fileName);
          if (clonedFileToState.isEmpty()) {
            newStorageData.myStates.remove(componentName);
          }
        }
      }
      return newStorageData;
    }

    byte[] newBytes = null;
    if (oldState instanceof Element) {
      if (JDOMUtil.areElementsEqual((Element)oldState, newState)) {
        return null;
      }
    }
    else if (oldState != null) {
      newBytes = getNewByteIfDiffers(componentName, newState, (byte[])oldState);
      if (newBytes == null) {
        return null;
      }
    }

    DirectoryStorageData newStorageData = storageData.clone();
    newStorageData.put(componentName, fileName, newBytes == null ? newState : newBytes);
    return newStorageData;
  }

  public @Nullable Object setState(String componentName, @Nullable String fileName, @Nullable Element newState) {
    StateMap fileToState = myStates.get(componentName);
    if (fileName == null || newState == null || JDOMUtil.isEmpty(newState)) {
      if (fileToState == null) {
        return null;
      }
      else if (fileName == null) {
        return myStates.remove(componentName);
      }
      else {
        Object oldState = fileToState.remove(fileName);
        if (fileToState.isEmpty()) {
          myStates.remove(componentName);
        }
        return oldState;
      }
    }

    if (fileToState == null) {
      fileToState = new StateMap();
      myStates.put(componentName, fileToState);
      fileToState.put(fileName, newState);
    }
    else {
      Object oldState = fileToState.get(fileName);

      byte[] newBytes = null;
      if (oldState instanceof Element) {
        if (JDOMUtil.areElementsEqual((Element)oldState, newState)) {
          return null;
        }
      }
      else if (oldState != null) {
        newBytes = getNewByteIfDiffers(fileName, newState, (byte[])oldState);
        if (newBytes == null) {
          return null;
        }
      }

      fileToState.put(fileName, newBytes == null ? newState : newBytes);
    }
    return newState;
  }

  private void put(String componentName, String fileName, Object state) {
    StateMap fileToState = myStates.get(componentName);
    if (fileToState == null) {
      fileToState = new StateMap();
      myStates.put(componentName, fileToState);
    }
    fileToState.put(fileName, state);
  }

  public void processComponent(String componentName, BiConsumer<String, Object> consumer) {
    StateMap map = myStates.get(componentName);
    if (map != null) {
      map.forEachEntry(consumer);
    }
  }

  @Override
  protected DirectoryStorageData clone() {
    return new DirectoryStorageData(new HashMap<>(myStates), new LinkedHashMap<>(myUnresolvedJson), new HashSet<>(myUnreadableFiles), myJsonComponentName);
  }

  public void clear() {
    myStates.clear();
    myUnresolvedJson.clear();
    myUnreadableFiles.clear();
  }

  @Override
  public boolean hasState(String componentName) {
    StateMap fileToState = myStates.get(componentName);
    return fileToState != null && fileToState.hasStates() || hasUnresolvedJson(componentName);
  }

  public @Nullable Element getCompositeStateAndArchive(String componentName, StateSplitterEx splitter) {
    StateMap fileToState = myStates.get(componentName);
    Element state = new Element(StorageData.COMPONENT);
    if (fileToState == null || fileToState.isEmpty()) {
      return state;
    }

    for (String fileName : fileToState.keys()) {
      Element subState = fileToState.getStateAndArchive(fileName);
      if (subState == null) {
        return null;
      }
      splitter.mergeStateInto(state, subState);
    }
    return state;
  }

  
  public Element stateToElement(String key, @Nullable Object state) {
    return StateMap.stateToElement(key, state, Collections.<String, Element>emptyMap());
  }

  
  public Set<String> getFileNames(String componentName) {
    StateMap fileToState = myStates.get(componentName);
    return fileToState == null || fileToState.isEmpty() ? Collections.<String>emptySet() : fileToState.keys();
  }
}

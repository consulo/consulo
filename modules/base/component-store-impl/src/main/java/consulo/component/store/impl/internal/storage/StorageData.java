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

import consulo.component.macro.PathMacroSubstitutor;
import consulo.component.store.impl.internal.json.StateJsonBinder;
import consulo.component.store.internal.PathMacrosService;
import consulo.component.store.internal.TrackingPathMacroSubstitutor;
import consulo.logging.Logger;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.SmartHashSet;
import consulo.util.interner.Interner;
import consulo.util.jdom.JDOMUtil;
import consulo.util.jdom.interner.JDOMInterner;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;
import org.jdom.Attribute;
import org.jdom.Element;

import java.util.*;

public class StorageData extends StorageDataBase {
  private static final Logger LOG = Logger.getInstance(StorageData.class);

  public static final String COMPONENT = "component";
  public static final String NAME = "name";

  private final StateMap myStates;
  private final Map<String, byte[]> myJsonStates;

  protected final String myRootElementName;
  private PathMacrosService myPathMacrosService;

  public StorageData(String rootElementName, PathMacrosService pathMacrosService) {
    myStates = new StateMap();
    myJsonStates = new HashMap<>();
    myRootElementName = rootElementName;
    myPathMacrosService = pathMacrosService;
  }

  StorageData(StorageData storageData) {
    myRootElementName = storageData.myRootElementName;
    myPathMacrosService = storageData.myPathMacrosService;
    myStates = new StateMap(storageData.myStates);
    myJsonStates = new HashMap<>(storageData.myJsonStates);
  }

  @Override
  
  public Set<String> getComponentNames() {
    if (myJsonStates.isEmpty()) {
      return myStates.keys();
    }

    Set<String> names = new LinkedHashSet<>(myStates.keys());
    names.addAll(myJsonStates.keySet());
    return names;
  }

  public @Nullable byte[] getJsonState(String componentName) {
    return myJsonStates.get(componentName);
  }

  public void putJsonState(String componentName, byte[] content) {
    myJsonStates.put(componentName, content);
  }

  public void removeJsonState(String componentName) {
    myJsonStates.remove(componentName);
  }

  public Map<String, byte[]> getJsonStates() {
    return myJsonStates;
  }

  /**
   * @return a copy of the xml state, archived or not
   */
  @Nullable Element getStateCopy(String componentName) {
    return myStates.get(componentName) == null ? null : myStates.getElement(componentName, Map.of());
  }

  /**
   * Replaces the state of the component, whichever format it had, by the json one. {@code null} removes it.
   */
  void replaceByJsonState(String componentName, byte @Nullable [] content) {
    myStates.remove(componentName);
    if (content == null) {
      myJsonStates.remove(componentName);
    }
    else {
      myJsonStates.put(componentName, content);
    }
  }

  public void load(Element rootElement, @Nullable PathMacroSubstitutor pathMacroSubstitutor, boolean intern) {
    if (pathMacroSubstitutor != null) {
      pathMacroSubstitutor.expandPaths(rootElement);
    }

    Interner<String> interner = intern ? Interner.createStringInterner() : null;
    for (Iterator<Element> iterator = rootElement.getChildren(COMPONENT).iterator(); iterator.hasNext(); ) {
      Element element = iterator.next();
      String name = getComponentNameIfValid(element);
      if (name == null || !(element.getAttributes().size() > 1 || !element.getChildren().isEmpty())) {
        continue;
      }

      iterator.remove();
      if (interner != null) {
        JDOMInterner.internStringsInElement(element, interner);
      }

      myStates.put(name, element);

      if (pathMacroSubstitutor instanceof TrackingPathMacroSubstitutor) {
        ((TrackingPathMacroSubstitutor)pathMacroSubstitutor).addUnknownMacros(name, myPathMacrosService.getMacroNames(element));
      }

      // remove only after "getMacroNames" - some PathMacroFilter requires element name attribute
      element.removeAttribute(NAME);
    }
  }

  public static @Nullable String getComponentNameIfValid(Element element) {
    String name = element.getAttributeValue(NAME);
    if (StringUtil.isEmpty(name)) {
      LOG.warn("No name attribute for component in " + JDOMUtil.writeElement(element));
      return null;
    }
    return name;
  }

  public @Nullable Element save(Map<String, Element> newLiveStates) {
    if (myStates.isEmpty()) {
      return null;
    }

    Element rootElement = new Element(myRootElementName);
    String[] componentNames = ArrayUtil.toStringArray(myStates.keys());
    Arrays.sort(componentNames);
    for (String componentName : componentNames) {
      assert componentName != null;
      Element element = myStates.getElement(componentName, newLiveStates);
      // name attribute should be first
      List<Attribute> elementAttributes = element.getAttributes();
      if (elementAttributes.isEmpty()) {
        element.setAttribute(NAME, componentName);
      }
      else {
        Attribute nameAttribute = element.getAttribute(NAME);
        if (nameAttribute == null) {
          nameAttribute = new Attribute(NAME, componentName);
          elementAttributes.add(0, nameAttribute);
        }
        else {
          nameAttribute.setValue(componentName);
          if (elementAttributes.get(0) != nameAttribute) {
            elementAttributes.remove(nameAttribute);
            elementAttributes.add(0, nameAttribute);
          }
        }
      }

      rootElement.addContent(element);
    }
    return rootElement;
  }

  public @Nullable Element getState(String name) {
    return myStates.getState(name);
  }

  public @Nullable Element getStateAndArchive(String name) {
    return myStates.getStateAndArchive(name);
  }

  public static @Nullable StorageData setStateAndCloneIfNeed(String componentName, @Nullable Element newState, StorageData storageData, Map<String, Element> newLiveStates) {
    Object oldState = storageData.myStates.get(componentName);
    if (newState == null || JDOMUtil.isEmpty(newState)) {
      if (oldState == null) {
        return null;
      }

      StorageData newStorageData = storageData.clone();
      newStorageData.myStates.remove(componentName);
      return newStorageData;
    }

    prepareElement(newState);

    newLiveStates.put(componentName, newState);

    byte[] newBytes = null;
    if (oldState instanceof Element) {
      if (JDOMUtil.areElementsEqual((Element)oldState, newState)) {
        return null;
      }
    }
    else if (oldState != null) {
      newBytes = StateMap.getNewByteIfDiffers(componentName, newState, (byte[])oldState);
      if (newBytes == null) {
        return null;
      }
    }

    StorageData newStorageData = storageData.clone();
    newStorageData.myStates.put(componentName, newBytes == null ? newState : newBytes);
    return newStorageData;
  }

  public final @Nullable Object setState(String componentName, @Nullable Element newState, Map<String, Element> newLiveStates) {
    if (newState == null || JDOMUtil.isEmpty(newState)) {
      return myStates.remove(componentName);
    }

    prepareElement(newState);

    newLiveStates.put(componentName, newState);

    Object oldState = myStates.get(componentName);

    byte[] newBytes = null;
    if (oldState instanceof Element) {
      if (JDOMUtil.areElementsEqual((Element)oldState, newState)) {
        return null;
      }
    }
    else if (oldState != null) {
      newBytes = StateMap.getNewByteIfDiffers(componentName, newState, (byte[])oldState);
      if (newBytes == null) {
        return null;
      }
    }

    myStates.put(componentName, newBytes == null ? newState : newBytes);
    return newState;
  }

  private static void prepareElement(Element state) {
    if (state.getParent() != null) {
      LOG.warn("State element must not have parent " + JDOMUtil.writeElement(state));
      state.detach();
    }
    state.setName(COMPONENT);
  }

  @Override
  public StorageData clone() {
    return new StorageData(this);
  }

  // newStorageData - myStates contains only live (unarchived) states
  public Set<String> getChangedComponentNames(StorageData newStorageData, @Nullable PathMacroSubstitutor substitutor) {
    Set<String> names = new SmartHashSet<String>(getComponentNames());
    names.addAll(newStorageData.getComponentNames());

    Set<String> diffs = new SmartHashSet<String>();
    for (String componentName : names) {
      byte[] oldJson = getJsonState(componentName);
      byte[] newJson = newStorageData.getJsonState(componentName);
      if (oldJson != null && newJson != null) {
        if (!StateJsonBinder.isSameState(oldJson, newJson)) {
          diffs.add(componentName);
        }
      }
      else if (myStates.get(componentName) != null && newStorageData.myStates.get(componentName) != null) {
        myStates.compare(componentName, newStorageData.myStates, diffs);
      }
      else {
        diffs.add(componentName);
      }
    }
    return diffs;
  }

  @Override
  public boolean hasState(String componentName) {
    return myStates.hasState(componentName) || myJsonStates.containsKey(componentName);
  }
}

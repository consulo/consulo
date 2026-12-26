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

import consulo.component.internal.JsonStateComponent;
import consulo.component.persist.RoamingType;
import consulo.component.persist.Storage;
import consulo.component.store.impl.internal.DefaultStateSerializer;
import consulo.component.store.impl.internal.json.StateJsonBinder;
import consulo.component.store.internal.PathMacrosService;
import consulo.component.store.internal.StateStorageException;
import consulo.component.store.internal.StreamProvider;
import consulo.component.store.internal.TrackingPathMacroSubstitutor;
import consulo.util.collection.ContainerUtil;
import consulo.util.io.UnsyncByteArrayInputStream;
import consulo.util.jdom.JDOMUtil;
import consulo.util.xml.serializer.WriteExternalException;
import consulo.virtualFileSystem.event.VFileEvent;
import org.jspecify.annotations.Nullable;
import org.jdom.Element;
import org.jdom.JDOMException;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

public abstract class XmlElementStorage extends StateStorageBase<StorageData> {
  
  protected final String myRootElementName;
  protected StorageData myLoadedData;
  protected final StreamProvider myStreamProvider;
  protected final String myFileSpec;
  protected boolean myBlockSavingTheContent = false;

  // components which are never written as xml
  private final Set<String> myJsonOnlyComponents = ConcurrentHashMap.newKeySet();

  protected final RoamingType myRoamingType;
  protected final PathMacrosService myPathMacrosService;

  protected XmlElementStorage(String fileSpec,
                              @Nullable RoamingType roamingType,
                              @Nullable TrackingPathMacroSubstitutor pathMacroSubstitutor,
                              String rootElementName,
                              @Nullable StreamProvider streamProvider,
                              PathMacrosService pathMacrosService) {
    super(pathMacroSubstitutor, pathMacrosService);
    myPathMacrosService = pathMacrosService;
    myFileSpec = fileSpec;
    myRoamingType = roamingType == null ? RoamingType.DEFAULT : roamingType;
    myRootElementName = rootElementName;
    myStreamProvider = myRoamingType == RoamingType.DISABLED ? null : streamProvider;
  }

  protected abstract @Nullable Element loadLocalData();

  protected @Nullable byte[] loadLocalJsonData() {
    return null;
  }

  protected boolean isJsonSupported() {
    return false;
  }

  @Override
  protected @Nullable Element getStateAndArchive(StorageData storageData, String componentName) {
    return storageData.getStateAndArchive(componentName);
  }

  @Override
  public @Nullable <S> S getState(@Nullable Object component, String componentName, Class<S> stateClass) {
    byte[] json = getStorageData().getJsonState(componentName);
    if (json != null) {
      try {
        return StateJsonBinder.deserialize(stateClass, json);
      }
      catch (IOException e) {
        throw new StateStorageException(e);
      }
    }
    if (component instanceof JsonStateComponent<?> jsonComponent) {
      Element element = getStateAndArchive(getStorageData(), componentName);
      return element == null ? null : stateClass.cast(jsonComponent.readXmlState(element.clone()));
    }
    return super.getState(component, componentName, stateClass);
  }

  @Override
  
  protected StorageData getStorageData(boolean reloadData) {
    if (myLoadedData != null && !reloadData) {
      return myLoadedData;
    }

    myLoadedData = loadData(true);
    return myLoadedData;
  }

  
  protected StorageData loadData(boolean useProvidersData) {
    StorageData result = createStorageData();

    if (useProvidersData && myStreamProvider != null && myStreamProvider.isEnabled()) {
      try {
        loadDataFromStreamProvider(result);

        // we don't use local data if has stream provider
        return result;
      }
      catch (Exception e) {
        LOG.warn(e);
      }
    }

    byte[] json = loadLocalJsonData();
    if (json != null) {
      try {
        loadJsonStates(result, json);
      }
      catch (IOException e) {
        LOG.warn("Failed to read json storage " + myFileSpec, e);
      }
      return result;
    }

    Element element = loadLocalData();
    if (element != null) {
      loadState(result, element);
    }

    return result;
  }

  private boolean isStreamProviderApplicable() {
    return myStreamProvider != null && myStreamProvider.isEnabled() && myStreamProvider.isApplicable(myFileSpec, myRoamingType);
  }

  private void loadDataFromStreamProvider(StorageData result) throws IOException, JDOMException {
    try (InputStream stream = myStreamProvider.loadContent(myFileSpec, myRoamingType)) {
      if (stream == null) {
        return;
      }

      byte[] content = stream.readAllBytes();
      // the provider knows the file without its extension
      if (StateJsonBinder.isJson(content)) {
        loadJsonStates(result, content);
        return;
      }

      Element element = JDOMUtil.load(new UnsyncByteArrayInputStream(content));
      if (element != null) {
        loadState(result, element);
      }
    }
    catch (JDOMException | IOException e) {
      LOG.warn("Failed to read file content, fileSpec=" + myFileSpec + ", roamingType=" + myRoamingType);
      throw e;
    }
  }

  private void loadJsonStates(StorageData result, byte[] content) throws IOException {
    byte[] expanded = myPathMacroSubstitutor == null
      ? content
      : StateJsonBinder.substituteStrings(content, myPathMacroSubstitutor::expandPath);
    result.getJsonStates().putAll(StateJsonBinder.readEnvelope(expanded));
  }

  protected final void loadState(StorageData result, Element element) {
    result.load(element, myPathMacroSubstitutor, true);
  }

  
  protected StorageData createStorageData() {
    return new StorageData(myRootElementName, myPathMacrosService);
  }

  public void setDefaultState(Element element) {
    myLoadedData = createStorageData();
    loadState(myLoadedData, element);
  }

  @Override
  public final @Nullable XmlElementStorageSaveSession startExternalization() {
    return checkIsSavingDisabled() ? null : createSaveSession(getStorageData());
  }

  protected abstract XmlElementStorageSaveSession createSaveSession(StorageData storageData);

  protected final @Nullable Element getElement(StorageData data, boolean collapsePaths, Map<String, Element> newLiveStates) {
    Element element = data.save(newLiveStates);
    if (element == null || JDOMUtil.isEmpty(element)) {
      return null;
    }

    if (collapsePaths && myPathMacroSubstitutor != null) {
      try {
        myPathMacroSubstitutor.collapsePaths(element);
      }
      finally {
        myPathMacroSubstitutor.reset();
      }
    }

    return element;
  }

  @Override
  public void analyzeExternalChangesAndUpdateIfNeed(Set<String> result) {
    StorageData oldData = myLoadedData;
    StorageData newData = getStorageData(true);
    if (oldData == null) {
      if (LOG.isDebugEnabled()) {
        LOG.debug("analyzeExternalChangesAndUpdateIfNeed: old data null, load new for " + toString());
      }
      result.addAll(newData.getComponentNames());
    }
    else {
      Set<String> changedComponentNames = oldData.getChangedComponentNames(newData, myPathMacroSubstitutor);
      if (LOG.isDebugEnabled()) {
        LOG.debug("analyzeExternalChangesAndUpdateIfNeed: changedComponentNames + " + changedComponentNames + " for " + toString());
      }
      if (!ContainerUtil.isEmpty(changedComponentNames)) {
        result.addAll(changedComponentNames);
      }
    }
  }

  protected abstract class XmlElementStorageSaveSession implements VfsEventCollectingSaveSession, ExternalizationSession {
    private final StorageData myOriginalStorageData;
    private StorageData myCopiedStorageData;

    private final Map<String, Element> myNewLiveStates = new HashMap<String, Element>();

    private final Map<String, byte[]> myNewJsonStates = new HashMap<String, byte[]>();

    public XmlElementStorageSaveSession(StorageData storageData) {
      myOriginalStorageData = storageData;
    }

    @Override
    public final @Nullable SaveSession createSaveSession(boolean force) {
      if(force) {
        return this;
      }
      return checkIsSavingDisabled() || myCopiedStorageData == null ? null : this;
    }

    @Override
    public final void setState(Object component, String componentName, Object state, @Nullable Storage storageSpec) {
      if (component instanceof JsonStateComponent<?> jsonComponent) {
        setJsonState(jsonComponent, componentName, state);
        return;
      }

      Element element;
      try {
        element = DefaultStateSerializer.serializeState(state, storageSpec);
      }
      catch (WriteExternalException e) {
        LOG.debug(e);
        return;
      }
      catch (Throwable e) {
        LOG.error("Unable to serialize " + componentName + " state", e);
        return;
      }

      if (myCopiedStorageData == null) {
        myCopiedStorageData = StorageData.setStateAndCloneIfNeed(componentName, element, myOriginalStorageData, myNewLiveStates);
      }
      else {
        myCopiedStorageData.setState(componentName, element, myNewLiveStates);
      }

      collectJsonState(componentName, state);
    }

    private void setJsonState(JsonStateComponent<?> component, String componentName, Object state) {
      if (!(state instanceof Element)) {
        myJsonOnlyComponents.add(componentName);
      }

      StorageData storageData = myCopiedStorageData == null ? myOriginalStorageData : myCopiedStorageData;
      byte[] oldContent = storageData.getJsonState(componentName);
      Element oldElement = oldContent == null ? storageData.getStateCopy(componentName) : null;

      byte[] newContent;
      try {
        // an element stands for "no state": the storage is not used by the component anymore
        newContent = state instanceof Element ? null : serializeJsonState(state);
        if (oldElement != null && !(state instanceof Element)) {
          oldContent = serializeJsonState(component.readXmlState(oldElement));
        }
      }
      catch (Throwable e) {
        // what is saved stays as it is
        LOG.error("Unable to serialize " + componentName + " state", e);
        return;
      }

      if (newContent == null ? oldContent == null && (oldElement == null || !(state instanceof Element))
        : oldContent != null && StateJsonBinder.isSameState(oldContent, newContent)) {
        return;
      }

      if (myCopiedStorageData == null) {
        myCopiedStorageData = myOriginalStorageData.clone();
      }
      myCopiedStorageData.replaceByJsonState(componentName, newContent);
    }

    private byte @Nullable [] serializeJsonState(Object state) throws IOException {
      byte[] content = StateJsonBinder.serialize(state);
      return StateJsonBinder.isEmptyState(content) ? null : content;
    }

    private void collectJsonState(String componentName, @Nullable Object state) {
      if (!isJsonSupported() || state == null || !StateJsonBinder.isJsonCapable(state.getClass())) {
        dropJsonState(componentName);
        return;
      }

      try {
        byte[] content = StateJsonBinder.serialize(state);
        if (StateJsonBinder.isEmptyState(content)) {
          dropJsonState(componentName);
        }
        else {
          myNewJsonStates.put(componentName, content);
        }
      }
      catch (Throwable e) {
        StateJsonBinder.markNotSerializable(state.getClass(), e);
        dropJsonState(componentName);
      }
    }

    private void dropJsonState(String componentName) {
      myNewJsonStates.remove(componentName);

      if (myCopiedStorageData == null && myOriginalStorageData.getJsonState(componentName) != null) {
        myCopiedStorageData = myOriginalStorageData.clone();
      }
      if (myCopiedStorageData != null) {
        myCopiedStorageData.removeJsonState(componentName);
      }
    }

    private @Nullable Map<String, byte[]> electJsonStates(@Nullable StorageData storageData) {
      if (!isJsonSupported() || storageData == null) {
        return null;
      }

      Set<String> componentNames = storageData.getComponentNames();
      if (componentNames.isEmpty()) {
        return null;
      }


      Map<String, byte[]> result = new TreeMap<>();
      for (String componentName : componentNames) {
        byte[] content = myNewJsonStates.get(componentName);
        if (content == null) {
          content = storageData.getJsonState(componentName);
        }

        if (content == null) {
          if (!storageData.getJsonStates().isEmpty()) {
            LOG.warn("Storage " + myFileSpec + " stays xml - component " + componentName + " is not json capable");
          }
          return null;
        }

        result.put(componentName, content);
      }
      return result;
    }

    @Override
    public final void save(boolean force, @Nullable List<VFileEvent> events) {
      if (myBlockSavingTheContent) {
        return;
      }

      try {
        StorageData storageData = force ? myOriginalStorageData : myCopiedStorageData;

        Map<String, byte[]> jsonStates = electJsonStates(storageData);
        if (jsonStates != null) {
          byte[] content = StateJsonBinder.prettyPrint(collapseJsonPaths(StateJsonBinder.writeEnvelope(jsonStates)));
          if (isStreamProviderApplicable()) {
            myStreamProvider.saveContent(myFileSpec, content, myRoamingType);
          }
          doSaveJson(content, events);
        }
        else if (storageData != null && !Collections.disjoint(storageData.getComponentNames(), myJsonOnlyComponents)) {
          // xml would lose the state, so what is saved stays as it is
          LOG.error("Storage " + myFileSpec + " has components written as xml only, " + myJsonOnlyComponents + " need a file of their own");
          return;
        }
        else {
          Element element = force
            ? getElement(myOriginalStorageData, isCollapsePathsOnSave(), Map.of())
            : getElement(myCopiedStorageData, isCollapsePathsOnSave(), myNewLiveStates);

          doSave(element, events);
        }

        if (!force) {
          // the next save may not ask a component which did not change, its json has to be the saved one then
          myCopiedStorageData.getJsonStates().putAll(myNewJsonStates);
          myLoadedData = myCopiedStorageData;
        }
      }
      catch (IOException e) {
        throw new StateStorageException(e);
      }
    }

    // only because default project store hack
    protected boolean isCollapsePathsOnSave() {
      return true;
    }

    private byte[] collapseJsonPaths(byte[] content) throws IOException {
      if (myPathMacroSubstitutor == null || !isCollapsePathsOnSave()) {
        return content;
      }

      try {
        return StateJsonBinder.substituteStrings(content, myPathMacroSubstitutor::collapsePath);
      }
      finally {
        myPathMacroSubstitutor.reset();
      }
    }

    protected abstract void doSave(@Nullable Element element, @Nullable List<VFileEvent> events) throws IOException;

    protected void doSaveJson(byte[] content, @Nullable List<VFileEvent> events) throws IOException {
      throw new UnsupportedOperationException("json storage is not supported by " + getClass().getName());
    }

    protected void saveForProvider(@Nullable byte[] content, @Nullable Element element) throws IOException {
      if (!myStreamProvider.isApplicable(myFileSpec, myRoamingType)) {
        return;
      }

      if (element == null) {
        myStreamProvider.delete(myFileSpec, myRoamingType);
      }
      else {
        doSaveForProvider(element, myRoamingType, content);
      }
    }

    private void doSaveForProvider(Element element, RoamingType roamingType, @Nullable byte[] content) throws IOException {
      if (content == null) {
        StorageUtil.sendContent(myStreamProvider, myFileSpec, element, roamingType);
      }
      else {
        myStreamProvider.saveContent(myFileSpec, content, myRoamingType);
      }
    }
  }
}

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
package consulo.component.store.impl.internal.scheme;

import consulo.application.Application;
import consulo.application.ApplicationManager;
import consulo.component.internal.JsonSchemeProcessor;
import consulo.component.persist.RoamingType;
import consulo.component.persist.scheme.*;
import consulo.component.store.impl.internal.json.StateJsonBinder;
import consulo.component.store.internal.ReadOnlyModificationException;
import consulo.component.store.impl.internal.storage.DirectoryStorageData;
import consulo.component.store.impl.internal.storage.StorageUtil;
import consulo.component.store.impl.internal.storage.nio.PathStorageUtil;
import consulo.component.store.internal.StreamProvider;
import consulo.component.util.text.UniqueNameGenerator;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.MessageBoxes;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.SmartList;
import consulo.util.io.FileAttributes;
import consulo.util.io.FilePermissionCopier;
import consulo.util.io.FileUtil;
import consulo.util.io.URLUtil;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.util.lang.function.ThrowingFunction;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.WriteExternalException;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.SavingRequestor;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.event.VFileContentChangeEvent;
import consulo.virtualFileSystem.event.VFileCreateEvent;
import consulo.virtualFileSystem.event.VFileDeleteEvent;
import consulo.virtualFileSystem.event.VFileEvent;
import consulo.virtualFileSystem.event.VirtualFileEvent;
import consulo.virtualFileSystem.event.VirtualFileListener;
import consulo.virtualFileSystem.internal.VirtualFileTracker;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;
import org.jdom.Document;
import org.jdom.Element;
import org.jdom.JDOMException;
import org.jdom.Parent;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class SchemeManagerImpl<T, E extends ExternalizableScheme> extends AbstractSchemeManager<T, E> implements SavingRequestor {
  private static final Logger LOG = Logger.getInstance(SchemeManagerImpl.class);

  private final String myFileSpec;
  private final SchemeProcessor<T, E> myProcessor;
  private final @Nullable JsonSchemeProcessor<T, E, Object> myJsonProcessor;
  private final RoamingType myRoamingType;

  private final StreamProvider myProvider;
  private final File myIoDir;
  private VirtualFile myDir;

  private String mySchemeExtension = DirectoryStorageData.DEFAULT_EXT;
  private boolean myUpdateExtension;

  /**
   * Extensions of the files which are read, but not written any more.
   */
  private final List<String> myOldExtensions;

  private final Set<String> myFilesToDelete = ConcurrentHashMap.newKeySet();

  /**
   * Files which are there, but could not be read, a scheme with their name must not be written over them.
   */
  private final Set<String> myUnreadableFiles = ConcurrentHashMap.newKeySet();

  private final AtomicBoolean myLoadingSchemes = new AtomicBoolean();

  public SchemeManagerImpl(String fileSpec,
                           VirtualFileTracker virtualFileTracker,
                           SchemeProcessor<T, E> processor,
                           RoamingType roamingType,
                           @Nullable StreamProvider provider,
                           File baseDir) {
    myFileSpec = fileSpec;
    myProcessor = processor;
    //noinspection unchecked
    myJsonProcessor = processor instanceof JsonSchemeProcessor ? (JsonSchemeProcessor<T, E, Object>)processor : null;
    myOldExtensions = myJsonProcessor == null ? List.of(DirectoryStorageData.DEFAULT_EXT) : myJsonProcessor.getOldExtensions();
    myRoamingType = roamingType;
    myProvider = provider;
    myIoDir = baseDir;
    if (processor instanceof SchemeExtensionProvider seProvider) {
      mySchemeExtension = seProvider.getSchemeExtension();
      myUpdateExtension = seProvider.isUpgradeNeeded();
    }

    String baseDirPath = myIoDir.getAbsolutePath().replace(File.separatorChar, '/');
    virtualFileTracker.addTracker(LocalFileSystem.PROTOCOL_PREFIX + baseDirPath, new VirtualFileListener() {
      @Override
      public void contentsChanged(VirtualFileEvent event) {
        if (event.getRequestor() != null || !isMy(event)) {
          return;
        }

        E scheme = findSchemeFor(event.getFile().getName());
        T oldCurrentScheme = null;
        if (scheme != null) {
          oldCurrentScheme = getCurrentScheme();
          removeSchemeOfFile(scheme);
        }

        E readScheme = readSchemeFromFile(event.getFile(), true, false);
        if (readScheme != null) {
          myProcessor.initScheme(readScheme);
          myProcessor.onSchemeAdded(readScheme);

          T newCurrentScheme = getCurrentScheme();
          if (oldCurrentScheme != null && newCurrentScheme == null) {
            setCurrentSchemeName(readScheme.getName());
            newCurrentScheme = getCurrentScheme();
          }

          if (oldCurrentScheme != newCurrentScheme) {
            myProcessor.onCurrentSchemeChanged((E)oldCurrentScheme);
          }
        }
      }

      @Override
      public void fileCreated(VirtualFileEvent event) {
        if (event.getRequestor() == null && isMy(event)) {
          E readScheme = readSchemeFromFile(event.getFile(), true, false);
          if (readScheme != null) {
            myProcessor.initScheme(readScheme);
            myProcessor.onSchemeAdded(readScheme);
          }
        }
      }

      @Override
      public void fileDeleted(VirtualFileEvent event) {
        if (event.getRequestor() == null && isMy(event)) {
          myUnreadableFiles.remove(createFileName(event.getFile().getName()));

          E scheme = findSchemeFor(event.getFile().getName());
          T oldCurrentScheme = null;
          if (scheme != null) {
            oldCurrentScheme = getCurrentScheme();
            removeSchemeOfFile(scheme);
          }

          T newCurrentScheme = getCurrentScheme();
          if (oldCurrentScheme != null && newCurrentScheme == null) {
            if (!mySchemes.isEmpty()) {
              setCurrentSchemeName(myProcessor.getName(mySchemes.get(0)));
              newCurrentScheme = getCurrentScheme();
            }
          }

          if (oldCurrentScheme != newCurrentScheme) {
            myProcessor.onCurrentSchemeChanged((E)oldCurrentScheme);
          }
        }
      }
    }, false, ApplicationManager.getApplication());
  }

  @Override
  protected String getName(T value) {
    return myProcessor.getName(value);
  }

  @Override
  public void loadBundledScheme(URL url, ThrowingFunction<Element, T, Throwable> converter) {
    try {
      addNewScheme(converter.applyWithException(JDOMUtil.load(URLUtil.openStream(url))), false);
    }
    catch (Throwable e) {
      LOG.error("Cannot read scheme from " + url, e);
    }
  }

  private boolean isMy(VirtualFileEvent event) {
    VirtualFile file = event.getFile();
    CharSequence name = file.getNameSequence();
    if (StringUtil.endsWithIgnoreCase(name, mySchemeExtension)) {
      return true;
    }
    return myJsonProcessor != null && findOldExtension(name) != null && !isReplacedByNewer(new File(myIoDir, name.toString()));
  }

  /**
   * The file was changed or deleted by somebody else, a save must not delete it once more.
   */
  private void removeSchemeOfFile(E scheme) {
    String fileName = scheme.getExternalInfo().getCurrentFileName();
    //noinspection unchecked
    removeScheme((T)scheme);
    if (fileName != null) {
      myFilesToDelete.remove(fileName);
    }
    myProcessor.onSchemeDeleted(scheme);
  }

  private @Nullable String findOldExtension(CharSequence fileName) {
    for (String extension : myOldExtensions) {
      if (StringUtil.endsWithIgnoreCase(fileName, extension)) {
        return extension;
      }
    }
    return null;
  }

  private @Nullable String findExtension(CharSequence fileName) {
    return StringUtil.endsWithIgnoreCase(fileName, mySchemeExtension) ? mySchemeExtension : findOldExtension(fileName);
  }

  @Override
  public Collection<E> loadSchemes() {
    if (!myLoadingSchemes.compareAndSet(false, true)) {
      throw new IllegalStateException("loadSchemes is already called");
    }

    try {
      Map<String, E> result = new LinkedHashMap<>();
      if (myProvider != null && myProvider.isEnabled()) {
        readSchemesFromProviders(result);
      }
      else {
        File[] files = myIoDir.listFiles();
        if (files != null) {
          for (File file : files) {
            if (isReplacedByNewer(file)) {
              continue;
            }
            E scheme = readSchemeFromFile(file, false, true);
            if (scheme != null) {
              result.put(scheme.getName(), scheme);
            }
          }
        }
      }

      Collection<E> list = result.values();
      for (E scheme : list) {
        myProcessor.initScheme(scheme);
        checkCurrentScheme((T)scheme);
      }
      return list;
    }
    finally {
      myLoadingSchemes.set(false);
    }
  }

  /**
   * @return whether it is an old file which was left beside the new one
   */
  private boolean isReplacedByNewer(File file) {
    if (myJsonProcessor == null) {
      return false;
    }
    String extension = findExtension(file.getName());
    if (extension == null || extension.equals(mySchemeExtension)) {
      return false;
    }
    String fileName = createFileName(file.getName());
    if (new File(myIoDir, fileName + mySchemeExtension).exists()) {
      return true;
    }
    for (String newerExtension : myOldExtensions) {
      if (newerExtension.equals(extension)) {
        break;
      }
      if (new File(myIoDir, fileName + newerExtension).exists()) {
        return true;
      }
    }
    return false;
  }

  private E findSchemeFor(String ioFileName) {
    for (T scheme : mySchemes) {
      if (scheme instanceof ExternalizableScheme externalizableScheme) {
        ExternalInfo externalInfo = externalizableScheme.getExternalInfo();
        String extension = externalInfo.getCurrentFileExtension();
        if (ioFileName.equals(externalInfo.getCurrentFileName() + (extension == null ? mySchemeExtension : extension))) {
          //noinspection CastConflictsWithInstanceof,unchecked
          return (E)scheme;
        }
      }
    }
    return null;
  }

  private static @Nullable Element loadElementOrNull(@Nullable InputStream stream) {
    try {
      return JDOMUtil.load(stream);
    }
    catch (JDOMException e) {
      LOG.warn(e);
      return null;
    }
    catch (IOException e) {
      LOG.warn(e);
      return null;
    }
  }

  private void readSchemesFromProviders(Map<String, E> result) {
    assert myProvider != null;
    Collection<String> subFiles = myProvider.listSubFiles(myFileSpec, myRoamingType);
    for (String subPath : subFiles) {
      if (myJsonProcessor != null && !isJsonFile(subPath) && subFiles.contains(createFileName(subPath) + mySchemeExtension)) {
        continue;
      }
      try {
        E scheme;
        if (isJsonFile(subPath)) {
          try (InputStream stream = myProvider.loadContent(getFileFullPath(subPath), myRoamingType)) {
            if (stream == null) {
              continue;
            }
            scheme = readJsonScheme(stream.readAllBytes());
          }
        }
        else {
          Element element = loadElementOrNull(myProvider.loadContent(getFileFullPath(subPath), myRoamingType));
          if (element == null) {
            continue;
          }

          scheme = readScheme(element, true);
        }
        boolean fileRenamed = false;
        assert scheme != null;
        T existing = findSchemeByName(scheme.getName());
        if (existing instanceof ExternalizableScheme externalizableScheme) {
          String currentFileName = externalizableScheme.getExternalInfo().getCurrentFileName();
          if (currentFileName != null && !currentFileName.equals(createFileName(subPath))) {
            deleteServerFile(subPath);
            subPath = currentFileName + mySchemeExtension;
            fileRenamed = true;
          }
        }
        String fileName = checkFileNameIsFree(subPath, scheme.getName());
        if (!fileRenamed && !fileName.equals(subPath)) {
          deleteServerFile(subPath);
        }

        loadScheme(scheme, false, fileName);
        scheme.getExternalInfo().markRemote();
        result.put(scheme.getName(), scheme);
      }
      catch (Exception e) {
        LOG.info("Cannot load data from stream provider: " + e.getMessage());
      }
    }
  }

  private String checkFileNameIsFree(String subPath, String schemeName) {
    for (T scheme : mySchemes) {
      if (scheme instanceof ExternalizableScheme externalizableScheme) {
        String name = externalizableScheme.getExternalInfo().getCurrentFileName();
        if (name != null
          && !schemeName.equals(myProcessor.getName(scheme))
          && subPath.length() == (name.length() + mySchemeExtension.length())
          && subPath.startsWith(name)
          && subPath.endsWith(mySchemeExtension)) {
          return UniqueNameGenerator.generateUniqueName(FileUtil.sanitizeFileName(schemeName, false), collectAllFileNames());
        }
      }
    }
    return subPath;
  }

  private Collection<String> collectAllFileNames() {
    Set<String> result = new HashSet<>();
    for (T scheme : mySchemes) {
      if (scheme instanceof ExternalizableScheme externalizableScheme) {
        ExternalInfo externalInfo = externalizableScheme.getExternalInfo();
        if (externalInfo.getCurrentFileName() != null) {
          result.add(externalInfo.getCurrentFileName());
        }
      }
    }
    return result;
  }

  private void loadScheme(E scheme, boolean forceAdd, CharSequence fileName) {
    String fileNameWithoutExtension = createFileName(fileName);
    if (!forceAdd && myFilesToDelete.contains(fileNameWithoutExtension)) {
      return;
    }

    T existing = findSchemeByName(scheme.getName());
    if (existing != null) {
      if (!Comparing.equal(existing.getClass(), scheme.getClass())) {
        LOG.warn("'" + scheme.getName() + "' " + existing.getClass().getSimpleName() + " replaced with " + scheme.getClass().getSimpleName());
      }

      mySchemes.remove(existing);
      if (existing instanceof ExternalizableScheme) {
        //noinspection unchecked,CastConflictsWithInstanceof
        myProcessor.onSchemeDeleted((E)existing);
      }
    }

    //noinspection unchecked
    addNewScheme((T)scheme, true);
    scheme.getExternalInfo().setPreviouslySavedName(scheme.getName());
    scheme.getExternalInfo().setCurrentFileName(fileNameWithoutExtension);
    scheme.getExternalInfo().setCurrentFileExtension(findExtension(fileName));
    // there is a scheme for the file again
    myFilesToDelete.remove(fileNameWithoutExtension);
    myUnreadableFiles.remove(fileNameWithoutExtension);
  }

  private boolean canRead(File file) {
    if (file.isDirectory()) {
      return false;
    }

    // migrate from custom extension to default
    if (myUpdateExtension && StringUtil.endsWithIgnoreCase(file.getName(), mySchemeExtension)) {
      return true;
    }
    else {
      return findOldExtension(file.getName()) != null;
    }
  }

  private @Nullable E readSchemeFromFile(VirtualFile file, boolean forceAdd, boolean duringLoad) {
    return readSchemeFromFile(VirtualFileUtil.virtualToIoFile(file), forceAdd, duringLoad);
  }

  private @Nullable E readSchemeFromFile(File file, boolean forceAdd, boolean duringLoad) {
    if (!canRead(file)) {
      return null;
    }

    try {
      if (isJsonFile(file.getName())) {
        E scheme = readJsonScheme(Files.readAllBytes(file.toPath()));
        if (scheme != null) {
          loadScheme(scheme, forceAdd, file.getName());
        }
        else {
          myUnreadableFiles.add(createFileName(file.getName()));
        }
        return scheme;
      }

      Element element;
      try {
        element = JDOMUtil.load(file);
      }
      catch (JDOMException e) {
        myUnreadableFiles.add(createFileName(file.getName()));
        try {
          FileUtil.copy(file, new File(myIoDir, file.getName() + ".copy"), FilePermissionCopier.BY_NIO2);
        }
        catch (IOException e1) {
          LOG.error(e1);
        }
        LOG.error("Error reading file " + file.getPath() + ": " + e.getMessage());
        return null;
      }

      E scheme = readScheme(element, duringLoad);
      if (scheme != null) {
        loadScheme(scheme, forceAdd, file.getName());
      }
      return scheme;
    }
    catch (Exception e) {
      myUnreadableFiles.add(createFileName(file.getName()));
      Application.get().invokeLater(() -> {
        String msg = "Cannot read scheme " + file.getName() + "  from '" + myFileSpec + "': " + e.getMessage();
        LOG.info(msg, e);
        MessageBoxes.okError(LocalizeValue.localizeTODO(msg)).title(LocalizeValue.localizeTODO("Load Settings")).showAsync();
      });
      return null;
    }
  }

  private boolean isJsonFile(CharSequence fileName) {
    return myJsonProcessor != null && StringUtil.endsWithIgnoreCase(fileName, mySchemeExtension);
  }

  private @Nullable E readJsonScheme(byte[] content) throws IOException {
    Object state = StateJsonBinder.deserialize(myJsonProcessor.getStateClass(), content);
    return state == null ? null : readStateOfScheme(state);
  }

  private @Nullable E readStateOfScheme(Object state) throws IOException {
    // before the scheme is made of it: what is compared on save is what the file says
    int hash = StateJsonBinder.hash(StateJsonBinder.serialize(state));
    E scheme = myJsonProcessor.readState(state);
    if (scheme != null) {
      scheme.getExternalInfo().setHash(hash);
    }
    return scheme;
  }

  private @Nullable E readScheme(Element element, boolean duringLoad) throws InvalidDataException, IOException, JDOMException {
    if (myJsonProcessor != null) {
      return readStateOfScheme(myJsonProcessor.readXmlState(element));
    }

    E scheme;
    if (myProcessor instanceof BaseSchemeProcessor) {
      scheme = ((BaseSchemeProcessor<T, E>)myProcessor).readScheme(element, duringLoad);
    }
    else {
      //noinspection deprecation
      scheme = myProcessor.readScheme(new Document(element.detach()));
    }
    if (scheme != null) {
      scheme.getExternalInfo().setHash(JDOMUtil.getTreeHash(element, true));
    }
    return scheme;
  }

  
  private String createFileName(CharSequence fileName) {
    String extension = findExtension(fileName);
    return fileName.subSequence(0, fileName.length() - (extension == null ? 0 : extension.length())).toString();
  }

  public void updateConfigFilesFromStreamProviders() {
    // todo
  }

  private String getFileFullPath(String subPath) {
    return myFileSpec + '/' + subPath;
  }

  @Override
  public void save() {
    if (myLoadingSchemes.get()) {
      LOG.warn("Skip save - schemes are loading");
      return;
    }

    UniqueNameGenerator nameGenerator = new UniqueNameGenerator();
    List<E> schemesToSave = new SmartList<>();
    for (T scheme : mySchemes) {
      if (scheme instanceof ExternalizableScheme) {
        //noinspection CastConflictsWithInstanceof,unchecked
        E eScheme = (E)scheme;
        BaseSchemeProcessor.State state = getState(eScheme);
        if (state == BaseSchemeProcessor.State.NON_PERSISTENT) {
          // it may have been another one before
          deleteFileOf(eScheme);
          continue;
        }

        if (state != BaseSchemeProcessor.State.UNCHANGED) {
          schemesToSave.add(eScheme);
        }

        String fileName = eScheme.getExternalInfo().getCurrentFileName();
        if (fileName != null && !isRenamed(eScheme)) {
          nameGenerator.addExistingName(fileName);
        }
      }
    }

    // Collect VFS events from the lock-free NIO writes and apply them once, synchronously, after all writes - so the VFS
    // record stays in sync with disk and a later filesystem refresh observes no diff. The events are tagged with this
    // manager as the requestor, so its own change tracker ignores them.
    List<VFileEvent> events = new ArrayList<>();

    boolean newSchemeFailed = false;
    for (E scheme : schemesToSave) {
      try {
        saveScheme(scheme, nameGenerator, events);
        if (!ContainerUtil.exists(mySchemes, it -> it == scheme)) {
          // deleted in the meantime
          ContainerUtil.addIfNotNull(myFilesToDelete, scheme.getExternalInfo().getCurrentFileName());
        }
      }
      catch (Exception e) {
        ExternalInfo externalInfo = scheme.getExternalInfo();
        newSchemeFailed |= externalInfo.getCurrentFileName() == null;
        if (!(e instanceof ReadOnlyModificationException)) {
          // its file may be written in part
          externalInfo.setHash(0);
        }
        LOG.error("Cannot write scheme " + scheme.getName() + " in '" + myFileSpec + "': " + e.getLocalizedMessage(), e);

        Application.get().invokeLater(
          () -> MessageBoxes.okError(LocalizeValue.localizeTODO("Cannot save scheme '" + scheme.getName() + "': " + e.getMessage()))
            .title(LocalizeValue.localizeTODO("Save Settings"))
            .showAsync()
        );
      }
    }

    if (!newSchemeFailed) {
      // else one of the files may be all there is of it: the settings make a new scheme of a renamed one. The next save deletes them
      deleteFiles(events);
    }

    applyVfsEvents(events);
  }

  private BaseSchemeProcessor.State getState(E scheme) {
    try {
      if (myProcessor instanceof BaseSchemeProcessor) {
        return ((BaseSchemeProcessor<T, E>)myProcessor).getState(scheme);
      }
      //noinspection deprecation
      return myProcessor.shouldBeSaved(scheme) ? BaseSchemeProcessor.State.POSSIBLY_CHANGED : BaseSchemeProcessor.State.NON_PERSISTENT;
    }
    catch (Exception e) {
      // the other schemes are saved anyway
      LOG.warn("Cannot get state of scheme " + scheme.getName() + " in '" + myFileSpec + "'", e);
      return BaseSchemeProcessor.State.POSSIBLY_CHANGED;
    }
  }

  private static void applyVfsEvents(List<VFileEvent> events) {
    if (!events.isEmpty()) {
      RefreshQueue.getInstance().processEvents(events);
    }
  }

  private void saveScheme(E scheme, UniqueNameGenerator nameGenerator, List<VFileEvent> events) throws WriteExternalException, IOException {
    ExternalInfo externalInfo = scheme.getExternalInfo();
    String currentFileNameWithoutExtension = externalInfo.getCurrentFileName();
    Element element;
    byte[] json;
    int newHash;
    if (myJsonProcessor != null) {
      Object state = myJsonProcessor.writeState(scheme);
      if (state == null) {
        deleteFileOf(scheme);
        return;
      }
      element = null;
      json = StateJsonBinder.serialize(state);
      newHash = StateJsonBinder.hash(json);
    }
    else {
      Parent parent = myProcessor.writeScheme(scheme);
      element = parent == null || parent instanceof Element ? (Element)parent : ((Document)parent).detachRootElement();
      if (JDOMUtil.isEmpty(element)) {
        deleteFileOf(scheme);
        return;
      }
      json = null;
      newHash = JDOMUtil.getTreeHash(element, true);
    }

    String fileNameWithoutExtension = currentFileNameWithoutExtension;
    if (fileNameWithoutExtension == null || isRenamed(scheme) || newHash != externalInfo.getHash() && isUnreadable(fileNameWithoutExtension)) {
      fileNameWithoutExtension = UniqueNameGenerator.generateUniqueName(
        FileUtil.sanitizeFileName(scheme.getName(), false),
        name -> nameGenerator.test(name) && !isUnreadable(name)
      );
      nameGenerator.addExistingName(fileNameWithoutExtension);
    }
    String fileNameToWrite = fileNameWithoutExtension;
    String fileName = fileNameWithoutExtension + mySchemeExtension;

    // it is the file of this scheme, whatever it was before
    myFilesToDelete.removeIf(name -> isSameFile(name, fileNameToWrite));

    if (currentFileNameWithoutExtension == fileNameWithoutExtension && newHash == externalInfo.getHash()) {
      return;
    }

    // stream provider always use LF separator
    byte[] byteOut = json == null ? StorageUtil.writeToBytes(element) : StateJsonBinder.prettyPrint(json);

    // if another new scheme uses old name of this scheme, so, we must not delete it (as part of rename operation)
    boolean renamed = currentFileNameWithoutExtension != null && !isSameFile(fileNameWithoutExtension, currentFileNameWithoutExtension) && nameGenerator.test(currentFileNameWithoutExtension) && !isUnreadable(currentFileNameWithoutExtension);
    if (!externalInfo.isRemote()) {
      if (!myIoDir.exists()) {
        //noinspection ResultOfMethodCallIgnored
        myIoDir.mkdirs();
      }

      File ioFile = new File(myIoDir, fileName);
      PathStorageUtil.writeFile(ioFile.toPath(), byteOut, null);
      // on rename we write the new file and schedule the old one for deletion instead of renaming through the VFS
      if (renamed) {
        myFilesToDelete.add(currentFileNameWithoutExtension);
      }

      VirtualFile dir = getVirtualDir();
      if (dir == null) {
        myDir = dir = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(myIoDir);
      }
      if (dir != null && dir.isValid()) {
        VirtualFile file = dir.findChild(fileName);
        if (file != null && file.isValid()) {
          events.add(new VFileContentChangeEvent(this, file, file.getModificationStamp(), -1, file.getTimeStamp(), ioFile.lastModified(), file.getLength(), ioFile.length(), false));
        }
        else {
          FileAttributes attributes = new FileAttributes(false, false, false, false, ioFile.length(), ioFile.lastModified(), true);
          events.add(new VFileCreateEvent(this, dir, fileName, false, attributes, null, false, null));
        }
      }

      if (json != null) {
        for (String extension : myOldExtensions) {
          deleteOldFile(fileNameWithoutExtension + extension, dir, events);
        }
      }
    }
    else if (renamed) {
      myFilesToDelete.add(currentFileNameWithoutExtension);
    }

    externalInfo.setHash(newHash);
    externalInfo.setPreviouslySavedName(scheme.getName());
    externalInfo.setCurrentFileName(fileNameWithoutExtension);
    externalInfo.setCurrentFileExtension(mySchemeExtension);

    if (myProvider != null && myProvider.isEnabled()) {
      String fileSpec = getFileFullPath(fileName);
      if (myProvider.isApplicable(fileSpec, myRoamingType)) {
        myProvider.saveContent(fileSpec, byteOut, myRoamingType);
        if (json != null) {
          for (String extension : myOldExtensions) {
            deleteServerFile(fileNameWithoutExtension + extension);
          }
        }
      }
    }
  }

  /**
   * The scheme stays, and is written again as soon as there is something to write.
   */
  private void deleteFileOf(E scheme) {
    ExternalInfo externalInfo = scheme.getExternalInfo();
    ContainerUtil.addIfNotNull(myFilesToDelete, externalInfo.getCurrentFileName());
    externalInfo.forgetFile();
  }

  /**
   * @return whether the file system makes no difference between the names, after a rename from {@code foo} to {@code Foo} for example
   */
  private static boolean isSameFile(String first, String second) {
    return FileUtil.PATH_HASHING_STRATEGY.equals(first, second);
  }

  private boolean isUnreadable(String fileName) {
    return containsFile(myUnreadableFiles, fileName);
  }

  private static boolean containsFile(Set<String> fileNames, String fileName) {
    return ContainerUtil.exists(fileNames, name -> isSameFile(name, fileName));
  }

  private void deleteOldFile(String fileName, @Nullable VirtualFile dir, List<VFileEvent> events) {
    File file = new File(myIoDir, fileName);
    if (!file.exists()) {
      return;
    }

    VirtualFile virtualFile = dir == null || !dir.isValid() ? null : dir.findChild(file.getName());
    FileUtil.delete(file);
    if (virtualFile != null && virtualFile.isValid()) {
      events.add(new VFileDeleteEvent(this, virtualFile, false));
    }
  }

  private static boolean isRenamed(ExternalizableScheme scheme) {
    return !Comparing.equal(scheme.getName(), scheme.getExternalInfo().getPreviouslySavedName());
  }

  private void deleteFiles(List<VFileEvent> events) {
    if (myFilesToDelete.isEmpty()) {
      return;
    }

    if (myProvider != null && myProvider.isEnabled()) {
      for (String nameWithoutExtension : myFilesToDelete) {
        deleteServerFile(nameWithoutExtension + mySchemeExtension);
        for (String extension : myOldExtensions) {
          if (!extension.equals(mySchemeExtension)) {
            deleteServerFile(nameWithoutExtension + extension);
          }
        }
      }
    }

    VirtualFile dir = getVirtualDir();
    File[] children = myIoDir.listFiles();
    if (children != null) {
      for (File child : children) {
        // a scheme may have a folder of its own beside its file, shelved changes do
        boolean isPartOfScheme = child.isDirectory() || findExtension(child.getName()) != null;
        if (isPartOfScheme && containsFile(myFilesToDelete, createFileName(child.getName()))) {
          VirtualFile file = dir == null ? null : dir.findChild(child.getName());
          FileUtil.delete(child);
          if (file != null && file.isValid()) {
            events.add(new VFileDeleteEvent(this, file, false));
          }
        }
      }
    }
    myFilesToDelete.clear();

    String[] rest = myIoDir.list();
    if (rest != null && rest.length == 0) {
      FileUtil.delete(myIoDir);
      if (dir != null && dir.isValid()) {
        myDir = null;
        events.add(new VFileDeleteEvent(this, dir, false));
      }
    }
  }

  private @Nullable VirtualFile getVirtualDir() {
    VirtualFile virtualFile = myDir;
    if (virtualFile == null) {
      myDir = virtualFile = LocalFileSystem.getInstance().findFileByIoFile(myIoDir);
    }
    return virtualFile;
  }

  @Override
  public File getRootDirectory() {
    return myIoDir;
  }

  private void deleteServerFile(String path) {
    if (myProvider != null && myProvider.isEnabled()) {
      StorageUtil.delete(myProvider, getFileFullPath(path), myRoamingType);
    }
  }

  @Override
  protected void schemeDeleted(T scheme) {
    super.schemeDeleted(scheme);

    if (scheme instanceof ExternalizableScheme externalizableScheme) {
      ContainerUtil.addIfNotNull(myFilesToDelete, externalizableScheme.getExternalInfo().getCurrentFileName());
    }
  }

  @Override
  protected void schemeReplaced(T replaced, T scheme) {
    if (!(replaced instanceof ExternalizableScheme replacedScheme) || !(scheme instanceof ExternalizableScheme newScheme)) {
      return;
    }
    ExternalInfo replacedInfo = replacedScheme.getExternalInfo();
    ExternalInfo newInfo = newScheme.getExternalInfo();
    if (replacedInfo.getCurrentFileName() == null) {
      return;
    }
    if (newInfo.getCurrentFileName() == null) {
      // it goes into the file of the one it replaces
      newInfo.copy(replacedInfo);
      newInfo.setPreviouslySavedName(newScheme.getName());
      newInfo.setHash(0);
    }
    else if (!newInfo.getCurrentFileName().equals(replacedInfo.getCurrentFileName())) {
      myFilesToDelete.add(replacedInfo.getCurrentFileName());
    }
  }

  @Override
  protected void schemeAdded(T scheme) {
    if (!(scheme instanceof ExternalizableScheme externalizableScheme)) {
      return;
    }

    ExternalInfo externalInfo = externalizableScheme.getExternalInfo();
    String fileName = externalInfo.getCurrentFileName();
    if (fileName != null) {
      myFilesToDelete.remove(fileName);
    }
    if (myProvider != null && myProvider.isEnabled()) {
      // do not save locally
      externalInfo.markRemote();
    }
  }
}

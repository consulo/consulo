/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.application.content.impl.internal.library;

import consulo.annotation.DeprecationInfo;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.SideEffectGuard;
import consulo.component.persist.PersistentStateComponent;
import consulo.content.base.BinariesOrderRootType;
import consulo.content.library.Library;
import consulo.content.library.LibraryTable;
import consulo.content.library.PersistentLibraryKind;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.proxy.EventDispatcher;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Sets;
import consulo.util.lang.Comparing;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.WriteExternalException;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.*;

public abstract class LibraryTableBase implements PersistentStateComponent<Element>, LibraryTable, Disposable {
  private static final Logger LOG = Logger.getInstance(LibraryTableBase.class);
  private final EventDispatcher<Listener> myDispatcher = EventDispatcher.create(Listener.class);
  private LibraryModel myModel = new LibraryModel();
  private boolean myFirstLoad = true;

  @Override
  public ModifiableModel getModifiableModel() {
    SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.PROJECT_MODEL);
    return new LibraryModel(myModel);
  }

  @Override
  public Element getState() {
    Element element = new Element("state");
    try {
      myModel.writeExternal(element);
    }
    catch (WriteExternalException e) {
      LOG.error(e);
    }
    return element;
  }

  @Override
  public void loadState(Element element) {
    try {
      if (myFirstLoad) {
        myModel.readExternal(element);
      }
      else {
        LibraryModel model = new LibraryModel();
        model.readExternal(element);
        commit(model);
      }

      myFirstLoad = false;
    }
    catch (InvalidDataException e) {
      throw new RuntimeException(e);
    }
  }

  @Override
  public Library[] getLibraries() {
    return myModel.getLibraries();
  }

  @Override
  public Iterator<Library> getLibraryIterator() {
    return myModel.getLibraryIterator();
  }

  @Override
  public Library getLibraryByName(String name) {
    return myModel.getLibraryByName(name);
  }

  @Override
  public void addListener(Listener listener) {
    myDispatcher.addListener(listener);
  }

  @Override
  public void addListener(Listener listener, Disposable parentDisposable) {
    myDispatcher.addListener(listener, parentDisposable);
  }

  @Override
  public void removeListener(Listener listener) {
    myDispatcher.removeListener(listener);
  }

  private void fireLibraryAdded(Library library) {
    if (LOG.isDebugEnabled()) {
      LOG.debug("fireLibraryAdded: " + library);
    }
    myDispatcher.getMulticaster().afterLibraryAdded(library);
  }

  private void fireBeforeLibraryRemoved(Library library) {
    if (LOG.isDebugEnabled()) {
      LOG.debug("fireBeforeLibraryRemoved: " + library);
    }
    myDispatcher.getMulticaster().beforeLibraryRemoved(library);
  }

  @Override
  public void dispose() {
    for (Library library : getLibraries()) {
      Disposer.dispose(library);
    }
  }

  @Override
  @RequiredWriteAction
  public Library createLibrary() {
    Application.get().assertWriteAccessAllowed();
    return createLibrary(null);
  }

  public void fireLibraryRenamed(Library library) {
    myDispatcher.getMulticaster().afterLibraryRenamed(library);
  }

  @Override
  @RequiredWriteAction
  public Library createLibrary(@Nullable String name) {
    ModifiableModel modifiableModel = getModifiableModel();
    Library library = modifiableModel.createLibrary(name);
    modifiableModel.commit();
    return library;
  }

  @Override
  public void removeLibrary(Library library) {
    ModifiableModel modifiableModel = getModifiableModel();
    modifiableModel.removeLibrary(library);
    modifiableModel.commit();
  }

  @RequiredWriteAction
  private void commit(LibraryModel model) {
    Application.get().assertWriteAccessAllowed();
    //todo[nik] remove LibraryImpl#equals method instead of using identity sets
    Set<Library> addedLibraries = Sets.newHashSet(model.myLibraries, HashingStrategy.<Library>identity());
    addedLibraries.removeAll(myModel.myLibraries);
    Set<Library> removedLibraries = Sets.newHashSet(myModel.myLibraries, HashingStrategy.<Library>identity());
    removedLibraries.removeAll(model.myLibraries);

    for (Library library : removedLibraries) {
      fireBeforeLibraryRemoved(library);
    }

    myModel = model;
    // the table has content now: a state loaded later - a reload of the storage - must be diffed against it, not read into it
    myFirstLoad = false;
    for (Library library : removedLibraries) {
      Disposer.dispose(library);
      fireAfterLibraryRemoved(library);
    }
    for (Library library : addedLibraries) {
      fireLibraryAdded(library);
    }
  }

  private void fireAfterLibraryRemoved(Library library) {
    myDispatcher.getMulticaster().afterLibraryRemoved(library);
  }

  public void readExternal(Element element) throws InvalidDataException {
    myModel = new LibraryModel();
    myModel.readExternal(element);
  }

  public void writeExternal(Element element) throws WriteExternalException {
    myModel.writeExternal(element);
  }

  protected abstract LibraryOwner getLibraryOwner();

  @Deprecated
  @DeprecationInfo("Use ModifiableModel")
  public interface ModifiableModelEx extends ModifiableModel {
  }

  public class LibraryModel implements ModifiableModelEx {
    private final ArrayList<Library> myLibraries = new ArrayList<>();
    private boolean myWritable;

    private LibraryModel() {
      myWritable = false;
    }

    private LibraryModel(LibraryModel that) {
      myWritable = true;
      myLibraries.addAll(that.myLibraries);
    }

    @Override
    @RequiredWriteAction
    public void commit() {
      myWritable = false;
      LibraryTableBase.this.commit(this);
    }

    @Override
    public Iterator<Library> getLibraryIterator() {
      return Collections.unmodifiableList(myLibraries).iterator();
    }

    @Override
    public @Nullable Library getLibraryByName(String name) {
      for (Library myLibrary : myLibraries) {
        LibraryImpl library = (LibraryImpl)myLibrary;
        if (Comparing.equal(name, library.getName())) return library;
      }
      String libraryPrefix = "library.";
      String libPath = System.getProperty(libraryPrefix + name);
      if (libPath != null) {
        LibraryImpl library = new LibraryImpl(name, null, LibraryTableBase.this, getLibraryOwner());
        library.addRoot(libPath, BinariesOrderRootType.ID);
        return library;
      }
      return null;
    }

    @Override
    public Library[] getLibraries() {
      return myLibraries.toArray(new Library[myLibraries.size()]);
    }

    private void assertWritable() {
      LOG.assertTrue(myWritable);
    }

    @Override
    public Library createLibrary(String name, @Nullable PersistentLibraryKind kind) {
      assertWritable();
      LibraryImpl library = new LibraryImpl(name, kind, LibraryTableBase.this, getLibraryOwner());
      myLibraries.add(library);
      return library;
    }

    @Override
    public void removeLibrary(Library library) {
      assertWritable();
      myLibraries.remove(library);
    }

    @Override
    public boolean isChanged() {
      if (!myWritable) return false;
      Set<Library> thisLibraries = new HashSet<>(myLibraries);
      Set<Library> thatLibraries = new HashSet<>(myModel.myLibraries);
      return !thisLibraries.equals(thatLibraries);
    }

    public void readExternal(Element element) {
      Map<String, Library> libraries = new HashMap<>();
      for (Library library : myLibraries) {
        libraries.put(library.getName(), library);
      }

      List libraryElements = element.getChildren(LibraryImpl.ELEMENT);
      for (Object libraryElement1 : libraryElements) {
        Element libraryElement = (Element)libraryElement1;
        LibraryImpl library = new LibraryImpl(LibraryTableBase.this, libraryElement, getLibraryOwner());
        if (library.getName() != null) {
          Library oldLibrary = libraries.get(library.getName());
          if (oldLibrary != null) {
            removeLibrary(oldLibrary);
          }

          myLibraries.add(library);
          fireLibraryAdded(library);
        }
        else {
          Disposer.dispose(library);
        }
      }
    }

    public void writeExternal(Element element) throws WriteExternalException {
      List<Library> libraries = ContainerUtil.findAll(myLibraries, library -> !library.isDisposed());

      // todo: do not sort if project is directory-based
      ContainerUtil.sort(libraries, (o1, o2) -> o1.getName().toLowerCase().compareTo(o2.getName().toLowerCase()));

      for (Library library : libraries) {
        if (library.getName() != null) {
          library.writeExternal(element);
        }
      }
    }
  }
}

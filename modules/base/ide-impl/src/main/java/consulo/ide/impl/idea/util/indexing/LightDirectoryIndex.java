/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.ide.impl.idea.util.indexing;

import consulo.application.Application;
import consulo.component.messagebus.MessageBusConnection;
import consulo.disposer.Disposable;
import consulo.util.collection.primitive.ints.ConcurrentIntObjectMap;
import consulo.util.collection.primitive.ints.IntMaps;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileWithId;
import consulo.virtualFileSystem.event.BulkFileListener;
import consulo.virtualFileSystem.event.VFileEvent;
import consulo.virtualFileSystem.fileType.FileTypeEvent;
import consulo.virtualFileSystem.fileType.FileTypeListener;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * This is a light version of DirectoryIndexImpl
 *
 * @author gregsh
 */
public final class LightDirectoryIndex<T> {
  private final T myDefValue;
  private final Consumer<BiConsumer<@Nullable VirtualFile, T>> myInitializer;
  /**
   * null when the index has to be filled again
   */
  private volatile @Nullable ConcurrentIntObjectMap<T> myInfoCache;
  private int myResetCount;

  /**
   * The index is filled by {@code initializer} on the first query, not here - the index is created by a service constructor,
   * which can run on the ui thread, and looking files up can mean reading the file system.
   *
   * @param initializer puts the directories with their values into the given consumer. No lock is held while it runs, so it can run in
   *                    several threads at once
   */
  public LightDirectoryIndex(Disposable parentDisposable, T defValue, Consumer<BiConsumer<@Nullable VirtualFile, T>> initializer) {
    myDefValue = defValue;
    myInitializer = initializer;
    MessageBusConnection connection = Application.get().getMessageBus().connect(parentDisposable);
    connection.subscribe(FileTypeListener.class, new FileTypeListener() {
      @Override
      public void fileTypesChanged(FileTypeEvent event) {
        resetIndex();
      }
    });

    connection.subscribe(BulkFileListener.class, new BulkFileListener() {
      @Override
      public void before(List<? extends VFileEvent> events) {
      }

      @Override
      public void after(List<? extends VFileEvent> events) {
        for (VFileEvent event : events) {
          VirtualFile file = event.getFile();
          if (file == null || file.isDirectory()) {
            resetIndex();
            break;
          }
        }
      }
    });
  }

  public synchronized void resetIndex() {
    myResetCount++;
    myInfoCache = null;
  }

  private synchronized int getResetCount() {
    return myResetCount;
  }

  private ConcurrentIntObjectMap<T> getInfoCache() {
    ConcurrentIntObjectMap<T> infoCache = myInfoCache;
    if (infoCache != null) {
      return infoCache;
    }

    int resetCount = getResetCount();
    ConcurrentIntObjectMap<T> filledCache = IntMaps.newConcurrentIntObjectHashMap();
    // the initializer can need a read lock. A write action waits for the ui thread, which can be here too, so nobody waits for this one
    myInitializer.accept((file, value) -> {
      if (file instanceof VirtualFileWithId) {
        cacheInfo(filledCache, file, value);
      }
    });

    synchronized (this) {
      if (resetCount == myResetCount) {
        myInfoCache = filledCache;
      }
    }
    return filledCache;
  }

  public T getInfoForFile(@Nullable VirtualFile file) {
    if (!(file instanceof VirtualFileWithId)) return myDefValue;
    ConcurrentIntObjectMap<T> infoCache = getInfoCache();

    VirtualFile dir;
    if (!file.isDirectory()) {
      T info = infoCache.get(getId(file));
      if (info != null) {
        return info;
      }
      dir = file.getParent();
    }
    else {
      dir = file;
    }

    int count = 0;
    for (VirtualFile root = dir; root != null; root = root.getParent()) {
      if (++count > 1000) {
        throw new IllegalStateException("Possible loop in tree, started at " + dir.getName());
      }
      T info = infoCache.get(getId(root));
      if (info != null) {
        if (!dir.equals(root)) {
          cacheInfos(infoCache, dir, root, info);
        }
        return info;
      }
    }

    return cacheInfos(infoCache, dir, null, myDefValue);
  }

  private static <T> T cacheInfos(ConcurrentIntObjectMap<T> infoCache, @Nullable VirtualFile dir, @Nullable VirtualFile stopAt, T info) {
    while (dir != null) {
      cacheInfo(infoCache, dir, info);
      if (dir.equals(stopAt)) {
        break;
      }
      dir = dir.getParent();
    }
    return info;
  }

  private static <T> void cacheInfo(ConcurrentIntObjectMap<T> infoCache, VirtualFile file, T info) {
    infoCache.put(getId(file), info);
  }

  private static int getId(VirtualFile file) {
    return ((VirtualFileWithId)file).getId();
  }
}

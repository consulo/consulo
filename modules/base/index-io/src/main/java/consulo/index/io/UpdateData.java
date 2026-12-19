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
package consulo.index.io;

import consulo.index.io.forward.InputDataDiffBuilder;
import consulo.index.io.forward.KeyValueUpdateProcessor;
import consulo.index.io.forward.RemovedKeyProcessor;
import consulo.util.lang.function.ThrowingRunnable;
import consulo.util.lang.function.ThrowingSupplier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.Map;

public class UpdateData<Key, Value> extends AbstractUpdateData<Key, Value> {
  private final Map<Key, Value> myNewData;
  private final ThrowingSupplier<InputDataDiffBuilder<Key, Value>, IOException> myCurrentDataEvaluator;
  private final IndexId<Key, Value> myIndexId;
  private final ThrowingRunnable<? extends IOException> myForwardIndexUpdate;

  public UpdateData(int inputId,
                    Map<Key, Value> newData,
                    ThrowingSupplier<InputDataDiffBuilder<Key, Value>, IOException> currentDataEvaluator,
                    IndexId<Key, Value> indexId,
                    @Nullable ThrowingRunnable<? extends IOException> forwardIndexUpdate) {
    super(inputId);
    myNewData = newData;
    myCurrentDataEvaluator = currentDataEvaluator;
    myIndexId = indexId;
    myForwardIndexUpdate = forwardIndexUpdate;
  }

  @Override
  protected boolean iterateKeys(KeyValueUpdateProcessor<? super Key, ? super Value> addProcessor,
                                KeyValueUpdateProcessor<? super Key, ? super Value> updateProcessor,
                                RemovedKeyProcessor<? super Key> removeProcessor) throws StorageException {
    InputDataDiffBuilder<Key, Value> currentData;
    try {
      currentData = getCurrentDataEvaluator().getWithException();
    }
    catch (IOException e) {
      throw new StorageException(e);
    }
    return currentData.differentiate(myNewData, addProcessor, updateProcessor, removeProcessor);
  }

  @Override
  public boolean newDataIsEmpty() {
    return myNewData.isEmpty();
  }

  
  protected ThrowingSupplier<InputDataDiffBuilder<Key, Value>, IOException> getCurrentDataEvaluator() {
    return myCurrentDataEvaluator;
  }

  @Override
  protected void updateForwardIndex() throws IOException {
    if (myForwardIndexUpdate != null) {
      myForwardIndexUpdate.runWithException();
    }
  }

  @Override
  public String toString() {
    return myIndexId + "," + getClass().getName();
  }
}

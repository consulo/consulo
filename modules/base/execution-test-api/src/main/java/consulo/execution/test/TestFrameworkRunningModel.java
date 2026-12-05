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
package consulo.execution.test;

import consulo.disposer.Disposable;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The model of a test run as the frontend in use shows it: the tests of the run and which of them is selected.
 *
 * @author anna
 * @since 2007-05-25
 */
public interface TestFrameworkRunningModel extends Disposable {
  Key<TestFrameworkRunningModel> KEY = Key.create("testFrameworkModel.dataId");

  TestConsoleProperties getProperties();

  void setFilter(Filter filter);

  boolean isRunning();

  boolean hasTestSuites();

  AbstractTestProxy getRoot();

  /**
   * @return the test selected in the tree of the tests, or null if none is
   */
  @Nullable AbstractTestProxy getSelectedTest();

  /**
   * @param listener is told the newly selected test (or null) each time the selection of the tree of the tests changes
   */
  void addSelectionListener(Consumer<@Nullable AbstractTestProxy> listener, Disposable parentDisposable);

  void selectAndNotify(AbstractTestProxy testProxy);
}

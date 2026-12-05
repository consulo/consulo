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
package consulo.desktop.awt.execution.test;

import consulo.disposer.Disposer;
import consulo.execution.test.TestFrameworkRunningModel;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.awt.tree.TreeUtil;

import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.util.function.Supplier;

public class TestTreeExpander implements TreeExpander {
  private final Supplier<@Nullable JTree> myTree;
  private @Nullable TestFrameworkRunningModel myModel;

  public TestTreeExpander(Supplier<@Nullable JTree> tree) {
    myTree = tree;
  }

  public void setModel(TestFrameworkRunningModel model) {
    myModel = model;
    Disposer.register(model, () -> myModel = null);
  }

  @Override
  public void expandAll() {
    JTree treeView = myTree.get();
    if (treeView == null) {
      return;
    }
    for (int i = 0; i < treeView.getRowCount(); i++)
      treeView.expandRow(i);
  }

  @Override
  public boolean canExpand() {
    return treeHasMoreThanOneLevel();
  }

  @Override
  public void collapseAll() {
    JTree treeView = myTree.get();
    if (treeView == null) {
      return;
    }
    TreeUtil.collapseAll(treeView, 1);
  }

  @Override
  public boolean canCollapse() {
    return treeHasMoreThanOneLevel();
  }

  private boolean treeHasMoreThanOneLevel() {
    return myModel != null && myModel.hasTestSuites();
  }
}

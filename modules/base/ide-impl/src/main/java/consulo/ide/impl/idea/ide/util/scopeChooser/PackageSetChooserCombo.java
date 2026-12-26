/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.ide.impl.idea.ide.util.scopeChooser;

import consulo.content.scope.NamedScope;
import consulo.content.scope.PackageSet;
import consulo.disposer.Disposable;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.wolfAnalyzer.ProblemScopeHolder;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.Component;
import consulo.ui.ex.awt.ComponentWithBrowseButton;
import consulo.ui.ex.awt.JBComboBoxTableCellEditorComponent;
import consulo.ui.ex.awt.ListCellRendererWrapper;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.UIAccess;
import consulo.ui.util.FormBuilder;
import consulo.ui.WidthAndHeight;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;

public class PackageSetChooserCombo extends ComponentWithBrowseButton<JComponent> {
  private static final Logger LOG = Logger.getInstance(PackageSetChooserCombo.class);

  private final Project myProject;

  public PackageSetChooserCombo(Project project, String preselect) {
    this(project, preselect, true, true);
  }

  public PackageSetChooserCombo(Project project, @Nullable String preselect, boolean enableBrowseButton, boolean useCombo) {
    super(useCombo ? new JComboBox() : new JBComboBoxTableCellEditorComponent(), null);
    myProject = project;

    final JComponent component = getChildComponent();
    if (component instanceof JComboBox) {
      component.setBorder(null);
    }

    if (enableBrowseButton) {
      addActionListener(new ActionListener() {
        @Override
        public void actionPerformed(ActionEvent e) {
          NamedScope scope;
          if (component instanceof JComboBox) {
            scope = (NamedScope)((JComboBox)component).getSelectedItem();
          }
          else {
            scope = (NamedScope)((JBComboBoxTableCellEditorComponent)component).getEditorValue();
          }
          if (scope instanceof NamedScope.UnnamedScope) {
            editUnnamedScope(scope);
          }
          else {
            EditScopesDialog dlg = EditScopesDialog.showDialog(myProject, scope.getName(), true);
            if (dlg.isOK()) {
              rebuild();
              NamedScope namedScope = dlg.getSelectedScope();
              if (namedScope != null) {
                selectScope(namedScope.getName());
              }
            }
          }
        }
      });
    } else {
      getButton().setVisible(false);
    }

    if (component instanceof JComboBox) {
      ((JComboBox)component).setRenderer(new ListCellRendererWrapper<NamedScope>() {
        @Override
        public void customize(JList list, NamedScope value, int index, boolean selected, boolean hasFocus) {
          setText(value == null ? "" : value.getName());
        }
      });
    }
    else {
      ((JBComboBoxTableCellEditorComponent)component).setToString(o -> o == null ? "" : ((NamedScope)o).getName());
    }

    rebuild();

    selectScope(preselect);
  }

  private void selectScope(String preselect) {
    JComponent component = getChildComponent();
    if (preselect != null) {
      if (component instanceof JComboBox) {
        DefaultComboBoxModel model = (DefaultComboBoxModel)((JComboBox)component).getModel();
        for (int i = 0; i < model.getSize(); i++) {
          NamedScope descriptor = (NamedScope)model.getElementAt(i);
          if (preselect.equals(descriptor.getName())) {
            ((JComboBox)component).setSelectedIndex(i);
            break;
          }
        }
      }
      else {
        Object[] options = ((JBComboBoxTableCellEditorComponent)component).getOptions();
        for (Object option : options) {
          NamedScope descriptor = (NamedScope)option;
          if (preselect.equals(descriptor.getName())) {
            ((JBComboBoxTableCellEditorComponent)component).setDefaultValue(descriptor);
            break;
          }
        }
      }
    }
  }

  private void rebuild() {
    JComponent component = getChildComponent();
    NamedScope[] model = createModel();
    if (component instanceof JComboBox) {
      ((JComboBox)component).setModel(new DefaultComboBoxModel(model));
    }
    else {
      ((JBComboBoxTableCellEditorComponent)component).setOptions(model);
    }
  }

  protected NamedScope[] createModel() {
    Collection<NamedScope> model = new ArrayList<NamedScope>();
    DependencyValidationManager manager = DependencyValidationManager.getInstance(myProject);
    model.addAll(Arrays.asList(manager.getScopes()));
    for (PackageSet unnamedScope : manager.getUnnamedScopes().values()) {
      model.add(new NamedScope.UnnamedScope(unnamedScope));
    }
    model.remove(myProject.getInstance(ProblemScopeHolder.class).getProblemsScope());
    return model.toArray(new NamedScope[model.size()]);
  }

  public @Nullable NamedScope getSelectedScope() {
    JComponent component = getChildComponent();
    if (component instanceof JComboBox) {
      int idx = ((JComboBox)component).getSelectedIndex();
      if (idx < 0) return null;
      return (NamedScope)((JComboBox)component).getSelectedItem();
    }
    else {
      return (NamedScope)((JBComboBoxTableCellEditorComponent)component).getEditorValue();
    }
  }

  @RequiredUIAccess
  private void editUnnamedScope(NamedScope scope) {
    EditUnnamedScopeDialogDescriptor descriptor = new EditUnnamedScopeDialogDescriptor(myProject, scope.getValue());
    myProject.getApplication().getInstance(DialogService.class)
      .build(TargetAWT.wrap(this), descriptor)
      .showAsync()
      .whenCompleteAsync((value, error) -> {
        if (error != null) {
          return;
        }

        Map<String, PackageSet> unnamedScopes = DependencyValidationManager.getInstance(myProject).getUnnamedScopes();
        PackageSet packageSet = scope.getValue();
        LOG.assertTrue(packageSet != null);
        unnamedScopes.remove(packageSet.getText());
        PackageSet editedScope = descriptor.getScope();
        if (editedScope != null) {
          unnamedScopes.put(editedScope.getText(), editedScope);
        }
        rebuild();
        if (editedScope != null) {
          selectScope(editedScope.getText());
        }
      }, UIAccess.current());
  }

  private static class EditUnnamedScopeDialogDescriptor extends DialogDescriptor {
    private final Project myProject;
    private @Nullable PackageSet myScope;

    private EditUnnamedScopeDialogDescriptor(Project project, @Nullable PackageSet scope) {
      super(IdeLocalize.scopesDisplayName());
      myProject = project;
      myScope = scope;
    }

    @Override
    public WidthAndHeight getInitialSize() {
      return WidthAndHeight.ofPixel(700, 500);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
      ScopeEditorPanel panel = new ScopeEditorPanel(myProject, DependencyValidationManager.getInstance(myProject), uiDisposable);
      panel.setScope(myScope);
      panel.setScopeListener(scope -> myScope = scope);
      return panel.createComponent(FormBuilder.create());
    }

    private @Nullable PackageSet getScope() {
      return myScope;
    }
  }
}

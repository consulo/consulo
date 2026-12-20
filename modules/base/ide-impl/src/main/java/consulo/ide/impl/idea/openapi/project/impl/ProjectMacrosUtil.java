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
package consulo.ide.impl.idea.openapi.project.impl;

import consulo.application.Application;
import consulo.application.ApplicationManager;
import consulo.application.macro.PathMacros;
import consulo.ide.impl.idea.openapi.options.ex.SingleConfigurableEditor;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.localize.ProjectLocalize;
import consulo.project.util.WaitForProgressToShow;
import consulo.ui.ModalityState;
import consulo.util.lang.StringUtil;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/**
 * @author anna
 * @since 2007-09-25
 */
public class ProjectMacrosUtil {
  private static final Logger LOG = Logger.getInstance(ProjectMacrosUtil.class);

  private ProjectMacrosUtil() {
  }

  public static boolean showMacrosConfigurationDialog(Project project, Collection<String> undefinedMacros) {
    LocalizeValue text = ProjectLocalize.projectLoadUndefinedPathVariablesMessage();
    Application application = ApplicationManager.getApplication();
    if (application.isHeadlessEnvironment() || application.isUnitTestMode()) {
      throw new RuntimeException(text + ": " + StringUtil.join(undefinedMacros, ", "));
    }
    UndefinedMacrosConfigurable configurable = new UndefinedMacrosConfigurable(text.get(), undefinedMacros);
    SingleConfigurableEditor editor = new SingleConfigurableEditor(project, configurable);
    editor.show();
    return editor.isOK();
  }

  public static boolean checkNonIgnoredMacros(Project project, Set<String> usedMacros) {
    PathMacros pathMacros = PathMacros.getInstance();
    for (Iterator<String> iterator = usedMacros.iterator(); iterator.hasNext(); ) {
      if (pathMacros.isIgnoredMacroName(iterator.next())) {
        iterator.remove();
      }
    }
    return checkMacros(project, usedMacros);
  }

  public static boolean checkMacros(Project project, Set<String> usedMacros) {
    Set<String> defined = getDefinedMacros();
    usedMacros.removeAll(defined);

    // try to lookup values in System properties
    String pathMacroSystemPrefix = "path.macro.";
    for (Iterator it = usedMacros.iterator(); it.hasNext(); ) {
      String macro = (String)it.next();
      String value = System.getProperty(pathMacroSystemPrefix + macro, null);
      if (value != null) {
        Application.get().runWriteAction(() -> PathMacros.getInstance().setMacro(macro, value));
        it.remove();
      }
    }

    if (usedMacros.isEmpty()) {
      return true; // all macros in configuration files are defined
    }

    // there are undefined macros, need to define them before loading components
    boolean[] result = new boolean[1];

    Runnable r = () -> result[0] = showMacrosConfigurationDialog(project, usedMacros);

    WaitForProgressToShow.runOrInvokeAndWaitAboveProgress(r, ModalityState.nonModal());
    return result[0];
  }

  public static Set<String> getDefinedMacros() {
    PathMacros pathMacros = PathMacros.getInstance();

    Set<String> definedMacros = new HashSet<>(pathMacros.getUserMacroNames());
    definedMacros.addAll(pathMacros.getSystemMacroNames());
    definedMacros = Collections.unmodifiableSet(definedMacros);
    return definedMacros;
  }
}
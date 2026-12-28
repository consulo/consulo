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
package consulo.language.codeStyle.impl.internal;

import consulo.component.persist.scheme.SchemeManager;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSchemes;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import consulo.language.codeStyle.ui.setting.CodeStyleSchemesModel;
import consulo.language.codeStyle.ui.setting.CodeStyleSchemesModelListener;
import consulo.project.Project;
import consulo.proxy.EventDispatcher;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ContainerUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class CodeStyleSchemesModelImpl implements CodeStyleSchemesModel {
  private final List<CodeStyleScheme> mySchemes = new ArrayList<CodeStyleScheme>();
  private CodeStyleScheme myGlobalSelected;
  private final CodeStyleSchemeImpl myProjectScheme;
  // to know whether the settings of the project were changed when it had none
  private final CodeStyleSchemeState myInitialProjectState;
  private final CodeStyleScheme myDefault;
  private final Map<CodeStyleScheme, CodeStyleSettings> mySettingsToClone = new HashMap<CodeStyleScheme, CodeStyleSettings>();
  // their copies are applied as a whole, there is not a page for everything in them
  private final Set<CodeStyleScheme> myReplacedSchemes = new HashSet<>();
  private Runnable myPagesSaver = () -> {
  };

  private final EventDispatcher<CodeStyleSchemesModelListener> myDispatcher = EventDispatcher.create(CodeStyleSchemesModelListener.class);
  private final Project myProject;
  private boolean myUsePerProjectSettings;

  public static final String PROJECT_SCHEME_NAME = "Project";

  public CodeStyleSchemesModelImpl(Project project) {
    myProject = project;
    myProjectScheme = new CodeStyleSchemeImpl(PROJECT_SCHEME_NAME, false, CodeStyleSchemes.getInstance().getDefaultScheme());
    myInitialProjectState = myProjectScheme.getCodeStyleSettings().getState();
    reset();
    myDefault = CodeStyleSchemes.getInstance().getDefaultScheme();
  }

  @Override
  public void selectScheme(CodeStyleScheme selected, @Nullable Object source) {
    if (myGlobalSelected != selected && selected != myProjectScheme) {
      myGlobalSelected = selected;
      myDispatcher.getMulticaster().currentSchemeChanged(source);
    }
  }

  @Override
  public void addScheme(CodeStyleScheme newScheme, boolean changeSelection) {
    mySchemes.add(newScheme);
    myDispatcher.getMulticaster().schemeListChanged();
    if (changeSelection) {
      selectScheme(newScheme, this);
    }
  }

  @Override
  public void removeScheme(CodeStyleScheme scheme) {
    mySchemes.remove(scheme);
    boolean selected = myGlobalSelected == scheme;
    if (selected) {
      myGlobalSelected = myDefault;
    }
    myDispatcher.getMulticaster().schemeListChanged();
    if (selected) {
      myDispatcher.getMulticaster().currentSchemeChanged(this);
    }
  }

  /**
   * @param pagesSaver writes what the pages show into the copies of the schemes
   */
  public void setPagesSaver(@RequiredUIAccess Runnable pagesSaver) {
    myPagesSaver = pagesSaver;
  }

  /**
   * @return the copy the pages of the settings change. It is the same one until the settings are closed
   */

  public CodeStyleSettings getCloneSettings(CodeStyleScheme scheme) {
    if (!mySettingsToClone.containsKey(scheme)) {
      mySettingsToClone.put(scheme, scheme.getCodeStyleSettings().clone());
    }
    return mySettingsToClone.get(scheme);
  }

  @Override
  
  public CodeStyleScheme getSelectedScheme(){
    if (myUsePerProjectSettings) {
      return myProjectScheme;
    }
    return myGlobalSelected;
  }

  @Override
  public void addListener(CodeStyleSchemesModelListener listener) {
    myDispatcher.addListener(listener);
  }

  public List<CodeStyleScheme> getSchemes() {
    return Collections.unmodifiableList(mySchemes);
  }

  public void reset() {
    myUsePerProjectSettings = getProjectSettings().USE_PER_PROJECT_SETTINGS;

    CodeStyleScheme[] allSchemes = CodeStyleSchemes.getInstance().getSchemes();
    mySchemes.clear();
    ContainerUtil.addAll(mySchemes, allSchemes);
    myGlobalSelected = CodeStyleSchemes.getInstance().findPreferredScheme(getProjectSettings().PREFERRED_PROJECT_CODE_STYLE);

    CodeStyleSettings perProjectSettings = getProjectSettings().PER_PROJECT_SETTINGS;
    if (perProjectSettings != null) {
      myProjectScheme.setCodeStyleSettings(perProjectSettings);
    }
    updateClones();

    myDispatcher.getMulticaster().schemeListChanged();
    myDispatcher.getMulticaster().currentSchemeChanged(this);

  }

  private void updateClones() {
    myReplacedSchemes.clear();
    mySettingsToClone.keySet().removeIf(scheme -> scheme != myProjectScheme && !mySchemes.contains(scheme));
    mySettingsToClone.forEach((scheme, clone) -> clone.copyFrom(scheme.getCodeStyleSettings()));
  }

  @Override
  public boolean isUsePerProjectSettings() {
    return myUsePerProjectSettings;
  }

  @Override
  public Project getProject() {
    return myProject;
  }

  /**
   * Updates 'use per-project settings' value within the current model and optionally at the project settings.
   *
   * @param usePerProjectSettings  defines whether 'use per-project settings' are in use
   * @param commit                 flag that defines if current project settings should be applied as well
   */
  @Override
  public void setUsePerProjectSettings(boolean usePerProjectSettings, boolean commit) {
    if (commit) {
      CodeStyleSettingsManager projectSettings = getProjectSettings();
      projectSettings.USE_PER_PROJECT_SETTINGS = usePerProjectSettings;
      storeProjectScheme(projectSettings, usePerProjectSettings);
    }

    if (myUsePerProjectSettings != usePerProjectSettings) {
      myUsePerProjectSettings = usePerProjectSettings;
      myDispatcher.getMulticaster().usePerProjectSettingsOptionChanged();
      myDispatcher.getMulticaster().currentSchemeChanged(this);
    }
  }

  private CodeStyleSettingsManager getProjectSettings() {
    return CodeStyleSettingsManager.getInstance(myProject);
  }

  public boolean isSchemeListModified() {
    CodeStyleSchemes schemes = CodeStyleSchemes.getInstance();
    if (getProjectSettings().USE_PER_PROJECT_SETTINGS != myUsePerProjectSettings) return true;
    if (!myUsePerProjectSettings &&
        getSelectedScheme() != schemes.findPreferredScheme(getProjectSettings().PREFERRED_PROJECT_CODE_STYLE)) {
      return true;
    }
    for (CodeStyleScheme scheme : myReplacedSchemes) {
      if (!getCloneSettings(scheme).getState().hasSameSettings(scheme.getCodeStyleSettings().getState())) {
        return true;
      }
    }
    Set<CodeStyleScheme> configuredSchemesSet = new HashSet<CodeStyleScheme>(getSchemes());
    Set<CodeStyleScheme> savedSchemesSet = new HashSet<CodeStyleScheme>(Arrays.asList(schemes.getSchemes()));
    return !configuredSchemesSet.equals(savedSchemesSet);
  }

  /**
   * Writes the schemes which were replaced as a whole, before the pages write what was changed in them.
   */
  public void applyReplacedSchemes() {
    for (CodeStyleScheme scheme : myReplacedSchemes) {
      scheme.getCodeStyleSettings().copyFrom(getCloneSettings(scheme));
    }
  }

  /**
   * A project which uses a scheme of the IDE gets no settings of its own.
   */
  private void storeProjectScheme(CodeStyleSettingsManager projectSettings, boolean used) {
    CodeStyleSettings settings = myProjectScheme.getCodeStyleSettings();
    if (used || projectSettings.PER_PROJECT_SETTINGS != null || !settings.getState().hasSameSettings(myInitialProjectState)) {
      projectSettings.PER_PROJECT_SETTINGS = settings;
    }
  }

  public void apply() {
    CodeStyleSettingsManager projectSettingsManager = getProjectSettings();
    projectSettingsManager.USE_PER_PROJECT_SETTINGS = myUsePerProjectSettings;
    projectSettingsManager.PREFERRED_PROJECT_CODE_STYLE =
            myUsePerProjectSettings || myGlobalSelected == null ? null : myGlobalSelected.getName();
    storeProjectScheme(projectSettingsManager, myUsePerProjectSettings);
    CodeStyleScheme[] savedSchemes = CodeStyleSchemes.getInstance().getSchemes();
    Set<CodeStyleScheme> savedSchemesSet = new HashSet<CodeStyleScheme>(Arrays.asList(savedSchemes));
    List<CodeStyleScheme> configuredSchemes = getSchemes();

    for (CodeStyleScheme savedScheme : savedSchemes) {
      if (!configuredSchemes.contains(savedScheme)) {
        CodeStyleSchemes.getInstance().deleteScheme(savedScheme);
      }
    }

    for (CodeStyleScheme configuredScheme : configuredSchemes) {
      if (!savedSchemesSet.contains(configuredScheme)) {
        CodeStyleSchemes.getInstance().addScheme(configuredScheme);
      }
    }

    CodeStyleSchemes.getInstance().setCurrentScheme(myGlobalSelected);

    // the pages stay open after 'Apply'
    updateClones();

    projectSettingsManager.notifyCodeStyleSettingsChanged();
  }

  static SchemeManager<CodeStyleScheme, CodeStyleSchemeImpl> getSchemesManager() {
    return ((CodeStyleSchemesImpl) CodeStyleSchemes.getInstance()).getSchemeManager();
  }

  @Override
  public void fireCurrentSettingsChanged() {
    myDispatcher.getMulticaster().currentSettingsChanged();
  }

  @Override
  public void fireSchemeChanged(CodeStyleScheme scheme) {
    myDispatcher.getMulticaster().schemeChanged(scheme);
  }

  @Override
  public CodeStyleScheme getSelectedGlobalScheme() {
    return myGlobalSelected;
  }

  @Override
  public void copyToProject(CodeStyleScheme selectedScheme) {
    myPagesSaver.run();
    replaceSettings(myProjectScheme, getCloneSettings(selectedScheme));
  }

  private void replaceSettings(CodeStyleScheme scheme, CodeStyleSettings settings) {
    getCloneSettings(scheme).copyFrom(settings);
    myReplacedSchemes.add(scheme);
    myDispatcher.getMulticaster().schemeChanged(scheme);
  }

  /**
   * As everything else it is only applied together with the settings.
   */
  public void restoreDefaults(CodeStyleScheme scheme) {
    replaceSettings(scheme, CodeStyleSettings.getDefaults());
  }

  /**
   * @return whether the scheme differs from the defaults, with the changes which are not applied yet
   */
  public boolean differsFromDefaults(CodeStyleScheme scheme) {
    myPagesSaver.run();
    return !getCloneSettings(scheme).getState().hasSameSettings(CodeStyleSettings.getDefaults().getState());
  }

  public CodeStyleScheme renameScheme(CodeStyleScheme scheme, String name) {
    CodeStyleScheme newScheme = createNewScheme(name, scheme);
    mySchemes.remove(scheme);
    mySchemes.add(newScheme);
    boolean selected = myGlobalSelected == scheme;
    if (selected) {
      myGlobalSelected = newScheme;
    }
    myDispatcher.getMulticaster().schemeListChanged();
    if (selected) {
      myDispatcher.getMulticaster().currentSchemeChanged(this);
    }
    return newScheme;
  }

  @Override
  public CodeStyleScheme exportProjectScheme(String name) {
    CodeStyleScheme newScheme = createNewScheme(name, myProjectScheme);
    addScheme(newScheme, false);

    return newScheme;
  }

  @Override
  public CodeStyleScheme createNewScheme(String preferredName, CodeStyleScheme parentScheme) {
    String name;
    if (preferredName == null) {
      if (parentScheme == null) throw new IllegalArgumentException("parentScheme must not be null");
      // Generate using parent name
      name = null;
      for (int i = 1; name == null; i++) {
        String currName = parentScheme.getName() + " (" + i + ")";
        if (findSchemeByName(currName) == null) {
          name = currName;
        }
      }
    }
    else {
      name = null;
      for (int i = 0; name == null; i++) {
        String currName = i == 0 ? preferredName : preferredName + " (" + i + ")";
        if (findSchemeByName(currName) == null) {
          name = currName;
        }
      }
    }

    CodeStyleSchemeImpl newScheme = new CodeStyleSchemeImpl(name, false, parentScheme);
    if (parentScheme != null) {
      // with the changes which are not applied yet
      myPagesSaver.run();
      newScheme.getCodeStyleSettings().copyFrom(getCloneSettings(parentScheme));
    }
    return newScheme;
  }

  private @Nullable CodeStyleScheme findSchemeByName(String name) {
    for (CodeStyleScheme scheme : mySchemes) {
      if (name.equals(scheme.getName())) return scheme;
    }
    return null;
  }

  @Override
  public CodeStyleScheme getProjectScheme() {
    return myProjectScheme;
  }

  @Override
  public boolean isProjectScheme(CodeStyleScheme scheme) {
    return myProjectScheme == scheme;
  }

  @Override
  public List<CodeStyleScheme> getAllSortedSchemes() {
    List<CodeStyleScheme> schemes = new ArrayList<CodeStyleScheme>();
    schemes.addAll(getSchemes());
    schemes.add(myProjectScheme);
    Collections.sort(schemes, (s1, s2) -> {
      if (isProjectScheme(s1)) return -1;
      if (isProjectScheme(s2)) return 1;
      if (s1.isDefault()) return -1;
      if (s2.isDefault()) return 1;
      return s1.getName().compareToIgnoreCase(s2.getName());
    });
    return schemes;
  }
}

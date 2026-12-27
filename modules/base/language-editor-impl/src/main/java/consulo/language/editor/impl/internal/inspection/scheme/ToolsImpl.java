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
package consulo.language.editor.impl.internal.inspection.scheme;

import consulo.colorScheme.TextAttributesKey;
import consulo.content.internal.scope.AllScopeHolder;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.content.scope.PackageSet;
import consulo.language.editor.impl.internal.inspection.state.InspectionScopeState;
import consulo.language.editor.impl.internal.inspection.state.InspectionToolOptions;
import consulo.language.editor.impl.internal.inspection.state.InspectionToolOptionsState;
import consulo.language.editor.impl.internal.inspection.state.InspectionToolSettingsState;
import consulo.language.editor.inspection.scheme.*;
import consulo.language.editor.internal.inspection.ScopeToolState;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.editor.rawHighlight.SeverityRegistrar;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.util.lang.Comparing;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * @author anna
 * @since 2009-04-15
 */
public class ToolsImpl implements Tools {
  private final String myShortName;
  private final ScopeToolState myDefaultState;
  private List<ScopeToolState> myTools;
  private boolean myEnabled;

  public ToolsImpl(InspectionToolWrapper toolWrapper,
                   HighlightDisplayLevel level,
                   boolean enabled,
                   boolean enabledByDefault) {
    this(toolWrapper.getShortName(),
         new ScopeToolState(AllScopeHolder.getInstance().getAllScope(), toolWrapper, enabledByDefault, level),
         null,
         enabled);
  }

  @TestOnly
  public ToolsImpl(InspectionToolWrapper toolWrapper, HighlightDisplayLevel level, boolean enabled) {
    this(toolWrapper, level, enabled, enabled);
  }

  private ToolsImpl(String shortName,
                    ScopeToolState defaultState,
                    @Nullable List<ScopeToolState> tools,
                    boolean enabled) {
    myShortName = shortName;
    myDefaultState = defaultState;
    myTools = tools;
    myEnabled = enabled;
  }

  public ScopeToolState addTool(NamedScope scope,
                                InspectionToolWrapper toolWrapper,
                                boolean enabled,
                                HighlightDisplayLevel level) {
    return insertTool(scope, toolWrapper, enabled, level, myTools != null ? myTools.size() : 0);
  }

  public ScopeToolState prependTool(NamedScope scope,
                                    InspectionToolWrapper toolWrapper,
                                    boolean enabled,
                                    HighlightDisplayLevel level) {
    return insertTool(scope, toolWrapper, enabled, level, 0);
  }

  public ScopeToolState addTool(String scopeName,
                                InspectionToolWrapper toolWrapper,
                                boolean enabled,
                                HighlightDisplayLevel level) {
    return insertTool(new ScopeToolState(scopeName, toolWrapper, enabled, level), myTools != null ? myTools.size() : 0);
  }

  private ScopeToolState insertTool(NamedScope scope,
                                    InspectionToolWrapper toolWrapper,
                                    boolean enabled,
                                    HighlightDisplayLevel level,
                                    int idx) {
    return insertTool(new ScopeToolState(scope, toolWrapper, enabled, level), idx);
  }

  private ScopeToolState insertTool(ScopeToolState scopeToolState, int idx) {
    if (myTools == null) {
      myTools = new ArrayList<>();
      if (scopeToolState.isEnabled()) {
        setEnabled(true);
      }
    }
    myTools.add(idx, scopeToolState);
    return scopeToolState;
  }

  @Override
  public InspectionToolWrapper getInspectionTool(PsiElement element) {
    if (myTools != null) {
      PsiFile containingFile = element == null ? null : element.getContainingFile();
      Project project = containingFile == null ? null : containingFile.getProject();
      for (ScopeToolState state : myTools) {
        if (element == null) {
          return state.getTool();
        }
        NamedScope scope = state.getScope(project);
        if (scope != null) {
          PackageSet packageSet = scope.getValue();
          if (packageSet != null) {
            if (containingFile != null && packageSet.contains(containingFile.getVirtualFile(),
                                                              project,
                                                              DependencyValidationManager.getInstance(project))) {
              return state.getTool();
            }
          }
        }
      }

    }
    return myDefaultState.getTool();
  }

  public @Nullable TextAttributesKey getAttributesKey(PsiElement element) {
    return getInspectionTool(element).getDefaultEditorAttributes();
  }

  @Override
  public String getShortName() {
    return myShortName;
  }

  public List<InspectionToolWrapper> getAllTools() {
    List<InspectionToolWrapper> result = new ArrayList<>();
    for (ScopeToolState state : getTools()) {
      InspectionToolWrapper toolWrapper = state.getTool();
      result.add(toolWrapper);
    }
    return result;
  }

  public InspectionToolSettingsState writeState() {
    InspectionToolSettingsState state = new InspectionToolSettingsState();
    write(myDefaultState, state);
    state.enabled = myEnabled;
    state.enabledByDefault = myDefaultState.isEnabled() == myEnabled ? null : myDefaultState.isEnabled();
    if (myTools != null) {
      state.scopes = new ArrayList<>();
      for (ScopeToolState scope : myTools) {
        InspectionScopeState scopeState = new InspectionScopeState();
        scopeState.name = scope.getScopeId();
        write(scope, scopeState);
        state.scopes.add(scopeState);
      }
    }
    return state;
  }

  private static void write(ScopeToolState scope, InspectionToolOptionsState state) {
    state.enabled = scope.isEnabled();
    state.level = scope.getLevel().getName();
    InspectionToolOptions.write(scope.getTool(), state);
  }

  /**
   * @return {@code false} if something of the state is not known here, a level of a plugin which is not installed for example
   */
  boolean readState(InspectionToolSettingsState state, BaseInspectionProfileManager profileManager) {
    SeverityRegistrar registrar = profileManager.getOwnSeverityRegistrar();
    HighlightDisplayLevel level = findLevel(state.level, registrar);
    boolean complete = level != null || state.level == null;
    if (level == null || level == HighlightDisplayLevel.DO_NOT_SHOW) {//from old profiles
      level = HighlightDisplayLevel.WARNING;
    }
    boolean enabled = Boolean.TRUE.equals(state.enabled);
    myDefaultState.setLevel(level);
    myDefaultState.setEnabled(state.enabledByDefault == null ? enabled : state.enabledByDefault);

    if (state.scopes != null) {
      NamedScopesHolder scopesHolder = profileManager.getScopesManager();
      for (InspectionScopeState scopeState : state.scopes) {
        String scopeName = scopeState.name;
        if (scopeName == null) {
          continue;
        }
        InspectionToolWrapper tool = myDefaultState.getTool().createCopy();
        complete &= InspectionToolOptions.read(tool, scopeState);
        HighlightDisplayLevel readLevel = findLevel(scopeState.level, registrar);
        complete &= readLevel != null || scopeState.level == null;
        HighlightDisplayLevel scopeLevel = Objects.requireNonNullElse(readLevel, level);
        boolean enabledInScope = Boolean.TRUE.equals(scopeState.enabled);
        NamedScope scope = scopesHolder == null ? null : scopesHolder.getScope(scopeName);
        if (scope != null) {
          addTool(scope, tool, enabledInScope, scopeLevel);
        }
        else {
          addTool(scopeName, tool, enabledInScope, scopeLevel);
        }
      }
    }

    complete &= InspectionToolOptions.read(myDefaultState.getTool(), state);
    myEnabled = enabled;
    return complete;
  }

  private static @Nullable HighlightDisplayLevel findLevel(@Nullable String name, SeverityRegistrar registrar) {
    return name == null ? null : HighlightDisplayLevel.find(registrar.getSeverity(name));
  }

  /**
   * @param dependencies gets for every scope the ones which come after it
   */
  static void collectScopeOrder(InspectionToolSettingsState state, Map<String, List<String>> dependencies) {
    if (state.scopes == null) {
      return;
    }
    List<String> scopeNames = new ArrayList<>();
    for (InspectionScopeState scope : state.scopes) {
      if (scope.name != null) {
        scopeNames.add(scope.name);
      }
    }
    for (int i = 0; i < scopeNames.size(); i++) {
      dependencies.computeIfAbsent(scopeNames.get(i), name -> new ArrayList<>()).addAll(scopeNames.subList(i + 1, scopeNames.size()));
    }
  }

  @Override
  public InspectionToolWrapper getTool() {
    if (myTools == null) return myDefaultState.getTool();
    return myTools.iterator().next().getTool();
  }

  @Override
  public List<ScopeToolState> getTools() {
    if (myTools == null) return Collections.singletonList(myDefaultState);
    List<ScopeToolState> result = new ArrayList<ScopeToolState>(myTools);
    result.add(myDefaultState);
    return result;
  }

  @Override
  public ScopeToolState getDefaultState() {
    return myDefaultState;
  }

  public void removeScope(int scopeIdx) {
    if (myTools != null && scopeIdx >= 0 && myTools.size() > scopeIdx) {
      myTools.remove(scopeIdx);
      checkToolsIsEmpty();
    }
  }

  public void removeScope(String scopeName) {
    if (myTools != null) {
      for (ScopeToolState tool : myTools) {
        if (scopeName.equals(tool.getScopeId())) {
          myTools.remove(tool);
          break;
        }
      }
      checkToolsIsEmpty();
    }
  }

  private void checkToolsIsEmpty() {
    if (myTools.isEmpty()) {
      myTools = null;
      setEnabled(myDefaultState.isEnabled());
    }
  }

  public void removeAllScopes() {
    myTools = null;
  }

  public void setScope(int idx, NamedScope namedScope) {
    if (myTools != null && myTools.size() > idx && idx >= 0) {
      ScopeToolState scopeToolState = myTools.get(idx);
      InspectionToolWrapper toolWrapper = scopeToolState.getTool();
      myTools.remove(idx);
      myTools.add(idx, new ScopeToolState(namedScope, toolWrapper, scopeToolState.isEnabled(), scopeToolState.getLevel()));
    }
  }

  public void moveScope(int idx, int dir) {
    if (myTools != null && idx >= 0 && idx < myTools.size() && idx + dir >= 0 && idx + dir < myTools.size()) {
      ScopeToolState state = myTools.get(idx);
      myTools.set(idx, myTools.get(idx + dir));
      myTools.set(idx + dir, state);
    }
  }

  public boolean isEnabled(NamedScope namedScope, Project project) {
    if (!myEnabled) return false;
    if (namedScope != null && myTools != null) {
      for (ScopeToolState state : myTools) {
        if (Comparing.equal(namedScope, state.getScope(project))) return state.isEnabled();
      }
    }
    return myDefaultState.isEnabled();
  }

  public HighlightDisplayLevel getLevel(PsiElement element) {
    if (myTools == null || element == null) return myDefaultState.getLevel();
    Project project = element.getProject();
    DependencyValidationManager manager = DependencyValidationManager.getInstance(project);
    for (ScopeToolState state : myTools) {
      NamedScope scope = state.getScope(project);
      PackageSet set = scope != null ? scope.getValue() : null;
      if (set != null && set.contains(element.getContainingFile().getVirtualFile(), project, manager)) {
        return state.getLevel();
      }
    }
    return myDefaultState.getLevel();
  }

  public HighlightDisplayLevel getLevel() {
    return myDefaultState.getLevel();
  }

  @Override
  public boolean isEnabled() {
    return myEnabled;
  }

  @Override
  public boolean isEnabled(PsiElement element) {
    if (!myEnabled) return false;
    if (myTools == null || element == null) return myDefaultState.isEnabled();
    Project project = element.getProject();
    DependencyValidationManager manager = DependencyValidationManager.getInstance(project);
    for (ScopeToolState state : myTools) {
      NamedScope scope = state.getScope(project);
      if (scope != null) {
        PackageSet set = scope.getValue();
        if (set != null && set.contains(element.getContainingFile().getVirtualFile(), project, manager)) {
          return state.isEnabled();
        }
      }
    }
    return myDefaultState.isEnabled();
  }

  @Override
  public @Nullable InspectionToolWrapper getEnabledTool(PsiElement element) {
    if (!myEnabled) return null;
    if (myTools == null || element == null) {
      return myDefaultState.isEnabled() ? myDefaultState.getTool() : null;
    }
    Project project = element.getProject();
    DependencyValidationManager manager = DependencyValidationManager.getInstance(project);
    for (ScopeToolState state : myTools) {
      NamedScope scope = state.getScope(project);
      if (scope != null) {
        PackageSet set = scope.getValue();
        if (set != null && set.contains(element.getContainingFile().getVirtualFile(), project, manager)) {
          return state.isEnabled() ? state.getTool() : null;
        }
      }
    }
    return myDefaultState.isEnabled() ? myDefaultState.getTool() : null;
  }

  public void setEnabled(boolean enabled) {
    myEnabled = enabled;
  }

  public void enableTool(NamedScope namedScope, Project project) {
    if (myTools != null) {
      for (ScopeToolState state : myTools) {
        if (Comparing.equal(state.getScope(project), namedScope)) {
          state.setEnabled(true);
        }
      }
    }
    setEnabled(true);
  }

  public void disableTool(NamedScope namedScope, Project project) {
    if (myTools != null) {
      for (ScopeToolState state : myTools) {
        if (Comparing.equal(state.getScope(project), namedScope)) {
          state.setEnabled(false);
        }
      }
    }
  }

  public void disableTool(PsiElement element) {
    Project project = element.getProject();
    DependencyValidationManager validationManager = DependencyValidationManager.getInstance(project);
    if (myTools != null) {
      for (ScopeToolState state : myTools) {
        NamedScope scope = state.getScope(project);
        if (scope != null) {
          PackageSet packageSet = scope.getValue();
          if (packageSet != null && packageSet.contains(element.getContainingFile().getVirtualFile(),
                                                        element.getProject(),
                                                        validationManager)) {
            state.setEnabled(false);
            return;
          }
        }
      }
      myDefaultState.setEnabled(false);
    }
    else {
      myDefaultState.setEnabled(false);
      setEnabled(false);
    }
  }

  public HighlightDisplayLevel getLevel(NamedScope scope, Project project) {
    if (myTools != null && scope != null) {
      for (ScopeToolState state : myTools) {
        if (Comparing.equal(state.getScope(project), scope)) {
          return state.getLevel();
        }
      }
    }
    return myDefaultState.getLevel();
  }

  @Override
  @SuppressWarnings("EqualsHashCode")
  public boolean equals(@Nullable Object o) {
    if (o == this) {
      return true;
    }
    if (!(o instanceof ToolsImpl that)) {
      return false;
    }
    if (myEnabled != that.myEnabled) return false;
    List<ScopeToolState> thisTools = getTools(), thatTools = that.getTools();
    int size = thisTools.size();
    if (size != thatTools.size()) return false;
    for (int i = 0; i < size; i++) {
      if (!thisTools.get(i).equalTo(thatTools.get(i))) {
        return false;
      }
    }
    return true;
  }

  public void setLevel(HighlightDisplayLevel level, @Nullable String scopeName, Project project) {
    if (scopeName == null) {
      myDefaultState.setLevel(level);
    }
    else {
      if (myTools == null) {
        return;
      }
      ScopeToolState scopeToolState = null;
      int index = -1;
      for (int i = 0; i < myTools.size(); i++) {
        ScopeToolState tool = myTools.get(i);
        if (scopeName.equals(tool.getScopeId())) {
          scopeToolState = tool;
          myTools.remove(tool);
          index = i;
          break;
        }
      }
      if (index < 0) {
        throw new IllegalStateException("Scope " + scopeName + " not found");
      }
      InspectionToolWrapper toolWrapper = scopeToolState.getTool();
      NamedScope scope = scopeToolState.getScope(project);
      if (scope != null) {
        myTools.add(index, new ScopeToolState(scope, toolWrapper, scopeToolState.isEnabled(), level));
      }
      else {
        myTools.add(index, new ScopeToolState(scopeToolState.getScopeId(), toolWrapper, scopeToolState.isEnabled(), level));
      }
    }
  }

  public void setDefaultState(InspectionToolWrapper toolWrapper, boolean enabled, HighlightDisplayLevel level) {
    myDefaultState.setTool(toolWrapper);
    myDefaultState.setLevel(level);
    myDefaultState.setEnabled(enabled);
  }

  public void setLevel(HighlightDisplayLevel level) {
    myDefaultState.setLevel(level);
  }

  public @Nullable List<ScopeToolState> getNonDefaultTools() {
    return myTools;
  }
}
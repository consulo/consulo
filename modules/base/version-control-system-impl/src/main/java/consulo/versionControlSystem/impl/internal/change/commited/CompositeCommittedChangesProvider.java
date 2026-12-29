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

package consulo.versionControlSystem.impl.internal.change.commited;

import consulo.application.util.function.AsynchConsumer;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.Pair;
import consulo.versionControlSystem.AbstractVcs;
import consulo.versionControlSystem.ChangeListColumn;
import consulo.versionControlSystem.CommittedChangesProvider;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.RepositoryLocation;
import consulo.versionControlSystem.VcsException;
import consulo.versionControlSystem.change.commited.DecoratorManager;
import consulo.versionControlSystem.change.commited.VcsCommittedListsZipper;
import consulo.versionControlSystem.change.commited.VcsCommittedViewAuxiliary;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.versionBrowser.ChangeBrowserSettings;
import consulo.versionControlSystem.versionBrowser.ChangesBrowserSettingsEditor;
import consulo.versionControlSystem.versionBrowser.CommittedChangeList;
import consulo.versionControlSystem.versionBrowser.ui.DateFilterComponent;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author yole
 */
public class CompositeCommittedChangesProvider implements CommittedChangesProvider<CommittedChangeList, CompositeCommittedChangesProvider.CompositeChangeBrowserSettings> {
  private final Project myProject;
  private List<AbstractVcs> myBaseVcss = new ArrayList<>();

  public CompositeCommittedChangesProvider(Project project, AbstractVcs... baseVcss) {
    myProject = project;
    myBaseVcss = new ArrayList<>();
    Collections.addAll(myBaseVcss, baseVcss);
  }

  @Override
  
  public CompositeCommittedChangesProvider.CompositeChangeBrowserSettings createDefaultSettings() {
    Map<AbstractVcs, ChangeBrowserSettings> map = new HashMap<>();
    for(AbstractVcs vcs: myBaseVcss) {
      CommittedChangesProvider provider = vcs.getCommittedChangesProvider();
      assert provider != null;
      map.put(vcs, provider.createDefaultSettings());
    }
    return new CompositeChangeBrowserSettings(map);
  }

  @RequiredUIAccess
  @Override
  public ChangesBrowserSettingsEditor<CompositeCommittedChangesProvider.CompositeChangeBrowserSettings> createFilterUI(boolean showDateFilter) {
    return new CompositeChangesBrowserSettingsEditor(myBaseVcss);
  }

  @Override
  public CompositeRepositoryLocation getLocationFor(FilePath root) {
    AbstractVcs vcs = ProjectLevelVcsManager.getInstance(myProject).getVcsFor(root);
    if (vcs != null) {
      CommittedChangesProvider committedChangesProvider = vcs.getCommittedChangesProvider();
      if (committedChangesProvider != null) {
        return new CompositeRepositoryLocation(committedChangesProvider,
                                               CommittedChangesCache.getInstance(myProject).getLocationCache().getLocation(vcs, root, false));
      }
    }
    return null;
  }

  @Override
  public RepositoryLocation getLocationFor(FilePath root, String repositoryPath) {
    return getLocationFor(root);
  }

  @Override
  public @Nullable VcsCommittedListsZipper getZipper() {
    throw new UnsupportedOperationException();
  }

  @Override
  public List<CommittedChangeList> getCommittedChanges(CompositeCommittedChangesProvider.CompositeChangeBrowserSettings settings,
                                                       RepositoryLocation location, int maxCount) throws VcsException {
    throw new UnsupportedOperationException();
  }

  @Override
  public void loadCommittedChanges(CompositeChangeBrowserSettings settings,
                                   RepositoryLocation location,
                                   int maxCount,
                                   AsynchConsumer<CommittedChangeList> consumer) throws VcsException {
    throw new UnsupportedOperationException();
  }

  @Override
  public ChangeListColumn[] getColumns() {
    Set<ChangeListColumn> columns = new LinkedHashSet<>();
    for(AbstractVcs vcs: myBaseVcss) {
      CommittedChangesProvider provider = vcs.getCommittedChangesProvider();
      assert provider != null;
      ChangeListColumn[] providerColumns = provider.getColumns();
      for(ChangeListColumn col: providerColumns) {
        if (col == ChangeListColumn.DATE || col == ChangeListColumn.DESCRIPTION || col == ChangeListColumn.NAME ||
            col instanceof ChangeListColumn.ChangeListNumberColumn) {
          columns.add(col);
        }
      }
    }
    return columns.toArray(new ChangeListColumn[columns.size()]);
  }

  @Override
  public @Nullable VcsCommittedViewAuxiliary createActions(DecoratorManager manager, RepositoryLocation location) {
    List<AnAction> actions = null;
    List<AnAction> toolbarActions = null;

    final List<Runnable> calledOnDispose = new ArrayList<>();
    for (AbstractVcs baseVcs : myBaseVcss) {
      CommittedChangesProvider provider = baseVcs.getCommittedChangesProvider();
      if (provider != null) {
        VcsCommittedViewAuxiliary auxiliary = provider.createActions(manager, location);
        if (auxiliary != null) {
          if (actions == null) {
            actions = new ArrayList<>();
            toolbarActions = new ArrayList<>();
          }
          actions.addAll(auxiliary.getPopupActions());
          toolbarActions.addAll(auxiliary.getToolbarActions());
          calledOnDispose.add(auxiliary.getCalledOnViewDispose());
        }
      }
    }
    if (actions != null) {
      return new VcsCommittedViewAuxiliary(actions, new Runnable() {
        @Override
        public void run() {
          for (Runnable runnable : calledOnDispose) {
            runnable.run();
          }
        }
      }, toolbarActions);
    }
    return null;
  }

  @Override
  public int getUnlimitedCountValue() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Pair<CommittedChangeList, FilePath> getOneList(VirtualFile file, VcsRevisionNumber number) {
    throw new UnsupportedOperationException();
  }

  @Override
  public RepositoryLocation getForNonLocal(VirtualFile file) {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean supportsIncomingChanges() {
    return true;
  }

  public static class CompositeChangeBrowserSettings extends ChangeBrowserSettings {
    private final Map<AbstractVcs, ChangeBrowserSettings> myMap;
    private final Set<AbstractVcs> myEnabledVcs = new HashSet<>();

    public CompositeChangeBrowserSettings(Map<AbstractVcs, ChangeBrowserSettings> map) {
      myMap = map;
      myEnabledVcs.addAll(map.keySet());
    }

    public void put(AbstractVcs vcs, ChangeBrowserSettings settings) {
      myMap.put(vcs, settings);
    }

    public ChangeBrowserSettings get(AbstractVcs vcs) {
      return myMap.get(vcs);
    }

    public void setEnabledVcss(Collection<AbstractVcs> vcss) {
      myEnabledVcs.clear();
      myEnabledVcs.addAll(vcss);
    }

    public Collection<AbstractVcs> getEnabledVcss() {
      return myEnabledVcs;
    }
  }

  /**
   * The period is the same for all systems, each of them has its other criteria below a check box which includes it.
   */
  private static class CompositeChangesBrowserSettingsEditor implements ChangesBrowserSettingsEditor<CompositeChangeBrowserSettings> {
    private record VcsFilter(AbstractVcs vcs, CheckBox includeBox, ChangesBrowserSettingsEditor<ChangeBrowserSettings> editor) {
      @RequiredUIAccess
      private boolean isIncluded() {
        return includeBox.getValueOrError();
      }

      @RequiredUIAccess
      private void updateEnabled() {
        editor.getComponent().setEnabledRecursive(isIncluded());
        if (isIncluded()) {
          editor.updateEnabledControls();
        }
      }
    }

    private final VerticalLayout myLayout = VerticalLayout.create(Space.MEDIUM);
    private final DateFilterComponent myDateFilter;
    private final List<VcsFilter> myFilters = new ArrayList<>();
    private final List<Runnable> myChangeListeners = new ArrayList<>();
    private CompositeChangeBrowserSettings mySettings;

    @RequiredUIAccess
    private CompositeChangesBrowserSettingsEditor(List<AbstractVcs> vcses) {
      myDateFilter = new DateFilterComponent();
      myDateFilter.addChangeListener(this::fireChanged);
      myLayout.add(myDateFilter.getComponent());

      for (AbstractVcs vcs : vcses) {
        CommittedChangesProvider provider = vcs.getCommittedChangesProvider();
        assert provider != null;
        //noinspection unchecked
        ChangesBrowserSettingsEditor<ChangeBrowserSettings> editor = provider.createFilterUI(false);
        CheckBox includeBox = CheckBox.create(VcsLocalize.compositeChangeProviderIncludeVcsCheckbox(vcs.getDisplayName()), true);
        VcsFilter filter = new VcsFilter(vcs, includeBox, editor);
        myFilters.add(filter);

        includeBox.addValueListener(event -> {
          filter.updateEnabled();
          fireChanged();
        });
        editor.addChangeListener(this::fireChanged);

        myLayout.add(LabeledLayout.create(
          vcs.getDisplayName(),
          DockLayout.create(Space.MEDIUM).top(includeBox).center(editor.getComponent())
        ));
      }
    }

    @RequiredUIAccess
    private void fireChanged() {
      for (Runnable listener : myChangeListeners) {
        listener.run();
      }
    }

    @Override
    public Component getComponent() {
      return myLayout;
    }

    @RequiredUIAccess
    @Override
    public CompositeChangeBrowserSettings getSettings() {
      Set<AbstractVcs> enabledVcss = new HashSet<>();
      for (VcsFilter filter : myFilters) {
        ChangeBrowserSettings settings = filter.editor().getSettings();
        myDateFilter.saveValues(settings);
        mySettings.put(filter.vcs(), settings);
        if (filter.isIncluded()) {
          enabledVcss.add(filter.vcs());
        }
      }
      mySettings.setEnabledVcss(enabledVcss);
      return mySettings;
    }

    @RequiredUIAccess
    @Override
    public void setSettings(CompositeChangeBrowserSettings settings) {
      mySettings = settings;
      for (VcsFilter filter : myFilters) {
        filter.editor().setSettings(settings.get(filter.vcs()));
        filter.includeBox().setValue(settings.getEnabledVcss().contains(filter.vcs()), false);
        filter.updateEnabled();
      }
      if (!myFilters.isEmpty()) {
        myDateFilter.initValues(settings.get(myFilters.getFirst().vcs()));
      }
    }

    @RequiredUIAccess
    @Override
    public LocalizeValue validateInput() {
      LocalizeValue dateError = myDateFilter.validateInput();
      if (dateError.isNotEmpty()) {
        return dateError;
      }
      for (VcsFilter filter : myFilters) {
        LocalizeValue error = filter.isIncluded() ? filter.editor().validateInput() : LocalizeValue.empty();
        if (error.isNotEmpty()) {
          return error;
        }
      }
      return LocalizeValue.empty();
    }

    @RequiredUIAccess
    @Override
    public void updateEnabledControls() {
      myDateFilter.updateEnabled();
      for (VcsFilter filter : myFilters) {
        filter.updateEnabled();
      }
    }

    @Override
    public void addChangeListener(@RequiredUIAccess Runnable listener) {
      myChangeListeners.add(listener);
    }

    @Override
    public String getDimensionServiceKey() {
      StringBuilder result = new StringBuilder("Composite");
      for (VcsFilter filter : myFilters) {
        result.append(".").append(filter.vcs().getId());
      }
      return result.toString();
    }
  }
}

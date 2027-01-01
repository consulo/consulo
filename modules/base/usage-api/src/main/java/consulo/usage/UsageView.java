/*
 * Copyright 2000-2017 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 */
package consulo.usage;

import consulo.content.scope.SearchScope;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * @author max
 */
public interface UsageView extends Disposable {
    /**
     * Returns {@link UsageTarget} to look usages for
     */
    Key<UsageTarget[]> USAGE_TARGETS_KEY = Key.create("usageTarget");

    /**
     * Returns {@link Usage} which are selected in usage view
     */
    Key<Usage[]> USAGES_KEY = Key.create("usages");

    Key<UsageView> USAGE_VIEW_KEY = Key.create("UsageView.new");

    Key<UsageInfo> USAGE_INFO_KEY = Key.create("UsageInfo");
    Key<SearchScope> USAGE_SCOPE = Key.create("UsageScope");

    Key<List<UsageInfo>> USAGE_INFO_LIST_KEY = Key.create("UsageInfo.List");

    void appendUsage(Usage usage);

    void removeUsage(Usage usage);

    void includeUsages(Usage[] usages);

    void excludeUsages(Usage[] usages);

    void selectUsages(Usage[] usages);

    void close();

    boolean isSearchInProgress();

    @Deprecated
    default void addButtonToLowerPane(Runnable runnable, String text) {
        addButtonToLowerPane(new AnAction(text) {
            @RequiredUIAccess
            @Override
            public void actionPerformed(AnActionEvent e) {
                runnable.run();
            }
        });
    }

    default void addButtonToLowerPane(Runnable runnable, LocalizeValue actionText) {
        addButtonToLowerPane(DumbAwareAction.create(actionText, e -> runnable.run()));
    }

    void addButtonToLowerPane(AnAction action);

    /**
     * @param rerunAction used to provide non-standard search restart, always enabled
     */
    default void setRerunAction(@RequiredUIAccess Runnable rerunAction) {
        setRerunAction(rerunAction, () -> true);
    }

    /**
     * @param rerunAction used to provide non-standard search restart
     * @param enabled     while it returns false, the rerun is not available and the toolbar button is disabled
     */
    default void setRerunAction(@RequiredUIAccess Runnable rerunAction, BooleanSupplier enabled) {
    }

    /**
     * @param component shown under the usages, null removes it
     */
    @RequiredUIAccess
    void setAdditionalComponent(@Nullable Component component);

    default void addPerformOperationAction(
        @RequiredUIAccess Runnable processRunnable,
        LocalizeValue commandName,
        LocalizeValue cannotMakeString,
        LocalizeValue actionText
    ) {
        addPerformOperationAction(processRunnable, commandName, cannotMakeString, actionText, true);
    }

    /**
     * @param checkReadOnlyStatus if false, check is performed inside processRunnable
     */
    void addPerformOperationAction(
        Runnable processRunnable,
        LocalizeValue commandName,
        LocalizeValue cannotMakeString,
        LocalizeValue actionText,
        boolean checkReadOnlyStatus
    );

    UsageViewPresentation getPresentation();

    /**
     * What these usages are usages of
     */
    default UsageTarget[] getTargets() {
        return UsageTarget.EMPTY_ARRAY;
    }

    Set<Usage> getExcludedUsages();

    Set<Usage> getSelectedUsages();

    Set<Usage> getUsages();

    List<Usage> getSortedUsages();

    @RequiredUIAccess
    Component getUIComponent();

    @RequiredUIAccess
    default Component getUIPreferredFocusableComponent() {
        return getUIComponent();
    }

    int getUsagesCount();

    /**
     * Removes all specified usages from the usage view in one heroic swoop.
     * Reloads the whole tree model once instead of firing individual remove event for each node.
     * Useful for processing huge number of usages faster, e.g. during "find in path/replace all".
     */
    void removeUsagesBulk(Collection<Usage> usages);

    default void addExcludeListener(Disposable disposable, ExcludeListener listener) {
    }

    interface ExcludeListener {
        /**
         * @param usages   unmodifiable set or nodes that were excluded or included
         * @param excluded if <code>true</code> usages were excluded otherwise they were included
         */
        void fireExcluded(Set<? extends Usage> usages, boolean excluded);
    }

    boolean isDisposed();

    void expandAll();

    @RequiredUIAccess
    void select();

    Project getProject();
}

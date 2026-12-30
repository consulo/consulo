/*
 * Copyright 2013-2026 consulo.io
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
package consulo.fileEditor.impl.internal.largeFileEditor.search;

import consulo.fileEditor.impl.internal.largeFileEditor.search.action.FindFurtherAction;
import consulo.fileEditor.internal.largeFileEditor.SearchResult;
import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.ListBox;
import consulo.ui.ProgressBar;
import consulo.ui.ProgressBarStyle;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.ComponentColors;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The results of a {@link RangeSearch} in the Find tool window.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public final class RangeSearchPanel implements RangeSearch.Listener {
    private sealed interface Item permits ResultItem, FindFurtherItem {
    }

    private record ResultItem(SearchResult result) implements Item {
    }

    private record FindFurtherItem(boolean forward) implements Item {
    }

    private static final String TOOLBAR_PLACE = "lfe.searchResultsToolWindow.actionToolbar";

    private static final FindFurtherItem FIND_BACKWARD = new FindFurtherItem(false);
    private static final FindFurtherItem FIND_FORWARD = new FindFurtherItem(true);

    private static final TextAttribute MATCH =
        new TextAttribute(TextAttribute.STYLE_PLAIN, ComponentColors.SEARCH_MATCH_FOREGROUND, ComponentColors.SEARCH_MATCH_BACKGROUND);

    private final RangeSearch myRangeSearch;

    private final MutableFlatDataModel<Item> myModel = FlatDataModel.of(List.of());
    private final ListBox<Item> myListBox;
    private final Label myStatusLabel;
    private final Label myAdditionalStatusLabel;
    private final ProgressBar myProgress;
    private final ActionToolbar myToolbar;
    private final DockLayout myRoot;

    private boolean myBackwardShown;
    private boolean myForwardShown;

    @RequiredUIAccess
    public RangeSearchPanel(RangeSearch rangeSearch) {
        myRangeSearch = rangeSearch;

        myListBox = ListBox.create(myModel);
        myListBox.setRenderer((presentation, item) -> render(presentation, item.getValue()));
        myListBox.addDoubleClickListener(event -> open(event.getValue()));
        DumbAwareAction.create(e -> open(myListBox.getValue())).registerCustomShortcutSet(CommonShortcuts.ENTER, myListBox);

        myStatusLabel = Label.create(LocalizeValue.empty());
        myAdditionalStatusLabel = Label.create(LocalizeValue.empty());

        myProgress = ProgressBar.create();
        myProgress.addStyle(ProgressBarStyle.SPINNER);
        myProgress.setIndeterminate(true);
        myProgress.setVisible(false);

        HorizontalLayout header = HorizontalLayout.create(Space.MEDIUM);
        header.add(myStatusLabel);
        header.add(myAdditionalStatusLabel);
        header.add(myProgress);
        header.paddingBuilder().leftSet(Space.MEDIUM).apply();
        header.borderBuilder().bottomSet().apply();

        ActionGroup actions = ActionGroup.newImmutableBuilder()
            .add(new FindFurtherAction(false, rangeSearch))
            .add(new FindFurtherAction(true, rangeSearch))
            .add(AnSeparator.create())
            .add(new StopRangeSearchAction(rangeSearch))
            .build();
        myToolbar = ActionToolbarFactory.getInstance().createActionToolbar(TOOLBAR_PLACE, actions, ActionToolbar.Style.VERTICAL);

        ScrollableLayout list = ScrollableLayout.create(myListBox);
        list.borderBuilder().leftSet().apply();

        myRoot = DockLayout.create(Space.NONE);
        myRoot.top(header);
        myRoot.left(myToolbar.getUIComponent());
        myRoot.center(list);
        myToolbar.setTargetUIComponent(myRoot);

        rangeSearch.setListener(this);
    }

    public Component getComponent() {
        return myRoot;
    }

    @RequiredUIAccess
    private static void render(TextItemPresentation presentation, @Nullable Item item) {
        switch (item) {
            case ResultItem(SearchResult result) -> {
                presentation.append(result.contextPrefix);
                presentation.append(result.foundString, MATCH);
                presentation.append(result.contextPostfix);
            }
            case FindFurtherItem(boolean forward) -> presentation.append(
                forward ? FileEditorLocalize.largeFileEditorTextFindNextMatches() : FileEditorLocalize.largeFileEditorTextFindPreviousMatches(),
                new TextAttribute(TextAttribute.STYLE_PLAIN, ComponentColors.LINK_FOREGROUND)
            );
            case null -> {
            }
        }
    }

    @RequiredUIAccess
    private void open(@Nullable Item item) {
        switch (item) {
            case ResultItem(SearchResult result) -> myRangeSearch.showResult(result);
            case FindFurtherItem(boolean forward) -> myRangeSearch.onClickSearchFurther(forward);
            case null -> {
            }
        }
    }

    @Override
    @RequiredUIAccess
    public void resultsAdded(int index, List<? extends SearchResult> results) {
        int modelIndex = myBackwardShown ? index + 1 : index;
        for (SearchResult result : results) {
            myModel.add(new ResultItem(result), modelIndex++);
        }
    }

    @Override
    @RequiredUIAccess
    public void stateChanged() {
        boolean backward = myRangeSearch.isButtonFindFurtherEnabled(false);
        if (backward != myBackwardShown) {
            myBackwardShown = backward;
            if (backward) {
                myModel.add(FIND_BACKWARD, 0);
            }
            else {
                myModel.remove(FIND_BACKWARD);
            }
        }

        boolean forward = myRangeSearch.isButtonFindFurtherEnabled(true);
        if (forward != myForwardShown) {
            myForwardShown = forward;
            if (forward) {
                myModel.add(FIND_FORWARD);
            }
            else {
                myModel.remove(FIND_FORWARD);
            }
        }

        myStatusLabel.setText(myRangeSearch.getStatusText());
        myAdditionalStatusLabel.setText(myRangeSearch.getAdditionalStatusText());
        myProgress.setVisible(myRangeSearch.isSearching());
        myToolbar.updateActionsAsync();
    }
}

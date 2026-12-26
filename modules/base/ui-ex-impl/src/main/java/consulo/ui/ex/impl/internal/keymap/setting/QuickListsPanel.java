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
package consulo.ui.ex.impl.internal.keymap.setting;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.ListBox;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.QuickList;
import consulo.ui.ex.impl.internal.action.QuickListImpl;
import consulo.ui.ex.impl.internal.action.QuickListsManager;
import consulo.ui.ex.impl.internal.keymap.KeymapListener;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.ex.toolbar.*;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.WrappedLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.collection.ArrayUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * @author anna
 * @since 2006-04-13
 */
@ExtensionImpl
public class QuickListsPanel implements SearchableConfigurable, Configurable.NoScroll, Configurable.NoMargin, ApplicationConfigurable {
    /**
     * A quick list of the page. Editing makes a new quick list each time, the row it belongs to stays the same.
     */
    private static final class QuickListRow {
        private QuickListImpl myQuickList;

        private QuickListRow(QuickListImpl quickList) {
            myQuickList = quickList;
        }
    }

    private class UI {
        private final MutableFlatDataModel<QuickListRow> myRows = FlatDataModel.of(List.of());
        private final ListBox<QuickListRow> myListBox = ListBox.create(myRows);
        private final WrappedLayout myDetailsLayout = WrappedLayout.create();
        private final Component myDescription = createDescription();
        private final TwoComponentSplitLayout myRootLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);

        private @Nullable QuickListRow myShownRow;

        @RequiredUIAccess
        private UI() {
            myListBox.setRenderer((presentation, item) -> {
                QuickListRow row = item.getValue();
                if (row != null) {
                    presentation.append(row.myQuickList.getName());
                }
            });
            myListBox.addValueListener(event -> showDetails(myListBox.getValue()));
            myDetailsLayout.set(myDescription);

            myRootLayout.setProportion(30);
            myRootLayout.setFirstComponent(
                ToolbarDecoratorBuilderFactory.getInstance()
                    .create(myListBox)
                    .addOrReplaceAction(new AddListAction())
                    .addOrReplaceAction(new RemoveListAction())
                    .disableAction(EditAction.class)
                    .disableAction(UpMoveAction.class)
                    .disableAction(DownMoveAction.class)
                    .build()
            );
            myRootLayout.setSecondComponent(myDetailsLayout);
        }

        @RequiredUIAccess
        private static Component createDescription() {
            DockLayout layout = DockLayout.create();
            layout.top(HtmlLabel.create(KeyMapLocalize.quickListsDescription()));
            layout.paddingBuilder().allSet(Space.LARGE).apply();
            return layout;
        }

        @RequiredUIAccess
        private void showDetails(@Nullable QuickListRow row) {
            if (row == myShownRow) {
                return;
            }

            myShownRow = row;
            if (row == null) {
                myDetailsLayout.set(myDescription);
                return;
            }

            QuickListPanel[] panel = new QuickListPanel[1];
            panel[0] = new QuickListPanel(row.myQuickList, this::getQuickLists, () -> update(row, panel[0].createQuickList()));
            DockLayout layout = DockLayout.create();
            layout.center(panel[0].getComponent());
            layout.paddingBuilder().allSet(Space.LARGE).apply();
            myDetailsLayout.set(layout);
        }

        @RequiredUIAccess
        private void update(QuickListRow row, QuickListImpl newQuickList) {
            QuickListImpl oldQuickList = row.myQuickList;
            newQuickList.getExternalInfo().copy(oldQuickList.getExternalInfo());
            row.myQuickList = newQuickList;

            if (!newQuickList.getName().equals(oldQuickList.getName())) {
                myRows.update(row);
                myKeymapListener.quickListRenamed(oldQuickList, newQuickList);
            }
        }

        private QuickListImpl[] getQuickLists() {
            QuickListImpl[] result = new QuickListImpl[myRows.getSize()];
            for (int i = 0; i < result.length; i++) {
                result[i] = myRows.get(i).myQuickList;
            }
            return result;
        }

        private String createUniqueName() {
            Set<String> names = new HashSet<>();
            for (QuickListRow row : myRows) {
                names.add(row.myQuickList.getName());
            }

            String baseName = KeyMapLocalize.unnamedListDisplayName().get();
            String name = baseName;
            for (int i = 1; names.contains(name); i++) {
                name = baseName + i;
            }
            return name;
        }
    }

    private class AddListAction extends AddAction<QuickListRow> {
        @RequiredUIAccess
        @Override
        protected void doAdd(AnActionEvent e) {
            UI ui = myUI;
            if (ui == null) {
                return;
            }

            QuickListRow row = new QuickListRow(new QuickListImpl(ui.createUniqueName(), "", ArrayUtil.EMPTY_STRING_ARRAY, false));
            ui.myRows.add(row);
            ui.myListBox.setValue(row);
            ui.showDetails(row);
            myKeymapListener.processCurrentKeymapChanged(ui.getQuickLists());
        }
    }

    private class RemoveListAction extends RemoveAction<QuickListRow> {
        @RequiredUIAccess
        @Override
        protected void doRemove(QuickListRow row, AnActionEvent e) {
            UI ui = myUI;
            if (ui == null) {
                return;
            }

            int index = ui.myRows.indexOf(row);
            ui.myRows.remove(row);
            int size = ui.myRows.getSize();
            QuickListRow toSelect = size == 0 ? null : ui.myRows.get(Math.min(index, size - 1));
            ui.myListBox.setValue(toSelect);
            ui.showDetails(toSelect);
            myKeymapListener.processCurrentKeymapChanged(ui.getQuickLists());
        }
    }

    private final KeymapListener myKeymapListener;

    private @Nullable UI myUI;

    @Inject
    public QuickListsPanel(Application application) {
        myKeymapListener = application.getMessageBus().syncPublisher(KeymapListener.class);
    }

    @Override
    public String getId() {
        return "quick.lists";
    }

    @Override
    public LocalizeValue getDisplayName() {
        return KeyMapLocalize.quickListsGroupTitle();
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.GENERAL_GROUP;
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        UI ui = myUI;
        if (ui == null) {
            ui = new UI();
            myUI = ui;
        }
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        List<QuickListRow> rows = Arrays.stream(QuickListsManager.getInstance().getAllQuickLists()).map(QuickListRow::new).toList();
        ui.myRows.replaceAll(rows);
        QuickListRow toSelect = rows.isEmpty() ? null : rows.get(0);
        ui.myListBox.setValue(toSelect);
        ui.showDetails(toSelect);
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        return ui != null && !Arrays.equals(QuickListsManager.getInstance().getAllQuickLists(), ui.getQuickLists());
    }

    @RequiredUIAccess
    @Override
    public void apply() {
        UI ui = myUI;
        if (ui != null) {
            QuickListsManager.getInstance().setQuickLists(ui.getQuickLists());
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }
}

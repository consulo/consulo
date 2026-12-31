// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.bookmark.impl.internal.action;

import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.dataContext.DataContext;
import consulo.localize.LocalizeValue;
import consulo.ui.Button;
import consulo.ui.ButtonStyle;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.Space;
import consulo.ui.StaticPosition;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.layout.TableLayout;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Asks for a mnemonic of a bookmark, and for a description of it. A mnemonic is taken at once when it is typed or pressed the
 * second time, otherwise after the description.
 */
class BookmarkTypeChooser {
    private static final int COLUMNS = 10;

    private final Set<BookmarkType> myAssigned;
    private final Map<BookmarkType, Button> myButtons = new EnumMap<>(BookmarkType.class);
    private final TextBox myDescriptionField;
    private final TableLayout myGrid;
    private final VerticalLayout myContent;

    private @Nullable BookmarkType myCurrent;
    private BiConsumer<BookmarkType, String> myOnChosen = (type, description) -> {
    };

    @RequiredUIAccess
    private BookmarkTypeChooser(@Nullable BookmarkType current, Set<BookmarkType> assigned, String description) {
        myCurrent = current;
        myAssigned = assigned;

        myGrid = TableLayout.create(StaticPosition.TOP);
        int row = -1;
        int column = 0;
        for (BookmarkType type : BookmarkType.values()) {
            if (type == BookmarkType.DEFAULT) {
                continue;
            }
            // the digits, then the letters
            if (type == BookmarkType.DIGIT_1 || type == BookmarkType.LETTER_A || column == COLUMNS) {
                row++;
                column = 0;
            }
            Button button = createButton(type);
            myButtons.put(type, button);
            myGrid.add(button, TableLayout.cell(row, column++));
        }

        myDescriptionField = TextBox.create(description);
        myDescriptionField.setPlaceholder(BookmarkLocalize.mnemonicChooserDescription());

        myContent = VerticalLayout.create(Space.MEDIUM);
        myContent.add(HtmlLabel.create(BookmarkLocalize.mnemonicChooserComment()));
        myContent.add(myGrid);
        myContent.add(myDescriptionField);
        myContent.paddingBuilder().allSet(Space.LARGE).apply();
    }

    @RequiredUIAccess
    private Button createButton(BookmarkType type) {
        Button button = Button.create(getText(type), event -> choose(type));
        if (type == myCurrent) {
            button.addStyle(ButtonStyle.PRIMARY);
        }
        if (myAssigned.contains(type) && type != myCurrent) {
            button.setToolTipText(BookmarkLocalize.mnemonicChooserLegendAssignedBookmark());
        }
        return button;
    }

    private LocalizeValue getText(BookmarkType type) {
        String mnemonic = String.valueOf(type.getMnemonic());
        // a dot tells that it belongs to a bookmark already
        return LocalizeValue.of(myAssigned.contains(type) && type != myCurrent ? mnemonic + " \u2022" : mnemonic);
    }

    @RequiredUIAccess
    private void choose(BookmarkType type) {
        if (myCurrent == type) {
            save();
            return;
        }
        myCurrent = type;
        myDescriptionField.focus();
        myDescriptionField.setPlaceholder(BookmarkLocalize.mnemonicChooserDescriptionFor(type.getMnemonic()));
    }

    @RequiredUIAccess
    private void save() {
        BookmarkType current = myCurrent;
        if (current != null && current != BookmarkType.DEFAULT) {
            String description = myDescriptionField.getValue();
            myOnChosen.accept(current, description == null ? "" : description);
        }
    }

    @RequiredUIAccess
    static void show(BookmarksManager manager, Bookmark bookmark, DataContext dataContext) {
        BookmarkType type = manager.getType(bookmark);
        BookmarkTypeChooser chooser =
            new BookmarkTypeChooser(type, manager.getAssignedTypes(), BookmarkActionUtil.getDescription(manager, bookmark));
        LocalizeValue title;
        if (type == null) {
            title = BookmarkLocalize.mnemonicChooserBookmarkCreatePopupTitle();
        }
        else if (type == BookmarkType.DEFAULT) {
            title = BookmarkLocalize.mnemonicChooserMnemonicAssignPopupTitle();
        }
        else {
            title = BookmarkLocalize.mnemonicChooserMnemonicChangePopupTitle();
        }

        Component first = chooser.myButtons.get(BookmarkType.DIGIT_1);
        JBPopup popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(chooser.myContent, first)
            .setFocusable(true)
            .setRequestFocus(true)
            .setMovable(false)
            .setResizable(false)
            .setTitle(title)
            .createPopup();
        chooser.registerKeys(popup);
        chooser.myOnChosen = (chosenType, description) -> {
            popup.closeOk(null);
            if (manager.getType(bookmark) == null) {
                manager.toggle(bookmark, chosenType);
            }
            else {
                manager.setType(bookmark, chosenType);
            }
            List<BookmarkGroup> groups = manager.getGroups(bookmark);
            if (!description.isEmpty() && !groups.isEmpty()) {
                groups.getFirst().setDescription(bookmark, description);
            }
        };
        popup.showInBestPositionFor(dataContext);
    }

    @RequiredUIAccess
    private void registerKeys(JBPopup popup) {
        for (BookmarkType type : myButtons.keySet()) {
            DumbAwareAction.create(e -> {
                myCurrent = type;
                save();
            }).registerCustomShortcutSet(CustomShortcutSet.fromString(String.valueOf(type.getMnemonic())), myGrid, popup);
        }
        DumbAwareAction.create(e -> save()).registerCustomShortcutSet(CustomShortcutSet.fromString("ENTER"), myDescriptionField, popup);
    }
}

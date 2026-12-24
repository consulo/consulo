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
package consulo.language.editor.impl.internal.intention.preview;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.PersistentEditorSettings;
import consulo.disposer.Disposer;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.KeyboardInputDetails;
import consulo.ui.ex.action.util.ShortcutUtil;
import consulo.ui.ex.popup.ListPopup;
import consulo.ui.ex.popup.ListPopupStep;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.ui.ex.popup.event.ListPopupKeyListener;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * A helper class to install intention preview to a {@link ListPopup}.
 *
 * @param <T> type of the elements in the list, for which the preview is supported.
 */
public final class PreviewHandler<T> {
    private final IntentionPreviewPopupUpdateProcessor myProcessor;
    private final ListPopup myListPopup;
    private final Class<T> myClass;
    private final PersistentEditorSettings mySettings;

    /**
     * The step the popup was created with, known from the moment the popup is shown.
     */
    private @Nullable ListPopupStep<?> myRootStep;
    /**
     * The values the step of the popup was seen with. The step may hide some of them later, as it does while the project
     * is being indexed, but the popup keeps the rows it was opened with.
     */
    private final Set<Object> myRootItems = Collections.newSetFromMap(new IdentityHashMap<>());
    /**
     * The popup has a substep open, which stands where the preview does.
     */
    private boolean mySubstepOpen;
    /**
     * The preview was asked for while the popup was not shown yet.
     */
    private boolean myShowPending;

    /**
     * Construct and install the helper to the listPopup. To be called before the popup is shown.
     *
     * @param project          current project
     * @param listPopup        list popup to install the preview to
     * @param allowedClass     class of the elements in the list, for which the preview is supported
     * @param previewGenerator a function to generate {@link IntentionPreviewInfo} from the item. Executed in background read action.
     */
    @RequiredUIAccess
    public PreviewHandler(
        Project project,
        ListPopup listPopup,
        Class<T> allowedClass,
        @RequiredReadAction Function<? super T, ? extends IntentionPreviewInfo> previewGenerator
    ) {
        myListPopup = listPopup;
        myClass = allowedClass;
        mySettings = project.getApplication().getInstance(PersistentEditorSettings.class);
        myProcessor = new IntentionPreviewPopupUpdateProcessor(project, obj -> previewGenerator.apply(myClass.cast(obj)));
        Disposer.register(listPopup, myProcessor);
        registerShowPreviewAction();
        registerListeners();
    }

    private void registerListeners() {
        myListPopup.addListener(new JBPopupListener() {
            @Override
            @RequiredUIAccess
            public void beforeShown(LightweightWindowEvent event) {
                ListPopupStep<?> rootStep = myListPopup.getListStep();
                myRootStep = rootStep;
                myRootItems.addAll(rootStep.getValues());
                if (myShowPending) {
                    myShowPending = false;
                    // the popup has no row selected until it is shown
                    UIAccess.current().give(PreviewHandler.this::showPreview);
                }
            }

            @Override
            @RequiredUIAccess
            public void onClosed(LightweightWindowEvent event) {
                myProcessor.hide();
            }
        });
        myListPopup.addSelectionListener(this::update);
    }

    /**
     * Follows the row the popup offers. A row which is not of the step the popup was created with is a row of a
     * substep: a substep opens beside the popup, where the preview is, so the preview makes room for it and comes
     * back when the popup offers a row of its own again.
     */
    @RequiredUIAccess
    private void update(@Nullable Object reportedItem) {
        ListPopupStep<?> rootStep = getRootStep();
        if (rootStep == null || myListPopup.isDisposed()) {
            return;
        }

        // the popup is asked for its current row, which may have changed since the report
        Object innermostItem = myListPopup.getSelectedValue();
        Object selectedItem = innermostItem != null ? innermostItem : reportedItem;

        if (myListPopup.getListStep() != rootStep || selectedItem != null && !isRootItem(rootStep, selectedItem)) {
            if (!mySubstepOpen) {
                mySubstepOpen = true;
                myProcessor.hide();
            }
            return;
        }

        if (mySubstepOpen) {
            if (selectedItem == null) {
                // a substep which has no row selected, as it has when it is about to close: the popup offers a row of its
                // own once the substep is gone
                return;
            }
            mySubstepOpen = false;
            if (mySettings.isShowIntentionPreview()) {
                showPreview();
            }
            return;
        }

        T item = selectedItem == null ? null : tryCast(selectedItem);
        if (item != null) {
            updatePreview(item);
        }
    }

    /**
     * Show the preview initially. Should be called when popup is shown.
     */
    @RequiredUIAccess
    public void showInitially() {
        if (mySettings.isShowIntentionPreview()) {
            UIAccess.current().give(this::showPreview);
        }
    }

    @RequiredUIAccess
    private void updatePreview(T action) {
        myProcessor.setup(myListPopup);
        myProcessor.updatePopup(action);
    }

    @RequiredUIAccess
    private void registerShowPreviewAction() {
        KeyStroke keyStroke = ShortcutUtil.getKeyStroke(IntentionPreviewPopupUpdateProcessor.getShortcutSet());
        if (keyStroke == null || keyStroke.isTyped() || keyStroke.isOnKeyRelease()) {
            return;
        }

        myListPopup.addKeyListener(new ListPopupKeyListener() {
            @Override
            @RequiredUIAccess
            public boolean keyPressed(ListPopup popup, KeyboardInputDetails details) {
                if (mySubstepOpen
                    || !keyStroke.getKeyCode().equals(details.getKeyCode())
                    || !keyStroke.getModifiers().equals(details.getModifiers())) {
                    return false;
                }
                maybeShowPreview();
                return true;
            }
        });
        advertisePopup();
    }

    private void advertisePopup() {
        if (!myListPopup.isDisposed()) {
            String shortcutText = IntentionPreviewPopupUpdateProcessor.getShortcutText();
            myListPopup.setAdText(CodeInsightLocalize.intentionPreviewAdvToggleText(shortcutText).get());
        }
    }

    @RequiredUIAccess
    private void maybeShowPreview() {
        boolean shouldShow = !myProcessor.isShown();
        mySettings.setShowIntentionPreview(shouldShow);
        if (shouldShow) {
            myProcessor.activate();
            showPreview();
        }
        else {
            myProcessor.hide();
        }
    }

    @RequiredUIAccess
    private void showPreview() {
        if (myListPopup.isDisposed()) {
            return;
        }

        myProcessor.show();

        ListPopupStep<?> rootStep = getRootStep();
        if (rootStep == null) {
            // the popup is on its way up, and what it offers first is known once it is shown
            myShowPending = true;
            return;
        }

        Object selectedItem = myListPopup.getSelectedValue();
        if (selectedItem == null) {
            selectedItem = getDefaultValue(rootStep);
        }
        if (selectedItem == null) {
            return;
        }

        T targetValue = tryCast(selectedItem);
        if (targetValue != null && isRootItem(rootStep, selectedItem)) {
            updatePreview(targetValue);
        }
    }

    private @Nullable ListPopupStep<?> getRootStep() {
        ListPopupStep<?> rootStep = myRootStep;
        if (rootStep == null && myListPopup.isVisible()) {
            // installed to a popup which is up already: the step it shows is taken for the one it was created with
            rootStep = myListPopup.getListStep();
            myRootStep = rootStep;
        }
        return rootStep;
    }

    /**
     * The row a popup has selected when it is shown, for a popup which does not tell its selection yet.
     */
    private static @Nullable Object getDefaultValue(ListPopupStep<?> step) {
        List<?> values = step.getValues();
        int defaultIndex = step.getDefaultOptionIndex();
        return defaultIndex >= 0 && defaultIndex < values.size() ? values.get(defaultIndex) : null;
    }

    /**
     * Whether the item is one of the step the popup was created with, rather than of a substep.
     */
    private boolean isRootItem(ListPopupStep<?> rootStep, Object item) {
        if (myRootItems.contains(item)) {
            return true;
        }
        List<?> values = rootStep.getValues();
        myRootItems.addAll(values);
        // a step may make its values anew each time it is asked for them
        return values.contains(item);
    }

    private @Nullable T tryCast(Object item) {
        return myClass.isInstance(item) ? myClass.cast(item) : null;
    }
}

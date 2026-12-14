// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.execution.service;

import consulo.navigation.NavigationRunner;
import consulo.navigation.ItemPresentation;
import consulo.navigation.Navigatable;
import consulo.ui.ex.action.ActionGroup;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.event.MouseEvent;
import java.util.List;

public interface ServiceViewDescriptor {
    Key<Boolean> ACTION_HOLDER_KEY = Key.create("ServiceViewActionHolderContentComponent");

    ItemPresentation getPresentation();

    default @Nullable String getId() {
        return getPresentation().getPresentableText().getNullIfEmpty();
    }

    default @Nullable JComponent getContentComponent() {
        return null;
    }

    /**
     * The details of the item shown by a unified frontend, the counterpart of {@link #getContentComponent()} - a
     * descriptor which has only a swing component shows no details there.
     */
    default consulo.ui.@Nullable Component getContentUIComponent() {
        return null;
    }

    default ItemPresentation getContentPresentation() {
        return getPresentation();
    }

    default ItemPresentation getCustomPresentation(ServiceViewOptions options, ServiceViewItemState state) {
        return getPresentation();
    }

    default @Nullable ActionGroup getToolbarActions() {
        return null;
    }

    default @Nullable ActionGroup getPopupActions() {
        return getToolbarActions();
    }

    default void onNodeSelected(List<Object> selectedServices) {
    }

    default void onNodeUnselected() {
    }

    default boolean handleDoubleClick(MouseEvent event) {
        Navigatable navigatable = getNavigatable();
        if (navigatable != null && navigatable.calcNavigateOptions().canNavigateToSource()) {
            NavigationRunner.navigate(null, navigatable, true);
            return true;
        }
        return false;
    }

    default @Nullable Object getPresentationTag(Object fragment) {
        return null;
    }

    default @Nullable Navigatable getNavigatable() {
        return null;
    }

    default @Nullable Runnable getRemover() {
        return null;
    }

    default boolean isVisible() {
        return true;
    }
}

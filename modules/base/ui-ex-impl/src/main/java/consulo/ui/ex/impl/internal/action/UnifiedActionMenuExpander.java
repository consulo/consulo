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
package consulo.ui.ex.impl.internal.action;

import consulo.application.progress.ProgressIndicator;
import consulo.component.ProcessCanceledException;
import consulo.dataContext.DataContext;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.Menu;
import consulo.ui.MenuItem;
import consulo.ui.MenuSeparator;
import consulo.ui.UIAccess;
import consulo.ui.event.ComponentEvent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.ex.action.*;
import consulo.ui.ex.internal.ActionManagerEx;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.image.Image;
import consulo.ui.image.ImageEffects;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * Expands an action group into presentation snapshots off the ui thread, so a frontend without a swing action
 * toolbar can build {@link consulo.ui} components out of the result. Action updates never run on the ui thread,
 * so nothing here may read live ui state - everything a presentation needs is taken from the data context that
 * was snapshotted before the expansion started.
 *
 * @author VISTALL
 * @since 2026-07-31
 */
public final class UnifiedActionMenuExpander {
    private static final Logger LOG = Logger.getInstance(UnifiedActionMenuExpander.class);

    private static final int MAX_DEPTH = 10;
    private static final String PERFORM_ONLY = "actionGroup.perform.only";

    public record MenuNode(
        @Nullable AnAction action,
        LocalizeValue text,
        @Nullable Image icon,
        @Nullable Image disabledIcon,
        boolean enabled,
        @Nullable Boolean checked,
        LocalizeValue shortcutText,
        @Nullable List<MenuNode> children
    ) {
        static MenuNode separator() {
            return new MenuNode(null, LocalizeValue.empty(), null, null, true, null, LocalizeValue.empty(), null);
        }

        public boolean isSeparator() {
            return action == null && children == null;
        }
    }

    private UnifiedActionMenuExpander() {
    }

    /**
     * A disabled action is drawn with the grayed icon of the platform, the way the awt widgets do it - the
     * presentation carries one of its own only when the action set it.
     */
    public static @Nullable Image toDisplayIcon(@Nullable Image icon, @Nullable Image disabledIcon, boolean enabled) {
        if (icon == null || enabled) {
            return icon;
        }

        return disabledIcon != null ? disabledIcon : ImageEffects.grayed(icon);
    }

    /**
     * @param toolbar the top level of the expansion is drawn as a row of buttons rather than as menu entries -
     *                a toggle keeps its icon there instead of dropping it for a leading check mark. Whatever a
     *                popup group opens below that row is a menu again.
     */
    public static CompletableFuture<List<MenuNode>> expandAsync(
        ActionGroup group,
        DataContext context,
        String place,
        PresentationFactory presentationFactory,
        UIAccess uiAccess,
        ProgressIndicator indicator,
        boolean toolbar
    ) {
        return expandGroupAsync(group, context, place, presentationFactory, uiAccess, indicator, 0, toolbar);
    }

    private static CompletableFuture<List<MenuNode>> expandGroupAsync(
        ActionGroup group,
        DataContext context,
        String place,
        PresentationFactory presentationFactory,
        UIAccess uiAccess,
        ProgressIndicator indicator,
        int depth,
        boolean toolbar
    ) {
        if (depth > MAX_DEPTH) {
            return CompletableFuture.completedFuture(List.of());
        }

        boolean toolbarLevel = toolbar && depth == 0;

        ActionUpdater updater = new ActionUpdater(
            ActionManager.getInstance(),
            presentationFactory,
            context,
            place,
            !toolbarLevel,
            toolbarLevel,
            uiAccess
        );

        return updater.expandActionGroupAsync(group, group instanceof CompactActionGroup, indicator)
            .thenCompose(children -> buildNodesAsync(
                children,
                0,
                new ArrayList<>(),
                context,
                place,
                presentationFactory,
                uiAccess,
                indicator,
                depth,
                toolbar
            ));
    }

    private static CompletableFuture<List<MenuNode>> buildNodesAsync(
        List<? extends AnAction> children,
        int startIndex,
        List<MenuNode> result,
        DataContext context,
        String place,
        PresentationFactory presentationFactory,
        UIAccess uiAccess,
        ProgressIndicator indicator,
        int depth,
        boolean toolbar
    ) {
        for (int i = startIndex; i < children.size(); i++) {
            AnAction action = children.get(i);
            Presentation presentation = presentationFactory.getPresentation(action);

            if (action instanceof AnSeparator) {
                result.add(MenuNode.separator());
                continue;
            }

            if (action instanceof ActionGroup actionGroup && !isPerformOnly(action, presentation)) {
                int nextIndex = i + 1;

                return expandGroupAsync(actionGroup, context, place, presentationFactory, uiAccess, indicator, depth + 1, toolbar)
                    .thenCompose(groupChildren -> {
                        result.add(new MenuNode(
                            action,
                            ActionImplUtil.getTextWithMnemonic(presentation),
                            presentation.getIcon(),
                            presentation.getDisabledIcon(),
                            presentation.isEnabled(),
                            null,
                            LocalizeValue.empty(),
                            groupChildren
                        ));

                        return buildNodesAsync(
                            children,
                            nextIndex,
                            result,
                            context,
                            place,
                            presentationFactory,
                            uiAccess,
                            indicator,
                            depth,
                            toolbar
                        );
                    });
            }

            result.add(createActionNode(action, presentation));
        }

        return CompletableFuture.completedFuture(result);
    }

    /**
     * Whether a group stands in the menu as an entry to invoke rather than as a submenu to open. A group which is
     * performed and is also opened is done twice over - the submenu of {@code CopyReferencePopup} is the list it
     * raises itself, and choosing an entry of the submenu leaves the second one standing.
     *
     * @see AlwaysPerformingActionGroup
     */
    private static boolean isPerformOnly(AnAction action, Presentation presentation) {
        if (Boolean.TRUE.equals(presentation.getClientProperty(PERFORM_ONLY))) {
            return true;
        }

        return presentation.isPerformGroup() && action instanceof AlwaysPerformingActionGroup;
    }

    private static MenuNode createActionNode(AnAction action, Presentation presentation) {
        Boolean checked = null;
        if (action instanceof Toggleable) {
            checked = Toggleable.isSelected(presentation);
        }

        return new MenuNode(
            action,
            ActionImplUtil.getTextWithMnemonic(presentation),
            presentation.getIcon(),
            presentation.getDisabledIcon(),
            presentation.isEnabled(),
            checked,
            shortcutText(action),
            null
        );
    }

    private static LocalizeValue shortcutText(AnAction action) {
        String id = ActionManager.getInstance().getId(action);
        Shortcut[] shortcuts = id != null ? KeymapUtil.getActiveKeymapShortcuts(id).getShortcuts() : action.getShortcutSet().getShortcuts();

        for (Shortcut shortcut : shortcuts) {
            if (shortcut instanceof KeyboardShortcut keyboardShortcut) {
                if (isEnterKeyStroke(keyboardShortcut.getFirstKeyStroke())) {
                    return LocalizeValue.empty();
                }
                return LocalizeValue.of(KeymapUtil.getShortcutText(keyboardShortcut));
            }
        }
        return LocalizeValue.empty();
    }

    private static boolean isEnterKeyStroke(KeyStroke keyStroke) {
        return keyStroke.getKeyCode() == KeyCode.ENTER && keyStroke.getModifiers().isEmpty();
    }

    @RequiredUIAccess
    public static MenuItem createMenuItem(
        MenuNode node,
        Supplier<DataContext> contextSupplier,
        String place,
        PresentationFactory presentationFactory
    ) {
        if (node.isSeparator()) {
            return MenuSeparator.create();
        }

        List<MenuNode> children = node.children();
        if (children != null) {
            Menu menu = Menu.create(node.text());
            menu.setIcon(toDisplayIcon(node.icon(), node.disabledIcon(), node.enabled()));
            menu.setEnabled(node.enabled());

            for (MenuNode child : children) {
                menu.add(createMenuItem(child, contextSupplier, place, presentationFactory));
            }

            return menu;
        }

        MenuItem item = MenuItem.create(node.text());
        item.setIcon(toDisplayIcon(node.icon(), node.disabledIcon(), node.enabled()));
        item.setEnabled(node.enabled());
        item.setChecked(node.checked());
        item.setShortcutText(node.shortcutText());

        AnAction action = node.action();
        if (action != null) {
            item.addClickListener(event -> performAction(action, contextSupplier.get(), place, presentationFactory, event, false));
        }

        return item;
    }

    /**
     * @param toolbar the action was invoked from a row of buttons rather than from a menu entry. The event is
     *                what the action reads that off, and it updates against the cached presentation the widget
     *                was built from - telling it "context menu" here makes a toggle strip the icon it is drawn
     *                with, and nothing ever puts that icon back.
     */
    @RequiredUIAccess
    public static CompletableFuture<?> performAction(
        AnAction action,
        DataContext context,
        String place,
        PresentationFactory presentationFactory,
        ComponentEvent<?> uiEvent,
        boolean toolbar
    ) {
        UIAccess uiAccess = UIAccess.current();

        ActionManagerEx actionManager = (ActionManagerEx) ActionManager.getInstance();

        Presentation presentation = presentationFactory.getPresentation(action);

        AnActionEvent event =
            new AnActionEvent(null, context, place, presentation, actionManager, 0, !toolbar, toolbar, uiEvent);
        event.setInjectedContext(action.isInInjectedContext());

        return ActionRunnerAsync.lastUpdateAndCheckDumbAsync(action, event, false).handleAsync((enabled, throwable) -> {
            if (throwable != null) {
                if (!isProcessCanceled(throwable)) {
                    LOG.warn("Failed to update action before performing: " + action, throwable);
                }

                return null;
            }

            if (Boolean.TRUE.equals(enabled)) {
                performActionWithCallbacks(action, context, event);
            }

            return null;
        }, uiAccess);
    }

    @RequiredUIAccess
    public static void performActionWithCallbacks(AnAction action, DataContext context, AnActionEvent event) {
        ActionManagerEx actionManager = (ActionManagerEx) ActionManager.getInstance();

        actionManager.fireBeforeActionPerformed(action, context, event);
        try {
            actionManager.performActionDumbAware(action, event);
        }
        catch (Throwable e) {
            if (!isProcessCanceled(e)) {
                LOG.error("Failed to perform action: " + action, e);
            }
        }
        finally {
            actionManager.queueActionPerformedEvent(action, context, event);
        }
    }

    public static boolean isProcessCanceled(Throwable throwable) {
        Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null ? throwable.getCause() : throwable;

        return cause instanceof ProcessCanceledException || cause instanceof CancellationException;
    }

    public static void appendSignature(List<MenuNode> nodes, StringBuilder builder) {
        for (MenuNode node : nodes) {
            if (node.isSeparator()) {
                builder.append("|-");
                continue;
            }

            builder.append('|')
                .append(node.text().get())
                .append(node.enabled() ? '+' : '-')
                .append(node.checked() == null ? "" : node.checked() ? "x" : "o")
                .append(node.shortcutText().get());

            List<MenuNode> children = node.children();
            if (children != null) {
                builder.append('{');
                appendSignature(children, builder);
                builder.append('}');
            }
        }
    }
}

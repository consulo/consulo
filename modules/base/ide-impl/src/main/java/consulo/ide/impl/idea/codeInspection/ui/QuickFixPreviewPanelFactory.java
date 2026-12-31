// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.ide.impl.idea.codeInspection.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.dataContext.DataContext;
import consulo.ide.impl.idea.codeInspection.ex.QuickFixAction;
import consulo.ide.impl.idea.codeInspection.ui.actions.SuppressActionWrapper;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.ComboBoxAction;
import consulo.ui.image.Image;
import consulo.ui.layout.HorizontalLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What can be done with the selected problems, above the preview.
 *
 * @author Dmitry Batkovich
 */
final class QuickFixPreviewPanelFactory {
    private static final int MAX_FIX_COUNT = 3;

    /**
     * @param fixes        the ones which every selected problem has
     * @param partialFixes the ones which only some of the problems have, if there are no common ones
     */
    record AvailableActions(
        int problemCount,
        List<? extends AnAction> fixes,
        List<? extends AnAction> partialFixes,
        List<? extends AnAction> suppressActions
    ) {
        static final AvailableActions NONE = new AvailableActions(0, List.of(), List.of(), List.of());
    }

    private QuickFixPreviewPanelFactory() {
    }

    @RequiredReadAction
    static AvailableActions collect(InspectionResultsView view, InspectionToolWrapper toolWrapper) {
        InspectionTree tree = view.getTree();
        int problemCount = tree.getSelectedProblemCount();
        if (problemCount == 0) {
            return AvailableActions.NONE;
        }

        QuickFixAction[] fixes = view.getProvider().getQuickFixes(toolWrapper, tree);
        List<QuickFixAction> partialFixes =
            problemCount > 1 && fixes.length == 0 ? view.getProvider().getPartialQuickFixes(toolWrapper, tree) : List.of();

        List<AnAction> suppressActions = new ArrayList<>();
        for (SuppressActionWrapper.SuppressTreeAction action :
            new SuppressActionWrapper(view.getProject(), toolWrapper, tree.getSelectedNodes()).getChildren(null)) {
            if (action.isAvailable()) {
                suppressActions.add(action);
            }
        }
        return new AvailableActions(problemCount, List.of(fixes), partialFixes, suppressActions);
    }

    /**
     * @return null if there is nothing to show
     */
    @RequiredUIAccess
    static @Nullable Component create(InspectionResultsView view, AvailableActions available) {
        boolean severalProblems = available.problemCount() > 1;

        ActionGroup.Builder actions = ActionGroup.newImmutableBuilder();
        if (available.fixes().size() > MAX_FIX_COUNT) {
            actions.add(new ActionsBox(
                severalProblems
                    ? InspectionLocalize.applyQuickFixesToAllActionText()
                    : InspectionLocalize.applyQuickFixesActionText(),
                PlatformIconGroup.actionsIntentionbulb(),
                available.fixes()
            ));
        }
        else {
            actions.addAll(available.fixes());
        }
        if (!available.suppressActions().isEmpty()) {
            actions.add(new ActionsBox(InspectionLocalize.inspectionsViewSuppress(), null, available.suppressActions()));
        }
        if (!available.partialFixes().isEmpty()) {
            actions.add(new ActionsBox(InspectionLocalize.applyQuickFixesPartiallyActionText(), null, available.partialFixes()));
        }

        if (!severalProblems && actions.isEmpty()) {
            return null;
        }

        HorizontalLayout layout = HorizontalLayout.create(Space.SMALL);
        if (severalProblems) {
            layout.add(Label.create(InspectionLocalize.inspectionsViewNProblems(available.problemCount())));
        }
        if (!actions.isEmpty()) {
            ActionToolbar toolbar = ActionToolbarFactory.getInstance()
                .createActionToolbar("inspection.view.quick.fix.preview", actions.build(), ActionToolbar.Style.HORIZONTAL);
            toolbar.setTargetUIComponent(view.getTree().getComponent());
            toolbar.updateActionsAsync();
            layout.add(toolbar.getUIComponent());
        }
        layout.paddingBuilder().allSet(Space.SMALL).apply();
        return layout;
    }

    private static final class ActionsBox extends ComboBoxAction {
        private final ActionGroup myActions;

        private ActionsBox(LocalizeValue text, @Nullable Image icon, List<? extends AnAction> actions) {
            myActions = ActionGroup.newImmutableBuilder().addAll(actions).build();
            getTemplatePresentation().setText(text);
            getTemplatePresentation().setIcon(icon);
        }

        @Override
        protected ActionGroup createPopupActionGroup(DataContext context) {
            return myActions;
        }
    }
}

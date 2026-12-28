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
package consulo.fileTemplate.impl.internal.setting;

import consulo.disposer.Disposable;
import consulo.fileTemplate.impl.internal.CustomFileTemplate;
import consulo.fileTemplate.impl.internal.FileTemplateBase;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.plain.PlainTextFileType;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.ShortcutSet;
import consulo.ui.ex.internal.AnActionWithUIUpdate;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.font.Font;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * The templates of a category, with the selected one next to them.
 *
 * @author Alexey Kudravtsev
 */
abstract class FileTemplateTab implements PseudoComponent {
    private static final int TEMPLATES_PROPORTION = 30;

    private final FileTemplateCategory myCategory;
    private final FileTemplateEditorPanel myEditorPanel;

    private @Nullable Component myComponent;
    private @Nullable ActionToolbar myToolbar;
    private @Nullable FileTemplateDrafts myDrafts;
    /**
     * An editor and a document are made only for a tab which was opened.
     */
    private boolean myActive;

    @RequiredUIAccess
    protected FileTemplateTab(FileTemplateCategory category, Project project, EditorBoxBuilderFactory editorBoxBuilderFactory) {
        myCategory = category;
        myEditorPanel = new FileTemplateEditorPanel(project, editorBoxBuilderFactory, this::draftChanged);
    }

    /**
     * Shows the templates again, the selection stays when it is still there.
     */
    @RequiredUIAccess
    protected abstract void showTemplates();

    protected abstract @Nullable FileTemplateDraft getSelected();

    @RequiredUIAccess
    protected abstract void select(FileTemplateDraft draft);

    /**
     * Shows the name and the state of the selected template again.
     */
    @RequiredUIAccess
    protected abstract void updateSelected();

    /**
     * Called when a selected template was removed.
     *
     * @param index where it was
     */
    @RequiredUIAccess
    protected abstract void templateRemoved(int index);

    @RequiredUIAccess
    protected final void initComponent(Component templates, Disposable uiDisposable) {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        if (myCategory.isExtendable()) {
            group.add(createAction(
                IdeLocalize.actionCreateTemplate(),
                PlatformIconGroup.generalAdd(),
                CommonShortcuts.getInsert(),
                templates,
                uiDisposable,
                () -> true,
                () -> addTemplate(IdeLocalize.templateUnnamed().get(), PlainTextFileType.INSTANCE.getDefaultExtension(), "")
            ));
            group.add(createAction(
                IdeLocalize.actionRemoveTemplate(),
                PlatformIconGroup.generalRemove(),
                RemoveAction.SHORTCUTS,
                templates,
                uiDisposable,
                this::canRemove,
                this::removeSelected
            ));
            group.add(createAction(
                IdeLocalize.actionCopyTemplate(),
                PlatformIconGroup.actionsCopy(),
                null,
                templates,
                uiDisposable,
                () -> getSelected() != null,
                this::copySelected
            ));
        }
        group.add(createAction(
            IdeLocalize.actionResetToDefault(),
            PlatformIconGroup.generalReset(),
            null,
            templates,
            uiDisposable,
            () -> getSelected() instanceof FileTemplateDraft draft && draft.canReset(),
            this::resetSelected
        ));

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.UNKNOWN, group.build(), ActionToolbar.Style.HORIZONTAL);
        toolbar.setTargetUIComponent(templates);
        myToolbar = toolbar;

        DockLayout templatesPanel = DockLayout.create(Space.NONE);
        templatesPanel.top(toolbar.getUIComponent());
        templatesPanel.center(ScrollableLayout.create(templates));

        DockLayout editorHolder = DockLayout.create(Space.NONE);
        editorHolder.center(myEditorPanel.getComponent());
        editorHolder.paddingBuilder().leftSet(Space.LARGE).topSet(Space.MEDIUM).apply();

        TwoComponentSplitLayout layout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        layout.setFirstComponent(templatesPanel);
        layout.setSecondComponent(editorHolder);
        layout.setProportion(TEMPLATES_PROPORTION);
        myComponent = layout;
    }

    private static AnAction createAction(
        LocalizeValue text,
        Image icon,
        @Nullable ShortcutSet shortcutSet,
        Component templates,
        Disposable uiDisposable,
        BooleanSupplier enabled,
        @RequiredUIAccess Runnable runnable
    ) {
        class TemplateAction extends DumbAwareAction implements AnActionWithUIUpdate {
            private TemplateAction() {
                super(text, LocalizeValue.empty(), icon);
            }

            @RequiredUIAccess
            @Override
            public void updateAtUI(AnActionEvent e) {
                e.getPresentation().setEnabled(enabled.getAsBoolean());
            }

            @RequiredUIAccess
            @Override
            public void actionPerformed(AnActionEvent e) {
                runnable.run();
            }
        }

        AnAction action = new TemplateAction();
        if (shortcutSet != null) {
            action.registerCustomShortcutSet(shortcutSet, templates, uiDisposable);
        }
        return action;
    }

    @Override
    @RequiredUIAccess
    public final Component getComponent() {
        Component component = myComponent;
        if (component == null) {
            throw new IllegalStateException("initComponent() was not called");
        }
        return component;
    }

    final FileTemplateCategory getCategory() {
        return myCategory;
    }

    protected final @Nullable FileTemplateDrafts getDrafts() {
        return myDrafts;
    }

    @RequiredUIAccess
    final void setDrafts(FileTemplateDrafts drafts) {
        myDrafts = drafts;
        showTemplates();
        selectionChanged();
    }

    @RequiredUIAccess
    final void activate() {
        if (!myActive) {
            myActive = true;
            selectionChanged();
        }
    }

    @RequiredUIAccess
    protected final void selectionChanged() {
        FileTemplateDraft selected = getSelected();
        if (myActive && myEditorPanel.getDraft() != selected) {
            myEditorPanel.show(selected, myCategory);
        }
        updateToolbar();
    }

    private void updateToolbar() {
        ActionToolbar toolbar = myToolbar;
        if (toolbar != null) {
            toolbar.updateActionsAsync();
        }
    }

    @RequiredUIAccess
    private void draftChanged() {
        updateSelected();
        updateToolbar();
    }

    @RequiredUIAccess
    final void editName(FileTemplateDraft draft) {
        select(draft);
        selectionChanged();
        myEditorPanel.focusName();
    }

    @RequiredUIAccess
    final void addTemplate(String name, String extension, String text) {
        FileTemplateDrafts drafts = myDrafts;
        if (drafts == null) {
            return;
        }

        CustomFileTemplate template = new CustomFileTemplate(drafts.createFreeName(myCategory, name), extension);
        template.setText(text);
        add(drafts, template);
    }

    @RequiredUIAccess
    private void add(FileTemplateDrafts drafts, CustomFileTemplate template) {
        FileTemplateDraft draft = FileTemplateDraft.create(template);
        drafts.add(myCategory, draft);
        showTemplates();
        editName(draft);
    }

    private boolean canRemove() {
        FileTemplateDraft draft = getSelected();
        return draft != null && (draft.isRenamable() || !myCategory.isInternal(draft.getTemplate().getName()));
    }

    @RequiredUIAccess
    private void removeSelected() {
        FileTemplateDrafts drafts = myDrafts;
        FileTemplateDraft draft = getSelected();
        // a shortcut works without an update of the action
        if (drafts == null || draft == null || !canRemove()) {
            return;
        }

        int index = drafts.get(myCategory).indexOf(draft);
        drafts.remove(myCategory, draft);
        templateRemoved(index);
        selectionChanged();
    }

    @RequiredUIAccess
    private void copySelected() {
        FileTemplateDrafts drafts = myDrafts;
        FileTemplateDraft draft = getSelected();
        if (drafts == null || draft == null) {
            return;
        }

        FileTemplateBase original = draft.getTemplate();
        CustomFileTemplate copy = new CustomFileTemplate(
            drafts.createFreeName(myCategory, IdeLocalize.templateCopyNOfT("", original.getName()).get()),
            original.getExtension()
        );
        copy.setText(original.getText());
        copy.setReformatCode(original.isReformatCode());
        copy.setLiveTemplateEnabled(original.isLiveTemplateEnabled());
        add(drafts, copy);
    }

    @RequiredUIAccess
    private void resetSelected() {
        FileTemplateDraft draft = getSelected();
        if (draft == null) {
            return;
        }

        MessageBoxes.okCancel()
            .title(IdeLocalize.titleResetTemplate())
            .text(IdeLocalize.promptResetToOriginalTemplate())
            .showAsync(getComponent())
            .whenCompleteAsync((confirmed, error) -> {
                if (Boolean.TRUE.equals(confirmed)) {
                    draft.reset();
                    if (myEditorPanel.getDraft() == draft) {
                        myEditorPanel.show(draft, myCategory);
                    }
                    draftChanged();
                }
            }, UIAccess.current());
    }

    /**
     * An internal template is bold, a changed one has the color of a changed file.
     */
    protected final void render(TextItemPresentation presentation, String name, FileTemplateDraft draft) {
        ColorValue color = draft.isRenamable() || draft.canReset() ? FileStatus.MODIFIED.getColor() : null;
        boolean internal = !draft.isRenamable() && myCategory.isExtendable() && myCategory.isInternal(draft.getTemplate().getName());
        presentation.append(name, new TextAttribute(internal ? Font.BOLD : Font.PLAIN, color));
    }
}

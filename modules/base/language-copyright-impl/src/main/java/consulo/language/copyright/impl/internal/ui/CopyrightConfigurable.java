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

package consulo.language.copyright.impl.internal.ui;

import consulo.application.Application;
import consulo.component.extension.ExtensionPoint;
import consulo.configurable.ConfigurationException;
import consulo.configurable.MasterDetailsConfigurable;
import consulo.disposer.Disposable;
import consulo.language.copyright.PredefinedCopyrightProvider;
import consulo.language.copyright.config.CopyrightManager;
import consulo.language.copyright.config.CopyrightProfile;
import consulo.language.copyright.internal.CopyrightEditorUtil;
import consulo.language.copyright.internal.CopyrightGenerator;
import consulo.language.copyright.localize.LanguageCopyrightLocalize;
import consulo.language.copyright.util.EntityUtil;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilder;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.plain.PlainTextFileType;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Details of a copyright profile: the text of the notice, and how an existing notice is found.
 */
class CopyrightConfigurable implements MasterDetailsConfigurable<CopyrightProfile> {
    private static final Logger LOG = Logger.getInstance(CopyrightConfigurable.class);

    private final Project myProject;
    private final CopyrightProfile myProfile;
    private final Runnable myUpdateTree;

    private String myStoredName;

    private @Nullable UI myUI;

    CopyrightConfigurable(Project project, CopyrightProfile profile, Runnable updateTree) {
        myProject = project;
        myProfile = profile;
        myUpdateTree = updateTree;
        myStoredName = profile.getName();
    }

    @Override
    public CopyrightProfile getEditableObject() {
        return myProfile;
    }

    @Override
    public @Nullable Image getIcon() {
        return null;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LocalizeValue.of(StringUtil.notNullize(myProfile.getName()));
    }

    @Override
    public LocalizeValue getBannerSlogan() {
        return getDisplayName();
    }

    @RequiredUIAccess
    @Override
    public void updateName() {
        UI ui = myUI;
        if (ui != null) {
            ui.myNameBox.setValue(getDisplayName().get(), false);
        }
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        UI ui = myUI;
        if (ui == null) {
            ui = new UI();
            myUI = ui;
            ui.reset();
        }
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        return !Objects.equals(myStoredName, myProfile.getName()) || ui != null && ui.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui != null) {
            ui.apply();
        }

        CopyrightManager.getInstance(myProject).replaceCopyright(myStoredName, myProfile);
        myStoredName = myProfile.getName();
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }

    @RequiredUIAccess
    private static EditorBox createEditorBox(Project project, boolean viewer) {
        EditorBoxBuilderFactory factory = project.getApplication().getInstance(EditorBoxBuilderFactory.class);
        EditorBoxBuilder builder = factory.create(project)
            .fileType(PlainTextFileType.INSTANCE)
            .multiline()
            .editorFont()
            .customize(CopyrightEditorUtil::setupEditor);
        return viewer ? builder.viewer().build() : builder.build();
    }

    private class UI {
        private final TextBox myNameBox;
        private final EditorBox myNoticeBox;
        private final TextBox myKeywordBox;
        private final TextBox myAllowReplaceBox;
        private final DockLayout myRootLayout;

        @RequiredUIAccess
        private UI() {
            myNameBox = TextBox.create(getDisplayName().get());
            myNameBox.addValueListener(event -> {
                myProfile.setName(StringUtil.notNullize(event.getValue()));
                myUpdateTree.run();
            });
            myNoticeBox = createEditorBox(myProject, false);
            myKeywordBox = TextBox.create();
            myAllowReplaceBox = TextBox.create();

            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            group.add(new PreviewAction(this));
            if (Application.get().getExtensionPoint(PredefinedCopyrightProvider.class).hasAnyExtensions()) {
                group.add(new ResetToAction(this));
            }

            ActionToolbar toolbar = ActionToolbarFactory.getInstance()
                .createActionToolbar(ActionPlaces.UNKNOWN, group.build(), ActionToolbar.Style.HORIZONTAL);
            toolbar.setTargetUIComponent(myNoticeBox);

            Label templateLabel = Label.create(LanguageCopyrightLocalize.labelVelocityTemplate());
            templateLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);

            DockLayout toolbarLayout = DockLayout.create();
            toolbarLayout.left(toolbar.getUIComponent());
            toolbarLayout.right(templateLabel);

            DockLayout noticeLayout = DockLayout.create(Space.NONE);
            noticeLayout.top(toolbarLayout);
            noticeLayout.center(myNoticeBox);

            myRootLayout = DockLayout.create(Space.LARGE);
            myRootLayout.center(noticeLayout);
            myRootLayout.top(
                FormBuilder.create()
                    .addLabeled(CommonLocalize.nameLabelText(), myNameBox)
                    .addLabeled(LanguageCopyrightLocalize.labelRegexpToDetectCopyrightInComments(), myKeywordBox)
                    .addLabeled(LanguageCopyrightLocalize.labelAllowReplacingCopyrightIfOldCopyrightContains(), myAllowReplaceBox)
                    .build()
            );
        }

        private String getNotice() {
            return EntityUtil.encode(StringUtil.notNullize(myNoticeBox.getValue()).trim());
        }

        private String getKeyword() {
            return StringUtil.notNullize(myKeywordBox.getValue()).trim();
        }

        private String getAllowReplaceKeyword() {
            return StringUtil.notNullize(myAllowReplaceBox.getValue()).trim();
        }

        private boolean isModified() {
            return !getNotice().equals(StringUtil.notNullize(myProfile.getNotice()))
                || !getKeyword().equals(StringUtil.notNullize(myProfile.getKeyword()))
                || !getAllowReplaceKeyword().equals(StringUtil.notNullize(myProfile.getAllowReplaceKeyword()));
        }

        private void apply() throws ConfigurationException {
            String keyword = getKeyword();
            try {
                Pattern.compile(keyword);
            }
            catch (PatternSyntaxException e) {
                throw new ConfigurationException(LocalizeValue.join(
                    LanguageCopyrightLocalize.detectCopyrightRegexpIsIncorrectConfigurationError(),
                    LocalizeValue.space(),
                    LocalizeValue.of(e.getDescription())
                ));
            }

            myProfile.setNotice(getNotice());
            myProfile.setKeyword(keyword);
            myProfile.setAllowReplaceKeyword(getAllowReplaceKeyword());
        }

        @RequiredUIAccess
        private void reset() {
            myNoticeBox.setValue(EntityUtil.decode(StringUtil.notNullize(myProfile.getNotice())));
            myKeywordBox.setValue(StringUtil.notNullize(myProfile.getKeyword()));
            myAllowReplaceBox.setValue(StringUtil.notNullize(myProfile.getAllowReplaceKeyword()));
        }
    }

    private class PreviewAction extends DumbAwareAction {
        private final UI myUI;

        private PreviewAction(UI ui) {
            super(LanguageCopyrightLocalize.actionPreviewText(), LocalizeValue.empty(), PlatformIconGroup.actionsPreview());
            myUI = ui;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            String text;
            try {
                text = CopyrightGenerator.getInstance(myProject).generate(null, null, StringUtil.notNullize(myUI.myNoticeBox.getValue()));
            }
            catch (Exception ex) {
                LOG.info(ex);
                MessageBoxes.okError(LanguageCopyrightLocalize.dialogMessageVelocityTemplateContainsError0(StringUtil.notNullize(ex.getMessage())))
                    .title(LanguageCopyrightLocalize.actionPreviewText())
                    .showAsync(myUI.myRootLayout);
                return;
            }

            myProject.getApplication().getInstance(DialogService.class)
                .build(myUI.myRootLayout, new PreviewDialogDescriptor(myProject, text))
                .showAsync();
        }
    }

    private static class ResetToAction extends DumbAwareAction {
        private final UI myUI;

        private ResetToAction(UI ui) {
            super(LanguageCopyrightLocalize.actionResetToText(), LocalizeValue.empty(), PlatformIconGroup.generalReset());
            myUI = ui;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            ExtensionPoint<PredefinedCopyrightProvider> point = Application.get().getExtensionPoint(PredefinedCopyrightProvider.class);
            point.forEach(provider -> {
                for (Map.Entry<LocalizeValue, String> entry : provider.getCopyrightTexts().entrySet()) {
                    group.add(new DumbAwareAction(entry.getKey()) {
                        @RequiredUIAccess
                        @Override
                        public void actionPerformed(AnActionEvent event) {
                            myUI.myNoticeBox.setValue(entry.getValue());
                        }
                    });
                }
            });

            JBPopupFactory.getInstance().createActionGroupPopup(
                LanguageCopyrightLocalize.actionResetToText().get(),
                group.build(),
                e.getDataContext(),
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                false
            ).showUnderneathOf(e);
        }
    }

    private static class PreviewDialogDescriptor extends DialogDescriptor {
        private final Project myProject;
        private final String myText;

        private PreviewDialogDescriptor(Project project, String text) {
            super(LanguageCopyrightLocalize.actionPreviewText());
            myProject = project;
            myText = text;
        }

        @Override
        public WidthAndHeight getInitialSize() {
            return WidthAndHeight.ofPixel(600, 300);
        }

        @RequiredUIAccess
        @Override
        public Component createCenterComponent(Disposable uiDisposable) {
            EditorBox box = createEditorBox(myProject, true);
            box.setValue(myText);
            return box;
        }

        @Override
        public AnAction[] createActions(boolean inverseOrder) {
            return new AnAction[]{createOkAction()};
        }
    }
}

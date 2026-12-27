/*
 * Copyright 2013-2022 consulo.io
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
package consulo.ide.impl.language.editor;

import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ServiceImpl;
import consulo.codeEditor.Editor;
import consulo.colorScheme.TextAttributesKey;
import consulo.configurable.Configurable;
import consulo.configurable.UnnamedConfigurable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.ide.impl.idea.codeInsight.editorActions.EnterHandler;
import consulo.ide.impl.idea.codeInsight.highlighting.HighlightUsagesHandler;
import consulo.ide.impl.idea.codeInspection.ex.InspectionContextManager;
import consulo.ide.impl.idea.ide.impl.ModuleStructureComponent;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.Language;
import consulo.language.editor.gutter.LineMarkerInfo;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.editor.impl.internal.BaseLanguageEditorInternalHelper;
import consulo.language.editor.impl.internal.inspection.setting.ProjectInspectionToolsConfigurable;
import consulo.language.editor.inspection.GlobalInspectionContext;
import consulo.language.psi.PsiElement;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.RelativePoint2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.ColoredTextContainer;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.awt.JBLabel;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.ex.awt.SelectionAwareListCellRenderer;
import consulo.ui.ex.awt.speedSearch.SpeedSearchUtil;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.image.Image;
import consulo.usage.ShowUsagesManager;
import consulo.util.lang.Pair;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import javax.swing.*;

/**
 * @author VISTALL
 * @since 2022-08-04
 */
@Singleton
@ServiceImpl
public class LanguageEditorInternalHelperImpl extends BaseLanguageEditorInternalHelper {
    @Override
    public GlobalInspectionContext createGlobalInspectionContext(Project project) {
        return InspectionContextManager.getInstance(project).createContext();
    }

    @Override
    public void appendFragmentsForSpeedSearch(
        JComponent speedSearchEnabledComponent,
        String text,
        SimpleTextAttributes attributes,
        boolean selected,
        ColoredTextContainer simpleColoredComponent
    ) {
        SpeedSearchUtil.appendFragmentsForSpeedSearch(speedSearchEnabledComponent, text, attributes, selected, simpleColoredComponent);
    }

    @Override
    public ListCellRenderer<LineMarkerInfo> createMergeableLineMarkerRenderer(Function<LineMarkerInfo, Pair<String, Image>> function) {
        return new SelectionAwareListCellRenderer<>(lineMarkerInfo -> {
            Pair<String, Image> info = function.apply(lineMarkerInfo);

            JBLabel label = new JBLabel(info.getFirst(), info.getSecond(), SwingConstants.LEFT);
            label.setBorder(JBUI.Borders.empty(2));
            return label;
        });
    }

    @Override
    @RequiredUIAccess
    public void showInspectionsSettings(Project project) {
        ShowSettingsUtil.getInstance().showAndSelect(project, ProjectInspectionToolsConfigurable.class);
    }

    @Override
    @RequiredWriteAction
    public int adjustLineIndentNoCommit(Language language, Document document, Editor editor, int offset) {
        return EnterHandler.adjustLineIndentNoCommit(language, document, editor, offset);
    }

    @Override
    @RequiredUIAccess
    public void highlightRanges(
        Project project,
        Editor editor,
        TextAttributesKey attributesKey,
        boolean clearHighlights,
        List<TextRange> textRanges
    ) {
        HighlightManager manager = HighlightManager.getInstance(project);
        HighlightUsagesHandler.highlightRanges(manager, editor, attributesKey, clearHighlights, textRanges);
    }

    @Override
    @RequiredUIAccess
    public void startFindUsages(Editor editor, Project project, PsiElement element, @Nullable RelativePoint2D point) {
        ShowUsagesManager.getInstance(project).startFindUsages(editor, element, point);
    }

    @Override
    @RequiredUIAccess
    public <T extends UnnamedConfigurable> CompletableFuture<Void> showAndSelect(@Nullable Project project, Class<T> toSelect) {
        return ShowSettingsUtil.getInstance().showAndSelect(project, toSelect, o -> {
        });
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<Void> editConfigurable(
        Project project,
        Configurable configurable,
        @RequiredUIAccess Runnable advancedInitialization
    ) {
        return ShowSettingsUtil.getInstance().editConfigurable(project, configurable, advancedInitialization);
    }

    @Override
    @RequiredUIAccess
    public consulo.ui.Component createModuleStructureComponent(Module module, Disposable parentDisposable) {
        ModuleStructureComponent component = new ModuleStructureComponent(module);
        Disposer.register(parentDisposable, component);
        return TargetAWT.wrap(component);
    }
}

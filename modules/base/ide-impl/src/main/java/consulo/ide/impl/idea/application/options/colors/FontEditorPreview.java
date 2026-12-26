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

package consulo.ide.impl.idea.application.options.colors;

import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.LogicalPosition;
import consulo.colorScheme.EditorColorsScheme;
import consulo.document.Document;
import consulo.language.editor.impl.internal.markup.AnalyzerStatus;
import consulo.language.editor.impl.internal.markup.EditorMarkupModel;
import consulo.language.editor.impl.internal.markup.ErrorStripeRenderer;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awtUnsafe.TargetAWT;

import java.awt.*;

public class FontEditorPreview implements PreviewPanel {
    private final EditorEx myEditor;
    private final ColorAndFontOptions myOptions;

    @RequiredUIAccess
    FontEditorPreview(ColorAndFontOptions options, boolean editable) {
        myOptions = options;
        myEditor = createPreviewEditor(getIDEDemoText(), 10, 3, -1, myOptions, editable);
        installTrafficLights(myEditor);
    }

    public static String getIDEDemoText() {
        return Application.get().getName() +
            " is a full-featured IDE\n" +
            "with a high level of usability and outstanding\n" +
            "advanced code editing and refactoring support.\n" +
            "\n" +
            "abcdefghijklmnopqrstuvwxyz 0123456789 (){}[]\n" +
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ +-*/= .,;:!? #&$%@|^\n" +
            // Create empty lines in order to make the gutter wide enough to display two-digits line numbers
            // (other previews use long text and we don't want different gutter widths on color pages switching).
            "\n" +
            "\n" +
            "\n";
    }

    @RequiredUIAccess
    static void installTrafficLights(EditorEx editor) {
        EditorMarkupModel markupModel = (EditorMarkupModel) editor.getMarkupModel();
        markupModel.setErrorStripeRenderer(new DumbTrafficLightRenderer());
        markupModel.setErrorStripeVisible(true);
    }

    private static class DumbTrafficLightRenderer implements ErrorStripeRenderer {
        private final AnalyzerStatus myStatus = new AnalyzerStatus(
            PlatformIconGroup.generalInspectionsok(),
            LocalizeValue.empty(),
            LocalizeValue.empty(),
            () -> AnalyzerStatus.DEFAULT.get().getController()
        );

        @Override
        public void paint(Component c, Graphics g, Rectangle r) {
            TargetAWT.to(myStatus.getIcon()).paintIcon(c, g, r.x, r.y);
        }

        @Override
        public int getSquareSize() {
            return myStatus.getIcon().getHeight();
        }

        @Override
        public AnalyzerStatus getStatus(Editor editor) {
            return myStatus;
        }
    }

    @RequiredUIAccess
    static EditorEx createPreviewEditor(
        String text,
        int column,
        int line,
        int selectedLine,
        ColorAndFontOptions options,
        boolean editable
    ) {
        EditorFactory editorFactory = EditorFactory.getInstance();
        Document editorDocument = editorFactory.createDocument(text);
        EditorEx editor = (EditorEx) (
            editable ? editorFactory.createEditor(editorDocument) : editorFactory.createViewer(editorDocument)
        );
        editor.setColorsScheme(options.getSelectedScheme());
        EditorSettings settings = editor.getSettings();
        settings.setLineNumbersShown(true);
        settings.setWhitespacesShown(true);
        settings.setLineMarkerAreaShown(false);
        settings.setIndentGuidesShown(false);
        settings.setFoldingOutlineShown(false);
        settings.setAdditionalColumnsCount(0);
        settings.setAdditionalLinesCount(0);
        settings.setRightMarginShown(true);
        settings.setRightMargin(60);

        LogicalPosition pos = new LogicalPosition(line, column);
        editor.getCaretModel().moveToLogicalPosition(pos);
        if (selectedLine >= 0) {
            editor.getSelectionModel().setSelection(
                editorDocument.getLineStartOffset(selectedLine),
                editorDocument.getLineEndOffset(selectedLine)
            );
        }

        return editor;
    }

    @Override
    public consulo.ui.Component getComponent() {
        return myEditor.getUIComponent();
    }

    @Override
    @RequiredUIAccess
    public void updateView() {
        EditorColorsScheme scheme = updateOptionsScheme(myOptions.getSelectedScheme());

        myEditor.setColorsScheme(scheme);
        myEditor.reinitSettings();
    }

    protected EditorColorsScheme updateOptionsScheme(EditorColorsScheme selectedScheme) {
        return selectedScheme;
    }

    @Override
    public void blinkSelectedHighlightType(Object description) {
    }

    @Override
    public void addListener(ColorAndFontSettingsListener listener) {
    }

    @Override
    public void disposeUIResources() {
        EditorFactory.getInstance().releaseEditor(myEditor);
    }
}

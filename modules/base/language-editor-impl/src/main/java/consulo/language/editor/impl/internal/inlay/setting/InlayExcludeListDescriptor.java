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
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.codeEditor.CodeInsightColors;
import consulo.codeEditor.Editor;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.MarkupModel;
import consulo.disposer.Disposable;
import consulo.language.Language;
import consulo.language.editor.inlay.InlayParameterHintsProvider;
import consulo.language.editor.inlay.setting.InlayExcludeList;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.plain.PlainTextFileType;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.StringUtil;

import java.util.Set;

/**
 * The methods without parameter hints, a pattern in each line.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class InlayExcludeListDescriptor extends DialogDescriptor {
    private final InlayExcludeList myExcludeList;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;

    private String myText;

    InlayExcludeListDescriptor(InlayExcludeList excludeList, EditorBoxBuilderFactory editorBoxBuilderFactory) {
        super(CodeInsightLocalize.settingsInlayParameterHintsExcludeList());
        myExcludeList = excludeList;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
        myText = String.join("\n", excludeList.getPatterns());
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(45, 40);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        InlayParameterHintsProvider provider = myExcludeList.getProvider();

        EditorBox editorBox = myEditorBoxBuilderFactory.create(null)
            .fileType(PlainTextFileType.INSTANCE)
            .text(myText)
            .multiline()
            .editorFont()
            .customize(editor -> {
                editor.getCaretModel().moveToOffset(0);
                highlightInvalidLines(editor);
            })
            .build();
        editorBox.addValueListener(event -> {
            myText = StringUtil.notNullize(editorBox.getValue());
            Editor editor = editorBox.getEditor();
            if (editor != null) {
                highlightInvalidLines(editor);
            }
            updateOkButtonState();
        });

        DockLayout layout = DockLayout.create(Space.MEDIUM);
        layout.top(DockLayout.create(Space.NONE).right(Hyperlink.create(
            CommonLocalize.linkReset(),
            event -> editorBox.setValue(String.join("\n", provider.getDefaultBlackList().stream().sorted().toList()))
        )));
        layout.center(editorBox);

        VerticalLayout notes = VerticalLayout.create(Space.MEDIUM);
        Language baseLanguage = provider.getBlackListDependencyLanguage();
        if (baseLanguage != null) {
            notes.add(Label.create(CodeInsightLocalize.inlayHintsBaseExcludeListDescription(baseLanguage.getDisplayName())));
        }
        if (provider.getBlacklistExplanationHTML().isNotEmpty()) {
            notes.add(HtmlLabel.create(provider.getBlacklistExplanationHTML()));
        }
        layout.bottom(notes);
        return layout;
    }

    private static void highlightInvalidLines(Editor editor) {
        MarkupModel markupModel = editor.getMarkupModel();
        markupModel.removeAllHighlighters();
        int lineCount = editor.getDocument().getLineCount();
        for (int line : InlayExcludeList.findInvalidLines(editor.getDocument().getText())) {
            if (line < lineCount) {
                markupModel.addLineHighlighter(CodeInsightColors.ERRORS_ATTRIBUTES, line, HighlighterLayer.ERROR);
            }
        }
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return InlayExcludeList.findInvalidLines(myText).isEmpty();
    }

    Set<String> getPatterns() {
        return InlayExcludeList.parse(myText);
    }
}

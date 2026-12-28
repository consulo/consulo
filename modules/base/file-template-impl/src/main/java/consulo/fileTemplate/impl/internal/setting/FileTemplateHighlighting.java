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

import consulo.codeEditor.EditorHighlighter;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.TextAttributesKey;
import consulo.language.ast.IElementType;
import consulo.language.ast.TokenSet;
import consulo.language.editor.highlight.DefaultSyntaxHighlighter;
import consulo.language.editor.highlight.EditorHighlighterFactory;
import consulo.language.editor.highlight.LayerDescriptor;
import consulo.language.editor.highlight.LayeredLexerEditorHighlighter;
import consulo.language.editor.highlight.SyntaxHighlighter;
import consulo.language.editor.highlight.SyntaxHighlighterBase;
import consulo.language.editor.highlight.SyntaxHighlighterFactory;
import consulo.language.editor.template.TemplateColors;
import consulo.language.file.FileTypeManager;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.lexer.Lexer;
import consulo.language.lexer.MergingLexerAdapter;
import consulo.project.Project;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.UnknownFileType;

/**
 * Highlights the text of a template: the tags, and the text around them by the extension of the template.
 *
 * @author MYakovlev
 */
final class FileTemplateHighlighting {
    private static class TemplateHighlighter extends SyntaxHighlighterBase {
        private final Lexer myLexer = new MergingLexerAdapter(new FileTemplateTextLexer(), TokenSet.create(FileTemplateTokenType.TEXT));

        @Override
        public Lexer getHighlightingLexer() {
            return myLexer;
        }

        @Override
        public TextAttributesKey[] getTokenHighlights(IElementType tokenType) {
            if (tokenType == FileTemplateTokenType.MACRO || tokenType == FileTemplateTokenType.DIRECTIVE) {
                return pack(TemplateColors.TEMPLATE_VARIABLE_ATTRIBUTES);
            }
            return EMPTY;
        }
    }

    private FileTemplateHighlighting() {
    }

    /**
     * @return the file type of the templates themselves, {@link UnknownFileType} when no plugin gives one
     */
    static FileType getTemplateFileType() {
        return FileTypeManager.getInstance().getFileTypeByExtension("ft");
    }

    static EditorHighlighter createHighlighter(Project project, String extension) {
        if (getTemplateFileType() != UnknownFileType.INSTANCE) {
            return EditorHighlighterFactory.getInstance()
                .createEditorHighlighter(project, new LightVirtualFile("template." + extension + ".ft"));
        }

        FileType fileType = FileTypeManager.getInstance().getFileTypeByExtension(extension);
        SyntaxHighlighter originalHighlighter = SyntaxHighlighterFactory.getSyntaxHighlighter(fileType, null, null);
        if (originalHighlighter == null) {
            originalHighlighter = DefaultSyntaxHighlighter.INSTANCE;
        }

        LayeredLexerEditorHighlighter highlighter =
            new LayeredLexerEditorHighlighter(new TemplateHighlighter(), EditorColorsManager.getInstance().getGlobalScheme());
        highlighter.registerLayer(FileTemplateTokenType.TEXT, new LayerDescriptor(originalHighlighter, ""));
        return highlighter;
    }
}

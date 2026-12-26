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
package consulo.sandboxPlugin.lang.format;

import consulo.document.util.TextRange;
import consulo.language.ast.ASTNode;
import consulo.language.ast.IElementType;
import consulo.language.ast.TokenSet;
import consulo.language.ast.TokenType;
import consulo.language.codeStyle.AbstractBlock;
import consulo.language.codeStyle.Block;
import consulo.language.codeStyle.BraceStyle;
import consulo.language.codeStyle.Indent;
import consulo.language.codeStyle.Spacing;
import consulo.language.codeStyle.Wrap;
import consulo.language.psi.PsiFile;
import consulo.sandboxPlugin.lang.psi.SandElements;
import consulo.sandboxPlugin.lang.psi.SandTokens;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
class SandBlock extends AbstractBlock {
    private static final TokenSet DECLARATIONS = TokenSet.create(SandElements.CLASS, SandElements.DEF);
    private static final TokenSet DIRECTIVES = TokenSet.create(
        SandElements.FLAG_DIRECTIVE,
        SandElements.UNDEF_DIRECTIVE,
        SandElements.INCLUDE_DIRECTIVE,
        SandElements.IF_DIRECTIVE,
        SandElements.IFNDEF_DIRECTIVE,
        SandElements.ELIF_DIRECTIVE,
        SandElements.ELSE_DIRECTIVE,
        SandElements.END_DIRECTIVE
    );
    /**
     * Their text is not known to the formatter, so it is left alone.
     */
    private static final TokenSet OPAQUE = TokenSet.create(SandElements.RAW_BLOCK, SandTokens.NON_ACTIVE_SYMBOL);

    private final Indent myIndent;
    private final SandFormatOptions myOptions;

    SandBlock(ASTNode node, @Nullable Wrap wrap, Indent indent, SandFormatOptions options) {
        super(node, wrap, null);
        myIndent = indent;
        myOptions = options;
    }

    @Override
    public Indent getIndent() {
        return myIndent;
    }

    @Override
    protected List<Block> buildChildren() {
        if (isLeaf()) {
            return EMPTY;
        }

        Wrap stringsWrap = Wrap.createWrap(myOptions.stringsWrap(), true);
        boolean inBraces = false;
        List<Block> blocks = new ArrayList<>();
        for (ASTNode child = myNode.getFirstChildNode(); child != null; child = child.getTreeNext()) {
            IElementType type = child.getElementType();
            if (type == TokenType.WHITE_SPACE || child.getTextLength() == 0) {
                continue;
            }

            boolean closing = type == SandTokens.RBRACE;
            Wrap wrap = type == SandElements.STRING_EXPRESSION ? stringsWrap : null;
            blocks.add(new SandBlock(child, wrap, getChildIndent(type, inBraces && !closing), myOptions));
            if (type == SandTokens.LBRACE) {
                inBraces = true;
            }
        }
        return blocks;
    }

    private Indent getChildIndent(IElementType type, boolean inBraces) {
        if (inBraces) {
            return Indent.getSpaceIndent(myOptions.contentIndent());
        }
        if (type == SandTokens.LBRACE || type == SandTokens.RBRACE) {
            return Indent.getSpaceIndent(myOptions.braceIndent());
        }
        return Indent.getNoneIndent();
    }

    @Override
    protected Indent getChildIndent() {
        return isFile() ? Indent.getNoneIndent() : Indent.getSpaceIndent(myOptions.contentIndent());
    }

    @Override
    public @Nullable Spacing getSpacing(@Nullable Block first, Block second) {
        if (first == null) {
            return null;
        }

        IElementType left = ((SandBlock) first).getNode().getElementType();
        IElementType right = ((SandBlock) second).getNode().getElementType();
        if (OPAQUE.contains(left) || OPAQUE.contains(right)) {
            return Spacing.getReadOnlySpacing();
        }
        return isFile() ? getFileSpacing(left, right) : getDeclarationSpacing(left, right);
    }

    private Spacing getFileSpacing(IElementType left, IElementType right) {
        int blankLines = 0;
        // a comment belongs to what is below it
        if (left != SandTokens.LINE_COMMENT) {
            blankLines = Math.max(getBlankLinesAround(left), getBlankLinesAround(right));
        }
        return Spacing.createSpacing(0, 0, blankLines + 1, myOptions.keepLineBreaks(), Math.max(blankLines, myOptions.keepBlankLines()));
    }

    private int getBlankLinesAround(IElementType type) {
        if (type == SandElements.CLASS) {
            return myOptions.blankLinesAroundClass();
        }
        if (type == SandElements.DEF) {
            return myOptions.blankLinesAroundDefinition();
        }
        return DIRECTIVES.contains(type) ? myOptions.blankLinesAroundDirectives() : 0;
    }

    private Spacing getDeclarationSpacing(IElementType left, IElementType right) {
        if (left == SandTokens.LINE_COMMENT) {
            return Spacing.createSpacing(0, 0, 1, true, myOptions.keepBlankLines());
        }
        if (right == SandTokens.LBRACE) {
            return getSpacingBeforeBrace();
        }
        if (left == SandTokens.LBRACE && right == SandTokens.RBRACE) {
            return spaces(false);
        }
        if (left == SandTokens.LBRACE || right == SandTokens.RBRACE) {
            int count = myOptions.spaceWithinBraces() ? 1 : 0;
            // the closing brace is on a line of its own as soon as the strings are not in the line of the opening one
            return Spacing.createDependentLFSpacing(count, count, getBodyRange(), myOptions.keepLineBreaks(), 0);
        }
        if (right == SandTokens.COLON) {
            return spaces(myOptions.spaceBeforeColon());
        }
        if (left == SandTokens.COLON) {
            return spaces(myOptions.spaceAfterColon());
        }
        return Spacing.createSpacing(1, 1, 0, myOptions.keepLineBreaks(), myOptions.keepBlankLines());
    }

    private Spacing getSpacingBeforeBrace() {
        if (myOptions.braceStyle() == BraceStyle.EndOfLine) {
            return spaces(myOptions.spaceBeforeBrace());
        }
        if (myOptions.braceStyle() == BraceStyle.NextLineIfWrapped) {
            int count = myOptions.spaceBeforeBrace() ? 1 : 0;
            ASTNode brace = myNode.findChildByType(SandTokens.LBRACE);
            TextRange header = new TextRange(myNode.getStartOffset(), brace == null ? myNode.getStartOffset() : brace.getStartOffset());
            return Spacing.createDependentLFSpacing(count, count, header, false, 0);
        }
        return Spacing.createSpacing(0, 0, 1, false, 0);
    }

    private TextRange getBodyRange() {
        ASTNode opening = myNode.findChildByType(SandTokens.LBRACE);
        ASTNode closing = myNode.getLastChildNode();
        return opening == null ? myNode.getTextRange() : new TextRange(opening.getStartOffset(), closing.getStartOffset());
    }

    private Spacing spaces(boolean space) {
        int count = space ? 1 : 0;
        return Spacing.createSpacing(count, count, 0, false, 0);
    }

    private boolean isFile() {
        return myNode.getPsi() instanceof PsiFile;
    }

    @Override
    public boolean isLeaf() {
        return !isFile() && !DECLARATIONS.contains(myNode.getElementType()) && !DIRECTIVES.contains(myNode.getElementType());
    }
}

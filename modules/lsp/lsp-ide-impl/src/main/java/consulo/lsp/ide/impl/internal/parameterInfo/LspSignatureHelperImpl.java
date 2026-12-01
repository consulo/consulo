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
package consulo.lsp.ide.impl.internal.parameterInfo;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.Language;
import consulo.language.editor.impl.internal.parameterInfo.ParameterInfoState;
import consulo.language.editor.internal.parameterInfo.ParameterInfoModel;
import consulo.language.editor.internal.parameterInfo.ParameterInfoSegment;
import consulo.language.editor.internal.parameterInfo.ParameterInfoSegmentKind;
import consulo.language.editor.internal.parameterInfo.ParameterInfoSignature;
import consulo.language.editor.parameterInfo.ParameterInfoHandler;
import consulo.language.editor.parameterInfo.SignatureStyle;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.localize.LocalizeValue;
import consulo.lsp.server.impl.internal.LspSignatureHelper;
import consulo.lsp.server.impl.internal.protocol.ParameterInformation;
import consulo.lsp.server.impl.internal.protocol.SignatureHelp;
import consulo.lsp.server.impl.internal.protocol.SignatureInformation;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.util.lang.CharArrayUtil;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Runs the parameter info handlers of the language the way the parameter info popup does - find the call, take what
 * it would show, find the parameter at the offset, let it describe each signature - and gives the result as text with
 * the place of each parameter in it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspSignatureHelperImpl implements LspSignatureHelper {
    private static final String WHITESPACE = " \t";
    private static final String SPACE = " ";

    @Override
    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public @Nullable SignatureHelp find(Editor editor, PsiFile file, int offset) {
        Project project = file.getProject();
        if (file.getTextLength() == 0) {
            return null;
        }

        int offsetForLanguage = offset > 0 && offset == file.getTextLength() ? offset - 1 : offset;
        Language language = PsiUtilCore.getLanguageAtOffset(file, offsetForLanguage);

        Set<ParameterInfoHandler> handlers = new LinkedHashSet<>();
        handlers.addAll(ParameterInfoHandler.forLanguage(language));
        handlers.addAll(ParameterInfoHandler.forLanguage(file.getViewProvider().getBaseLanguage()));

        for (ParameterInfoHandler handler : DumbService.getInstance(project).filterByDumbAwareness(handlers)) {
            SignatureHelp help = find(handler, editor, project, file, offset);
            if (help != null) {
                return help;
            }
        }
        return null;
    }

    @RequiredReadAction
    private static @Nullable SignatureHelp find(
        ParameterInfoHandler<PsiElement, Object> handler,
        Editor editor,
        Project project,
        PsiFile file,
        int offset
    ) {
        LspCreateParameterInfoContext createContext = new LspCreateParameterInfoContext(editor, project, file, offset);
        PsiElement element = handler.findElementForParameterInfo(createContext);
        if (element == null) {
            return null;
        }

        handler.showParameterInfo(element, createContext);

        @Nullable Object[] items = createContext.getItemsToShow();
        PsiElement shownElement = createContext.getShownElement();
        if (shownElement == null || items == null || items.length == 0) {
            return null;
        }

        // the state starts the way the parameter info popup starts it, on the element the handler asked to show
        ParameterInfoState state = new ParameterInfoState(items);
        state.setParameterOwner(shownElement);
        state.setHighlighted(items.length > 1 ? createContext.getHighlightedElement() : null);

        // the parameter the caret is after: the blank before it does not move it to the next one
        int updateOffset = handler.isWhitespaceSensitive()
            ? offset
            : CharArrayUtil.shiftBackward(editor.getDocument().getCharsSequence(), offset - 1, WHITESPACE) + 1;
        LspUpdateParameterInfoContext updateContext =
            new LspUpdateParameterInfoContext(editor, project, file, updateOffset, createContext.getShownOffset(), state);

        PsiElement owner = handler.findElementForUpdatingParameterInfo(updateContext);
        handler.processFoundElementForUpdatingParameterInfo(owner, updateContext);
        if (owner == null || updateContext.isRemoved()) {
            return null;
        }

        PsiElement previousOwner = updateContext.getParameterOwner();
        if (previousOwner != null && !previousOwner.equals(owner)) {
            return null;
        }

        handler.updateParameterInfo(owner, updateContext);
        if (updateContext.isRemoved()) {
            return null;
        }

        ParameterInfoModel model = state.buildModel(handler, false, LocalizeValue.empty());
        return model.isEmpty() ? null : toSignatureHelp(model, state.getCurrentParameterIndex());
    }

    private static SignatureHelp toSignatureHelp(ParameterInfoModel model, int currentParameterIndex) {
        SignatureHelp help = new SignatureHelp();
        int active = -1;
        int firstEnabled = -1;

        List<ParameterInfoSignature> signatures = model.signatures();
        for (int i = 0; i < signatures.size(); i++) {
            ParameterInfoSignature signature = signatures.get(i);
            help.signatures.add(toSignature(signature));
            if (signature.highlighted() && active < 0) {
                active = i;
            }
            if (!signature.disabled() && firstEnabled < 0) {
                firstEnabled = i;
            }
        }

        help.activeSignature = active >= 0 ? active : Math.max(firstEnabled, 0);
        help.activeParameter = currentParameterIndex >= 0 ? currentParameterIndex : null;
        return help;
    }

    /**
     * The text is laid out the way the parameter info lays it out on one line: a separator ends a part, and the
     * parts are joined by a space. A parameter is a part which starts with a parameter segment.
     */
    private static SignatureInformation toSignature(ParameterInfoSignature signature) {
        SignatureInformation information = new SignatureInformation();
        StringBuilder label = new StringBuilder();

        boolean afterSeparator = false;
        int parameterStart = -1;
        for (ParameterInfoSegment segment : signature.segments()) {
            if (segment.kind() == ParameterInfoSegmentKind.SEPARATOR) {
                endParameter(information, label, parameterStart);
                parameterStart = -1;
                label.append(segment.text());
                afterSeparator = true;
                continue;
            }

            if (segment.text().isEmpty()) {
                continue;
            }

            if (afterSeparator) {
                label.append(SPACE);
                afterSeparator = false;
            }

            if (segment.kind() == ParameterInfoSegmentKind.PARAMETER && parameterStart < 0) {
                parameterStart = label.length();
            }

            if (parameterStart >= 0 && segment.styles().contains(SignatureStyle.HIGHLIGHT)) {
                information.activeParameter = information.parameters.size();
            }

            label.append(segment.text());
        }
        endParameter(information, label, parameterStart);

        information.label = label.toString().strip();
        return information;
    }

    private static void endParameter(SignatureInformation information, StringBuilder label, int parameterStart) {
        if (parameterStart < 0) {
            return;
        }

        ParameterInformation parameter = new ParameterInformation();
        parameter.label = new int[]{parameterStart, label.length()};
        information.parameters.add(parameter);
    }
}

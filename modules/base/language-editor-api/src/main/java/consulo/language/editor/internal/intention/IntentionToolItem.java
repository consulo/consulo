/*
 * Copyright 2013-2027 consulo.io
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
package consulo.language.editor.internal.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.DumbService;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A fix of an intention. The tool is asked again for each call, and the fix with the same class and name is taken: the fix which was shown
 * may be made for an older state of the file.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public final class IntentionToolItem implements IntentionItem {
    /**
     * A fix with the place it was registered for.
     */
    private record PlacedFixItem(QuickFix<? super ProblemDescriptor> fix, ProblemDescriptor descriptor) implements IntentionItem {
        @Override
        public QuickFix<? super ProblemDescriptor> getFix() {
            return fix;
        }

        @Override
        @RequiredReadAction
        public boolean isAvailable(Project project, @Nullable Editor editor, PsiFile file) {
            return QuickFixCalls.isAvailable(fix, descriptor);
        }

        @Override
        public void invoke(Project project, @Nullable Editor editor, PsiFile file) {
            fix.applyFix(project, descriptor);
        }

        @Override
        @RequiredReadAction
        public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile file) {
            if (!(fix instanceof LocalQuickFix localFix)) {
                return IntentionPreviewInfo.EMPTY;
            }
            IntentionPreviewInfo info = localFix.generatePreview(project, descriptor);
            if (info != IntentionPreviewInfo.FALLBACK_DIFF) {
                return info;
            }
            if (localFix.getElementToMakeWritable(file) != file) {
                return IntentionPreviewInfo.EMPTY;
            }
            // the fix was made for the copy, so its elements are from there
            localFix.applyFix(project, descriptor);
            return IntentionPreviewInfo.DIFF;
        }
    }

    private static final class Holder implements IntentionHolder {
        private final IntentionContext myContext;
        private final List<PlacedFixItem> myItems = new ArrayList<>();

        private Holder(IntentionContext context) {
            myContext = context;
        }

        @Override
        public void registerFix(PsiElement element, QuickFix<? super ProblemDescriptor> fix) {
            add(element, null, fix);
        }

        @Override
        public void registerFix(PsiElement element, TextRange rangeInElement, QuickFix<? super ProblemDescriptor> fix) {
            add(element, rangeInElement, fix);
        }

        private void add(PsiElement element, @Nullable TextRange rangeInElement, QuickFix<? super ProblemDescriptor> fix) {
            ProblemDescriptor descriptor = new IntentionProblemDescriptor(
                fix,
                myContext.file(),
                myContext.editor(),
                myContext.offset(),
                element,
                rangeInElement
            );
            myItems.add(new PlacedFixItem(fix, descriptor));
        }
    }

    private final IntentionTool myTool;
    private final PlacedFixItem myItem;
    private final LocalizeValue myText;

    private IntentionToolItem(IntentionTool tool, PlacedFixItem item) {
        myTool = tool;
        myItem = item;
        myText = item.getText();
    }

    @RequiredReadAction
    public static List<IntentionToolItem> collect(IntentionTool tool, Project project, @Nullable Editor editor, PsiFile file) {
        List<IntentionToolItem> result = new ArrayList<>();
        for (PlacedFixItem item : build(tool, project, editor, file)) {
            result.add(new IntentionToolItem(tool, item));
        }
        return result;
    }

    @RequiredReadAction
    private static List<PlacedFixItem> build(IntentionTool tool, Project project, @Nullable Editor editor, PsiFile file) {
        int offset = editor == null ? 0 : editor.getCaretModel().getOffset();
        IntentionContext context = new IntentionContext(project, editor, file, offset);
        Holder holder = new Holder(context);
        tool.buildFixes(context, holder);
        return holder.myItems;
    }

    @RequiredReadAction
    private @Nullable PlacedFixItem find(Project project, @Nullable Editor editor, PsiFile file) {
        for (PlacedFixItem item : build(myTool, project, editor, file)) {
            if (item.getFix().getClass() == getFix().getClass() && item.getText().equals(myText)) {
                return item;
            }
        }
        return null;
    }

    public IntentionTool getTool() {
        return myTool;
    }

    @Override
    public QuickFix<? super ProblemDescriptor> getFix() {
        return myItem.getFix();
    }

    @Override
    public LocalizeValue getText() {
        return myText;
    }

    @Override
    @RequiredReadAction
    public boolean isAvailable(Project project, @Nullable Editor editor, PsiFile file) {
        PlacedFixItem item = find(project, editor, file);
        return item != null && item.isAvailable(project, editor, file);
    }

    @Override
    @RequiredReadAction
    public void invoke(Project project, @Nullable Editor editor, PsiFile file) {
        PlacedFixItem item = find(project, editor, file);
        if (item != null) {
            item.invoke(project, editor, file);
        }
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile file) {
        PlacedFixItem item = find(project, editor, file);
        if (item != null) {
            return item.generatePreview(project, editor, file);
        }
        // the intention may ask for what the copy does not have, an injection for example. A fix which writes nothing may still
        // describe what it does
        return myItem.getFix() instanceof LocalQuickFix fix && !fix.startInWriteAction()
            ? fix.generatePreview(project, new IntentionProblemDescriptor(fix, file, editor))
            : IntentionPreviewInfo.EMPTY;
    }

    @Override
    public boolean isDumbAware() {
        return DumbService.isDumbAware(myTool) || myItem.isDumbAware();
    }

    @Override
    public String toString() {
        return myTool.getId() + ": " + myText;
    }
}

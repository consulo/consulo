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
package consulo.it.codeInsight;

import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.language.editor.impl.internal.intention.IntentionDescriptorImpl;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewEditor;
import consulo.language.editor.intention.IntentionDescriptor;
import consulo.language.editor.intention.IntentionFix;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A fix takes its place from the descriptor, so the same fix is previewed on the copy of the file when the descriptor is moved there.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
@ExtendWith(HeadlessProjectExtension.class)
public class IntentionFixTest {
    private static final String TEXT = "class Item {}\nclass Other {}\n";
    private static final int OTHER_OFFSET = 20;

    @Test
    public void theDescriptorKnowsThePlace(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = configure(fixture);

        ReadAction.run(() -> {
            PsiElement element = file.findElementAt(OTHER_OFFSET);
            RenameFix fix = new RenameFix();
            IntentionDescriptor descriptor =
                new IntentionDescriptorImpl(fix, file, null, OTHER_OFFSET + 1, element, new TextRange(1, 3));

            assertThat(descriptor.getProject()).isSameAs(fixture.getProject());
            assertThat(descriptor.getFile()).isSameAs(file);
            assertThat(descriptor.getEditor()).isNull();
            assertThat(descriptor.getOffset()).isEqualTo(OTHER_OFFSET + 1);
            assertThat(descriptor.getPsiElement()).isSameAs(element);
            assertThat(descriptor.getTextRange()).isEqualTo(new TextRange(OTHER_OFFSET + 1, OTHER_OFFSET + 3));
            assertThat(descriptor.getDescriptionTemplate()).isEqualTo(fix.getName());
            assertThat(descriptor.getFixes()).containsExactly(fix);
        });
    }

    @Test
    public void aFixIsPreviewedOnTheCopy(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = configure(fixture);

        Preview preview = preview(fixture, file, new RenameFix());

        assertThat(preview.info()).isSameAs(IntentionPreviewInfo.DIFF);
        assertThat(preview.text()).isEqualTo("class Item {}\nclass Thing {}\n");
        assertFileUntouched(fixture);
    }

    @Test
    public void aFixWithAnElementOfTheFileIsNotAppliedToTheCopy(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = configure(fixture);
        PsiElement element = ReadAction.compute(() -> file.findElementAt(OTHER_OFFSET));

        Preview preview = preview(fixture, file, new RenameElementFix(element));

        assertThat(preview.info()).isSameAs(IntentionPreviewInfo.FALLBACK_DIFF);
        assertThat(preview.text()).isEqualTo(TEXT);
        assertFileUntouched(fixture);
    }

    @Test
    public void aFixWhichIsNotAWriteIsNotApplied(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = configure(fixture);

        Preview preview = preview(fixture, file, new RenameFix() {
            @Override
            public boolean startInWriteAction() {
                return false;
            }
        });

        assertThat(preview.info()).isSameAs(IntentionPreviewInfo.EMPTY);
        assertThat(preview.text()).isEqualTo(TEXT);
    }

    @Test
    public void thePreviewNeverChangesTheFileItself(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = configure(fixture);

        IntentionPreviewInfo info = ReadAction.compute(() -> {
            RenameFix fix = new RenameFix();
            PsiElement element = file.findElementAt(OTHER_OFFSET);
            return fix.generatePreview(
                fixture.getProject(),
                new IntentionDescriptorImpl(fix, file, null, OTHER_OFFSET, element, null)
            );
        });

        assertThat(info).isSameAs(IntentionPreviewInfo.EMPTY);
        assertFileUntouched(fixture);
    }

    private record Preview(IntentionPreviewInfo info, String text) {
    }

    private static PsiFile configure(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = fixture.configureByText("some.sand", TEXT);
        HeadlessProjects.awaitIdle(fixture.getProject());
        return file;
    }

    private static Preview preview(CodeInsightTestFixture fixture, PsiFile file, IntentionFix fix) throws Exception {
        Project project = fixture.getProject();
        Document document = fixture.getDocument();
        Editor editor = HeadlessUIThread.compute(() -> EditorFactory.getInstance().createEditor(document, project));
        try {
            return ReadAction.compute(() -> {
                IntentionDescriptor descriptor =
                    new IntentionDescriptorImpl(fix, file, editor, OTHER_OFFSET, file.findElementAt(OTHER_OFFSET), null);
                PsiFile copy = IntentionPreviewUtils.obtainCopyForPreview(file);
                IntentionPreviewEditor editorCopy = new IntentionPreviewEditor(copy, editor.getSettings());
                editorCopy.getCaretModel().moveToOffset(OTHER_OFFSET);

                IntentionDescriptor previewDescriptor = descriptor.getDescriptorForPreview(copy, editorCopy);
                assertThat(previewDescriptor.getFile()).isSameAs(copy);
                assertThat(previewDescriptor.getEditor()).isSameAs(editorCopy);
                assertThat(previewDescriptor.getOffset()).isEqualTo(OTHER_OFFSET);
                assertThat(previewDescriptor.getPsiElement().getContainingFile()).isSameAs(copy);

                IntentionPreviewInfo[] info = new IntentionPreviewInfo[1];
                IntentionPreviewUtils.previewSession(editorCopy, () -> info[0] = fix.generatePreview(project, previewDescriptor));
                return new Preview(info[0], editorCopy.getDocument().getText());
            });
        }
        finally {
            HeadlessUIThread.run(() -> EditorFactory.getInstance().releaseEditor(editor));
        }
    }

    private static void assertFileUntouched(CodeInsightTestFixture fixture) {
        assertThat(fixture.getDocument().getText()).isEqualTo(TEXT);
        assertThat(ReadAction.<String, RuntimeException>compute(() -> fixture.getFile().getText())).isEqualTo(TEXT);
    }

    private static class RenameFix implements IntentionFix {
        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Rename to Thing");
        }

        @Override
        public void applyFix(Project project, IntentionDescriptor descriptor) {
            TextRange range = descriptor.getTextRange();
            descriptor.getFile().getFileDocument().replaceString(range.getStartOffset(), range.getEndOffset(), "Thing");
        }
    }

    private static final class RenameElementFix implements IntentionFix {
        private final PsiElement myElement;

        private RenameElementFix(PsiElement element) {
            myElement = element;
        }

        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Rename to Thing");
        }

        @Override
        public void applyFix(Project project, IntentionDescriptor descriptor) {
            TextRange range = myElement.getTextRange();
            myElement.getContainingFile().getFileDocument().replaceString(range.getStartOffset(), range.getEndOffset(), "Thing");
        }
    }
}

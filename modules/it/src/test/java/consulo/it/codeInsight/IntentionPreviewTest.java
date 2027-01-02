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
package consulo.it.codeInsight;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.SideEffectGuard;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewComputable;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult.DiffInfo;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult.Fragment;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult.HighlightingType;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.scheme.InspectionManager;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionHolder;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.internal.intention.CachedIntentions;
import consulo.language.editor.internal.intention.IntentionActionDescriptor;
import consulo.language.editor.internal.intention.IntentionFixItem;
import consulo.language.editor.internal.intention.IntentionItem;
import consulo.language.editor.internal.intention.IntentionToolItem;
import consulo.language.editor.internal.intention.IntentionsInfo;
import consulo.language.editor.internal.intention.ProblemFixItem;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The preview of an intention runs it on a copy of the file, off the UI thread: the copy gives the diff, and the file
 * itself, and everything around it, stays as it was.
 *
 * @author VISTALL
 * @since 2026-12-24
 */
@ExtendWith(HeadlessProjectExtension.class)
public class IntentionPreviewTest {
    private static final String TEXT = "class Item {}\nclass Other {}\n";

    private static volatile boolean ourRunOnUIThread;
    private static volatile int ourSettingsChanges;

    @Test
    public void anIntentionIsPreviewedOnACopy(CodeInsightTestFixture fixture) throws Exception {
        ourRunOnUIThread = false;

        IntentionPreviewInfo info = preview(fixture, 6, (project, file, editor) -> new IntentionFixItem(new RenameInDocument()));

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        IntentionPreviewDiffResult diff = (IntentionPreviewDiffResult) info;
        assertThat(diff.getNewText()).isEqualTo("class Thing {}\nclass Other {}\n");
        assertThat(ourRunOnUIThread).isFalse();
        assertFileUntouched(fixture);

        assertThat(diff.getDiffs()).hasSize(1);
        DiffInfo chunk = diff.getDiffs().getFirst();
        assertThat(chunk.fileText()).isEqualTo("class Thing {}");
        assertThat(chunk.startLine()).isZero();
        assertThat(chunk.fragments()).containsExactly(new Fragment(HighlightingType.UPDATED, 6, 11));
    }

    /**
     * The document managers of all the open projects hear of a change of the copy.
     */
    @Test
    public void anotherOpenProjectIsNoObstacle(CodeInsightTestFixture fixture, HeadlessProjects projects) throws Exception {
        Project other = projects.open();
        HeadlessProjects.awaitIdle(other);

        IntentionPreviewInfo info = preview(fixture, 6, (project, file, editor) -> new IntentionFixItem(new RenameInDocument()));

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        assertFileUntouched(fixture);
    }

    @Test
    public void aQuickFixIsPreviewedOnTheElementOfTheCopy(CodeInsightTestFixture fixture) throws Exception {
        IntentionPreviewInfo info = preview(fixture, 21, (project, file, editor) -> {
            ProblemDescriptor descriptor = InspectionManager.getInstance(project).newProblemDescriptor(LocalizeValue.of("problem"))
                .range(file.findElementAt(20))
                .highlightType(ProblemHighlightType.WARNING)
                .onTheFly(true)
                .withFix(new RenameFix())
                .create();
            return ProblemFixItem.collect(descriptor).getFirst();
        });

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        assertThat(((IntentionPreviewDiffResult) info).getNewText()).isEqualTo("class Item {}\nclass Thing {}\n");
        assertFileUntouched(fixture);
    }

    @Test
    public void aFixOfAnIntentionIsMadeAgainForTheCopy(CodeInsightTestFixture fixture) throws Exception {
        IntentionPreviewInfo info = preview(
            fixture,
            20,
            (project, file, editor) -> IntentionToolItem.collect(new RenameTool(), project, editor, file).get(1)
        );

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        assertThat(((IntentionPreviewDiffResult) info).getNewText()).isEqualTo("class Item {}\nclass Object {}\n");
        assertFileUntouched(fixture);
    }

    @Test
    public void anIntentionOffersAFixOfInspections(CodeInsightTestFixture fixture) throws Exception {
        IntentionPreviewInfo info = preview(
            fixture,
            20,
            (project, file, editor) -> {
                IntentionToolItem item = IntentionToolItem.collect(new RenameTool(), project, editor, file).get(3);
                assertThat(item.getFix()).isInstanceOf(RenameFix.class);
                assertThat(item.isAvailable(project, editor, file)).isTrue();
                return item;
            }
        );

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        assertThat(((IntentionPreviewDiffResult) info).getNewText()).isEqualTo("class Item {}\nclass Thing {}\n");
        assertFileUntouched(fixture);
    }

    /**
     * The fix is registered by an intention and by an inspection in the other tests.
     */
    @Test
    public void theSameFixIsRegisteredForAHighlighting(CodeInsightTestFixture fixture) throws Exception {
        IntentionPreviewInfo info = preview(
            fixture,
            0,
            (project, file, editor) -> {
                PsiElement element = file.findElementAt(20);
                RenameFix fix = new RenameFix();
                // the caret is not at the element: the fix gets the element of the highlighting
                return new ProblemFixItem(fix, ProblemFixItem.createDescriptor(fix, element, LocalizeValue.of("problem")));
            }
        );

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        assertThat(((IntentionPreviewDiffResult) info).getNewText()).isEqualTo("class Item {}\nclass Thing {}\n");
        assertFileUntouched(fixture);
    }

    @Test
    public void theSameFixOfAHighlightingAndOfAnIntentionIsShownOnce(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = fixture.configureByText("some.sand", TEXT);
        HeadlessProjects.awaitIdle(fixture.getProject());

        ReadAction.run(() -> {
            IntentionsInfo info = new IntentionsInfo();
            info.errorFixesToShow.add(new IntentionActionDescriptor(new IntentionFixItem(new RenameFix()), null));
            info.intentionsToShow.add(new IntentionActionDescriptor(new IntentionFixItem(new RenameFix()), null));

            CachedIntentions intentions = CachedIntentions.create(fixture.getProject(), file, null, info);

            assertThat(intentions.getAllActions()).hasSize(1);
        });
    }

    /**
     * In batch mode a fix gets the descriptor of the inspection itself, without an editor.
     */
    @Test
    public void aProblemHasAPlaceWithoutAnEditor(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = fixture.configureByText("some.sand", TEXT);
        HeadlessProjects.awaitIdle(fixture.getProject());

        ReadAction.run(() -> {
            ProblemDescriptor descriptor = InspectionManager.getInstance(fixture.getProject())
                .newProblemDescriptor(LocalizeValue.of("problem"))
                .range(file.findElementAt(20))
                .highlightType(ProblemHighlightType.WARNING)
                .withFix(new RenameFix())
                .create();

            assertThat(descriptor.getProject()).isSameAs(fixture.getProject());
            assertThat(descriptor.getFile()).isSameAs(file);
            assertThat(descriptor.getEditor()).isNull();
            assertThat(descriptor.getOffset()).isEqualTo(20);
            assertThat(descriptor.getTextRange()).isEqualTo(new TextRange(20, 25));
        });
    }

    @Test
    public void anIntentionWithNoDiffShowsItsDescription(CodeInsightTestFixture fixture) throws Exception {
        ourSettingsChanges = 0;

        IntentionPreviewInfo info = preview(
            fixture,
            20,
            (project, file, editor) -> IntentionToolItem.collect(new RenameTool(), project, editor, file).get(2)
        );

        assertThat(info).isInstanceOf(IntentionPreviewInfo.Html.class);
        assertThat(((IntentionPreviewInfo.Html) info).content().toString()).contains("Renames the element");
        assertThat(ourSettingsChanges).isZero();
    }

    @Test
    public void anActionWhichIsNotAWriteIsNotRun(CodeInsightTestFixture fixture) throws Exception {
        ourSettingsChanges = 0;

        IntentionPreviewInfo info = preview(fixture, 6, (project, file, editor) -> new IntentionFixItem(new ChangeSettings()));

        assertThat(info).isSameAs(IntentionPreviewInfo.EMPTY);
        assertThat(ourSettingsChanges).isZero();
        assertFileUntouched(fixture);
    }

    @Test
    public void nothingIsLeftForLaterByAPreview(CodeInsightTestFixture fixture) {
        assertThatThrownBy(() -> SideEffectGuard.computeWithoutSideEffects(() -> {
            Application.get().invokeLater(() -> ourSettingsChanges++);
            return null;
        })).isInstanceOf(SideEffectGuard.SideEffectNotAllowedException.class);
    }

    private interface ActionFactory {
        IntentionItem create(Project project, PsiFile file, Editor editor);
    }

    private static IntentionPreviewInfo preview(CodeInsightTestFixture fixture, int offset, ActionFactory factory) throws Exception {
        PsiFile file = fixture.configureByText("some.sand", TEXT);
        Project project = fixture.getProject();
        HeadlessProjects.awaitIdle(project);
        Document document = fixture.getDocument();

        Editor editor = HeadlessUIThread.compute(() -> {
            Editor created = EditorFactory.getInstance().createEditor(document, project);
            created.getCaretModel().moveToOffset(offset);
            return created;
        });
        try {
            return ReadAction.compute(() -> new IntentionPreviewComputable(
                project,
                factory.create(project, file, editor),
                file,
                editor,
                IntentionPreviewComputable.OFFSET_FROM_EDITOR
            ).call());
        }
        finally {
            HeadlessUIThread.run(() -> EditorFactory.getInstance().releaseEditor(editor));
        }
    }

    private static void assertFileUntouched(CodeInsightTestFixture fixture) {
        assertThat(fixture.getDocument().getText()).isEqualTo(TEXT);
        assertThat(ReadAction.<String, RuntimeException>compute(() -> fixture.getFile().getText())).isEqualTo(TEXT);
    }

    private static void rename(Project project, Document document, PsiElement element) {
        if (HeadlessUIThread.isUIThread()) {
            ourRunOnUIThread = true;
        }
        document.replaceString(element.getTextRange().getStartOffset(), element.getTextRange().getEndOffset(), "Thing");
        PsiDocumentManager.getInstance(project).commitDocument(document);
    }

    private static final class RenameInDocument implements LocalQuickFix {
        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Rename to Thing");
        }

        @Override
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            rename(project, descriptor.getEditor().getDocument(), descriptor.getPsiElement());
        }
    }

    private static final class RenameFix implements LocalQuickFix {
        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Rename to Thing");
        }

        @Override
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            rename(project, element.getContainingFile().getFileDocument(), element);
        }
    }

    private static final class ChangeSettings implements LocalQuickFix {
        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Change settings");
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            ourSettingsChanges++;
        }
    }

    /**
     * Keeps the element in the fix: the elements of the file are not from the copy, so the intention must be asked again for the copy.
     */
    private static final class RenameTool extends IntentionTool {
        @Override
        public String getId() {
            return "test.rename";
        }

        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Rename");
        }

        @Override
        public LocalizeValue[] getGroupPath() {
            return new LocalizeValue[0];
        }

        @Override
        public LocalizeValue getDescription() {
            return LocalizeValue.of("Renames the element");
        }

        @Override
        public void buildFixes(IntentionContext context, IntentionHolder holder) {
            PsiElement element = context.findLeaf();
            if (element == null) {
                return;
            }
            holder.registerFix(element, new RenameElementFix(element, "Thing"));
            holder.registerFix(element, new RenameElementFix(element, "Object"));
            holder.registerFix(element, new ChangeSettings());
            holder.registerFix(element, new RenameFix());
        }
    }

    private static final class RenameElementFix implements LocalQuickFix {
        private final PsiElement myElement;
        private final String myNewName;

        private RenameElementFix(PsiElement element, String newName) {
            myElement = element;
            myNewName = newName;
        }

        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Rename to " + myNewName);
        }

        @Override
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            TextRange range = myElement.getTextRange();
            myElement.getContainingFile().getFileDocument().replaceString(range.getStartOffset(), range.getEndOffset(), myNewName);
        }
    }
}

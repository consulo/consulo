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
package consulo.it.refactoring;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.internal.ApplicationEx;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.it.AllowLogError;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessAnswers;
import consulo.it.HeadlessDialog;
import consulo.it.HeadlessProjectExtension;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.sandboxPlugin.lang.refactoring.changeSignature.SandChangeSignatureProcessor;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.usage.UsageInfo;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static consulo.it.index.ScanningTestSupport.awaitIdle;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The phases of a refactoring: usages and conflicts are found in one background read action, the user is asked on the UI
 * thread without a lock, the code is changed in a write action inside a command, and what was left for later runs after
 * the command.
 *
 * @author VISTALL
 * @since 2026-12-23
 */
@ExtendWith(HeadlessProjectExtension.class)
public class RefactoringPhasesTest {
    private static final LocalizeValue CONFLICT = LocalizeValue.of("Item is used by a framework");

    private Disposable myScope;

    @BeforeEach
    public void setUp() {
        myScope = Disposable.newDisposable();
    }

    @AfterEach
    public void tearDown() {
        Disposer.dispose(myScope);
    }

    @Test
    public void everyPhaseRunsOnItsThread(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        PsiFile user = fixture.addFileToProject("src/user.sand", "class User : Item {}\n");
        RecordingProcessor processor = processor(fixture.getProject(), item, "Thing");

        assertThat(run(fixture.getProject(), processor)).isTrue();

        assertThat(processor.myPhases).containsExactly("findUsages", "collectConflicts", "preprocess", "prepared", "perform", "after");
        assertThat(processor.myFindUsages).isEqualTo(Context.BACKGROUND_READ);
        assertThat(processor.myCollectConflicts).isEqualTo(Context.BACKGROUND_READ);
        assertThat(processor.myPreprocess).isEqualTo(Context.UI);
        assertThat(processor.myPrepared).isEqualTo(Context.UI);
        assertThat(processor.myPerform).isEqualTo(Context.UI_WRITE_IN_COMMAND);
        assertThat(processor.myAfter).isEqualTo(Context.UI);
        assertThat(ReadAction.compute(item::getText)).isEqualTo("class Thing {}\n");
        assertThat(ReadAction.compute(user::getText)).isEqualTo("class User : Thing {}\n");
    }

    @Test
    public void conflictIsAskedOnceAndContinueRefactorsOnce(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        fixture.addFileToProject("src/user.sand", "class User : Item {}\n");
        RecordingProcessor processor = processor(fixture.getProject(), item, "Thing");
        processor.myConflict = CONFLICT;
        HeadlessAnswers answers = HeadlessAnswers.of(myScope).dialog(ConflictsDialogDescriptor.class, HeadlessDialog::pressOk);

        assertThat(run(fixture.getProject(), processor)).isTrue();

        answers.assertAllAnswered();
        assertThat(processor.myPhases).containsExactly("findUsages", "collectConflicts", "preprocess", "prepared", "perform", "after");
        assertThat(ReadAction.compute(item::getText)).isEqualTo("class Thing {}\n");
    }

    @Test
    public void cancelledConflictChangesNothing(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        PsiFile user = fixture.addFileToProject("src/user.sand", "class User : Item {}\n");
        RecordingProcessor processor = processor(fixture.getProject(), item, "Thing");
        processor.myConflict = CONFLICT;
        HeadlessAnswers answers = HeadlessAnswers.of(myScope).dialog(ConflictsDialogDescriptor.class, HeadlessDialog::pressCancel);

        assertThat(run(fixture.getProject(), processor)).isFalse();

        answers.assertAllAnswered();
        assertThat(processor.myPhases).containsExactly("findUsages", "collectConflicts", "preprocess");
        assertThat(ReadAction.compute(item::getText)).isEqualTo("class Item {}\n");
        assertThat(ReadAction.compute(user::getText)).isEqualTo("class User : Item {}\n");
    }

    @Test
    public void withoutConflictsNothingIsAsked(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        RecordingProcessor processor = processor(fixture.getProject(), item, "Thing");
        HeadlessAnswers answers = HeadlessAnswers.of(myScope);

        assertThat(run(fixture.getProject(), processor)).isTrue();

        assertThat(answers.shown()).isEmpty();
    }

    @Test
    public void usagesReplacedWhileCollectingConflictsReachTheWrite(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        PsiFile user = fixture.addFileToProject("src/user.sand", "class User : Item {}\n");
        RecordingProcessor processor = processor(fixture.getProject(), item, "Thing");
        processor.myDropUsages = true;

        assertThat(run(fixture.getProject(), processor)).isTrue();

        assertThat(processor.myPerformedUsages).isZero();
        assertThat(ReadAction.compute(item::getText)).isEqualTo("class Thing {}\n");
        assertThat(ReadAction.compute(user::getText)).isEqualTo("class User : Item {}\n");
    }

    @Test
    public void questionReadsPsiInTheBackground(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        RecordingProcessor processor = processor(fixture.getProject(), item, "Thing");
        processor.myReadBeforeAsking = true;

        assertThat(run(fixture.getProject(), processor)).isTrue();

        assertThat(processor.myReadBetweenQuestions).isEqualTo(Context.BACKGROUND_READ);
        assertThat(processor.myPhases).containsExactly(
            "findUsages",
            "collectConflicts",
            "preprocess",
            "read",
            "prepared",
            "perform",
            "after"
        );
    }

    @Test
    public void futureCompletesOnTheUiThread(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        fixture.addFileToProject("src/user.sand", "class User : Item {}\n");

        RecordingProcessor refactored = processor(fixture.getProject(), item, "Thing");
        assertThat(completedOnUiThread(fixture.getProject(), refactored)).isTrue();

        // declined in the conflicts dialog: the coroutine ends early, in its background read step
        RecordingProcessor declined = processor(fixture.getProject(), item, "Other");
        declined.myConflict = CONFLICT;
        HeadlessAnswers.of(myScope).dialog(ConflictsDialogDescriptor.class, HeadlessDialog::pressCancel);
        assertThat(completedOnUiThread(fixture.getProject(), declined)).isTrue();
    }

    private static boolean completedOnUiThread(Project project, RecordingProcessor processor) throws Exception {
        // a plain stage, attached on the UI thread: it runs on the thread which completes the future
        CompletableFuture<Boolean> onUiThread = project.getUIAccess()
            .giveAndWaitIfNeed(() -> processor.runAsync().handle((result, error) -> UIAccess.isUIThread()));
        return onUiThread.get(60, TimeUnit.SECONDS);
    }

    @Test
    @AllowLogError({"consulo.language.editor.refactoring", "consulo.application"})
    public void failureInTheWriteFinishesTheCommandAndRefactorsNothing(CodeInsightTestFixture fixture) throws Exception {
        PsiFile item = fixture.addFileToProject("src/item.sand", "class Item {}\n");
        RecordingProcessor processor = processor(fixture.getProject(), item, "Thing");
        processor.myFailInWrite = true;

        CompletableFuture<Boolean> result = fixture.getProject().getUIAccess().giveAndWaitIfNeed(processor::runAsync);

        // the failure is logged, the refactoring ends as not done
        assertThat(result.get(60, TimeUnit.SECONDS)).isFalse();
        assertThat(processor.myPhases).endsWith("perform", "after");
        assertThat(fixture.getProject().getUIAccess().giveAndWaitIfNeed(() -> CommandProcessor.getInstance().hasCurrentCommand()))
            .isFalse();

        // the next refactoring is not disturbed by the failed one
        RecordingProcessor next = processor(fixture.getProject(), item, "Thing");
        assertThat(run(fixture.getProject(), next)).isTrue();
        assertThat(ReadAction.compute(item::getText)).isEqualTo("class Thing {}\n");
    }

    private RecordingProcessor processor(Project project, PsiFile file, String newName) throws Exception {
        awaitIdle(project);
        SandClass sandClass = ReadAction.compute(() -> Objects.requireNonNull(PsiTreeUtil.findChildOfType(file, SandClass.class)));
        RecordingProcessor processor = new RecordingProcessor(project, sandClass, newName);
        processor.setPrepareSuccessfulSwingThreadCallback(() -> processor.record("prepared"));
        return processor;
    }

    private static @Nullable Boolean run(Project project, RecordingProcessor processor) throws Exception {
        CompletableFuture<Boolean> result = project.getUIAccess().giveAndWaitIfNeed(processor::runAsync);
        return result.get(60, TimeUnit.SECONDS);
    }

    /**
     * Where a phase ran.
     */
    private enum Context {
        BACKGROUND_READ,
        UI,
        UI_WRITE_IN_COMMAND,
        OTHER;

        static Context current() {
            ApplicationEx application = (ApplicationEx) Application.get();
            boolean ui = UIAccess.isUIThread();
            boolean write = application.isWriteAccessAllowed();
            boolean command = CommandProcessor.getInstance().hasCurrentCommand();
            if (!ui && application.holdsReadLock() && !write) {
                return BACKGROUND_READ;
            }
            if (ui && write && command) {
                return UI_WRITE_IN_COMMAND;
            }
            if (ui && !write && !command && !application.holdsReadLock()) {
                return UI;
            }
            return OTHER;
        }
    }

    private static class RecordingProcessor extends SandChangeSignatureProcessor {
        private final SandClass mySandClass;
        private final List<String> myPhases = Collections.synchronizedList(new ArrayList<>());

        private @Nullable LocalizeValue myConflict;
        private boolean myDropUsages;
        private boolean myReadBeforeAsking;
        private boolean myFailInWrite;

        private @Nullable Context myFindUsages;
        private @Nullable Context myCollectConflicts;
        private @Nullable Context myPreprocess;
        private @Nullable Context myPrepared;
        private @Nullable Context myReadBetweenQuestions;
        private @Nullable Context myPerform;
        private @Nullable Context myAfter;
        private int myPerformedUsages = -1;

        RecordingProcessor(Project project, SandClass sandClass, String newName) {
            super(project, sandClass, newName, "", List.of(), null);
            mySandClass = sandClass;
        }

        void record(String phase) {
            myPhases.add(phase);
            if ("prepared".equals(phase)) {
                myPrepared = Context.current();
            }
        }

        @Override
        @RequiredReadAction
        protected UsageInfo[] findUsages() {
            record("findUsages");
            myFindUsages = Context.current();
            return super.findUsages();
        }

        @Override
        @RequiredReadAction
        protected void collectConflicts(SimpleReference<UsageInfo[]> refUsages, MultiMap<PsiElement, LocalizeValue> conflicts) {
            record("collectConflicts");
            myCollectConflicts = Context.current();
            LocalizeValue conflict = myConflict;
            if (conflict != null) {
                conflicts.putValue(mySandClass, conflict);
            }
            if (myDropUsages) {
                refUsages.set(UsageInfo.EMPTY_ARRAY);
            }
        }

        @Override
        @RequiredUIAccess
        protected CompletableFuture<Boolean> preprocessUsagesAsync(
            SimpleReference<UsageInfo[]> refUsages,
            MultiMap<PsiElement, LocalizeValue> conflicts
        ) {
            record("preprocess");
            myPreprocess = Context.current();
            if (!myReadBeforeAsking) {
                return super.preprocessUsagesAsync(refUsages, conflicts);
            }
            return continueOnUI(
                computeInReadAction(LocalizeValue.of("Reading"), () -> {
                    record("read");
                    myReadBetweenQuestions = Context.current();
                    return Boolean.TRUE;
                }),
                read -> super.preprocessUsagesAsync(refUsages, conflicts)
            );
        }

        @Override
        @RequiredReadAction
        protected void performRefactoring(UsageInfo[] usages) {
            record("perform");
            myPerform = Context.current();
            myPerformedUsages = usages.length;
            runAfterRefactoring(() -> {
                record("after");
                myAfter = Context.current();
            });
            if (myFailInWrite) {
                throw new IllegalStateException("broken write");
            }
            super.performRefactoring(usages);
        }
    }
}

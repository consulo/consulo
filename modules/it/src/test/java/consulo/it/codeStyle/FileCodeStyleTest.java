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
package consulo.it.codeStyle;

import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.component.ProcessCanceledException;
import consulo.document.Document;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.internal.HeadlessCodeStyleModifier;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.internal.CodeStyleCachingService;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.plain.PlainTextLanguage;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.SandLanguage;
import consulo.sandboxPlugin.lang.codeStyle.SandCodeStyle;
import consulo.undoRedo.CommandProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A code style which is changed or generated for a single file.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessProjectExtension.class)
public class FileCodeStyleTest {
    @AfterEach
    public void clear() {
        HeadlessCodeStyleModifier.setFiller(null);
    }

    @Test
    public void valuesOfTheFileGoFirst(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        PsiFile other = addFile(fixture, "plain", ".sand", "class A{}");
        HeadlessCodeStyleModifier.setFiller(layer -> {
            layer.set(StandardCodeStyle.INDENT_SIZE, 3);
            layer.set(StandardCodeStyle.RIGHT_MARGIN, 60);
            layer.set(SandLanguage.INSTANCE, StandardCodeStyle.INDENT_SIZE, 7);
            layer.set(SandLanguage.INSTANCE, SandCodeStyle.STRINGS_WRAP, WrapType.ALWAYS);
        });

        CodeStyleSettings settings = getSettings(file);
        CodeStyleValues values = settings.getValues(SandLanguage.INSTANCE);
        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).as("the one of the language").isEqualTo(7);
        assertThat(values.getSource(StandardCodeStyle.INDENT_SIZE)).isEqualTo(CodeStyleValues.Source.FILE);
        assertThat(values.get(SandCodeStyle.STRINGS_WRAP)).isEqualTo(WrapType.ALWAYS);
        assertThat(settings.getLanguageIndentOptions(SandLanguage.INSTANCE).INDENT_SIZE).isEqualTo(7);
        assertThat(settings.getRightMargin(SandLanguage.INSTANCE)).isEqualTo(60);
        assertThat(settings.getLanguageIndentOptions(PlainTextLanguage.INSTANCE).INDENT_SIZE).as("no settings of its own").isEqualTo(3);
        assertThat(settings.getDefaultRightMargin()).isEqualTo(60);

        CodeStyleSettings projectSettings = CodeStyle.getSettings(fixture.getProject());
        assertThat(projectSettings.getFileLayer()).isNull();
        assertThat(projectSettings.getValues(SandLanguage.INSTANCE).get(StandardCodeStyle.INDENT_SIZE)).isEqualTo(4);
        assertThat(getSettings(other)).as("another file has the ones of the project").isSameAs(projectSettings);
    }

    /**
     * The value of a file is not one of the scheme, so it is not saved with it.
     */
    @Test
    public void valuesOfTheFileAreNotInTheState(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        HeadlessCodeStyleModifier.setFiller(layer -> layer.set(StandardCodeStyle.INDENT_SIZE, 3));

        assertThat(getSettings(file).getValues(SandLanguage.INSTANCE).isSet(StandardCodeStyle.INDENT_SIZE)).isFalse();
        assertThat(getSettings(file).getState().getLanguage("SAND"))
            .isEqualTo(CodeStyle.getSettings(fixture.getProject()).getState().getLanguage("SAND"));
    }

    @Test
    public void generatedCodeStyle(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        generate(5);

        CodeStyleSettings settings = getSettings(file);
        assertGenerated(settings, 5);
        CommonCodeStyleSettings projectSettings = CodeStyle.getSettings(fixture.getProject()).getCommonSettings(SandLanguage.INSTANCE);
        assertThat(projectSettings.getIndentOptions().INDENT_SIZE).as("only a copy is changed").isEqualTo(4);
        assertThat(projectSettings.SPACE_BEFORE_COLON).isTrue();
    }

    @Test
    public void copyOfGeneratedCodeStyle(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        generate(5);

        CodeStyleSettings settings = getSettings(file);
        CodeStyleSettings copy = settings.clone();
        assertGenerated(copy, 5);
        assertThat(copy.getFileLayer()).isSameAs(settings.getFileLayer());

        copy.getCommonSettings(SandLanguage.INSTANCE).SPACE_BEFORE_COLON = true;
        assertGenerated(settings, 5);
    }

    @Test
    public void madeAnewWhenADependencyChanges(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        CodeStyleSettings projectSettings = CodeStyle.getSettings(fixture.getProject());
        assertThat(getSettings(file)).as("nothing is changed yet").isSameAs(projectSettings);

        generate(5);
        CodeStyleSettings first = getSettings(file);
        assertGenerated(first, 5);
        assertThat(getSettings(file)).as("kept as long as nothing changes").isSameAs(first);

        generate(6);
        assertGenerated(getSettings(file), 6);

        HeadlessCodeStyleModifier.setFiller(null);
        assertThat(getSettings(file)).isSameAs(projectSettings);
    }

    /**
     * A computation ends on the ui thread. A change which comes before that must not be lost.
     */
    @Test
    public void madeAnewWhileTheUiThreadIsBusy(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        CodeStyleSettings projectSettings = CodeStyle.getSettings(fixture.getProject());
        CodeStyleCachingService cachingService = CodeStyleCachingService.getInstance(fixture.getProject());

        CountDownLatch free = new CountDownLatch(1);
        CompletableFuture<?> uiTask = blockUiThread(fixture, free);
        AtomicInteger told = new AtomicInteger();
        try {
            generate(5);
            CodeStyleSettings first = getSettings(file);
            assertGenerated(first, 5);
            assertThat(getSettings(file)).as("kept as long as nothing changes").isSameAs(first);
            cachingService.scheduleWhenSettingsComputed(file, told::incrementAndGet);

            generate(6);
            assertGenerated(getSettings(file), 6);
            assertThat(told).as("the ui thread has not told yet").hasValue(0);

            HeadlessCodeStyleModifier.setFiller(null);
            assertThat(getSettings(file)).isSameAs(projectSettings);
        }
        finally {
            free.countDown();
        }

        awaitUiThread(fixture, uiTask);
        assertThat(told).as("told once").hasValue(1);
        assertThat(getSettings(file)).isSameAs(projectSettings);
    }

    /**
     * A cancelled computation is started again, and those who wait for the one before it are still told.
     */
    @Test
    public void cancelledComputation(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        AtomicInteger events = new AtomicInteger();
        AtomicInteger told = new AtomicInteger();
        CodeStyleSettingsManager.getInstance(fixture.getProject()).addListener(event -> {
            if (file.equals(event.getPsiFile())) {
                events.incrementAndGet();
            }
        }, fixture.getProject());

        CountDownLatch free = new CountDownLatch(1);
        CompletableFuture<?> uiTask = blockUiThread(fixture, free);
        try {
            generate(5);
            assertGenerated(getSettings(file), 5);
            CodeStyleCachingService.getInstance(fixture.getProject()).scheduleWhenSettingsComputed(file, told::incrementAndGet);

            HeadlessCodeStyleModifier.setFiller(layer -> {
                throw new ProcessCanceledException();
            });
            assertThatThrownBy(() -> getSettings(file)).isInstanceOf(ProcessCanceledException.class);
            assertThatThrownBy(() -> getSettings(file)).as("not cached").isInstanceOf(ProcessCanceledException.class);
            assertThat(told).as("only the ui thread tells").hasValue(0);
            generate(6);
        }
        finally {
            free.countDown();
        }

        awaitUiThread(fixture, uiTask);
        assertThat(told).hasValue(1);
        assertThat(events.get()).isPositive();
        assertGenerated(getSettings(file), 6);
    }

    /**
     * The settings may be changed without a write action, so also while the ones of a file are computed.
     */
    @Test
    public void settingsAreChangedDuringTheComputation(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        AtomicInteger runs = new AtomicInteger();
        HeadlessCodeStyleModifier.setFiller(layer -> {
            boolean first = runs.incrementAndGet() == 1;
            layer.set(StandardCodeStyle.INDENT_SIZE, first ? 3 : 7);
            if (first) {
                CodeStyleSettingsManager.getInstance(fixture.getProject()).updateSettingsTracker();
            }
        });

        getSettings(file);
        assertThat(getIndentSize(file)).isEqualTo(7);
    }

    private static CompletableFuture<?> blockUiThread(CodeInsightTestFixture fixture, CountDownLatch free) throws Exception {
        CountDownLatch blocked = new CountDownLatch(1);
        CompletableFuture<?> uiTask = fixture.getProject().getUIAccess().giveAsync(() -> {
            blocked.countDown();
            try {
                free.await();
            }
            catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        });
        assertThat(blocked.await(30, TimeUnit.SECONDS)).isTrue();
        return uiTask;
    }

    /**
     * Waits also for everything which was put into the queue while the thread was blocked.
     */
    private static void awaitUiThread(CodeInsightTestFixture fixture, CompletableFuture<?> uiTask) throws Exception {
        uiTask.get(30, TimeUnit.SECONDS);
        fixture.getProject().getUIAccess().giveAsync(() -> {
        }).get(30, TimeUnit.SECONDS);
    }

    /**
     * What was found out from the text of the document counts only while the file does not tell the indent itself.
     */
    @Test
    public void indentsOfTheFileGoBeforeDetectedOnes(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        ReadAction.run(() -> {
            CommonCodeStyleSettings.IndentOptions detected = new CommonCodeStyleSettings.IndentOptions();
            detected.INDENT_SIZE = 9;
            detected.associateWithDocument(PsiDocumentManager.getInstance(fixture.getProject()).getDocument(file));
        });

        HeadlessCodeStyleModifier.setFiller(layer -> layer.set(StandardCodeStyle.RIGHT_MARGIN, 60));
        assertThat(getIndentSize(file)).as("the file does not tell").isEqualTo(9);

        HeadlessCodeStyleModifier.setFiller(layer -> layer.set(StandardCodeStyle.INDENT_SIZE, 3));
        assertThat(getIndentSize(file)).isEqualTo(3);

        generate(5);
        assertThat(getIndentSize(file)).as("generated").isEqualTo(5);
    }

    /**
     * An editor puts the indents into its document. The ones of the file must not stay there when the file has none any more.
     */
    @Test
    public void indentsOfTheFileAreNotKeptInTheDocument(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A{}");
        HeadlessCodeStyleModifier.setFiller(layer -> layer.set(StandardCodeStyle.INDENT_SIZE, 3));
        assertThat(getIndentSize(file)).isEqualTo(3);
        ReadAction.run(() -> {
            Project project = fixture.getProject();
            CodeStyle.updateDocumentIndentOptions(project, PsiDocumentManager.getInstance(project).getDocument(file));
        });

        HeadlessCodeStyleModifier.setFiller(null);
        assertThat(getIndentSize(file)).isEqualTo(4);
    }

    @Test
    public void fileIsFormattedWithItsCodeStyle(CodeInsightTestFixture fixture) throws Exception {
        PsiFile file = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class Dune:Desert{\"ridge\" \"slope\"}\n");
        HeadlessCodeStyleModifier.setFiller(layer -> {
            layer.set(StandardCodeStyle.INDENT_SIZE, 3);
            layer.set(SandLanguage.INSTANCE, SandCodeStyle.STRINGS_WRAP, WrapType.ALWAYS);
            layer.changeSettings(settings -> settings.getCommonSettings(SandLanguage.INSTANCE).BLANK_LINES_AROUND_CLASS = 0);
        });

        Project project = fixture.getProject();
        WriteAction.run(() -> project.getApplication().getInstance(TransferredWriteActionService.class)
            .runOnEdtWithTransferredWriteActionAndWait(() -> CommandProcessor.getInstance().newCommand()
                .project(project)
                .run(() -> CodeStyleManager.getInstance(project).reformatText(file, 0, file.getTextLength()))));

        assertThat(ReadAction.compute(() -> {
            Document document = PsiDocumentManager.getInstance(project).getDocument(file);
            return document.getText();
        })).isEqualTo("""
            class Dune : Desert {
               "ridge"
               "slope"
            }
            """);
    }

    /**
     * The whole way: nobody tells an indent, so it is found out from the text in background.
     */
    @Test
    public void indentIsFoundOutFromTheText(CodeInsightTestFixture fixture) throws Exception {
        PsiFile spaces = addFile(fixture, "detected", ".sand", "class A {\n  \"a\"\n  \"b\"\n  \"c\"\n  \"d\"\n}\n");
        assertDetected(fixture, spaces, false, 2);

        PsiFile tabs = addFile(fixture, "detected", ".sand", "class A {\n\t\"a\"\n\t\"b\"\n\t\"c\"\n\t\"d\"\n}\n");
        assertDetected(fixture, tabs, true, 4);

        PsiFile told = addFile(fixture, HeadlessCodeStyleModifier.PREFIX, ".sand", "class A {\n  \"a\"\n  \"b\"\n  \"c\"\n  \"d\"\n}\n");
        assertDetected(fixture, told, false, 2);
        HeadlessCodeStyleModifier.setFiller(layer -> layer.set(StandardCodeStyle.INDENT_SIZE, 3));
        assertThat(getIndentSize(told)).as("the file tells it now").isEqualTo(3);
        HeadlessCodeStyleModifier.setFiller(null);
        assertDetected(fixture, told, false, 2);
    }

    private static void assertDetected(CodeInsightTestFixture fixture, PsiFile file, boolean tabs, int size) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        CommonCodeStyleSettings.IndentOptions options;
        do {
            Thread.sleep(20);
            options = ReadAction.compute(() -> CodeStyle.getIndentOptions(file));
        }
        while (System.currentTimeMillis() < end && (options.USE_TAB_CHARACTER != tabs || options.INDENT_SIZE != size));
        assertThat(options.USE_TAB_CHARACTER).isEqualTo(tabs);
        assertThat(options.INDENT_SIZE).isEqualTo(size);
    }

    /**
     * Like a modifier which knows nothing of properties and writes into the settings of the language.
     */
    private static void generate(int indent) {
        HeadlessCodeStyleModifier.setFiller(layer -> layer.changeSettings(settings -> {
            CommonCodeStyleSettings common = settings.getCommonSettings(SandLanguage.INSTANCE);
            common.getIndentOptions().INDENT_SIZE = indent;
            common.SPACE_BEFORE_COLON = false;
            settings.setRightMargin(SandLanguage.INSTANCE, 66);
        }));
    }

    private static void assertGenerated(CodeStyleSettings settings, int indent) {
        CommonCodeStyleSettings common = settings.getCommonSettings(SandLanguage.INSTANCE);
        assertThat(common.getIndentOptions().INDENT_SIZE).isEqualTo(indent);
        assertThat(common.SPACE_BEFORE_COLON).isFalse();
        assertThat(settings.getRightMargin(SandLanguage.INSTANCE)).isEqualTo(66);
    }

    private static CodeStyleSettings getSettings(PsiFile file) {
        return ReadAction.compute(() -> CodeStyle.getSettings(file));
    }

    private static int getIndentSize(PsiFile file) {
        return ReadAction.compute(() -> CodeStyle.getIndentOptions(file).INDENT_SIZE);
    }

    private static PsiFile addFile(CodeInsightTestFixture fixture, String prefix, String suffix, String text) throws Exception {
        return fixture.addFileToProject("src/" + prefix + System.nanoTime() + suffix, text);
    }
}

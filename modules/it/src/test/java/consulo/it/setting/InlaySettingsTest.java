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
package consulo.it.setting;

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.Language;
import consulo.language.editor.impl.internal.inlay.setting.DeclarativeHintsDumpUtil;
import consulo.language.editor.impl.internal.inlay.setting.InlaySettingsConfigurable;
import consulo.language.editor.impl.internal.inlay.setting.InlaySettingsItem;
import consulo.language.editor.impl.internal.inlay.setting.ParameterInlayProviderSettingsModel;
import consulo.language.editor.inlay.HintColorKind;
import consulo.language.editor.inlay.InlayParameterHintsProvider;
import consulo.language.editor.inlay.Option;
import consulo.language.editor.inlay.ParameterNameHintsSettings;
import consulo.language.editor.inlay.setting.InlayExcludeList;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.ex.dialog.DialogService;
import org.jdom.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
@ExtendWith(HeadlessProjectExtension.class)
public class InlaySettingsTest {
    private static final class HintsProvider implements InlayParameterHintsProvider {
        private final Option myOption = new Option("it.dune.option", LocalizeValue.of("Dune"), false);

        @Override
        public Language getLanguage() {
            return Language.ANY;
        }

        @Override
        public Set<String> getDefaultBlackList() {
            return Set.of("*print*", "(begin*, end*)");
        }

        @Override
        public List<Option> getSupportedOptions() {
            return List.of(myOption);
        }

        @Override
        public LocalizeValue getPreviewFileText() {
            return LocalizeValue.empty();
        }
    }

    private Element myState;

    @BeforeEach
    public void setUp() {
        myState = ParameterNameHintsSettings.getInstance().getState().clone();
    }

    @AfterEach
    public void tearDown() {
        ParameterNameHintsSettings.getInstance().loadState(myState);
    }

    @Test
    public void valuesAreStoredOnlyWhenApplied() {
        HintsProvider provider = new HintsProvider();
        InlayProviderSettingsModel model = new ParameterInlayProviderSettingsModel(provider, Language.ANY);
        model.reset();
        assertThat(model.isEnabled()).isTrue();
        assertThat(model.isModified()).isFalse();

        model.setEnabled(false);
        model.getOptions().getFirst().setValue(true);
        assertThat(model.isModified()).isTrue();
        assertThat(provider.myOption.get()).isFalse();

        model.apply();
        assertThat(model.isModified()).isFalse();
        assertThat(provider.myOption.get()).isTrue();
        assertThat(ParameterNameHintsSettings.getInstance().isEnabledForLanguage(Language.ANY)).isFalse();

        model.setEnabled(true);
        model.reset();
        assertThat(model.isEnabled()).isFalse();
    }

    @Test
    public void excludeListIsReadAsItWasStored() {
        HintsProvider provider = new HintsProvider();
        InlayExcludeList list = new InlayExcludeList(Language.ANY, provider);
        assertThat(list.getPatterns()).containsExactly("(begin*, end*)", "*print*");
        assertThat(list.isModified()).isFalse();

        list.setPatterns(InlayExcludeList.parse("*print*\n\n  dune.Worm.*(spice)  "));
        assertThat(list.isModified()).isTrue();
        list.apply();
        assertThat(list.isModified()).isFalse();

        assertThat(new InlayExcludeList(Language.ANY, provider).getPatterns()).containsExactly("*print*", "dune.Worm.*(spice)");
    }

    /**
     * The patterns are no regular expressions.
     */
    @Test
    public void linesWhichAreNoPatternsAreFound() {
        assertThat(InlayExcludeList.findInvalidLines("*print*\n\n(begin*, end*)")).isEmpty();
        assertThat(InlayExcludeList.findInvalidLines("*print*\ndune(\nworm(a,)")).containsExactly(1, 2);
    }

    @Test
    public void hintsOfPreviewKnowTheirOptions() {
        List<DeclarativeHintsDumpUtil.ExtractedHintInfo> hints = DeclarativeHintsDumpUtil.extractHints("""
            /*<# block opt:start=worm #>*/
            val a/*<# : Int #>*/ = 1
            /*<# block opt:start=spice fmt:colorKind=Parameter [one] opt:end [two] opt:end #>*/
            val b/*<# : Long #>*/ = 2
            """);
        assertThat(hints).extracting(hint -> hint.text).containsExactly(": Int", "one", "two", ": Long");
        assertThat(hints).extracting(hint -> hint.options)
            .containsExactly(List.of("worm"), List.of("worm", "spice"), List.of("worm"), List.of());
        assertThat(hints).extracting(hint -> hint.hintFormat.getColorKind())
            .containsExactly(HintColorKind.Default, HintColorKind.Parameter, HintColorKind.Parameter, HintColorKind.Parameter);

        assertThatThrownBy(() -> DeclarativeHintsDumpUtil.extractHints("/*<# block opt:end #>*/\n"))
            .isInstanceOf(DeclarativeHintsDumpUtil.ParserException.class);
    }

    @Test
    public void openedPageIsNotModified(CodeInsightTestFixture fixture) throws Exception {
        Project project = fixture.getProject();
        assertThat(InlaySettingsItem.create(project.getApplication(), project)).isNotEmpty();

        Disposable uiDisposable = Disposable.newDisposable();
        try {
            InlaySettingsConfigurable page = new InlaySettingsConfigurable(
                project.getApplication(),
                project,
                ProjectManager.getInstance(),
                project.getApplication().getInstance(EditorBoxBuilderFactory.class),
                project.getApplication().getInstance(DialogService.class)
            );
            project.getUIAccess().giveAsync(() -> page.createUIComponent(uiDisposable)).get(30, TimeUnit.SECONDS);
            // the rows are built meanwhile
            Thread.sleep(500);
            assertThat(project.getUIAccess().giveAsync(page::isModified).get(30, TimeUnit.SECONDS)).isFalse();
        }
        finally {
            project.getUIAccess().giveAsync(() -> {
                Disposer.dispose(uiDisposable);
                return null;
            }).get(30, TimeUnit.SECONDS);
        }
    }
}

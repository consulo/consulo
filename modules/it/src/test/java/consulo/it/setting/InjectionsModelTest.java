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

import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.Configuration;
import consulo.language.inject.advanced.InjectedLanguage;
import consulo.language.inject.advanced.InjectionPlace;
import consulo.language.inject.advanced.impl.internal.InjectionsModel;
import consulo.language.inject.advanced.pattern.PatternCompiler;
import consulo.language.inject.advanced.ui.GenericInjectionForm;
import consulo.language.pattern.ElementPattern;
import consulo.language.pattern.PlatformPatterns;
import consulo.language.psi.PsiElement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
@ExtendWith(HeadlessProjectExtension.class)
public class InjectionsModelTest {
    private static final class Compiler implements PatternCompiler<PsiElement> {
        private final List<String> myTexts = new ArrayList<>();

        @Override
        public ElementPattern<PsiElement> createElementPattern(String text, String displayName) {
            return compileElementPattern(text);
        }

        @Override
        public ElementPattern<PsiElement> compileElementPattern(String text) {
            myTexts.add(text);
            return PlatformPatterns.psiElement().withText(text);
        }

        @Override
        public String dumpContextDeclarations() {
            return "";
        }
    }

    private static InjectionsModel createModel(CodeInsightTestFixture fixture) {
        return new InjectionsModel(Configuration.getProjectInstance(fixture.getProject()));
    }

    private static BaseInjection createInjection(String name) {
        BaseInjection injection = new BaseInjection("dune");
        injection.setDisplayName(name);
        injection.setInjectedLanguageId(
            Arrays.stream(InjectedLanguage.getAvailableLanguageIDs()).filter(id -> InjectedLanguage.findLanguageById(id) != null).findFirst().orElseThrow()
        );
        return injection;
    }

    @Test
    public void changesOfTheListAreSeen(CodeInsightTestFixture fixture) {
        InjectionsModel model = createModel(fixture);
        int count = model.getItems().size();
        assertThat(model.isModified()).isFalse();

        InjectionsModel.Item item = model.add(createInjection("worm"));
        assertThat(item.isGlobal()).isTrue();
        assertThat(item.isBundled()).isFalse();
        assertThat(model.isModified()).isTrue();

        InjectionsModel.Item replaced = model.replace(item, createInjection("spice"));
        assertThat(model.getItems()).contains(replaced).doesNotContain(item).hasSize(count + 1);

        model.remove(List.of(replaced));
        assertThat(model.isModified()).isFalse();

        model.add(createInjection("worm"));
        model.reset();
        assertThat(model.getItems()).hasSize(count);
        assertThat(model.isModified()).isFalse();
    }

    @Test
    public void injectionsAreMovedBetweenIdeAndProject(CodeInsightTestFixture fixture) {
        InjectionsModel model = createModel(fixture);
        assertThat(model.hasProjectScope()).isTrue();
        assertThat(model.isMovedToGlobal(List.of())).isNull();

        InjectionsModel.Item first = model.add(createInjection("worm"));
        InjectionsModel.Item second = model.add(createInjection("spice"));
        assertThat(model.isMovedToGlobal(List.of(first, second))).isFalse();

        InjectionsModel.Item moved = model.move(List.of(first)).getFirst();
        assertThat(moved.isGlobal()).isFalse();
        assertThat(moved.getInjection()).isSameAs(first.getInjection());
        assertThat(model.isMovedToGlobal(List.of(moved))).isTrue();

        assertThat(model.move(List.of(moved, second))).as("all are where the later one is")
            .extracting(InjectionsModel.Item::isGlobal)
            .containsExactly(true, true);
    }

    @Test
    public void placesAreReadAsTheyAreWritten() {
        Compiler compiler = new Compiler();
        List<InjectionPlace> places = GenericInjectionForm.parse("""
            + first(1)
            - second(
                2
              )

            + third()
            """, compiler);

        assertThat(compiler.myTexts).containsExactly("first(1)", "second(2)", "third()");
        assertThat(places).extracting(InjectionPlace::isEnabled).containsExactly(true, false, true);
        assertThat(GenericInjectionForm.parse("", compiler)).isEmpty();
    }

    private static BaseInjection createInjection(String name, InjectionPlace... places) {
        BaseInjection injection = createInjection(name);
        injection.setInjectionPlaces(places);
        return injection;
    }

    @Test
    public void onlyWhatWasChangedIsApplied(CodeInsightTestFixture fixture) {
        Configuration configuration = new Configuration();
        InjectionPlace place = new InjectionPlace(PlatformPatterns.psiElement(), true);
        configuration.setInjections(List.of(createInjection("worm", place), createInjection("spice", place)));

        InjectionsModel one = new InjectionsModel(configuration, List.of("dune"));
        InjectionsModel other = new InjectionsModel(configuration, List.of("dune"));
        find(one, "worm").getInjection().setPlaceEnabled(null, false);
        one.apply();
        find(other, "spice").getInjection().setPlaceEnabled(null, false);
        other.apply();

        assertThat(configuration.getInjections("dune")).hasSize(2).noneMatch(BaseInjection::isEnabled);
        assertThat(find(other, "worm").getInjection().isEnabled()).as("read again").isFalse();
    }

    private static InjectionsModel.Item find(InjectionsModel model, String name) {
        return model.getItems().stream()
            .filter(item -> item.getInjection().getDisplayName().equals(name))
            .findFirst()
            .orElseThrow();
    }

    @Test
    public void injectionsWithTheSameNameAreAllStored() {
        Configuration configuration = new Configuration();
        BaseInjection first = createInjection("worm");
        BaseInjection second = createInjection("worm");
        second.setPrefix("a");
        configuration.setInjections(List.of(first, second, first.copy()));
        assertThat(configuration.getState().getChildren("injection")).hasSize(2);
    }

    @Test
    public void storingDoesNotChangeTheOrderOfPlaces() {
        InjectionPlace[] places = GenericInjectionForm.parse("+ b()\n- a()", new Compiler()).toArray(InjectionPlace[]::new);
        BaseInjection injection = createInjection("worm", places);
        injection.getState();
        assertThat(injection.getInjectionPlaces()).extracting(InjectionPlace::isEnabled).containsExactly(true, false);
    }
}

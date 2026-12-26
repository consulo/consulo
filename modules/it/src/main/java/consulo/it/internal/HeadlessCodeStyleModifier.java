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
package consulo.it.internal;

import consulo.annotation.component.ExtensionImpl;
import consulo.component.util.SimpleModificationTracker;
import consulo.language.codeStyle.CodeStyleFileLayer;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsModifier;
import consulo.language.codeStyle.CodeStyleStatusBarUIContributor;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Changes the code style of files whose name starts with {@code headless-styled}, the way a test tells.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtensionImpl
public class HeadlessCodeStyleModifier implements CodeStyleSettingsModifier {
    public static final String PREFIX = "headless-styled";

    private static final SimpleModificationTracker ourTracker = new SimpleModificationTracker();
    private static volatile @Nullable Consumer<CodeStyleFileLayer> ourFiller;

    public static void setFiller(@Nullable Consumer<CodeStyleFileLayer> filler) {
        ourFiller = filler;
        ourTracker.incModificationCount();
    }

    @Override
    public void modifySettings(CodeStyleFileLayer layer, CodeStyleSettings settings, PsiFile file) {
        if (!file.getName().startsWith(PREFIX)) {
            return;
        }

        layer.addDependency(ourTracker);
        Consumer<CodeStyleFileLayer> filler = ourFiller;
        if (filler != null) {
            filler.accept(layer);
        }
    }

    @Override
    public LocalizeValue getName() {
        return LocalizeValue.of("Headless");
    }

    @Override
    public @Nullable CodeStyleStatusBarUIContributor getStatusBarUiContributor(CodeStyleFileLayer layer, PsiFile file) {
        return null;
    }
}

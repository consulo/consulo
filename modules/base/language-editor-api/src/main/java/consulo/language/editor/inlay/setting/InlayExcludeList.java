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
package consulo.language.editor.inlay.setting;

import consulo.language.Language;
import consulo.language.editor.inlay.InlayParameterHintsProvider;
import consulo.language.editor.inlay.ParameterNameHintsSettings;
import consulo.language.editor.internal.inlay.MatcherConstructor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The methods an {@link InlayParameterHintsProvider} shows no hints for, as the user has changed them so far.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class InlayExcludeList {
    private final Language mySettingsLanguage;
    private final InlayParameterHintsProvider myProvider;

    private Set<String> myPatterns;

    /**
     * @param settingsLanguage the language the list is stored for
     */
    public InlayExcludeList(Language settingsLanguage, InlayParameterHintsProvider provider) {
        mySettingsLanguage = settingsLanguage;
        myProvider = provider;
        myPatterns = load();
    }

    public InlayParameterHintsProvider getProvider() {
        return myProvider;
    }

    /**
     * @return the patterns in alphabetical order
     */
    public Set<String> getPatterns() {
        return Collections.unmodifiableSet(myPatterns);
    }

    public void setPatterns(Collection<String> patterns) {
        myPatterns = new TreeSet<>(patterns);
    }

    private Set<String> load() {
        ParameterNameHintsSettings.Diff diff = ParameterNameHintsSettings.getInstance().getExcludeListDiff(mySettingsLanguage);
        return new TreeSet<>(diff.applyOn(myProvider.getDefaultBlackList()));
    }

    public boolean isModified() {
        return !myPatterns.equals(load());
    }

    public void apply() {
        if (isModified()) {
            ParameterNameHintsSettings.getInstance().setExcludeListDiff(
                mySettingsLanguage,
                ParameterNameHintsSettings.Diff.build(myProvider.getDefaultBlackList(), myPatterns)
            );
        }
    }

    public void reset() {
        myPatterns = load();
    }

    /**
     * @return the patterns of a text which has one in each line
     */
    public static Set<String> parse(String text) {
        Set<String> patterns = new TreeSet<>();
        for (String line : text.split("\n")) {
            String pattern = line.trim();
            if (!pattern.isEmpty()) {
                patterns.add(pattern);
            }
        }
        return patterns;
    }

    /**
     * @return the numbers of the lines, from 0, which are no patterns
     */
    public static List<Integer> findInvalidLines(String text) {
        List<Integer> invalid = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isBlank() && MatcherConstructor.createMatcher(lines[i]) == null) {
                invalid.add(i);
            }
        }
        return invalid;
    }
}

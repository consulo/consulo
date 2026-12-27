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
package consulo.it.ui;

import consulo.it.internal.HeadlessUIAccess;
import consulo.it.HeadlessApplicationExtension;
import consulo.localize.LocalizeValue;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnSeparator;
import consulo.ui.ex.impl.internal.scheme.SchemeBar;
import consulo.ui.ex.localize.UILocalize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class SchemeBarTest {
    @Test
    public void menuHasWhatCanBeDoneWithTheScheme() throws Exception {
        List<String> schemes = new ArrayList<>(List.of("Project", "Default", "Own"));
        SchemeBar<String> bar = HeadlessUIAccess.INSTANCE.giveAsync(() -> SchemeBar.<String>builder(() -> schemes, () -> "Own", LocalizeValue::of, name -> {
                })
                .project("Project"::equals, LocalizeValue.empty())
                .replaceInProject(name -> {
                })
                .copyToIde((name, newName) -> {
                })
                .duplicate(name -> !name.equals("Project"), (name, newName) -> {
                })
                .rename("Own"::equals, (name, newName) -> {
                })
                .reset("Default"::equals, name -> true, name -> {
                })
                .delete("Own"::equals, schemes::remove)
                .build()
        ).get();

        assertThat(getActions(bar, "Project")).containsExactly(UILocalize.schemeActionCopyToIde().get());
        assertThat(getActions(bar, "Default")).containsExactly(
            UILocalize.schemeActionCopyToProject().get(),
            UILocalize.schemeActionDuplicate().get(),
            UILocalize.schemeActionRestoreDefaults().get()
        );
        assertThat(getActions(bar, "Own")).containsExactly(
            UILocalize.schemeActionCopyToProject().get(),
            UILocalize.schemeActionDuplicate().get(),
            UILocalize.schemeActionRename().get(),
            UILocalize.schemeActionDelete().get()
        );

        assertThat(bar.isNameInUse("own")).isTrue();
        assertThat(bar.createFreeName("Other")).isEqualTo("Other");
        schemes.add("Own 2");
        assertThat(bar.createFreeName("Own")).isEqualTo("Own 3");
    }

    private static List<String> getActions(SchemeBar<String> bar, String scheme) {
        List<String> names = new ArrayList<>();
        for (AnAction action : bar.createActions(scheme).getChildren(null)) {
            if (!(action instanceof AnSeparator)) {
                names.add(action.getTemplatePresentation().getTextValue().get());
            }
        }
        return names;
    }
}

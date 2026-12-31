/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInspection.actions;

import consulo.content.scope.SearchScope;
import consulo.find.FindSettings;
import consulo.find.localize.FindLocalize;
import consulo.ide.impl.idea.find.impl.FindInProjectUtil;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.module.Module;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.TextBoxWithHistory;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * @author Dmitry Avdeev
 * @since 2011-10-11
 */
class FileFilterPanel {
    private final CheckBox myUseFileMask;
    private final TextBoxWithHistory myFileMask;
    private final Component myComponent;

    @RequiredUIAccess
    FileFilterPanel() {
        List<String> fileMasks = List.of(FindSettings.getInstance().getRecentFileMasks()).reversed();

        myUseFileMask = CheckBox.create(FindLocalize.findFilterFileMaskCheckbox());
        myFileMask = TextBoxWithHistory.create(fileMasks.isEmpty() ? "" : fileMasks.get(0));
        myFileMask.setHistory(fileMasks);
        myFileMask.setEnabled(false);
        myUseFileMask.addValueListener(event -> {
            boolean useFileMask = myUseFileMask.getValueOrError();
            myFileMask.setEnabled(useFileMask);
            if (useFileMask) {
                myFileMask.selectAll();
                myFileMask.focus();
            }
        });

        myComponent = LabeledLayout.create(
            FindLocalize.findFilterFileNameGroup(),
            DockLayout.create().left(myUseFileMask).center(myFileMask)
        );
    }

    Component getComponent() {
        return myComponent;
    }

    @Nullable SearchScope getSearchScope() {
        if (!myUseFileMask.getValueOrError()) {
            return null;
        }
        String text = myFileMask.getValue();
        if (StringUtil.isEmptyOrSpaces(text)) {
            return null;
        }

        Predicate<CharSequence> patternCondition = FindInProjectUtil.createFileMaskCondition(text);
        return new GlobalSearchScope() {
            @Override
            public boolean contains(VirtualFile file) {
                return patternCondition.test(file.getNameSequence());
            }

            @Override
            public int compare(VirtualFile file1, VirtualFile file2) {
                return 0;
            }

            @Override
            public boolean isSearchInModuleContent(Module aModule) {
                return true;
            }

            @Override
            public boolean isSearchInLibraries() {
                return true;
            }
        };
    }
}

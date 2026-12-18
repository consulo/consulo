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
package consulo.sandboxPlugin.lang;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.ReadAction;
import consulo.language.editor.ProblemHighlightFilter;
import consulo.language.psi.PsiFile;
import consulo.sandboxPlugin.lang.psi.SandFile;

/**
 * Sand files with {@link #SKIP_MARKER} in their name are not highlighted.
 * <p>
 * The decision is taken under its own read action, the way filters asking the project model do - so the platform
 * must never ask a filter while it holds a lock the write thread can wait for.
 *
 * @author VISTALL
 * @since 2026-12-18
 */
@ExtensionImpl
public class SandProblemHighlightFilter extends ProblemHighlightFilter {
    public static final String SKIP_MARKER = "noHighlight";

    @Override
    public boolean shouldHighlight(PsiFile psiFile) {
        if (!(psiFile instanceof SandFile)) {
            return true;
        }
        return ReadAction.compute(() -> !psiFile.getName().contains(SKIP_MARKER));
    }
}

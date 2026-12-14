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
package consulo.sandboxPlugin.ide.preview;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.ui.preview.PreviewHintProvider;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiWhiteSpace;
import consulo.localize.LocalizeValue;
import consulo.sandboxPlugin.lang.psi.SandFile;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;


/**
 * Shift-hover preview of a sand file: the text of the element under the pointer and where it is. The text is read from
 * the PSI in background; the label is made of it on the UI thread.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
@ExtensionImpl
public class SandPreviewHintProvider implements PreviewHintProvider<String> {
    @Override
    @RequiredReadAction
    public boolean isSupportedFile(PsiFile file) {
        return file instanceof SandFile;
    }

    @Override
    @RequiredReadAction
    public @Nullable String findPreview(PsiElement element) {
        if (element instanceof PsiWhiteSpace || !(element.getContainingFile() instanceof SandFile)) {
            return null;
        }
        return "Sand: '" + element.getText() + "' at " + element.getTextOffset() + " in " + element.getContainingFile().getName();
    }

    @Override
    @RequiredUIAccess
    public Component createPreviewComponent(String preview) {
        return Label.create(LocalizeValue.of(preview));
    }
}

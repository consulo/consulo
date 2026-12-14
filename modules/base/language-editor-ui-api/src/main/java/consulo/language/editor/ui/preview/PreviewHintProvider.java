/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.language.editor.ui.preview;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.component.extension.ExtensionPointName;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;

import org.jspecify.annotations.Nullable;

/**
 * Provides the possibility to display a preview component when holding the Shift key and hovering over a PSI element in the text editor.
 * These preview components are currently used primarily for displaying color values.
 * <p>
 * The preview is made in two steps: what to show is found in background under a read lock, and the component is created
 * from it on the UI thread, where the PSI is not read anymore.
 *
 * @param <V> what was found for an element, for example a color or an image file
 * @author yole
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface PreviewHintProvider<V> {
    @SuppressWarnings("rawtypes")
    ExtensionPointName<PreviewHintProvider> EP_NAME = ExtensionPointName.create(PreviewHintProvider.class);

    /**
     * Returns true if Shift-hover preview is supported for the given file.
     *
     * @param file the file to check for preview availability
     * @return true if preview is supported, false otherwise.
     */
    @RequiredReadAction
    boolean isSupportedFile(PsiFile file);

    /**
     * Finds what the Shift-preview popup shows for the element. Called in background under a read lock.
     *
     * @param element the element for which preview is requested
     * @return what to show, or null if no preview is available for the specified element.
     */
    @RequiredReadAction
    @Nullable V findPreview(PsiElement element);

    /**
     * Creates the component of the Shift-preview popup from what {@link #findPreview(PsiElement)} has found.
     * The PSI must not be read here.
     */
    @RequiredUIAccess
    Component createPreviewComponent(V preview);
}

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
package consulo.language.editor.refactoring.changeSignature;

import consulo.localize.LocalizeValue;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The text of a {@link MethodNodeBase}, written once under a read action and replayed by the tree renderer.
 *
 * @author VISTALL
 * @since 2026-12-22
 */
final class MethodNodePresentation implements TextItemPresentation {
    private record Fragment(LocalizeValue text, TextAttribute attribute) {
    }

    private final List<Fragment> myFragments = new ArrayList<>();
    private @Nullable Image myIcon;

    @Override
    public TextItemPresentation withIcon(@Nullable Image image) {
        myIcon = image;
        return this;
    }

    @Override
    public void clearText() {
        myFragments.clear();
    }

    @Override
    public void append(LocalizeValue text, TextAttribute textAttribute) {
        myFragments.add(new Fragment(text, textAttribute));
    }

    void renderTo(TextItemPresentation presentation) {
        presentation.withIcon(myIcon);
        for (Fragment fragment : myFragments) {
            presentation.append(fragment.text(), fragment.attribute());
        }
    }
}

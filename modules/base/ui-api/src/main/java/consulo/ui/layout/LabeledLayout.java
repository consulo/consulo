/*
 * Copyright 2013-2016 consulo.io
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
package consulo.ui.layout;

import consulo.annotation.DeprecationInfo;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.HasComponentStyle;
import consulo.ui.PseudoComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.internal.UIInternal;

/**
 * @author VISTALL
 * @since 2016-06-15
 */
public interface LabeledLayout extends Layout<LayoutConstraint>, HasComponentStyle<LabeledLayoutStyle> {
    @RequiredUIAccess
    static LabeledLayout create(LocalizeValue label, Component component) {
        return UIInternal.get()._Layouts_labeled(label).set(component);
    }

    /**
     * A table or a list goes with {@link LabeledLayoutStyle#NO_INDENT}, it has a border of its own.
     */
    @RequiredUIAccess
    static LabeledLayout create(LocalizeValue label, Component component, LabeledLayoutStyle... styles) {
        LabeledLayout layout = create(label, component);
        for (LabeledLayoutStyle style : styles) {
            layout.addStyle(style);
        }
        return layout;
    }

    @RequiredUIAccess
    static LabeledLayout create(LocalizeValue label) {
        return UIInternal.get()._Layouts_labeled(label);
    }

    @Deprecated
    @DeprecationInfo("Use with LocalizeValue parameter")
    @RequiredUIAccess
    static LabeledLayout create(String label) {
        return create(LocalizeValue.of(label));
    }

    @Deprecated
    @DeprecationInfo("Use with LocalizeValue parameter")
    @RequiredUIAccess
    static LabeledLayout create(String label, Component component) {
        return create(LocalizeValue.of(label), component);
    }

    /**
     * @return the caption of the section, as given at creation
     */
    LocalizeValue getLabel();

    @RequiredUIAccess
    default LabeledLayout set(PseudoComponent component) {
        return set(component.getComponent());
    }

    @RequiredUIAccess
    default LabeledLayout set(Component component) {
        return (LabeledLayout) add(component, LayoutConstraint.NONE);
    }
}

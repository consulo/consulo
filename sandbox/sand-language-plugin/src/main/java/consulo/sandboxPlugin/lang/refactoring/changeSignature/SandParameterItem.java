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
package consulo.sandboxPlugin.lang.refactoring.changeSignature;

import consulo.language.editor.refactoring.changeSignature.ParameterTableModelItemBase;
import consulo.language.psi.PsiCodeFragment;

/**
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandParameterItem extends ParameterTableModelItemBase<SandParameterInfo> {
    public SandParameterItem(SandParameterInfo parameter, PsiCodeFragment typeCodeFragment, PsiCodeFragment defaultValueCodeFragment) {
        super(parameter, typeCodeFragment, defaultValueCodeFragment);
    }

    @Override
    public boolean isEllipsisType() {
        return false;
    }
}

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

import consulo.language.editor.refactoring.changeSignature.ParameterInfo;

/**
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandParameterInfo implements ParameterInfo {
    private final int myOldIndex;
    private String myName;
    private String myTypeText;
    private String myDefaultValue;
    private boolean myUseAnySingleVariable;

    public SandParameterInfo(int oldIndex, String name, String typeText, String defaultValue) {
        myOldIndex = oldIndex;
        myName = name;
        myTypeText = typeText;
        myDefaultValue = defaultValue;
    }

    @Override
    public String getName() {
        return myName;
    }

    @Override
    public int getOldIndex() {
        return myOldIndex;
    }

    @Override
    public void setName(String name) {
        myName = name;
    }

    @Override
    public String getTypeText() {
        return myTypeText;
    }

    public void setTypeText(String typeText) {
        myTypeText = typeText;
    }

    public String getDefaultValue() {
        return myDefaultValue;
    }

    public void setDefaultValue(String defaultValue) {
        myDefaultValue = defaultValue;
    }

    @Override
    public boolean isUseAnySingleVariable() {
        return myUseAnySingleVariable;
    }

    @Override
    public void setUseAnySingleVariable(boolean b) {
        myUseAnySingleVariable = b;
    }
}

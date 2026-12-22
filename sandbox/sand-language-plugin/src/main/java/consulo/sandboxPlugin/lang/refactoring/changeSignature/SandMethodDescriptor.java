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

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.changeSignature.MethodDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.sandboxPlugin.lang.psi.SandExtendsRef;
import consulo.sandboxPlugin.lang.psi.SandStringExpression;
import consulo.util.lang.StringUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * A sand class seen as a method: the class name is the method name, the base class is the return type and each
 * string of the body, written as {@code "type name"}, is a parameter.
 *
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandMethodDescriptor implements MethodDescriptor<SandParameterInfo, String> {
    public static final String[] VISIBILITIES = {"public", "private"};

    private final SandClass myClass;
    private final String myName;
    private final String myBaseName;
    private final List<SandParameterInfo> myParameters = new ArrayList<>();

    @RequiredReadAction
    public SandMethodDescriptor(SandClass sandClass) {
        myClass = sandClass;
        String name = sandClass.getName();
        myName = name == null ? "" : name;
        SandExtendsRef extendsRef = PsiTreeUtil.getChildOfType(sandClass, SandExtendsRef.class);
        myBaseName = extendsRef == null ? "" : extendsRef.getText();

        int index = 0;
        for (SandStringExpression expression : PsiTreeUtil.getChildrenOfTypeAsList(sandClass, SandStringExpression.class)) {
            String text = StringUtil.unquoteString(expression.getText()).trim();
            int space = text.lastIndexOf(' ');
            String type = space < 0 ? "" : text.substring(0, space).trim();
            String parameterName = space < 0 ? text : text.substring(space + 1);
            myParameters.add(new SandParameterInfo(index++, parameterName, type, ""));
        }
    }

    public String getBaseName() {
        return myBaseName;
    }

    @Override
    public String getName() {
        return myName;
    }

    @Override
    public List<SandParameterInfo> getParameters() {
        return myParameters;
    }

    @Override
    public int getParametersCount() {
        return myParameters.size();
    }

    @Override
    public String getVisibility() {
        return VISIBILITIES[0];
    }

    @Override
    public PsiElement getMethod() {
        return myClass;
    }

    @Override
    public boolean canChangeVisibility() {
        return true;
    }

    @Override
    public boolean canChangeParameters() {
        return true;
    }

    @Override
    public boolean canChangeName() {
        return true;
    }

    @Override
    public ReadWriteOption canChangeReturnType() {
        return ReadWriteOption.ReadWrite;
    }
}

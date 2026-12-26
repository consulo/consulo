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
package consulo.ide.impl.idea.ide.util.scopeChooser;

import consulo.content.scope.NamedScope;
import consulo.content.scope.PackageSet;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

/**
 * A scope as it is edited in the settings, before it is applied.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class ScopeDraft {
    private NamedScope myStoredScope;
    private boolean myStoredShared;

    private String myName;
    private @Nullable PackageSet myPackageSet;
    private boolean myShared;

    ScopeDraft(NamedScope scope, boolean shared) {
        myStoredScope = scope;
        myStoredShared = shared;
        myName = scope.getScopeId();
        myPackageSet = scope.getValue();
        myShared = shared;
    }

    String getName() {
        return myName;
    }

    void setName(String name) {
        myName = name;
    }

    @Nullable PackageSet getPackageSet() {
        return myPackageSet;
    }

    void setPackageSet(@Nullable PackageSet packageSet) {
        myPackageSet = packageSet;
    }

    boolean isShared() {
        return myShared;
    }

    void setShared(boolean shared) {
        myShared = shared;
    }

    private boolean isScopeModified() {
        return !myName.equals(myStoredScope.getScopeId()) || !getText(myPackageSet).equals(getText(myStoredScope.getValue()));
    }

    boolean isModified() {
        return myShared != myStoredShared || isScopeModified();
    }

    /**
     * The scope with the edits. One which was not edited is the stored one.
     */
    NamedScope toScope() {
        return isScopeModified() ? new NamedScope(myName, myPackageSet) : myStoredScope;
    }

    NamedScope apply() {
        myStoredScope = toScope();
        myStoredShared = myShared;
        return myStoredScope;
    }

    private static String getText(@Nullable PackageSet packageSet) {
        return packageSet == null ? "" : StringUtil.notNullize(packageSet.getText());
    }
}

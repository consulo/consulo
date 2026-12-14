/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.ide.impl.idea.usages.impl;

import consulo.navigation.NavigateOptions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.StringUtil;
import consulo.navigation.Navigatable;
import consulo.usage.Usage;
import consulo.usage.UsageView;

import java.util.Arrays;

/**
 * @author max
 */
public class UsageNode extends Node implements Comparable<UsageNode>, Navigatable {
    @Deprecated
    // todo remove in 2018.1
    public UsageNode(Usage usage, UsageViewTreeModelBuilder model) {
        this(null, usage);
    }

    public UsageNode(Node parent, Usage usage) {
        setUserObject(usage);
        setParent(parent);
    }

    public String toString() {
        return getUsage().toString();
    }

    @Override
    public String tree2string(int indent, String lineSeparator) {
        StringBuffer result = new StringBuffer();
        StringUtil.repeatSymbol(result, ' ', indent);
        result.append(getUsage());
        return result.toString();
    }

    @Override
    public int compareTo(UsageNode usageNode) {
        return UsageViewImpl.USAGE_COMPARATOR.compare(getUsage(), usageNode.getUsage());
    }


    public Usage getUsage() {
        return (Usage) getUserObject();
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            return getUsage();
        });
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.of(getUsage().isValid() && getUsage().calcNavigateOptions().canNavigate());
    }

    @Override
    protected boolean isDataValid() {
        return getUsage().isValid();
    }

    @Override
    protected boolean isDataReadOnly() {
        return getUsage().isReadOnly();
    }

    @Override
    protected boolean isDataExcluded() {
        return isExcluded();
    }


    @Override
    protected String getText(UsageView view) {
        try {
            return getUsage().getPresentation().getPlainText();
        }
        catch (AbstractMethodError e) {
            return Arrays.asList(getUsage().getPresentation().getText()).toString();
        }
    }
}

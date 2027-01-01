/*
 * Copyright 2013-2027 consulo.io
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
package consulo.usage.impl.internal;

import consulo.application.ReadAction;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.application.dumb.IndexNotReadyException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ui.Component;
import consulo.ui.ModalityState;
import consulo.ui.Space;
import consulo.ui.StaticPosition;
import consulo.ui.Tab;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.TabbedLayout;
import consulo.usage.UsageContextPanel;
import consulo.usage.UsageContextPanelProvider;
import consulo.usage.UsageInfo;
import consulo.usage.UsageView;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@link UsageContextPanel}s of a usage view, each in its tab. Only the one in the selected tab exists.
 *
 * @author VISTALL
 * @since 2027-01-01
 */
public class UsageContextPanels implements Disposable {
    private final UsageView myUsageView;
    private final DockLayout myLayout = DockLayout.create(Space.NONE);

    private boolean myShown;
    private int myShowCount;
    private @Nullable Component myContent;
    private @Nullable UsageContextPanelProvider myCurrentProvider;
    private @Nullable UsageContextPanel myCurrentPanel;
    private @Nullable List<? extends UsageInfo> myInfos;

    @RequiredUIAccess
    public UsageContextPanels(UsageView usageView) {
        myUsageView = usageView;
    }

    public Component getUIComponent() {
        return myLayout;
    }

    public boolean isShown() {
        return myShown;
    }

    @RequiredUIAccess
    public void setShown(boolean shown) {
        if (myShown == shown) {
            return;
        }
        myShown = shown;
        int showCount = ++myShowCount;
        if (!shown) {
            disposeCurrentPanel();
            setContent(null);
            return;
        }

        // a provider may resolve the target to answer
        ReadAction.nonBlocking(
                () -> myUsageView.getProject()
                    .getExtensionPoint(UsageContextPanelProvider.class)
                    .getExtensionList()
                    .stream()
                    .filter(provider -> provider.isAvailableFor(myUsageView))
                    .toList()
            )
            .expireWith(this)
            .finishOnUiThread(application -> ModalityState.any(), providers -> {
                if (showCount == myShowCount) {
                    showPanels(providers);
                }
            })
            .submit(myUsageView.getProject().getApplication().getInstance(ApplicationConcurrency.class).getExecutorService());
    }

    /**
     * @param infos null means there are no usages to show
     */
    @RequiredUIAccess
    public void updateLayout(@Nullable List<? extends UsageInfo> infos) {
        myInfos = infos;
        UsageContextPanel panel = myCurrentPanel;
        if (panel != null) {
            try {
                panel.updateLayout(infos);
            }
            catch (IndexNotReadyException ignore) {
            }
        }
    }

    @RequiredUIAccess
    private void showPanels(List<UsageContextPanelProvider> providers) {
        if (providers.isEmpty()) {
            return;
        }
        UsageContextPanelProvider current =
            myCurrentProvider != null && providers.contains(myCurrentProvider) ? myCurrentProvider : providers.get(0);
        if (providers.size() == 1) {
            setContent(createPanel(current));
            updateLayout(myInfos);
            return;
        }

        TabbedLayout tabs = TabbedLayout.create(StaticPosition.BOTTOM);
        Map<Tab, UsageContextPanelProvider> providersByTab = new HashMap<>();
        Map<Tab, DockLayout> places = new HashMap<>();
        Tab currentTab = null;
        for (UsageContextPanelProvider provider : providers) {
            DockLayout place = DockLayout.create(Space.NONE);
            Tab tab = tabs.addTab(provider.getTabTitle(), place);
            providersByTab.put(tab, provider);
            places.put(tab, place);
            if (provider == current) {
                currentTab = tab;
            }
        }
        if (currentTab != null) {
            places.get(currentTab).center(createPanel(current));
            currentTab.select();
        }
        tabs.addSelectListener(event -> {
            Tab tab = event.getTab();
            UsageContextPanelProvider provider = providersByTab.get(tab);
            if (provider != null && provider != myCurrentProvider) {
                places.get(tab).center(createPanel(provider));
                updateLayout(myInfos);
            }
        });
        setContent(tabs);
        updateLayout(myInfos);
    }

    @RequiredUIAccess
    private Component createPanel(UsageContextPanelProvider provider) {
        disposeCurrentPanel();
        UsageContextPanel panel = provider.create(myUsageView);
        Disposer.register(this, panel);
        myCurrentProvider = provider;
        myCurrentPanel = panel;
        return panel.getUIComponent();
    }

    private void disposeCurrentPanel() {
        UsageContextPanel panel = myCurrentPanel;
        if (panel != null) {
            myCurrentPanel = null;
            Disposer.dispose(panel);
        }
    }

    @RequiredUIAccess
    private void setContent(@Nullable Component content) {
        Component oldContent = myContent;
        if (oldContent != null) {
            myLayout.remove(oldContent);
        }
        myContent = content;
        if (content != null) {
            myLayout.center(content);
        }
    }

    @Override
    public void dispose() {
        myCurrentPanel = null;
    }
}

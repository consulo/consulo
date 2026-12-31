/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal.history;

import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.PlaceholderLayout;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.versionControlSystem.history.VcsFileRevision;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.ui.awt.IssueLinkHtmlRenderer;

import java.net.URL;
import java.util.List;

/**
 * Commit messages of the selected revisions
 */
class DetailsPanel {
    private static final String CSS = """
        body { margin: 8px; }
        .revision { color: gray; }
        """;

    private final Project myProject;
    private final HtmlView myView;
    private final PlaceholderLayout myLayout;
    private String myText = "";

    @RequiredUIAccess
    DetailsPanel(Project project) {
        myProject = project;
        myView = HtmlView.create();
        myLayout = PlaceholderLayout.create();
        myLayout.setPlaceholder(Label.create(VcsLocalize.borderSelectedRevisionCommitMessage()));
        myLayout.setContent(myView);
        myLayout.setPlaceholderVisibility(() -> myText.isEmpty());
    }

    Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    void update(List<VcsFileRevision> selection) {
        boolean addRevisionInfo = selection.size() > 1;
        StringBuilder html = new StringBuilder();
        for (VcsFileRevision revision : selection) {
            String message = revision.getCommitMessage();
            if (StringUtil.isEmpty(message)) {
                continue;
            }
            if (!html.isEmpty()) {
                html.append("<br/><br/>");
            }
            if (addRevisionInfo) {
                html.append("<span class=\"revision\">")
                    .append(XmlStringUtil.escapeString(FileHistoryPanelImpl.getPresentableText(revision, false)))
                    .append("</span><br/>");
            }
            html.append(IssueLinkHtmlRenderer.formatTextWithLinks(myProject, message));
        }

        String text = html.toString();
        if (text.equals(myText)) {
            return;
        }
        myText = text;
        myView.render(new HtmlView.RenderData(text, CSS, new URL[0]));
        myLayout.testPlaceholder();
    }
}

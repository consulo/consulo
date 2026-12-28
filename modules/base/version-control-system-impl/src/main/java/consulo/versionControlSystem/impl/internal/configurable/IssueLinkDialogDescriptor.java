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
package consulo.versionControlSystem.impl.internal.configurable;

import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.IssueNavigationLink;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pattern of an issue with the link it stands for, and an example to try them on.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class IssueLinkDialogDescriptor extends DialogDescriptor {
    private final TextBox myIssueBox;
    private final TextBox myLinkBox;
    private final TextBox myExampleIssueBox = TextBox.create();
    private final Label myExampleLinkLabel = Label.create();

    private boolean myValid;

    @RequiredUIAccess
    IssueLinkDialogDescriptor(LocalizeValue title, @Nullable IssueNavigationLink link) {
        super(title);
        myIssueBox = TextBox.create(link == null ? "" : link.getIssueRegexp());
        myLinkBox = TextBox.create(link == null ? "" : link.getLinkRegexp());
        for (TextBox box : new TextBox[]{myIssueBox, myLinkBox, myExampleIssueBox}) {
            box.addValueListener(event -> update());
        }
        update();
    }

    @Override
    public String getHelpId() {
        return "reference.settings.vcs.issue.navigation.add.link";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(45, 18);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        Label hint = Label.create(VcsLocalize.issueLinkHint());
        hint.setForegroundColor(ComponentColors.DISABLED_TEXT);

        VerticalLayout layout = VerticalLayout.create(Space.LARGE);
        layout.add(
            FormBuilder.create()
                .addLabeled(VcsLocalize.issueLinkIssuePattern(), myIssueBox)
                .addLabeled(VcsLocalize.issueLinkReplacement(), myLinkBox)
                .addLabeled(LocalizeValue.empty(), hint)
                .addLabeled(VcsLocalize.issueLinkExampleIssue(), myExampleIssueBox)
                .addLabeled(VcsLocalize.issueLinkExampleLink(), myExampleLinkLabel)
                .build()
        );
        return layout;
    }

    @RequiredUIAccess
    @Override
    public Component getPreferredFocusedComponent() {
        return myIssueBox;
    }

    @RequiredUIAccess
    private void update() {
        String issue = StringUtil.notNullize(myIssueBox.getValue());
        String example = StringUtil.notNullize(myExampleIssueBox.getValue());

        LocalizeValue error = LocalizeValue.empty();
        LocalizeValue exampleLink = LocalizeValue.empty();
        try {
            Pattern pattern = Pattern.compile(issue);
            if (!issue.isEmpty() && !example.isEmpty()) {
                Matcher matcher = pattern.matcher(example);
                exampleLink = matcher.matches()
                    ? LocalizeValue.of(matcher.replaceAll(StringUtil.notNullize(myLinkBox.getValue())))
                    : VcsLocalize.issueLinkExampleNoMatch();
            }
        }
        catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            // of the pattern, or of the groups in the link
            error = VcsLocalize.issueLinkInvalid(StringUtil.notNullize(e.getMessage()));
        }

        myValid = error.isEmpty() && !issue.isEmpty();
        myExampleLinkLabel.setText(error.isEmpty() ? exampleLink : error);
        myExampleLinkLabel.setForegroundColor(error.isEmpty() ? null : ComponentColors.ERROR_FOREGROUND);
        updateOkButtonState();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myValid;
    }

    IssueNavigationLink getLink() {
        return new IssueNavigationLink(StringUtil.notNullize(myIssueBox.getValue()), StringUtil.notNullize(myLinkBox.getValue()));
    }
}

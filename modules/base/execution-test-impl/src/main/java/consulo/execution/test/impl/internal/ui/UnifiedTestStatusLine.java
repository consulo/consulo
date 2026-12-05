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
package consulo.execution.test.impl.internal.ui;

import consulo.execution.localize.ExecutionLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.AdvancedLabel;
import consulo.ui.Component;
import consulo.ui.ProgressBar;
import consulo.ui.ProgressBarStyle;
import consulo.ui.TextAttribute;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.style.StandardColors;
import org.jspecify.annotations.Nullable;

/**
 * The status line of a test run drawn by the unified UI: a progress bar toned by how the run goes and the counters
 * of the run as text.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public class UnifiedTestStatusLine {
    private static final TextAttribute IGNORE_ATTRIBUTES = new TextAttribute(TextAttribute.STYLE_PLAIN, StandardColors.ORANGE);

    private final ProgressBar myProgressBar;
    private final AdvancedLabel myState;
    private final DockLayout myLayout;
    private @Nullable ProgressBarStyle myTone;

    @RequiredUIAccess
    public UnifiedTestStatusLine() {
        myProgressBar = ProgressBar.create();
        myProgressBar.setMinimum(0);
        myProgressBar.setMaximum(100);
        myProgressBar.addStyle(ProgressBarStyle.TRANSPARENT_BACKGROUND);

        myState = AdvancedLabel.create();
        myState.updatePresentation(presentation -> presentation.append(ExecutionLocalize.junitRuningInfoStartingLabel()));

        myLayout = DockLayout.create();
        myLayout.center(myState);
        myLayout.bottom(myProgressBar);

        setTone(ProgressBarStyle.SUCCESS);
    }

    public Component getComponent() {
        return myLayout;
    }

    /**
     * @param tone one of the tones of {@link ProgressBarStyle}, or null for a run which was stopped
     */
    @RequiredUIAccess
    public void setTone(@Nullable ProgressBarStyle tone) {
        if (myTone == tone) {
            return;
        }
        if (myTone != null) {
            myProgressBar.removeStyle(myTone);
        }
        myTone = tone;
        if (tone != null) {
            myProgressBar.addStyle(tone);
        }
    }

    public @Nullable ProgressBarStyle getTone() {
        return myTone;
    }

    @RequiredUIAccess
    public void setFraction(double fraction) {
        myProgressBar.setValue((int) (fraction * 100));
    }

    @RequiredUIAccess
    public void formatTestMessage(
        int testsTotal,
        int finishedTestsCount,
        int failuresCount,
        int ignoredTestsCount,
        @Nullable Long duration,
        long endTime
    ) {
        myState.updatePresentation(presentation -> TestStatusText.format(
            testsTotal,
            finishedTestsCount,
            failuresCount,
            ignoredTestsCount,
            duration,
            endTime,
            (text, style) -> presentation.append(LocalizeValue.of(text), switch (style) {
                case ERROR -> TextAttribute.ERROR;
                case IGNORED -> IGNORE_ATTRIBUTES;
                case GRAY -> TextAttribute.GRAY;
                case REGULAR -> TextAttribute.REGULAR;
            })
        ));
    }

    @RequiredUIAccess
    public void setText(String text) {
        myState.updatePresentation(presentation -> presentation.append(LocalizeValue.of(text)));
    }
}

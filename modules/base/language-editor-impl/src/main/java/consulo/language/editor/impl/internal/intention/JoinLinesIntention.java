// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.intention;

import consulo.annotation.component.ExtensionImpl;
import consulo.document.util.TextRange;
import consulo.language.editor.action.list.JoinOrSplit;
import consulo.language.editor.action.list.ListSplitJoinContext;
import consulo.language.editor.action.list.ListWithElements;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.plain.PlainTextFileType;
import consulo.localize.LocalizeValue;
import consulo.util.lang.Pair;

import java.util.List;

@ExtensionImpl
public class JoinLinesIntention extends SplitJoinIntention {
    @Override
    public String getId() {
        return "platform.join.lines";
    }

    @Override
    public LocalizeValue getName() {
        return CodeInsightLocalize.intentionFamilyNameJoinValues();
    }

    @Override
    public LocalizeValue getDescription() {
        return CodeInsightLocalize.intentionJoinValuesDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            PlainTextFileType.INSTANCE,
            CodeInsightLocalize.intentionValuesOnMultipleLinesExample(),
            CodeInsightLocalize.intentionValuesOnOneLineExample()
        ));
    }

    @Override
    protected JoinOrSplit operation() {
        return JoinOrSplit.JOIN;
    }

    @Override
    protected LocalizeValue getIntentionText(ListSplitJoinContext splitJoinContext, ListWithElements data) {
        return splitJoinContext.getJoinText(data);
    }

    @Override
    protected List<Pair<TextRange, String>> getReplacements(ListSplitJoinContext splitJoinContext, ListWithElements data) {
        return splitJoinContext.getReplacementsForJoining(data);
    }
}

// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.intention;

import consulo.annotation.component.ExtensionImpl;
import consulo.document.util.TextRange;
import consulo.language.editor.action.list.JoinOrSplit;
import consulo.language.editor.action.list.ListSplitJoinContext;
import consulo.language.editor.action.list.ListWithElements;
import consulo.language.editor.intention.IntentionMetaData;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.localize.LocalizeValue;
import consulo.util.lang.Pair;

import java.util.List;

@ExtensionImpl
@IntentionMetaData(ignoreId = "platform.split.line", fileExtensions = "txt", categories = "Other")
public class SplitLineIntention extends SplitJoinIntention {
    public SplitLineIntention() {
        super(CodeInsightLocalize.intentionFamilyNameSplitValues());
    }

    @Override
    protected JoinOrSplit operation() {
        return JoinOrSplit.SPLIT;
    }

    @Override
    protected LocalizeValue getIntentionText(ListSplitJoinContext splitJoinContext, ListWithElements data) {
        return splitJoinContext.getSplitText(data);
    }

    @Override
    protected List<Pair<TextRange, String>> getReplacements(ListSplitJoinContext splitJoinContext, ListWithElements data) {
        return splitJoinContext.getReplacementsForSplitting(data);
    }
}

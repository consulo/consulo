package consulo.language.editor.impl.internal.dataRule;

import consulo.dataContext.DataSnapshot;
import consulo.usage.UsageTarget;
import consulo.usage.UsageTargetUtil;
import consulo.usage.UsageView;
import org.jspecify.annotations.Nullable;

public final class UsageTargetsRule {
    static UsageTarget @Nullable [] getData(DataSnapshot dataProvider) {
        return UsageTargetUtil.findUsageTargets(dataProvider);
    }
}

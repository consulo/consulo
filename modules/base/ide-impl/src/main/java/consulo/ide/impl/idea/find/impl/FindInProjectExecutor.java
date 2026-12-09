/*
 * Copyright 2013-2020 consulo.io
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
package consulo.ide.impl.idea.find.impl;

import consulo.application.internal.ProgressIndicatorEx;
import consulo.find.FindModel;
import consulo.project.Project;
import consulo.usage.FindUsagesProcessPresentation;
import consulo.usage.UsageInfo2UsageAdapter;
import consulo.usage.UsageInfoAdapter;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import javax.swing.table.TableCellRenderer;
import java.util.Set;
import java.util.function.Predicate;

/**
 * from kotlin
 * <p>
 * service stub - we don't allow override
 */
public class FindInProjectExecutor {
    private static final FindInProjectExecutor INSTANCE = new FindInProjectExecutor();

    public static FindInProjectExecutor getInstance() {
        return INSTANCE;
    }

    public @Nullable TableCellRenderer createTableCellRenderer() {
        return null;
    }

    public void findUsages(
        Project project,
        ProgressIndicatorEx progressIndicator,
        FindUsagesProcessPresentation presentation,
        FindModel findModel,
        Set<VirtualFile> filesToScanInitially,
        Predicate<UsageInfoAdapter> onResult
    ) {
        FindInProjectUtil.findUsages(
            findModel,
            project,
            presentation,
            filesToScanInitially,
            info -> {
                UsageInfoAdapter usage = (UsageInfoAdapter) UsageInfo2UsageAdapter.CONVERTER.apply(info);

                usage.getPresentation().getIcon(); // cache icon

                return onResult.test(usage);
            }
        );
    }
}

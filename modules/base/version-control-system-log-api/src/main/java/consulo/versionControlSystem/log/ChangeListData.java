// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.versionControlSystem.log;

import consulo.versionControlSystem.change.LocalChangeList;
import org.jspecify.annotations.Nullable;

import java.util.Date;

/**
 * The {@link LocalChangeList#getData() data} of a changelist which holds the author and the date of the commit its changes came from.
 *
 * @param automatic true when the changelist was created by an operation (cherry-pick, revert), not by the user
 */
public record ChangeListData(@Nullable VcsUser author, @Nullable Date date, boolean automatic) {
    public ChangeListData(@Nullable VcsUser author, @Nullable Date date) {
        this(author, date, false);
    }

    public @Nullable ChangeListData nullize() {
        return author == null && date == null ? null : this;
    }

    public static @Nullable ChangeListData of(@Nullable VcsUser author, @Nullable Date date) {
        return author == null && date == null ? null : new ChangeListData(author, date);
    }

    public static @Nullable ChangeListData getChangeListData(LocalChangeList list) {
        return list.getData() instanceof ChangeListData data ? data.nullize() : null;
    }

    public static @Nullable VcsUser getAuthor(LocalChangeList list) {
        ChangeListData data = getChangeListData(list);
        return data != null ? data.author() : null;
    }

    public static @Nullable Date getAuthorDate(LocalChangeList list) {
        ChangeListData data = getChangeListData(list);
        return data != null ? data.date() : null;
    }
}

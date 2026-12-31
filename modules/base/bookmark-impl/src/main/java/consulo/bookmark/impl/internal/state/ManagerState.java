// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.state;

import com.dslplatform.json.CompiledJson;

import java.util.ArrayList;
import java.util.List;

@CompiledJson
public class ManagerState {
    public List<GroupState> groups = new ArrayList<>();
}

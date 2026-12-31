// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.state;

import com.dslplatform.json.CompiledJson;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

@CompiledJson
public class BookmarkState {
    /**
     * The class name of the provider.
     */
    public @Nullable String provider;
    public @Nullable String description;
    /**
     * The name of a {@link consulo.bookmark.BookmarkType}.
     */
    public String type = "DEFAULT";
    public Map<String, String> attributes = new LinkedHashMap<>();

    @Override
    public String toString() {
        StringBuilder result = new StringBuilder("BookmarkState");
        result.append(": provider=").append(provider);
        result.append(", description=").append(description);
        result.append(", type=").append(type);
        attributes.forEach((key, value) -> result.append(", ").append(key).append("=").append(value));
        return result.toString();
    }
}

// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.Bookmark;
import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class InvalidBookmark implements Bookmark {
    private final LineBookmarkProvider myProvider;
    private final String myUrl;
    private final int myLine;
    private final @Nullable String myExpectedText;
    private final @Nullable String myMemorialKey;
    private final boolean myMemorial;

    InvalidBookmark(
        LineBookmarkProvider provider,
        String url,
        int line,
        @Nullable String expectedText,
        @Nullable String memorialKey,
        boolean isMemorial
    ) {
        myProvider = provider;
        myUrl = url;
        myLine = line;
        myExpectedText = expectedText;
        myMemorialKey = memorialKey;
        myMemorial = isMemorial;
    }

    @Override
    public LineBookmarkProvider getProvider() {
        return myProvider;
    }

    public String getUrl() {
        return myUrl;
    }

    public int getLine() {
        return myLine;
    }

    public @Nullable String getExpectedText() {
        return myExpectedText;
    }

    public @Nullable String getMemorialKey() {
        return myMemorialKey;
    }

    public boolean isMemorial() {
        return myMemorial;
    }

    public @Nullable String getRestoredMemorialKey() {
        return myMemorial ? null : myMemorialKey;
    }

    @Override
    public Map<String, String> getAttributes() {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("url", myUrl);
        attributes.put("line", String.valueOf(myLine));
        if (myExpectedText != null) {
            attributes.put("lineText", myExpectedText);
        }
        if (myMemorialKey != null) {
            attributes.put("memorialKey", myMemorialKey);
        }
        if (myMemorial) {
            attributes.put("memorial", "true");
        }
        return attributes;
    }

    @Override
    @RequiredReadAction
    public UrlNode createNode() {
        return new UrlNode(myProvider.getProject(), this);
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.NONE;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.noNavigation();
    }

    @Override
    public int hashCode() {
        return Objects.hash(myProvider, myUrl, myLine, myExpectedText);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this
            || other instanceof InvalidBookmark that
            && that.myProvider.equals(myProvider)
            && that.myUrl.equals(myUrl)
            && that.myLine == myLine
            && Objects.equals(that.myExpectedText, myExpectedText);
    }

    @Override
    public String toString() {
        return "InvalidBookmark(line=" + myLine + ",url=" + myUrl + ",expectedText=" + myExpectedText + ",provider=" + myProvider + ")";
    }
}

// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.impl.internal.ui.tree.LineNode;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class LineBookmarkImpl implements LineBookmark {
    private final LineBookmarkProvider myProvider;
    private final OpenFileDescriptor myDescriptor;
    private final int myLine;
    private volatile @Nullable String myExpectedText;
    private final @Nullable String myMemorialKey;

    public LineBookmarkImpl(LineBookmarkProvider provider, VirtualFile file, int line) {
        this(provider, file, line, null, null);
    }

    LineBookmarkImpl(
        LineBookmarkProvider provider,
        VirtualFile file,
        int line,
        @Nullable String expectedText,
        @Nullable String memorialKey
    ) {
        myProvider = provider;
        myDescriptor = OpenFileDescriptorFactory.getInstance(provider.getProject()).newBuilder(file).line(line).persist().build();
        myLine = line;
        myExpectedText = expectedText;
        myMemorialKey = memorialKey;
    }

    @Override
    public LineBookmarkProvider getProvider() {
        return myProvider;
    }

    public OpenFileDescriptor getDescriptor() {
        return myDescriptor;
    }

    /**
     * @return follows the line in the document even if the bookmark is not shown in an editor yet
     */
    @Nullable RangeMarker getRangeMarker() {
        return myDescriptor.getUserData(RangeMarker.KEY);
    }

    @Override
    public VirtualFile getFile() {
        return myDescriptor.getFile();
    }

    @Override
    public int getLine() {
        return myLine;
    }

    @Nullable String getExpectedText() {
        return myExpectedText;
    }

    public @Nullable String getMemorialKey() {
        return myMemorialKey;
    }

    boolean isMemorialAdded() {
        return myMemorialKey != null;
    }

    LineBookmarkImpl movedTo(int line) {
        return movedTo(line, myExpectedText);
    }

    LineBookmarkImpl movedTo(int line, @Nullable String expectedText) {
        return new LineBookmarkImpl(myProvider, getFile(), line, expectedText, myMemorialKey);
    }

    InvalidBookmark invalidated() {
        return new InvalidBookmark(myProvider, getFile().getUrl(), myLine, myExpectedText, myMemorialKey, false);
    }

    void ensureExpectedTextInitialized(Document document) {
        if (myExpectedText == null) {
            myExpectedText = LineBookmarkProvider.readLineText(document, myLine);
        }
    }

    @Override
    public Map<String, String> getAttributes() {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("url", getFile().getUrl());
        attributes.put("line", String.valueOf(myLine));
        String expectedText = myExpectedText;
        if (expectedText != null) {
            attributes.put("lineText", expectedText);
        }
        if (myMemorialKey != null) {
            attributes.put("memorialKey", myMemorialKey);
        }
        return attributes;
    }

    @Override
    @RequiredReadAction
    public LineNode createNode() {
        return new LineNode(myProvider.getProject(), this);
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        boolean canNavigate = !myProvider.getProject().isDisposed() && myDescriptor.calcNavigateOptions().canNavigate();
        return NavigateOptions.of(canNavigate, canNavigate && !getFile().isDirectory());
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return myDescriptor.navigateAsync();
    }

    @Override
    public int hashCode() {
        return Objects.hash(myProvider, getFile(), myLine);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this
            || other instanceof LineBookmarkImpl that
            && that.myProvider.equals(myProvider)
            && that.getFile().equals(getFile())
            && that.myLine == myLine;
    }

    @Override
    public String toString() {
        return "LineBookmarkImpl(line=" + myLine + ",file=" + getFile() + ",expectedText=" + myExpectedText + ",provider=" + myProvider + ")";
    }
}

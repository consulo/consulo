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
package consulo.ui.messageList;

import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.HasComponentStyle;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.event.HyperlinkEvent;
import consulo.ui.internal.UIInternal;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A conversation: messages one under another, each with its author, time and text. The list owns its messages -
 * callers hand over data and keep the returned {@link MessageListItem} to change a message later, for example to
 * stream an answer into it. The list draws the author picture, renders the text and keeps the newest message in
 * view.
 *
 * @author VISTALL
 * @since 2026-10-13
 */
public interface MessageList extends HasComponentStyle<MessageListStyle> {
    static MessageList create() {
        return UIInternal.get()._Components_messageList();
    }

    /**
     * Adds a message after the last one.
     */
    @RequiredUIAccess
    MessageListItem add(LocalizeValue author, String text);

    @RequiredUIAccess
    void remove(MessageListItem item);

    @RequiredUIAccess
    void clear();

    List<MessageListItem> getItems();

    /**
     * The text the user selected in the messages, null when nothing is selected.
     */
    @RequiredUIAccess
    @Nullable String getSelectedText();

    /**
     * Whether the text of the messages is markdown. Plain text, the default, is shown as written.
     */
    @RequiredUIAccess
    void setMarkdown(boolean markdown);

    boolean isMarkdown();

    /**
     * Whether messages of {@link MessageListItemStyle#OWN} show the picture of their author too, the way a discussion
     * does. Off by default, the way a chat does.
     */
    @RequiredUIAccess
    void setShowOwnAvatar(boolean showOwnAvatar);

    boolean isShowOwnAvatar();

    /**
     * Whether the messages show the pictures of their authors at all - off for a chat with an assistant, whose name
     * tells the messages apart well enough. On by default.
     */
    @RequiredUIAccess
    void setShowAvatars(boolean showAvatars);

    boolean isShowAvatars();

    /**
     * Loads the images the markdown of the messages shows. Without one an image is read from its address as it is.
     * Images wider than the message are scaled down to its width.
     */
    @RequiredUIAccess
    void setImageLoader(@Nullable AsyncHtmlImageLoader imageLoader);

    @Nullable AsyncHtmlImageLoader getImageLoader();

    /**
     * Reports a click on a link of a message with the {@code href} exactly as the text wrote it, which may be something
     * no browser could open. While nobody listens, the list opens an absolute url outside.
     */
    default Disposable addHyperlinkListener(ComponentEventListener<Component, HyperlinkEvent> hyperlinkListener) {
        return addListener(HyperlinkEvent.class, hyperlinkListener);
    }
}

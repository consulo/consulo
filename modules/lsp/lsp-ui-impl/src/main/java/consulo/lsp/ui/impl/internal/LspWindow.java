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
package consulo.lsp.ui.impl.internal;

import consulo.headless.ui.impl.HeadlessComponentBase;
import consulo.ui.Component;
import consulo.ui.Length;
import consulo.ui.MenuBar;
import consulo.ui.Window;
import consulo.ui.event.WindowCloseEvent;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * A window of the model: showing it puts it in an editor tab of the client, which draws its content. Without a client
 * there is nowhere to show it, and it closes at once.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspWindow extends HeadlessComponentBase implements Window {
    // the height of a line of text in the client, which a size given in lines of text is counted in
    private static final int FONT_HEIGHT = 18;

    private String myTitle;
    // the size the window asks for, in pixels; -1 when it does not say
    private int myWidth = -1;
    private int myHeight = -1;
    private @Nullable Component myContent;
    private @Nullable Consumer<Window> myCloseHandler;
    private boolean myShown;
    private boolean myClosed;

    public LspWindow(String title) {
        myTitle = title;
    }

    public String getTitle() {
        return myTitle;
    }

    @Override
    public void setTitle(String title) {
        myTitle = title;
    }

    @Override
    public void setWidth(Length width) {
        myWidth = width.toPixels(FONT_HEIGHT);
    }

    @Override
    public void setHeight(Length height) {
        myHeight = height.toPixels(FONT_HEIGHT);
    }

    public int getWidth() {
        return myWidth;
    }

    public int getHeight() {
        return myHeight;
    }

    @Override
    public @Nullable Window getParent() {
        return null;
    }

    @Override
    public void setContent(Component content) {
        myContent = content;
        if (content instanceof HeadlessComponentBase child) {
            child.setParentComponent(this);
        }
    }

    public @Nullable Component getContent() {
        return myContent;
    }

    @Override
    public void setMenuBar(@Nullable MenuBar menuBar) {
    }

    @Override
    public void show() {
        if (myClosed) {
            throw new IllegalStateException("The window is closed");
        }
        if (myShown) {
            return;
        }
        myShown = true;

        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        if (prompter == null) {
            close();
            return;
        }
        prompter.showWindow(this);
    }

    @Override
    public void close() {
        if (myClosed) {
            return;
        }
        myClosed = true;

        getListenerDispatcher(WindowCloseEvent.class).onEvent(new WindowCloseEvent(this));

        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        if (myShown && prompter != null) {
            prompter.windowClosed(this);
        }
    }

    /**
     * The user closed the window in the client: its close handler decides, as for the cross of a window.
     */
    public void requestClose() {
        Consumer<Window> closeHandler = myCloseHandler;
        if (closeHandler != null && !myClosed) {
            closeHandler.accept(this);
        }
        // the tab of the client is gone either way
        close();
    }

    public boolean isClosed() {
        return myClosed;
    }

    @Override
    public void setCloseHandler(@Nullable Consumer<Window> closeHandler) {
        myCloseHandler = closeHandler;
    }

    @Override
    public boolean isActive() {
        return false;
    }

    @Override
    public void dispose() {
    }
}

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
import consulo.ui.MenuBar;
import consulo.ui.Window;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * A window that exists only as a model: showing it puts nothing on a screen.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspWindow extends HeadlessComponentBase implements Window {
    private String myTitle;
    private @Nullable Component myContent;
    private @Nullable Consumer<Window> myCloseHandler;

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
    }

    @Override
    public void close() {
        Consumer<Window> closeHandler = myCloseHandler;
        if (closeHandler != null) {
            closeHandler.accept(this);
        }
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

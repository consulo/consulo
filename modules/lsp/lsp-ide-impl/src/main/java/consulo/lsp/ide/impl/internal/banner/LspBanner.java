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
package consulo.lsp.ide.impl.internal.banner;

import consulo.fileEditor.EditorNotificationBuilder;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.event.ComponentEvent;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A banner of an editor as a provider builds it: what the client shows of it - the text, its kind, the actions - and
 * what an action runs, which only lives here.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public final class LspBanner implements EditorNotificationBuilder {
    public enum Kind {
        INFO,
        SUCCESS,
        WARNING,
        ERROR
    }

    /**
     * An action of the banner: it runs either the listener, or the action of the id.
     */
    public record Action(
        LocalizeValue text,
        LocalizeValue tooltip,
        @Nullable ComponentEventListener<Component, ComponentEvent<Component>> listener,
        @Nullable String actionId
    ) {
    }

    private LocalizeValue myText = LocalizeValue.empty();
    private Kind myKind = Kind.INFO;
    private final List<Action> myActions = new ArrayList<>();

    public LocalizeValue getText() {
        return myText;
    }

    public Kind getKind() {
        return myKind;
    }

    public List<Action> getActions() {
        return myActions;
    }

    @Override
    public EditorNotificationBuilder withText(LocalizeValue text) {
        myText = text;
        return this;
    }

    @Override
    public EditorNotificationBuilder withIcon(Image image) {
        return this;
    }

    @Override
    public EditorNotificationBuilder asInfo() {
        myKind = Kind.INFO;
        return this;
    }

    @Override
    public EditorNotificationBuilder asSuccess() {
        myKind = Kind.SUCCESS;
        return this;
    }

    @Override
    public EditorNotificationBuilder asWarning() {
        myKind = Kind.WARNING;
        return this;
    }

    @Override
    public EditorNotificationBuilder asError() {
        myKind = Kind.ERROR;
        return this;
    }

    @Override
    public EditorNotificationBuilder withAction(
        LocalizeValue actionText,
        LocalizeValue actionTooltipText,
        ComponentEventListener<Component, ComponentEvent<Component>> action
    ) {
        myActions.add(new Action(actionText, actionTooltipText, action, null));
        return this;
    }

    @Override
    public EditorNotificationBuilder withAction(LocalizeValue actionText, String actionRefId) {
        myActions.add(new Action(actionText, LocalizeValue.empty(), null, actionRefId));
        return this;
    }

    @Override
    public EditorNotificationBuilder withGearAction(
        LocalizeValue tooltipText,
        Image image,
        ComponentEventListener<Component, ComponentEvent<Component>> action
    ) {
        // the gear of a banner configures it, which the client has no place for
        return this;
    }
}

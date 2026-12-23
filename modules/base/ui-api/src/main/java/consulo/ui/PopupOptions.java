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
package consulo.ui;

/**
 * @author VISTALL
 * @since 2026-08-02
 */
public final class PopupOptions extends ComponentOptions {
    public static final class Builder {
        private boolean myCancelOnClickOutside = true;
        private boolean myCancelOnEscape = true;
        private boolean myRequestFocus = true;
        private boolean myResizable = false;
        private boolean myArrow = false;
        private boolean myMovable = false;
        private boolean myCloseButton = false;
        private PopupPosition myPosition = PopupPosition.BOTTOM;

        private Builder() {
        }

        public Builder position(PopupPosition position) {
            myPosition = position;
            return this;
        }

        /**
         * Keeps the popup up when the user works elsewhere, which a popup driving something under it needs.
         */
        public Builder disableCancelOnClickOutside() {
            myCancelOnClickOutside = false;
            return this;
        }

        public Builder disableCancelOnEscape() {
            myCancelOnEscape = false;
            return this;
        }

        public Builder disableRequestFocus() {
            myRequestFocus = false;
            return this;
        }

        public Builder resizable() {
            myResizable = true;
            return this;
        }

        /**
         * Draws a pointer from the popup to what it describes - the point it was shown at, or the middle of the
         * component it was shown against.
         */
        public Builder arrow() {
            myArrow = true;
            return this;
        }

        /**
         * Lets the user drag the popup by a strip along its top edge.
         */
        public Builder movable() {
            myMovable = true;
            return this;
        }

        /**
         * Gives a {@link LightPopup} a close control, for a popup which stays up while the user works elsewhere and so
         * has nothing else to be dismissed with. The control stands in a strip of its own at the end of the popup,
         * beside the content and never over it, and a click on it does what {@link Popup#close()} does.
         */
        public Builder closeButton() {
            myCloseButton = true;
            return this;
        }

        public PopupOptions build() {
            return new PopupOptions(
                myCancelOnClickOutside,
                myCancelOnEscape,
                myRequestFocus,
                myResizable,
                myArrow,
                myMovable,
                myCloseButton,
                myPosition
            );
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    private final boolean myCancelOnClickOutside;
    private final boolean myCancelOnEscape;
    private final boolean myRequestFocus;
    private final boolean myResizable;
    private final boolean myArrow;
    private final boolean myMovable;
    private final boolean myCloseButton;
    private final PopupPosition myPosition;

    private PopupOptions(
        boolean cancelOnClickOutside,
        boolean cancelOnEscape,
        boolean requestFocus,
        boolean resizable,
        boolean arrow,
        boolean movable,
        boolean closeButton,
        PopupPosition position
    ) {
        super(true);

        myCancelOnClickOutside = cancelOnClickOutside;
        myCancelOnEscape = cancelOnEscape;
        myRequestFocus = requestFocus;
        myResizable = resizable;
        myArrow = arrow;
        myMovable = movable;
        myCloseButton = closeButton;
        myPosition = position;
    }

    public boolean isMovable() {
        return myMovable;
    }

    public PopupPosition getPosition() {
        return myPosition;
    }

    public boolean isCancelOnClickOutside() {
        return myCancelOnClickOutside;
    }

    public boolean isCancelOnEscape() {
        return myCancelOnEscape;
    }

    public boolean isRequestFocus() {
        return myRequestFocus;
    }

    public boolean isResizable() {
        return myResizable;
    }

    public boolean hasArrow() {
        return myArrow;
    }

    public boolean hasCloseButton() {
        return myCloseButton;
    }
}

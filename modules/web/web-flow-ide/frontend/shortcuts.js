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

/*
 * Reports the keys the platform needs for the modifier double click - a double shift opens search everywhere -
 * as one custom event per key, which the server turns into the shared state machine of the platform.
 *
 * The machine measures real intervals, so nothing here may be debounced or batched. What keeps that from
 * meaning an round trip per character is the gate: a plain key is only worth reporting while a modifier
 * sequence is already in progress, and there is no sequence at all while the user is only typing.
 */
(() => {
    const MODIFIERS = {
        AltLeft: 'ALT',
        AltRight: 'ALT',
        ControlLeft: 'CTRL',
        ControlRight: 'CTRL',
        MetaLeft: 'META',
        MetaRight: 'META',
        ShiftLeft: 'SHIFT',
        ShiftRight: 'SHIFT'
    };

    /* the platform reads a key by its awt code, and only these few ever reach it from here */
    const KEY_CODES = {
        ALT: 0x12,
        CTRL: 0x11,
        META: 0x9D,
        SHIFT: 0x10,
        Escape: 0x1B,
        Tab: 0x09
    };

    /* past this a modifier press is too old to be the first half of anything */
    const SEQUENCE_MS = 600;

    /*
     * The combinations the keymap of the platform owns, as sent by the server. A key of the ide must not also
     * reach the browser - ctrl s belongs to the ide and would otherwise offer to save the page - so only the
     * ones on this list are taken, and everything else is left alone.
     */
    const shortcutsOf = element => element.$consuloShortcutSet || (element.$consuloShortcutSet = new Set());

    /*
     * The combinations which must reach the browser rather than being taken here. A page is handed the system
     * clipboard only inside the event the browser itself raises - cancelling the keydown of ctrl v cancels the
     * paste event with it, and then nothing on either side has the payload. So these keys are left alone, and
     * the shortcut of the platform is dispatched from the clipboard event instead, carrying what it holds.
     */
    const clipboardOf = element => element.$consuloClipboardSet || (element.$consuloClipboardSet = new Map());

    const comboForKind = (element, kind) => {
        for (const [combo, value] of clipboardOf(element)) {
            if (value === kind) {
                return combo;
            }
        }
        return null;
    };

    const setClipboardShortcuts = (element, spec) => {
        const map = new Map();
        (spec ? spec.split('\n') : []).forEach(line => {
            const at = line.lastIndexOf('=');
            if (at > 0) {
                map.set(line.substring(0, at), line.substring(at + 1));
            }
        });
        element.$consuloClipboardSet = map;
    };

    const comboOf = event => {
        const parts = [];
        if (event.altKey) {
            parts.push('ALT');
        }
        if (event.ctrlKey) {
            parts.push('CTRL');
        }
        if (event.metaKey) {
            parts.push('META');
        }
        if (event.shiftKey) {
            parts.push('SHIFT');
        }
        parts.push(event.keyCode);
        return parts.join('+');
    };

    const menuOpen = () => document.querySelector(
        'vaadin-context-menu[opened], vaadin-menu-bar-submenu[opened], vaadin-context-menu-overlay[opened],'
        + ' vaadin-menu-bar-overlay[opened], vaadin-select-overlay[opened], vaadin-combo-box-overlay[opened],'
        + ' vaadin-popover[opened]:not([consulo-keymap-passthrough])');

    const componentShortcutOwner = (event, combo) => {
        const path = event.composedPath ? event.composedPath() : [event.target];
        for (const node of path) {
            const combos = node && node.getAttribute ? node.getAttribute('consulo-component-shortcuts') : null;
            if (combos && combos.split('\n').includes(combo)) {
                return node;
            }
        }
        return null;
    };

    /*
     * A component which handles some keys itself - the data grid walks its cells with the arrows and copies with
     * ctrl c - names those combinations in consulo-own-keys. They are left to it, neither taken here nor sent to
     * the keymap, while every other key of the ide keeps working with the component focused.
     */
    const ownsKey = (event, combo) => {
        const path = event.composedPath ? event.composedPath() : [event.target];
        for (const node of path) {
            const combos = node && node.getAttribute ? node.getAttribute('consulo-own-keys') : null;
            if (combos && combos.split('\n').includes(combo)) {
                return true;
            }
        }
        return false;
    };

    const dispatchComponentShortcut = event => {
        if (event.$consuloComponentShortcut !== undefined) {
            return event.$consuloComponentShortcut;
        }
        event.$consuloComponentShortcut = false;

        if (MODIFIERS[event.code]) {
            return false;
        }

        const combo = comboOf(event);
        const owner = componentShortcutOwner(event, combo);
        if (!owner) {
            return false;
        }
        // an open menu owns the keys, unless the shortcut is one of a component inside the popup which is open - enter
        // in the options of an in-place refactoring, say
        if (menuOpen() && !(owner.closest && owner.closest('vaadin-popover[opened]'))) {
            return false;
        }

        event.$consuloComponentShortcut = true;
        event.preventDefault();
        event.stopPropagation();

        owner.dispatchEvent(new CustomEvent('consulo-component-shortcut', {detail: {combo: combo}}));
        return true;
    };

    const setShortcuts = (element, combos) => {
        element.$consuloShortcutSet = new Set(combos ? combos.split('\n') : []);
    };

    const install = element => {
        if (element.$consuloShortcuts) {
            return;
        }
        element.$consuloShortcuts = true;

        let sequenceUntil = 0;

        const modifiersOf = event => {
            const modifiers = [];
            if (event.altKey) {
                modifiers.push('ALT');
            }
            if (event.ctrlKey) {
                modifiers.push('CTRL');
            }
            if (event.metaKey) {
                modifiers.push('META');
            }
            if (event.shiftKey) {
                modifiers.push('SHIFT');
            }
            return modifiers;
        };

        const report = (event, keyCode, pressed) => {
            element.dispatchEvent(new CustomEvent('consulo-key', {
                detail: {
                    keyCode: keyCode,
                    modifiers: modifiersOf(event).join(','),
                    pressed: pressed,
                    // the double click is measured in the gaps between the keys, and every one of them reaches
                    // the server as a request of its own - by the time they arrive the gaps are the network's,
                    // not the user's, so the only clock that means anything is the one here
                    time: Date.now()
                }
            }));
        };

        const onKey = (event, pressed) => {
            // a key the keymap already declined, handed on to whatever holds the component it was typed into
            if (event.$consuloPassed) {
                return;
            }

            if (pressed && dispatchComponentShortcut(event)) {
                return;
            }

            // a terminal talks to a process which owns the keyboard - enter, tab and the control keys are input
            // for that process, so the keymap of the ide must not take them first
            const target = event.target;
            if (target && target.closest && target.closest('[consulo-keyboard-capture]')) {
                return;
            }

            // a key the focused component owns - see ownsKey. a modifier is never owned, the double click of the
            // platform must keep seeing them
            if (!MODIFIERS[event.code] && ownsKey(event, comboOf(event))) {
                return;
            }

            // a plain key typed into a field is text - backspace erases a character rather than running whatever
            // the keymap put on it, while a combo with a real modifier is still a command wherever it is typed.
            // asked on the innermost composed target, because a vaadin field retargets the event at its host and
            // only the path still names the input inside. the editor is a contenteditable div, not a field, so
            // its keys keep going to the keymap
            const inner = event.composedPath ? event.composedPath()[0] : target;
            if (inner && (inner.tagName === 'INPUT' || inner.tagName === 'TEXTAREA')
                && !event.ctrlKey && !event.altKey && !event.metaKey) {
                return;
            }

            // enter and space press the button which has the focus, the default one of a message box among them
            if (inner && (inner.tagName === 'VAADIN-BUTTON' || inner.tagName === 'BUTTON')
                && (event.key === 'Enter' || event.key === ' ')
                && !event.ctrlKey && !event.altKey && !event.metaKey && !event.shiftKey) {
                return;
            }

            // an open menu of the toolkit owns its keys the way a swing popup dispatches ahead of the keymap -
            // escape closes it, arrows walk it. its handlers hang on the document and run after this capture
            // listener, so a key taken here never reaches them. asked by presence rather than by the target of
            // the key: a popup raised by a right click does not always hold the focus, and the escape which
            // should close it then targets whatever does
            if (menuOpen()) {
                return;
            }

            const modifier = MODIFIERS[event.code];

            // left for the browser on purpose - see clipboardOf. the stroke still reaches the platform, but from
            // the clipboard event which the untouched default action raises, not from here
            if (pressed && !modifier && clipboardOf(element).has(comboOf(event))) {
                return;
            }

            if (pressed && !modifier && shortcutsOf(element).has(comboOf(event))) {
                event.preventDefault();
                event.stopPropagation();

                element.$consuloShortcutSource = {
                    combo: comboOf(event),
                    target: event.composedPath ? event.composedPath()[0] : event.target,
                    // asked here, because a row of a grid is in a shadow tree which closest does not look out of
                    dialog: event.composedPath ? event.composedPath().find(node => node.localName === 'vaadin-dialog') : null,
                    init: {
                        key: event.key,
                        code: event.code,
                        keyCode: event.keyCode,
                        shiftKey: event.shiftKey,
                        ctrlKey: event.ctrlKey,
                        altKey: event.altKey,
                        metaKey: event.metaKey
                    }
                };
                element.dispatchEvent(new CustomEvent('consulo-shortcut', {detail: {combo: comboOf(event)}}));
                return;
            }

            if (modifier) {
                // a repeat is the key being held, not pressed again - the machine would read it as a second click
                if (!event.repeat) {
                    sequenceUntil = Date.now() + SEQUENCE_MS;
                    report(event, KEY_CODES[modifier], pressed);
                }
                return;
            }

            // outside a sequence nothing here is of interest, and typing must not reach the server
            if (Date.now() > sequenceUntil) {
                return;
            }

            report(event, KEY_CODES[event.code] || 0, pressed);
        };

        // on the document rather than the frame: a listener only ever sees events targeted inside its own
        // element, and with nothing in the frame focused the browser targets the body - which is why a double
        // shift did nothing until something had been clicked. capture, so a key the platform owns is seen
        // before the editor or a text field acts on it
        document.addEventListener('keydown', event => onKey(event, true), true);
        document.addEventListener('keyup', event => onKey(event, false), true);

        // a context menu of the toolkit driven by a synthetic open binds no escape of its own, and the key
        // seldom targets the menu anyway - the focus stays where the right click left it. one listener after
        // the one above, so the guard there has already stepped aside, closes whichever menu is up
        document.addEventListener('keydown', event => {
            if (event.code !== 'Escape') {
                return;
            }
            const open = document.querySelector('vaadin-context-menu[opened], vaadin-menu-bar-submenu[opened]');
            if (open && open.close) {
                event.preventDefault();
                event.stopPropagation();
                open.close();
            }
        }, true);

        /*
         * Capture, so the editor in the page does not also act on it - the orion client div is contenteditable
         * and would insert the text itself, on top of what the paste action of the platform inserts.
         */
        document.addEventListener('paste', event => {
            const combo = comboForKind(element, 'paste');
            if (!combo || !event.clipboardData) {
                return;
            }

            // a component which pastes by itself names the stroke in consulo-own-keys - the field of a data grid
            // cell editor, which takes the text the way any field does
            if (ownsKey(event, combo)) {
                return;
            }

            event.preventDefault();
            event.stopPropagation();

            element.dispatchEvent(new CustomEvent('consulo-shortcut', {
                detail: {
                    combo: combo,
                    // the payload travels with the stroke rather than being asked for afterwards - by the time a
                    // request of the server reached the page the activation of this gesture would be spent
                    pasteText: event.clipboardData.getData('text/plain') || '',
                    pasteHtml: event.clipboardData.getData('text/html') || ''
                }
            }));
        }, true);
    };

    /*
     * The keymap took a stroke typed into a one-line editor, and no action of it was enabled. The editor has no use
     * for the key either, so it goes on to the component holding the editor - the way a desktop widget passes an
     * unconsumed key to its parent, which is how enter in the name field of a dialog presses its default button.
     *
     * Escape goes on to the dialog it was typed into as well, which closes by it when it may. The keymap is asked first,
     * so a completion list or a selection in an editor of the dialog takes the key before the dialog does.
     */
    const passUnconsumed = (element, combo) => {
        const source = element.$consuloShortcutSource;
        element.$consuloShortcutSource = null;
        if (!source || source.combo !== combo || !source.target || !source.target.closest) {
            return;
        }

        const editor = source.target.closest('.arquill-editor-one-line');
        // a movable popup is a dialog too
        const parent = editor
            ? editor.parentElement
            : source.init.key === 'Escape' ? source.dialog : null;
        if (!parent) {
            return;
        }

        const passed = new KeyboardEvent('keydown', Object.assign({bubbles: true, cancelable: true, composed: true}, source.init));
        passed.$consuloPassed = true;
        parent.dispatchEvent(passed);
    };

    window.consuloShortcuts = {
        install: install,
        setShortcuts: setShortcuts,
        setClipboardShortcuts: setClipboardShortcuts,
        passUnconsumed: passUnconsumed
    };
})();

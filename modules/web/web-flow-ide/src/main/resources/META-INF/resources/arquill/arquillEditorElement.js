/**
 * The browser half of consulo.web.internal.ui.editor.ArquillEditorElement, built over the
 * window.arquillEditor.createEditor(options) the compiled arquill bundle exposes.
 *
 * install(element, contents, readonly, rulers, noFocus) hangs $arquillApi onto the host element - the only thing the server ever
 * reaches for - and dispatches the custom events the @DomEvent classes bind to by name.
 */
(function () {
    'use strict';

    // orion hardcodes 8 lines per wheel notch off the legacy wheelDelta, which on a high resolution
    // wheel lands near 10. overriding _handleMouseWheel does not stick because orion already bound
    // it, so the event is taken in the capture phase and orion never sees it
    const LINES_PER_NOTCH = 3;

    const BAND_WIDTH = 3;
    // the band before the line numbers, as wide as the awt one
    const LEFT_BAND_WIDTH = 10;
    const DELETION_HEIGHT = 4;
    const BAND_HIT_EXTRA = 6;
    const FOLDING_ANNOTATION_TYPE = 'orion.annotation.folding';
    const STRIPE_ANNOTATION_TYPE = 'arquill.annotation.errorStripe';

    // the overview ruler paints a mark 3px per line its annotation spans, and Ruler._mergeStyle
    // keeps its own height over the one an overviewStyle asks for - a range covering the file
    // would grow into a block over the whole ruler
    const MAX_MARK_LINES = 5;

    // what the marker column keeps to while nothing needs more - orion ships its annotation ruler at 16px,
    // which is not even one icon of a normal editor font
    const MIN_MARK_COLUMN_WIDTH = 32;

    // breathing room on each side of a marker, so two of them on one line do not read as a single wide glyph
    const MARK_GAP = 2;

    const ANNOTATION_GAP = 5;

    const FLOATING_TOOLBAR_RETENTION_MS = 1500;

    const decorateInlayImage = span => {
        const html = span.getAttribute ? span.getAttribute('data-arquill-inlay-image') : null;
        if (html === null || span.$arquillInlayImage === html) {
            return;
        }

        span.$arquillInlayImage = html;

        while (span.childNodes.length > 1) {
            span.removeChild(span.lastChild);
        }

        const holder = span.ownerDocument.createElement('span');
        holder.className = 'arquill-inlay-image-holder';
        holder.setAttribute('contenteditable', 'false');
        holder.innerHTML = html;
        span.appendChild(holder);
    };

    // the run holding the line of a component inlay takes the height of the component standing over it, which is
    // what makes orion lay that line out taller - it measures every line it renders and keeps the odd ones
    const decorateComponentInlay = span => {
        const id = span.getAttribute ? span.getAttribute('data-arquill-inlay-component') : null;
        if (id === null) {
            return;
        }

        const host = span.ownerDocument.querySelector('[data-arquill-component-inlay="' + id + '"]');
        const height = host && host.$arquillHeight ? host.$arquillHeight : 0;

        span.style.display = 'inline-block';
        span.style.verticalAlign = 'top';
        span.style.height = height > 0 ? height + 'px' : '';
    };

    const decorateInlayImagesOnCreate = textView => {
        const line = textView._getLine(0);
        const linePrototype = Object.getPrototypeOf(line);
        line.destroy();

        if (linePrototype.$arquillInlayImages || typeof linePrototype._createSpan !== 'function') {
            return;
        }
        linePrototype.$arquillInlayImages = true;

        const createSpan = linePrototype._createSpan;
        linePrototype._createSpan = function (...args) {
            const span = createSpan.apply(this, args);
            decorateInlayImage(span);
            decorateComponentInlay(span);
            return span;
        };
    };

    const install = (element, contents, readonly, rulers, noFocus) => {
        if (element.$arquillEditor) {
            return;
        }

        const shown = (name) => !rulers || rulers[name] !== false;

        // noComputeSize keeps the editor from shrinking the host down to the text height
        element.$arquillEditor = window.arquillEditor.createEditor({
            parent: element,
            contents: contents,
            readonly: readonly,
            noComputeSize: true,
            noFocus: noFocus === true,
            showLinesRuler: shown('lines'),
            showFoldingRuler: shown('folding'),
            showAnnotationRuler: shown('annotations')
        });

        if (!element.style.height) {
            element.style.height = '100%';
        }

        const textView = element.$arquillEditor.getTextView();

        decorateInlayImagesOnCreate(textView);

        const onWheel = domEvent => {
            if (element.classList.contains('arquill-editor-one-line')) {
                return;
            }
            if (element.classList.contains('arquill-editor-fit-content') && !domEvent.shiftKey) {
                return;
            }

            const lineHeight = textView._getLineHeight();
            const delta = domEvent.deltaY !== undefined ? domEvent.deltaY : -domEvent.wheelDeltaY;

            domEvent.preventDefault();
            domEvent.stopImmediatePropagation();

            textView._scrollView(0, Math.sign(delta) * LINES_PER_NOTCH * lineHeight);
        };

        element.addEventListener('wheel', onWheel, { capture: true, passive: false });
        element.addEventListener('mousewheel', onWheel, { capture: true, passive: false });

        // the view is laid out over a projection of the base model, so there are two offset
        // spaces. the base model matches the platform document one to one and is the only one the
        // server ever sees, while everything the view reports - hit testing, the caret, line
        // pixels - is in the projected space that folding shortens. the two are the same until
        // the first region is collapsed, which is why nothing here converted before
        const baseModel = element.$arquillEditor.getModel();
        const viewModel = textView.getModel();

        const toBaseOffset = offset => offset < 0 ? -1 : viewModel.mapOffset(offset);

        const toViewOffset = offset => offset < 0 ? -1 : viewModel.mapOffset(offset, true);

        // -1 while the line is hidden inside a collapsed region. the line count itself maps to the
        // end of the view, so a range ending past the last line still has a bottom
        const toViewLine = documentLine => {
            if (documentLine >= baseModel.getLineCount()) {
                return viewModel.getLineCount();
            }

            const lineStart = baseModel.getLineStart(documentLine);
            const offset = toViewOffset(lineStart);
            if (offset >= 0) {
                return viewModel.getLineAtOffset(offset);
            }

            for (const projection of viewModel._projections || []) {
                if (projection.start === lineStart && projection.end > projection.start) {
                    const range = projectionViewRange(projection);
                    return range ? viewModel.getLineAtOffset(range.start) : -1;
                }
            }
            return -1;
        };

        // orion places the rulers and the text against the host, but the overlays are absolutely
        // positioned inside it, so every y has to come back through the page
        const pageY = viewLine =>
            textView.convert({ y: textView.getLinePixel(viewLine) }, 'document', 'page').y;

        // where the caret is on screen, measured against the host rather than the viewport - what anchors a popup
        // to the caret is a consulo.ui component, and the platform places one inside another, not on the page.
        // carried by the caret event because the server has to know it before it opens anything, and asking only
        // then would cost a round trip the popup would be waiting on
        const caretDetail = (baseOffset, viewOffset) => {
            // a caret with nothing selected is a range of no width over it, so every report carries a selection and
            // the ones that have none say so rather than leaving the field out - an absent field reaches the server
            // as a zero, which reads as a selection from the top of the document
            const detail = {
                offset: baseOffset,
                selectionStart: baseOffset,
                selectionEnd: baseOffset,
                caretX: 0,
                caretY: 0,
                caretHeight: 0,
                textY: 0,
                textX: 0,
                scrollX: 0,
                scrollY: 0,
                rectOnly: false
            };

            // the scroll these were measured at. the view scrolls to a caret which left it before it tells anyone
            // it scrolled, so the server cannot stamp a report with the scroll it knows of - it would take the
            // report for one measured before that scroll and correct it for the scroll a second time
            const measuredArea = textView.getClientArea();
            detail.scrollX = Math.round(measuredArea.x);
            detail.scrollY = Math.round(measuredArea.y);

            // the rulers rather than the text: the text is scrolled sideways and carries the inlays, so where it
            // starts on screen is neither the gutter nor the same on two lines
            const leftRuler = element.querySelector('.textviewLeftRuler');
            if (element.$arquillMirrored) {
                const area = textView.getClientArea();
                detail.textX = Math.round(textView.convert({ x: area.x, y: 0 }, 'document', 'page').x - element.getBoundingClientRect().left);
            }
            else if (leftRuler) {
                detail.textX = Math.round(leftRuler.getBoundingClientRect().width);
            }

            try {
                const location = textView.getLocationAtOffset(viewOffset);
                // the y of the line rather than the y the location reports: inside text that one is the top of the
                // glyph run, which sits below the top of the row by the leading - a caret drawn there hangs low,
                // and only on an empty line, where there is no run to measure, did the two agree
                const lineTop = textView.getLinePixel(viewModel.getLineAtOffset(viewOffset));
                // orion's page space is the viewport one - offsetAt turns a raw clientX/clientY straight into it -
                // so a host rect, which is viewport based as well, is the right thing to measure these against
                const point = textView.convert({ x: location.x, y: lineTop }, 'document', 'page');
                const host = element.getBoundingClientRect();

                detail.caretX = Math.round(point.x - host.left);
                detail.caretY = Math.round(point.y - host.top);
                detail.caretHeight = Math.round(textView.getLineHeight());

                // the top of the glyph box rather than of the row - what an inline background is drawn from, so
                // it is where a caret standing next to the selection has to start
                const textPoint = textView.convert({ x: location.x, y: location.y }, 'document', 'page');
                detail.textY = Math.round(textPoint.y - host.top);
            }
            catch (e) {
                // a caret inside a collapsed region has nowhere on screen to be, and the offset still matters
            }

            return detail;
        };

        // the scroll is a part of it: the same place on screen at another scroll is another place in the text, and
        // the server corrects what it was told by how far the view scrolled since
        const caretRectKey = detail =>
            detail.caretX + ',' + detail.caretY + ',' + detail.caretHeight + ',' + detail.textX + ',' + detail.textY
                + ',' + detail.scrollX + ',' + detail.scrollY;

        const fireCaret = detail => {
            element.$arquillCaretRect = caretRectKey(detail);
            element.dispatchEvent(new CustomEvent('arquill-caret', { detail: detail }));
        };

        const isHostLaidOut = () => {
            const box = element.getBoundingClientRect();
            return box.width > 0 || box.height > 0;
        };

        /*
         * The caret of the platform, drawn rather than left to the browser - it has a width, a colour and a blink
         * period, and a contenteditable caret answers to none of them.
         */
        // the height an inline background covers - what the selection and the brace highlight are drawn at, and so
        // what the caret has to match. measured, not derived from the font size: only the browser knows the box a
        // face is laid out in
        let textBoxHeight = 0;
        let lineSpacing = 1;
        let caretVisible = true;

        const caretElement = document.createElement('div');
        caretElement.className = 'arquill-caret arquill-caret-blinking arquill-caret-hidden';
        element.appendChild(caretElement);

        let placedCaret = null;

        const hideCaret = () => {
            caretElement.classList.add('arquill-caret-hidden');
            placedCaret = null;
        };

        const placeCaret = () => {
            if (!caretVisible) {
                hideCaret();
                return;
            }

            const selection = textView.getSelection();
            if (!selection || selection.start !== selection.end) {
                // a caret is where there is nothing selected, and a selection draws itself
                hideCaret();
                return;
            }

            if (!isHostLaidOut()) {
                hideCaret();
                return;
            }

            const detail = caretDetail(toBaseOffset(selection.start), selection.start);
            if (detail.caretHeight <= 0) {
                hideCaret();
                return;
            }

            // the same box the selection is: an inline background covers the glyph box, and it starts where the
            // glyphs do rather than where the row does. deriving the one from the other left the two a couple of
            // pixels apart, which is the leading the row carries and the background does not
            const height = textBoxHeight > 0 ? Math.min(detail.caretHeight, textBoxHeight) : detail.caretHeight;
            const left = detail.caretX + 'px';
            const top = (detail.textY > 0 ? detail.textY : detail.caretY) + 'px';
            const placed = left + ',' + top + ',' + height;

            caretElement.style.left = left;
            caretElement.style.top = top;
            caretElement.style.height = height + 'px';
            caretElement.classList.remove('arquill-caret-hidden');

            if (placed === placedCaret) {
                return;
            }
            placedCaret = placed;

            // restarting the animation puts the caret back on solid, so it does not vanish while it is moved
            caretElement.style.animation = 'none';
            void caretElement.offsetWidth;
            caretElement.style.animation = '';
        };

        const relayoutCaret = () => {
            placeCaret();

            if (!isHostLaidOut()) {
                return;
            }

            const viewCaret = textView.getCaretOffset();
            const offset = toBaseOffset(viewCaret);
            if (offset < 0) {
                return;
            }

            const detail = Object.assign(caretDetail(offset, viewCaret), { rectOnly: true });
            if (detail.caretHeight <= 0 || caretRectKey(detail) === element.$arquillCaretRect) {
                return;
            }

            fireCaret(detail);
        };

        /*
         * The size of a character cell, which only the browser can measure. The platform maps a position to a point
         * and back again - remembering a column as an x while the caret moves down a short line and onto a long one
         * - and an editor which cannot answer stops the arrow keys dead.
         *
         * A span in the same font rather than orion's own metrics: what it caches is private, and a run of glyphs
         * divided by its length is exact for the monospace face an editor is drawn with.
         */
        let metricsPending = false;

        const measureTextBox = () => {
            try {
                const content = element.querySelector('.textviewContent') || element;
                const style = window.getComputedStyle(content);

                // line-height normal, so the box measured is the one the face is laid out in rather than the one
                // the row was already set to - everything else is derived from this, and deriving it from a guess
                // at the font size is what left the caret, the selection and the glyphs disagreeing
                const ruler = document.createElement('span');
                ruler.style.cssText = 'position:absolute;visibility:hidden;white-space:pre;line-height:normal;';
                ruler.style.font = style.font || (style.fontSize + ' ' + style.fontFamily);
                ruler.textContent = 'MMMMMMMMMM';

                content.appendChild(ruler);
                const rulerBox = ruler.getBoundingClientRect();
                ruler.remove();

                const charWidth = rulerBox.width / 10;
                const height = Math.round(rulerBox.height);
                if (charWidth <= 0 || height <= 0) {
                    metricsPending = true;
                    return 0;
                }

                metricsPending = false;
                textBoxHeight = height;

                // the row is the box of the face plus the leading the scheme asks for, so the glyphs sit in the
                // middle of it the way an inline box always does
                element.style.setProperty('--arquill-editor-line-height',
                    Math.round(textBoxHeight * (lineSpacing > 0 ? lineSpacing : 1)) + 'px');

                return charWidth;
            }
            catch (e) {
                // the platform keeps whatever it had - a wrong cell is better than an editor which cannot move
                return 0;
            }
        };

        const reportMetrics = charWidth => {
            const lineHeight = textView.getLineHeight();
            if (charWidth > 0 && lineHeight > 0) {
                element.dispatchEvent(new CustomEvent('arquill-metrics', {
                    detail: { charWidth: Math.max(1, Math.round(charWidth)), lineHeight: Math.round(lineHeight) }
                }));
            }
        };

        // go to declaration is bound to ctrl/cmd click and to middle click, and the underline follows
        // the pointer while the modifier is held
        const offsetAt = domEvent => {
            try {
                // getOffsetAtLocation wants document coordinates, a raw clientX/clientY is off by the
                // scroll position and by the view padding
                const point = textView.convert({ x: domEvent.clientX, y: domEvent.clientY }, 'page', 'document');

                // getOffsetAtLocation clamps to the closest character, so past the end of a line it
                // still reports the last one - that would light up the whole right margin
                if (!textView.isValidTextPosition(point.x, point.y)) {
                    return -1;
                }

                return toBaseOffset(textView.getOffsetAtLocation(point.x, point.y));
            }
            catch (e) {
                return -1;
            }
        };

        let hoverOffset;

        const fireHover = offset => {
            if (hoverOffset === offset) {
                return;
            }

            hoverOffset = offset;
            // the hand cursor is put back on by the server once it knows the offset resolves, but
            // dropping it has to be immediate - the modifier may already be released
            if (offset < 0) {
                element.classList.remove('arquill-ctrl-hover');
            }
            element.dispatchEvent(new CustomEvent('arquill-ctrl-hover', { detail: { offset: offset } }));
        };

        // the preview of the element under the pointer is asked for with shift held. the server is told
        // where the pointer is only while it is, and once more with -1 when the modifier or the pointer goes
        let shiftHoverOffset = -1;

        // where the pointer was last seen over the text - a key press says nothing about the pointer
        let pointerOffset = -1;

        const fireShiftHover = offset => {
            if (shiftHoverOffset === offset) {
                return;
            }

            shiftHoverOffset = offset;
            element.dispatchEvent(new CustomEvent('arquill-shift-hover', { detail: { offset: offset } }));
        };

        // the daemon messages are html, the native title attribute would print the markup, so the
        // tooltip is a floating element of our own. it lives on the body because the editor host is
        // clipped by orion, a tooltip inside it would be cut off
        const tooltip = document.createElement('div');
        tooltip.className = 'arquill-tooltip';
        tooltip.style.display = 'none';
        document.body.appendChild(tooltip);

        let tooltipTimer = 0;

        const hideTooltip = () => {
            clearTimeout(tooltipTimer);
            tooltip.style.display = 'none';
        };

        const placeTooltip = (html, x, y) => {
            tooltip.innerHTML = html;
            tooltip.style.display = 'block';
            // placed only after it is laid out, its size is unknown while it is hidden
            const box = tooltip.getBoundingClientRect();
            const left = Math.min(x, window.innerWidth - box.width - 4);
            const below = y + 20;
            tooltip.style.left = Math.max(0, left) + 'px';
            tooltip.style.top = (below + box.height > window.innerHeight ? y - box.height - 4 : below) + 'px';
        };

        const showTooltip = (html, x, y) => {
            clearTimeout(tooltipTimer);
            tooltipTimer = setTimeout(() => placeTooltip(html, x, y), 300);
        };

        const tooltipRangeAt = offset => {
            if (offset < 0 || !element.$arquillTooltipRanges) {
                return null;
            }

            // ranges nest - an error inside an annotated declaration - and the innermost one is the
            // message the pointer is actually over
            let found = null;
            for (const range of element.$arquillTooltipRanges) {
                if (offset >= range[0] && offset < range[1]
                    && (found === null || range[1] - range[0] < found[1] - found[0])) {
                    found = range;
                }
            }

            return found;
        };

        const tooltipHtmlCache = new Map();
        let tooltipRequestTimer = 0;
        let hoveredTooltipKey = null;
        let hoveredTooltipX = 0;
        let hoveredTooltipY = 0;

        const requestTooltip = (offset, range, x, y) => {
            const key = range[0] + ':' + range[1];
            hoveredTooltipX = x;
            hoveredTooltipY = y;

            if (hoveredTooltipKey === key) {
                return;
            }

            hoveredTooltipKey = key;
            clearTimeout(tooltipRequestTimer);
            tooltipRequestTimer = setTimeout(() => {
                if (hoveredTooltipKey !== key) {
                    return;
                }

                const html = tooltipHtmlCache.get(key);
                if (html !== undefined) {
                    if (html) {
                        placeTooltip(html, hoveredTooltipX, hoveredTooltipY);
                    }
                    return;
                }

                element.dispatchEvent(new CustomEvent('arquill-tooltip-request', {
                    detail: { offset: offset, start: range[0], end: range[1] }
                }));
            }, 250);
        };

        const forgetHoveredTooltip = () => {
            clearTimeout(tooltipRequestTimer);
            hoveredTooltipKey = null;
        };

        element.addEventListener('mousemove', domEvent => {
            if (frameDrag) {
                return;
            }

            const offset = offsetAt(domEvent);

            const modifier = domEvent.ctrlKey || domEvent.metaKey;

            // the class only says the modifier is down - the stylesheet leaves it to :hover to pick out the run
            // actually aimed at, which the pointer knows better than an offset does
            element.classList.toggle('arquill-inlay-hover', modifier);

            // the awt editor answers a hand cursor over a placeholder, see DesktopEditorImpl#getDefaultCursor
            element.classList.toggle('arquill-fold-hover', !!foldPlaceholderAt(domEvent));

            // a run of a hint the server already said reaches somewhere needs nothing asked about it, unlike an
            // offset in the code which it has to resolve first
            const overInlayAction = modifier && inlayActionAt(domEvent) >= 0;

            fireHover(modifier && !overInlayAction ? offset : -1);

            // shift with a button down is a selection being extended, not a question about what is under the pointer
            pointerOffset = offset;
            fireShiftHover(domEvent.shiftKey && !modifier && domEvent.buttons === 0 ? offset : -1);

            const frameEdge = domEvent.buttons === 0 ? frameEdgeAt(domEvent) : null;
            element.classList.toggle('arquill-frame-resize', !!(frameEdge && frameEdge.frame.resize.enabled));

            const html = (frameEdge && escapeText(frameEdge.frame.resize.tooltip)) || inlayTooltipAt(domEvent);
            const range = html ? null : tooltipRangeAt(offset);
            if (html) {
                forgetHoveredTooltip();
                showTooltip(html, domEvent.clientX, domEvent.clientY);
            }
            else if (range) {
                const key = range[0] + ':' + range[1];
                if (hoveredTooltipKey !== key) {
                    hideTooltip();
                }
                requestTooltip(offset, range, domEvent.clientX, domEvent.clientY);
            }
            else {
                forgetHoveredTooltip();
                hideTooltip();
            }
        });

        element.addEventListener('mouseleave', () => {
            fireHover(-1);
            pointerOffset = -1;
            fireShiftHover(-1);
            forgetHoveredTooltip();
            hideTooltip();
            if (!frameDrag) {
                element.classList.remove('arquill-frame-resize');
            }
        });

        let pointerOverSelection = null;

        const isOverSelection = domEvent => {
            const selection = textView.getSelection();
            if (!selection || selection.start === selection.end) {
                return false;
            }

            try {
                const point = textView.convert({ x: domEvent.clientX, y: domEvent.clientY }, 'page', 'document');
                if (!textView.isValidTextPosition(point.x, point.y)) {
                    return false;
                }

                const offset = textView.getOffsetAtLocation(point.x, point.y);
                return offset >= Math.min(selection.start, selection.end) && offset < Math.max(selection.start, selection.end);
            }
            catch (e) {
                return false;
            }
        };

        const fireSelectionGesture = (clickCount, overSelection) => {
            element.dispatchEvent(new CustomEvent('arquill-selection-gesture', {
                detail: { clickCount: clickCount, overSelection: overSelection }
            }));
        };

        const updatePointerOverSelection = over => {
            if (over !== pointerOverSelection) {
                pointerOverSelection = over;
                fireSelectionGesture(0, over ? 1 : 0);
            }
        };

        element.addEventListener('mousemove', domEvent => {
            if (domEvent.buttons === 0) {
                updatePointerOverSelection(isOverSelection(domEvent));
            }
        });

        element.addEventListener('mouseleave', () => updatePointerOverSelection(false));

        // a press a placeholder or a hint took for itself: its release is no selection gesture of the text
        let pressTaken = false;

        element.addEventListener('mousedown', () => {
            pointerOverSelection = null;
        });

        element.addEventListener('mouseup', domEvent => {
            if (pressTaken) {
                pressTaken = false;
                return;
            }

            if (domEvent.button !== 0) {
                return;
            }

            const clickCount = domEvent.detail;
            setTimeout(() => fireSelectionGesture(clickCount, -1), 0);
        });

        const onKeyUp = domEvent => {
            if (domEvent.key === 'Control' || domEvent.key === 'Meta') {
                // the pointer may not move again, so the link look of the hints has to be dropped from here too
                element.classList.remove('arquill-inlay-hover');

                fireHover(-1);
            }
            else if (domEvent.key === 'Shift') {
                fireShiftHover(-1);
            }
        };

        // shift pressed with the pointer already resting over the text asks the same as a move with it held
        const onKeyDown = domEvent => {
            if (domEvent.key === 'Shift' && !domEvent.repeat && !domEvent.ctrlKey && !domEvent.metaKey && pointerOffset >= 0) {
                fireShiftHover(pointerOffset);
            }
        };

        // the modifier can be released while the focus is elsewhere, so the listeners are global and
        // have to be dropped by hand on detach
        document.addEventListener('keyup', onKeyUp);
        document.addEventListener('keydown', onKeyDown);

        // the run of an inlay a pointer is over, if it is one which reaches an action
        const inlayActionAt = domEvent => {
            const span = domEvent.target instanceof Element
                ? domEvent.target.closest('[data-arquill-inlay-click]')
                : null;

            return span && element.contains(span) ? Number(span.getAttribute('data-arquill-inlay-click')) : -1;
        };

        const inlayPlainActionAt = domEvent => {
            const span = domEvent.target instanceof Element
                ? domEvent.target.closest('[data-arquill-inlay-plain]')
                : null;

            return span && element.contains(span) ? Number(span.getAttribute('data-arquill-inlay-click')) : -1;
        };

        const inlayTooltipAt = domEvent => {
            const span = domEvent.target instanceof Element
                ? domEvent.target.closest('[data-arquill-inlay-tooltip]')
                : null;

            return span && element.contains(span) ? span.getAttribute('data-arquill-inlay-tooltip') : null;
        };

        const fireInlayClick = (id, domEvent) => {
            const root = element.closest('[data-arquill-editor-root]') || element;
            const rootRect = root.getBoundingClientRect();
            element.dispatchEvent(new CustomEvent('arquill-inlay-click', {
                detail: Object.assign(gutterClickDetail(id, domEvent), {
                    x: Math.round(domEvent.clientX - rootRect.left),
                    y: Math.round(domEvent.clientY - rootRect.top),
                    controlDown: domEvent.ctrlKey || domEvent.metaKey
                })
            }));
        };

        // a capture listener: orion places the caret from the inner text divs on the way down, so a click taken
        // here - a placeholder, a hint which answers it - has to be taken before them, or the caret moves as well
        element.addEventListener('mousedown', domEvent => {
            // a plain click on a placeholder opens the region, the way the awt editor does - taken before the
            // caret is placed, since the offsets of a projection all map outside the view
            if (domEvent.button === 0 && !domEvent.ctrlKey && !domEvent.metaKey) {
                const placeholder = foldPlaceholderAt(domEvent);
                if (placeholder) {
                    domEvent.preventDefault();
                    domEvent.stopPropagation();
                    pressTaken = true;

                    element.classList.remove('arquill-fold-hover');
                    placeholder.expand();
                    return;
                }

                const plainInlayClick = inlayPlainActionAt(domEvent);
                if (plainInlayClick >= 0) {
                    domEvent.preventDefault();
                    domEvent.stopPropagation();
                    pressTaken = true;

                    hideTooltip();
                    fireInlayClick(plainInlayClick, domEvent);
                    return;
                }
            }

            const wanted = domEvent.button === 1 || (domEvent.button === 0 && (domEvent.ctrlKey || domEvent.metaKey));
            if (!wanted) {
                return;
            }

            // an inlay stands in no document offset, so it is answered for by what it is rather than by where -
            // and it has to be taken before the offset path below, which would resolve to the code beside it
            const inlayClick = inlayActionAt(domEvent);
            if (inlayClick >= 0) {
                domEvent.preventDefault();
                pressTaken = true;
                fireHover(-1);
                fireInlayClick(inlayClick, domEvent);
                return;
            }

            const offset = offsetAt(domEvent);
            if (offset < 0) {
                return;
            }

            domEvent.preventDefault();
            fireHover(-1);
            element.dispatchEvent(new CustomEvent('arquill-ctrl-click', { detail: { offset: offset } }));
        }, { capture: true });

        // the awt editor moves the caret to the clicked position before showing its menu, and the group
        // is expanded against the caret - without this every item answers for wherever the caret was
        // left. the popup itself is opened by the context menu, which takes the event in the capture
        // phase on this same element, so this listener has to be a capture one too - orion swallows
        // the event on the inner text divs on the way down
        element.addEventListener('contextmenu', domEvent => {
            hideTooltip();

            const offset = offsetAt(domEvent);
            if (offset >= 0 && offset !== element.$arquillCaretOffset) {
                element.$arquillCaretOffset = offset;
                fireCaret(caretDetail(offset, toViewOffset(offset)));
            }
        }, { capture: true });

        // a typed character is handed to the platform instead of going straight into the model. typing in an
        // editor runs the typed action chain - the completion lookup grows its prefix from it, a brace or a quote
        // closes itself, a tag mirrors into the one that closes it - and none of that happens when the editor puts
        // the character in on its own. what comes back is a document change like any other
        //
        // keypress rather than beforeinput: orion drives its own edits off the key events and writes into the model
        // itself, so the browser never raises an input event for a character typed here and there is nothing to
        // cancel. taking the keypress first is what stops orion from inserting
        let composing = false;
        element.addEventListener('compositionstart', () => composing = true);
        element.addEventListener('compositionend', () => composing = false);

        element.addEventListener('keypress', domEvent => {
            // a modifier makes it a shortcut, and the keymap has already had its say by here
            if (composing || domEvent.ctrlKey || domEvent.metaKey || domEvent.altKey) {
                return;
            }

            // one printable character. return, tab and the rest name themselves and are editor actions, not typing
            const typed = domEvent.key;
            if (typeof typed !== 'string' || typed.length !== 1) {
                return;
            }

            domEvent.preventDefault();
            domEvent.stopImmediatePropagation();

            // only the character. the caret is the server's - this one does not move, because the keystroke stops
            // here, and sending it would put every character of a run back at the same place
            element.dispatchEvent(new CustomEvent('arquill-typed', { detail: { text: typed } }));
        }, { capture: true });

        // the server colours the new text a moment later. until then what it sent for the old one stands with the text it was
        // meant for, and the text which came in place of another has no colour - better than the colour of something else
        const shiftStyleRanges = (start, removed, added) => {
            const ranges = element.$arquillStyleRanges;
            if (!ranges || !ranges.length) {
                return;
            }

            const end = start + removed;
            const delta = added - removed;
            const shifted = [];
            for (const range of ranges) {
                if (range.end <= start) {
                    shifted.push(range);
                }
                else if (range.start >= end) {
                    shifted.push({ ...range, start: range.start + delta, end: range.end + delta });
                }
                else if (removed === 0) {
                    shifted.push({ ...range, end: range.end + delta });
                }
                else {
                    if (range.start < start) {
                        shifted.push({ ...range, end: start });
                    }
                    if (range.end > end) {
                        shifted.push({ ...range, start: start + added, end: range.end + delta });
                    }
                }
            }
            element.$arquillStyleRanges = shifted;
            pushStyleRanges();
        };

        baseModel.addEventListener('Changed', event => {
            shiftStyleRanges(event.start, event.removedCharCount, event.addedCharCount);

            // any edit moves the pixels an offset lands on, so the rect the server holds is stale either way -
            // the next caret push has to measure and report again, suppressed edits included
            element.$arquillLastRectOffset = -1;

            // the projection model drops the inlays a replaced range held - the gear after a name whose declaration
            // a refactoring rewrote - while the server, whose inlays did not move, has nothing new to push. they are
            // put back once the model is done with the change
            Promise.resolve().then(() => {
                const projections = viewModel._projections || [];
                for (const held of inlayProjections.values()) {
                    if (!projections.includes(held.projection)) {
                        renderInlays();
                        onProjectionChanged();
                        return;
                    }
                }
            });

            if (element.$arquillSuppressChange) {
                return;
            }

            const added = event.addedCharCount > 0
                ? baseModel.getText(event.start, event.start + event.addedCharCount)
                : '';

            element.dispatchEvent(new CustomEvent('arquill-change', {
                detail: {
                    start: event.start,
                    removedCharCount: event.removedCharCount,
                    text: added
                }
            }));
        });

        textView.addEventListener('Selection', event => {
            // the glyphs under the selection carry its foreground, so what is selected has to be restyled whoever
            // moved it - a selection the platform set is on screen just the same
            pushStyleRanges();

            // orion moves its own caret while the platform's text is written in, and the move it reports is a
            // consequence of that edit rather than the user going anywhere. taking it moved the platform caret to
            // wherever the replaced range left orion - the front of the document after a template was inserted -
            // and the next character typed went in there
            if (element.$arquillSuppressChange) {
                return;
            }

            if (!event.newValue) {
                return;
            }

            // the whole range, not just where it starts. a drag holds its start still and moves only its end, so a
            // report of the start alone said nothing had happened and the platform kept a selection of its own that
            // had never matched what was on screen - which is what delete then cut against
            const viewStart = Math.min(event.newValue.start, event.newValue.end);
            const viewEnd = Math.max(event.newValue.start, event.newValue.end);
            const viewCaret = textView.getCaretOffset();

            // an edge of a range standing in a placeholder is not one mapOffset can answer for - every offset a
            // projection covers maps to nothing, and letting it decide took the region the placeholder stands for
            // in whole, so a drag over one line came back with the entire fold selected. the placeholder is one
            // thing to a selection: an edge inside it is put on the side of the region the range grows towards,
            // and the region is then either wholly in or wholly out
            const toSelectionBaseOffset = (viewOffset, isEnd) => {
                const range = viewStart === viewEnd ? null : foldPlaceholderRangeAt(viewOffset);
                if (!range) {
                    return toBaseOffset(viewOffset);
                }

                return isEnd && viewOffset > range.start
                    ? range.annotation._projection.end
                    : range.annotation._projection.start;
            };

            const start = toSelectionBaseOffset(viewStart, false);
            const end = toSelectionBaseOffset(viewEnd, true);

            // the caret rides one of the two edges - the one which moves as the range grows - so it goes wherever
            // that edge was put rather than being mapped a second time
            const offset = viewCaret === viewEnd && viewStart !== viewEnd
                ? end
                : viewCaret === viewStart && viewStart !== viewEnd ? start : toBaseOffset(viewCaret);
            if (start < 0 || end < 0 || offset < 0) {
                // a caret standing inside projected text answers for no document offset, so it is moved off it
                // and the move that follows is what the server hears about
                if (viewStart === viewEnd) {
                    snapCaretOutOfProjection(viewCaret);
                }
                return;
            }

            // the edge a later snap decides its direction from
            element.$arquillLastViewCaret = viewCaret;

            if (offset === element.$arquillCaretOffset
                && start === element.$arquillSelectionStart
                && end === element.$arquillSelectionEnd) {
                return;
            }

            element.$arquillCaretOffset = offset;
            element.$arquillSelectionStart = start;
            element.$arquillSelectionEnd = end;
            // the event just carried the rect of this offset, so the echo the server answers with has
            // nothing left to report
            element.$arquillLastRectOffset = start === end ? offset : -1;
            fireCaret(Object.assign(caretDetail(offset, viewCaret), { selectionStart: start, selectionEnd: end }));
            placeCaret();
        });

        // the fold placeholders are not in the document, so their ranges are built by the folding code
        // further down rather than pushed by the server
        let foldPlaceholderStyles = null;

        // the placeholder of a collapsed region is clickable, the way the awt editor opens a fold from the text
        // rather than only from the ruler - assigned by the folding code further down
        let foldPlaceholderAt = () => null;

        // where the placeholders stand, by view offset and by document offset - both assigned by the folding
        // code further down. an offset which falls in one of these has no counterpart in the other space, so
        // whatever crosses between them asks here first
        let foldPlaceholderRangeAt = () => null;
        let foldPlaceholderRangeOf = () => null;

        // the inlays are not in the document either, and their ranges are built the same way further down
        let inlayStyles = null;

        // the bundle hands the ranges straight to the LineStyle event, which reports view offsets,
        // so what the server pushed in document offsets has to be mapped first
        // the end of a range is exclusive, so it may sit exactly on the start of a collapsed region -
        // an offset inside a projection maps to nothing, and the tag name of a folded <build...> would
        // lose its colour along with the text the fold hides. the last character it covers still maps
        // taken from the last character the range covers rather than from the end itself. mapping the end lands
        // past everything projected at that offset, so a range ending where an inlay is anchored would reach over
        // the inlay - the highlight of an identifier would colour the hint that follows it, and the two ranges
        // would overlap, which the bundle does not define an answer for
        const toViewRangeEnd = offset => {
            const last = toViewOffset(offset - 1);
            if (last >= 0) {
                return last + 1;
            }

            return toViewOffset(offset);
        };

        const toViewOffsetBefore = offset => {
            if (offset < 0) {
                return -1;
            }

            let delta = 0;
            for (const projection of viewModel.getProjections()) {
                if (projection.start >= offset) {
                    break;
                }

                if (projection.end > offset) {
                    return -1;
                }

                delta += projection._model.getCharCount() - (projection.end - projection.start);
            }

            return offset + delta;
        };

        // where an edge of the platform's selection is drawn. the platform takes a collapsed region in whole -
        // an edge which fell inside one is moved to the edge of the region - and none of the offsets the region
        // covers has a view offset, so the edge is drawn against the placeholder standing for it
        const toSelectionViewOffset = (baseOffset, isEnd) => {
            const view = isEnd ? toViewOffsetBefore(baseOffset) : toViewOffset(baseOffset);
            if (view >= 0) {
                return view;
            }

            const range = foldPlaceholderRangeOf(baseOffset);

            return range ? (isEnd ? range.end : range.start) : -1;
        };

        const pushStyleRanges = () => {
            const mapped = [];

            for (const range of element.$arquillStyleRanges || []) {
                const start = toViewOffset(range.start);
                const end = toViewRangeEnd(range.end);

                // hidden inside a collapsed region, there is nothing left to style
                if (start < 0 || end < 0) {
                    continue;
                }

                mapped.push({ start: start, end: end, style: range.style, sel: range.sel });
            }

            const projected = (foldPlaceholderStyles ? foldPlaceholderStyles() : [])
                .concat(inlayStyles ? inlayStyles() : []);
            if (projected.length) {
                for (const style of projected) {
                    mapped.push(style);
                }

                // the bundle binary searches the array for the first range of a line, which only
                // answers while it is ordered
                mapped.sort((left, right) => left.start - right.start);
            }

            element.$arquillEditor.setStyleRanges(withSelection(mapped));
        };

        // orion draws the selection as plates behind the text and leaves the glyphs the colour the styler gave them,
        // so a dark keyword over a dark selection stays dark. the platform has a selection foreground for exactly
        // this, and the only way to reach a glyph is the range that already colours it - the selection is laid over
        // the ranges as one more of them rather than being drawn
        const withSelection = ranges => {
            const color = element.$arquillSelectionForeground;
            const selection = textView.getSelection();

            const start = selection ? Math.min(selection.start, selection.end) : 0;
            const end = selection ? Math.max(selection.start, selection.end) : 0;

            if (start >= end) {
                return ranges;
            }

            const background = element.$arquillSelectionBackground;
            const plainStyle = color || background
                ? Object.assign({}, color ? { color: color } : {}, background ? { backgroundColor: background } : {})
                : null;

            const underSelection = range => {
                const keep = range.sel || {};
                // the plates sit under the lines, and a line with a background of its own - a diff change - hides
                // them, so the glyphs carry the selection colour too
                const style = Object.assign({}, range.style && range.style.style, {
                    backgroundColor: keep.backgroundColor || background || 'transparent'
                });

                const foreground = keep.color || color;
                if (foreground) {
                    style.color = foreground;
                }

                return { start: range.start, end: range.end, style: Object.assign({}, range.style, { style: style }) };
            };

            const out = [];
            // the ranges the styler gives are not allowed to overlap, so a range crossing an edge of the selection
            // is cut at it rather than covered
            let plain = start;

            for (const range of ranges) {
                if (range.end <= start || range.start >= end) {
                    out.push(range);
                    continue;
                }

                if (range.start > plain && plainStyle) {
                    out.push({ start: plain, end: range.start, style: { style: plainStyle } });
                }

                if (range.inlay) {
                    out.push(range);
                    plain = Math.max(plain, Math.min(range.end, end));
                    continue;
                }

                if (range.start < start) {
                    out.push({ start: range.start, end: start, style: range.style });
                }

                const inner = { start: Math.max(range.start, start), end: Math.min(range.end, end), style: range.style, sel: range.sel };
                out.push(underSelection(inner));

                if (range.end > end) {
                    out.push({ start: end, end: range.end, style: range.style });
                }

                plain = Math.min(range.end, end);
            }

            // what the styler left plain is still selected, and white on white is what it reads as otherwise
            if (plain < end && plainStyle) {
                out.push({ start: plain, end: end, style: { style: plainStyle } });
            }

            out.sort((left, right) => left.start - right.start);

            return out;
        };

        // the gutter icons are drawn as an overlay column tracking the ruler, orion has no api to put
        // an arbitrary image into its annotation ruler
        const gutter = document.createElement('div');
        gutter.className = 'arquill-gutter';
        element.appendChild(gutter);

        // a breakpoint of the new ui stands where the line number is rather than in the marker column, so it needs
        // a column of its own over the line number ruler
        const lineNumberGutter = document.createElement('div');
        lineNumberGutter.className = 'arquill-gutter arquill-gutter-line-numbers';
        element.appendChild(lineNumberGutter);

        const annotations = document.createElement('div');
        annotations.className = 'arquill-gutter arquill-gutter-annotations';
        element.appendChild(annotations);

        // the widest group of markers the column has been sized for, so it is only resized when it has to be -
        // widening it makes orion measure the whole view again
        let markColumnWidth = 0;

        let annotationColumnWidth = 0;

        let annotationTooltipLine = -1;
        let annotationTooltipHtml = null;
        let annotationTooltipPoint = null;

        const gutterClickDetail = (id, domEvent) => {
            const hostRect = element.getBoundingClientRect();

            return {
                id: id,
                x: Math.round(domEvent.clientX - hostRect.left),
                y: Math.round(domEvent.clientY - hostRect.top),
                screenX: Math.round(domEvent.screenX),
                screenY: Math.round(domEvent.screenY),
                button: domEvent.button,
                alt: domEvent.altKey,
                ctrl: domEvent.ctrlKey,
                shift: domEvent.shiftKey,
                meta: domEvent.metaKey
            };
        };

        const markClickDetail = (id, domEvent, icon) => {
            const detail = gutterClickDetail(id, domEvent);
            const hostRect = element.getBoundingClientRect();
            const iconRect = icon.getBoundingClientRect();
            detail.iconX = Math.round(iconRect.left + iconRect.width / 2 - hostRect.left);
            detail.iconY = Math.round(iconRect.top + iconRect.height / 2 - hostRect.top);
            // the scroll the icon was measured at, see caretDetail
            const measuredArea = textView.getClientArea();
            detail.scrollX = Math.round(measuredArea.x);
            detail.scrollY = Math.round(measuredArea.y);
            return detail;
        };

        // the icon takes the whole width of the line number column and is painted on the gutter background, which
        // is how it hides the number underneath - the awt gutter simply leaves that number undrawn
        const renderLineNumberMarks = marks => {
            if (!marks.length) {
                return;
            }

            const linesRuler = element.querySelector('.textviewLeftRuler .ruler.lines');
            if (!linesRuler) {
                return;
            }

            const hostRect = element.getBoundingClientRect();
            const rulerRect = linesRuler.getBoundingClientRect();
            const lineHeight = textView.getLineHeight();

            lineNumberGutter.style.left = (rulerRect.left - hostRect.left) + 'px';
            lineNumberGutter.style.width = rulerRect.width + 'px';

            for (const mark of marks) {
                if (mark.line < 0 || mark.line >= baseModel.getLineCount()) {
                    continue;
                }

                const viewLine = toViewLine(mark.line);
                if (viewLine < 0) {
                    continue;
                }

                const top = pageY(viewLine) - hostRect.top;
                if (top < 0 || top > element.clientHeight) {
                    continue;
                }

                const icon = document.createElement('span');
                icon.className = 'arquill-gutter-mark arquill-gutter-mark-line-number'
                    + (mark.hover ? ' arquill-gutter-mark-hover' : '');
                icon.$arquillMarkId = mark.id;
                icon.$arquillRightClick = mark.rightClick === true;
                icon.innerHTML = mark.iconHtml;
                icon.style.top = top + 'px';
                icon.style.height = lineHeight + 'px';

                if (mark.tooltip) {
                    icon.addEventListener('mousemove', domEvent => {
                        domEvent.stopPropagation();
                        showTooltip(mark.tooltip, domEvent.clientX, domEvent.clientY);
                    });
                    icon.addEventListener('mouseleave', hideTooltip);
                }

                icon.addEventListener('click', domEvent => {
                    // the column sits over the line numbers, whose click puts a breakpoint - the icon is the one
                    // that is already there, and its own action is what a click on it means
                    domEvent.stopPropagation();
                    hideTooltip();
                    element.dispatchEvent(new CustomEvent('arquill-gutter-click', { detail: markClickDetail(mark.id, domEvent, icon) }));
                });

                lineNumberGutter.appendChild(icon);
            }
        };

        // the marks standing in place of a line number: whatever the document carries plus the one the pointer is
        // being offered, which arrives on its own and must not rebuild the rest
        const renderLineNumberColumn = () => {
            const all = element.$arquillGutterMarks ? JSON.parse(element.$arquillGutterMarks) : [];
            const marks = all.filter(mark => mark.onLineNumbers);

            if (element.$arquillGutterHoverMark) {
                marks.push(JSON.parse(element.$arquillGutterHoverMark));
            }

            lineNumberGutter.textContent = '';
            renderLineNumberMarks(marks);
        };

        const renderGutterMarks = () => {
            gutter.textContent = '';

            const allMarks = element.$arquillGutterMarks ? JSON.parse(element.$arquillGutterMarks) : [];
            const marks = allMarks.filter(mark => !mark.onLineNumbers);

            renderLineNumberColumn();

            if (!marks.length) {
                return;
            }

            const marksRuler = element.querySelector('.textviewLeftRuler .ruler.marks');
            if (!marksRuler) {
                return;
            }

            const hostRect = element.getBoundingClientRect();
            const rulerRect = marksRuler.getBoundingClientRect();

            const lineHeight = textView.getLineHeight();

            // the box spans the whole row so it cannot read as sitting between two of them. the icon
            // inside it follows the font rather than the row - the row is twice the font height, and
            // an icon drawn at that size towers over the text it belongs to
            const contentDiv = element.querySelector('.textviewContent');
            const fontHeight = contentDiv ? Math.round(parseFloat(getComputedStyle(contentDiv).fontSize)) : 0;
            const size = fontHeight > 0 ? fontHeight : 12;

            const iconColumnWidth = rulerRect.width;

            gutter.style.left = (rulerRect.left - hostRect.left) + 'px';
            gutter.style.width = iconColumnWidth + 'px';
            gutter.style.setProperty('--arquill-gutter-icon-size', size + 'px');

            // several markers can sit on one line - implemented interfaces and overridden methods both
            // land on a declaration - and they have to stand next to each other, not on top
            const perLine = {};

            // the group of a line is centered in the column as a whole, so its width has to be known
            // before the first of its marks is placed
            const countPerLine = {};

            let widest = 0;
            for (const mark of marks) {
                if (!mark.inlay && mark.line >= 0 && mark.line < baseModel.getLineCount()) {
                    const count = (countPerLine[mark.line] || 0) + 1;
                    countPerLine[mark.line] = count;

                    widest = Math.max(widest, count);
                }
            }

            // the awt gutter grows to hold the widest group of markers - three of them land on a declaration
            // which is both an override and an implementation. orion sizes its left ruler once, off the dom and
            // while the view is created, so the column is widened here and the view is made to measure again -
            // without that the third icon is drawn past the column and the overlay clips it away
            // a marker takes its own width plus the gap on either side, and the column has to hold as many of
            // those slots as the busiest line asks for
            const slot = size + MARK_GAP * 2;

            const wantedColumn = Math.max(MIN_MARK_COLUMN_WIDTH, widest * slot);
            if (markColumnWidth !== wantedColumn) {
                markColumnWidth = wantedColumn;
                element.style.setProperty('--arquill-gutter-marks-width', wantedColumn + 'px');

                // update(true) is the way back into _calculateMetrics, the same one a font change goes through
                textView.update(true);

                // everything below is placed at pixels the view reported, and all of them just moved
                renderGutterMarks();
                return;
            }

            for (const mark of marks) {
                if (mark.line < 0 || mark.line >= baseModel.getLineCount()) {
                    continue;
                }

                // the mark carries a document line, the view is laid out over the projected model
                const viewLine = mark.inlay ? componentInlayViewLine(mark.inlay) : toViewLine(mark.line);
                if (viewLine < 0) {
                    continue;
                }

                const groupKey = mark.inlay ? mark.inlay : mark.line;
                const groupSize = mark.inlay ? 1 : countPerLine[mark.line];
                const column = perLine[groupKey] || 0;
                perLine[groupKey] = column + 1;

                // asking orion where the line actually is beats computing line * lineHeight - it stays
                // correct while scrolling and while the view padding changes
                const top = pageY(viewLine) - hostRect.top;

                // a mark outside the visible area would otherwise pile up at the clipping edge
                if (top < 0 || top > element.clientHeight) {
                    continue;
                }

                // layering, resizing and colorizing are composed before the image reaches here, so a marker is
                // a single url however many images the platform built it from
                const icon = document.createElement('span');
                icon.className = 'arquill-gutter-mark';
                icon.$arquillMarkId = mark.id;
                icon.$arquillRightClick = mark.rightClick === true;

                if (mark.iconHtml) {
                    icon.innerHTML = mark.iconHtml;
                }

                if (mark.tooltip) {
                    // the host listener would hide the tooltip again on the way up, the pointer is not
                    // over any text range while it is over the icon
                    icon.addEventListener('mousemove', domEvent => {
                        domEvent.stopPropagation();
                        showTooltip(mark.tooltip, domEvent.clientX, domEvent.clientY);
                    });
                    icon.addEventListener('mouseleave', hideTooltip);
                }
                icon.style.width = size + 'px';
                icon.style.height = lineHeight + 'px';
                icon.style.top = top + 'px';
                // a group wider than the column keeps to the left edge, half of it would be clipped away. the
                // gap is inside the slot, so the icon sits at its centre rather than against its neighbour
                const slotIndex = element.$arquillMirrored ? groupSize - 1 - column : column;
                icon.style.left = Math.max(
                    MARK_GAP,
                    (iconColumnWidth - groupSize * slot) / 2 + slotIndex * slot + MARK_GAP
                ) + 'px';
                icon.addEventListener('click', domEvent => {
                    hideTooltip();
                    element.dispatchEvent(new CustomEvent('arquill-gutter-click', { detail: markClickDetail(mark.id, domEvent, icon) }));
                });
                gutter.appendChild(icon);
            }
        };

        const annotationMetrics = document.createElement('canvas').getContext('2d');

        const annotationFont = () => {
            const content = element.querySelector('.textviewContent');
            const style = content ? getComputedStyle(content) : null;

            return style ? { size: style.fontSize, family: style.fontFamily } : { size: '12px', family: 'monospace' };
        };

        const measureAnnotations = payload => {
            const font = annotationFont();
            const widths = new Array(payload.columns).fill(0);

            for (const cells of payload.lines) {
                if (!cells) {
                    continue;
                }

                for (let column = 0; column < cells.length; column++) {
                    const cell = cells[column];
                    if (!cell || !cell.t) {
                        continue;
                    }

                    annotationMetrics.font = (cell.b ? 'bold ' : '') + font.size + ' ' + font.family;
                    widths[column] = Math.max(widths[column], annotationMetrics.measureText(cell.t).width);
                }
            }

            return widths.map(width => width > 0 ? Math.ceil(width) + ANNOTATION_GAP : 0);
        };

        const setAnnotationColumnWidth = width => {
            if (annotationColumnWidth === width) {
                return false;
            }

            annotationColumnWidth = width;
            element.style.setProperty('--arquill-gutter-annotations-width', width + 'px');
            textView.update(true);

            return true;
        };

        // orion caches the ruler width while it measures the view, so a column that changed size has to send it
        // back through _calculateMetrics. that must not happen from a scroll or a fold callback - orion is in the
        // middle of its own projection there - so the width is settled here, when the payload arrives, and the
        // render below only places cells at the width already in force
        const applyAnnotationWidth = () => {
            const payload = element.$arquillTextAnnotations;

            if (!payload || !payload.columns) {
                if (setAnnotationColumnWidth(0)) {
                    renderGutterMarks();
                }
                return;
            }

            payload.widths = measureAnnotations(payload);

            if (setAnnotationColumnWidth(payload.widths.reduce((sum, width) => sum + width, 0))) {
                renderGutterMarks();
            }
        };

        const renderTextAnnotations = () => {
            annotations.textContent = '';

            const payload = element.$arquillTextAnnotations;
            if (!payload || !payload.columns || !payload.widths) {
                return;
            }

            const ruler = element.querySelector('.textviewLeftRuler .ruler.annotations');
            if (!ruler) {
                return;
            }

            const hostRect = element.getBoundingClientRect();
            const rulerRect = ruler.getBoundingClientRect();
            const lineHeight = textView.getLineHeight();
            const font = annotationFont();

            annotations.style.left = (rulerRect.left - hostRect.left) + 'px';
            annotations.style.width = annotationColumnWidth + 'px';

            for (let line = 0; line < payload.lines.length; line++) {
                const cells = payload.lines[line];
                if (!cells) {
                    continue;
                }

                const viewLine = toViewLine(line);
                if (viewLine < 0) {
                    continue;
                }

                const top = pageY(viewLine) - hostRect.top;
                if (top < -lineHeight || top > element.clientHeight) {
                    continue;
                }

                let left = 0;
                for (let column = 0; column < payload.widths.length; column++) {
                    const width = payload.widths[column];
                    const cell = cells[column];

                    if (width > 0 && cell) {
                        const box = document.createElement('div');
                        box.className = 'arquill-gutter-annotation';
                        box.textContent = cell.t || '';
                        box.style.left = left + 'px';
                        box.style.width = width + 'px';
                        box.style.top = top + 'px';
                        box.style.height = lineHeight + 'px';
                        box.style.fontSize = font.size;
                        box.style.fontFamily = font.family;

                        if (cell.b) {
                            box.style.fontWeight = 'bold';
                        }
                        if (cell.c) {
                            box.style.color = cell.c;
                        }
                        if (cell.g) {
                            box.style.backgroundColor = cell.g;
                        }

                        box.$arquillAnnotationLine = line;
                        box.$arquillAnnotationColumn = column;

                        if (cell.a) {
                            box.style.cursor = 'pointer';
                            box.addEventListener('click', () => {
                                hideTooltip();
                                element.dispatchEvent(new CustomEvent('arquill-annotation-click', {
                                    detail: { line: line, column: column }
                                }));
                            });
                        }

                        box.addEventListener('mousemove', domEvent => {
                            domEvent.stopPropagation();
                            annotationTooltipPoint = { x: domEvent.clientX, y: domEvent.clientY };

                            if (annotationTooltipLine === line) {
                                if (annotationTooltipHtml) {
                                    showTooltip(annotationTooltipHtml, domEvent.clientX, domEvent.clientY);
                                }
                                return;
                            }

                            annotationTooltipLine = -1;
                            annotationTooltipHtml = null;
                            hideTooltip();

                            element.dispatchEvent(new CustomEvent('arquill-annotation-hover', {
                                detail: { line: line }
                            }));
                        });

                        box.addEventListener('mouseleave', () => {
                            annotationTooltipPoint = null;
                            hideTooltip();
                        });

                        annotations.appendChild(box);
                    }

                    left += width;
                }
            }
        };

        // which line of the document a point of the page is beside, for the columns of the gutter - they are
        // outside the text, so the offset the pointer is over cannot be asked for directly
        const lineAtPageY = pageY => {
            const point = textView.convert({ x: 0, y: pageY }, 'page', 'document');
            // the view answers for lines of different heights - a component inlay makes the line it reserves taller
            const viewLine = point.y < 0 ? -1 : textView.getLineIndex(point.y);

            if (viewLine < 0 || viewLine >= viewModel.getLineCount()) {
                return -1;
            }

            const owner = componentInlayOwnerLine(viewLine);
            if (owner >= 0) {
                return owner;
            }

            const baseOffset = viewLineBaseOffset(viewLine);

            return baseOffset < 0 ? -1 : baseModel.getLineAtOffset(baseOffset);
        };

        // the line numbers are where a breakpoint is put, the same column the awt gutter takes the click in.
        // delegated from the host: orion builds its rulers after this runs and rebuilds them as the view changes
        element.addEventListener('click', domEvent => {
            if (!domEvent.target.closest || !domEvent.target.closest('.textviewLeftRuler .ruler.lines')) {
                return;
            }

            const line = lineAtPageY(domEvent.clientY);
            if (line < 0) {
                return;
            }

            // orion selects the whole line from its own ruler handler, which is not what the click was for
            domEvent.stopPropagation();
            domEvent.preventDefault();

            element.dispatchEvent(new CustomEvent('arquill-gutter-line-click', {
                detail: {
                    line: line,
                    altKey: domEvent.altKey,
                    shiftKey: domEvent.shiftKey,
                    ctrlKey: domEvent.ctrlKey,
                    metaKey: domEvent.metaKey
                }
            }));
        }, true);

        // the pointer over the line numbers is what offers a breakpoint on the line under it, so the platform is
        // told which line that is - only when it changes, the pointer crosses a row many times on its way down
        let hoveredGutterLine = -1;
        let hoveredGutterNumbers = false;

        // the whole gutter reports the line under the pointer, as the desktop gutters do - the line numbers for the
        // breakpoint promoter, the rest of the columns for controls offered on the hovered line
        const setHoveredGutterLine = (line, numbers) => {
            if (hoveredGutterLine === line && hoveredGutterNumbers === numbers) {
                return;
            }

            hoveredGutterLine = line;
            hoveredGutterNumbers = numbers;

            element.dispatchEvent(new CustomEvent('arquill-gutter-hover', { detail: { line: line, numbers: numbers } }));
        };

        element.addEventListener('mousemove', domEvent => {
            const target = domEvent.target;
            const overLineNumbers = target.closest
                && target.closest('.textviewLeftRuler .ruler.lines, .arquill-gutter-line-numbers');
            const overGutter = overLineNumbers || (target.closest && target.closest('.textviewLeftRuler, .arquill-gutter'));

            setHoveredGutterLine(overGutter ? lineAtPageY(domEvent.clientY) : -1, !!overLineNumbers);
        }, true);

        element.addEventListener('mouseleave', () => setHoveredGutterLine(-1, false));

        // the gutter has a menu of its own, and the whole editor is one component to the browser - so which of the
        // two the right click asked for is decided here and the server is told before it expands the group.
        // the event is left alone: the menu is opened by the replay the context menu installs on this element
        element.addEventListener('contextmenu', domEvent => {
            const target = domEvent.target;
            const overGutter = target.closest && target.closest('.textviewLeftRuler, .arquill-gutter');

            const mark = target.closest && target.closest('.arquill-gutter-mark');

            // a mark with a right click action of its own takes the click instead of the menu, as the awt gutter does
            if (mark && mark.$arquillRightClick) {
                domEvent.preventDefault();
                domEvent.stopImmediatePropagation();
                hideTooltip();

                element.dispatchEvent(new CustomEvent('arquill-gutter-right-click', {
                    detail: markClickDetail(mark.$arquillMarkId, domEvent, mark)
                }));
                return;
            }

            const annotation = target.closest && target.closest('.arquill-gutter-annotation');

            element.dispatchEvent(new CustomEvent('arquill-gutter-context-menu', {
                detail: {
                    line: overGutter ? lineAtPageY(domEvent.clientY) : -1,
                    markId: mark && mark.$arquillMarkId !== undefined ? mark.$arquillMarkId : -1,
                    annotationColumn: annotation && annotation.$arquillAnnotationColumn !== undefined
                        ? annotation.$arquillAnnotationColumn
                        : -1
                }
            }));
        }, true);

        // the vcs change bars, a strip of its own - the awt gutter paints them in the free painters
        // area right of the icons, so they must not land in the marker column
        // the line marker presentations, one absolutely positioned layer per gutter area. the areas the
        // browser gutter can tell apart are the band before the line numbers, the icons column and the
        // strip right of the folding ruler - the wider awt bands all resolve onto the whole gutter
        const gutterBands = document.createElement('div');
        gutterBands.className = 'arquill-gutter-bands';
        // the geometry of a band is computed here anyway, so the structural part of it is set here too - the
        // theme stylesheet only carries what is a matter of looks
        gutterBands.style.cssText = 'position:absolute;inset:0;overflow:hidden;pointer-events:none;z-index:1';
        element.appendChild(gutterBands);

        // the band before the line numbers takes room only while something is drawn in it, as in the awt gutter
        let leftBandWidth = 0;

        const reserveLeftBand = bands => {
            const width = bands.some(band => band.area === 'LEFT_FREE_PAINTERS') ? LEFT_BAND_WIDTH : 0;
            if (width === leftBandWidth) {
                return;
            }

            leftBandWidth = width;
            element.style.setProperty('--arquill-gutter-left-band-width', width + 'px');
            // orion keeps the width of the rulers it measured before
            textView.update(true);
            scheduleOverlayRender();
        };

        const bandBounds = (area, hostRect) => {
            const linesRuler = element.querySelector('.textviewLeftRuler .ruler.lines');
            const annotationRuler = element.querySelector('.textviewLeftRuler .ruler.annotations');
            const marksRuler = element.querySelector('.textviewLeftRuler .ruler.marks');
            const foldingRuler = element.querySelector('.textviewLeftRuler .ruler.folding');
            if (!linesRuler || !annotationRuler || !marksRuler || !foldingRuler) {
                return null;
            }

            const lines = linesRuler.getBoundingClientRect();
            const left = annotationRuler.getBoundingClientRect();
            const marks = marksRuler.getBoundingClientRect();
            const right = foldingRuler.getBoundingClientRect();

            if (element.$arquillMirrored) {
                switch (area) {
                    case 'LEFT_FREE_PAINTERS':
                        return { left: lines.right - hostRect.left, width: leftBandWidth };
                    case 'RIGHT_FREE_PAINTERS':
                        return { left: right.left - hostRect.left + 1, width: BAND_WIDTH };
                    case 'ICONS':
                        return { left: marks.left - hostRect.left, width: marks.width };
                    default:
                        return { left: right.left - hostRect.left, width: left.right - right.left };
                }
            }

            switch (area) {
                case 'LEFT_FREE_PAINTERS':
                    return { left: lines.left - hostRect.left - leftBandWidth, width: leftBandWidth };
                case 'RIGHT_FREE_PAINTERS':
                    return { left: right.right - hostRect.left - BAND_WIDTH - 1, width: BAND_WIDTH };
                case 'ICONS':
                    return { left: marks.left - hostRect.left, width: marks.width };
                default:
                    return { left: left.left - hostRect.left, width: right.right - left.left };
            }
        };

        const bandHitArea = (band, boundary) => {
            const hit = document.createElement('div');
            hit.className = 'arquill-gutter-band-hit';
            hit.style.position = 'absolute';
            hit.style.left = -BAND_HIT_EXTRA + 'px';
            hit.style.right = '0';
            hit.style.pointerEvents = 'auto';
            hit.style.cursor = 'pointer';

            if (boundary) {
                hit.style.top = DELETION_HEIGHT / 2 + 'px';
                hit.style.height = textView.getLineHeight() + 'px';
            }
            else {
                hit.style.top = '0';
                hit.style.bottom = '0';
            }

            hit.addEventListener('click', domEvent => {
                domEvent.stopPropagation();
                domEvent.preventDefault();

                element.dispatchEvent(new CustomEvent('arquill-gutter-band-click', {
                    detail: gutterClickDetail(band.clickId, domEvent)
                }));
            });

            return hit;
        };

        const colorContext = document.createElement('canvas').getContext('2d');

        const parseColor = color => {
            colorContext.fillStyle = '#000';
            colorContext.fillStyle = color;
            const value = colorContext.fillStyle;
            if (value.startsWith('#')) {
                return [parseInt(value.slice(1, 3), 16), parseInt(value.slice(3, 5), 16), parseInt(value.slice(5, 7), 16), 255];
            }
            const channels = value.slice(value.indexOf('(') + 1, value.indexOf(')')).split(',').map(part => parseFloat(part));
            return [channels[0], channels[1], channels[2], channels.length > 3 ? Math.round(channels[3] * 255) : 255];
        };

        const mixColor = (first, second, balance) => {
            const ratio = Math.min(1, Math.max(0, balance));
            const mixed = first.map((channel, index) => Math.trunc((1 - ratio) * channel + second[index] * ratio + 0.5));
            return 'rgba(' + mixed[0] + ',' + mixed[1] + ',' + mixed[2] + ',' + (mixed[3] / 255) + ')';
        };

        const drawWave = (parent, left, width, lineTop, lineHeight, originX, background, topBorder, bottomBorder) => {
            const step = Math.max(Math.trunc(lineHeight / 3), 1);
            const height = Math.max(Math.trunc(lineHeight / 2), 1);
            if (width <= 0) {
                return;
            }

            const count = Math.trunc(width / step) + 3;
            const shift = Math.trunc((left - originX) / step);
            const baseY = Math.trunc((lineHeight - height - step) / 2);

            const points = [];
            for (let index = 0; index < count; index++) {
                const absIndex = index + shift;
                const x = absIndex * step + originX - left;
                const y = absIndex === 0 ? Math.trunc(step / 2) + baseY : absIndex % 2 === 0 ? baseY : step + baseY;
                points.push([x, y]);
            }

            const backgroundRgba = parseColor(background);
            const topRgba = topBorder ? parseColor(topBorder) : null;
            const bottomRgba = bottomBorder ? parseColor(bottomBorder) : null;

            const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
            svg.setAttribute('class', 'arquill-wave');
            svg.style.position = 'absolute';
            svg.style.left = Math.round(left) + 'px';
            svg.style.top = Math.round(lineTop) + 'px';
            svg.style.width = Math.max(0, Math.round(width)) + 'px';
            svg.style.height = lineHeight + 'px';
            svg.style.overflow = 'hidden';
            svg.style.pointerEvents = 'none';

            for (let row = 0; row < height; row++) {
                let color = null;
                if (topRgba) {
                    const ratio = row / Math.max(Math.trunc(lineHeight / 4), 1);
                    if (ratio <= 1) {
                        color = mixColor(topRgba, backgroundRgba, ratio);
                    }
                }
                if (!color && bottomRgba) {
                    const ratio = (height - row - 1) / Math.max(Math.trunc(lineHeight / 12), 1);
                    if (ratio <= 1) {
                        color = mixColor(bottomRgba, backgroundRgba, ratio);
                    }
                }
                if (!color) {
                    color = background;
                }

                const polyline = document.createElementNS('http://www.w3.org/2000/svg', 'polyline');
                polyline.setAttribute('points', points.map(point => (point[0] + 0.5) + ',' + (point[1] + row + 0.5)).join(' '));
                polyline.setAttribute('fill', 'none');
                polyline.setAttribute('stroke', color);
                polyline.setAttribute('stroke-width', '1');
                polyline.setAttribute('shape-rendering', 'crispEdges');
                svg.appendChild(polyline);
            }

            parent.appendChild(svg);
        };

        const gutterLeft = hostRect => {
            const ruler = element.querySelector('.textviewLeftRuler');
            return ruler ? ruler.getBoundingClientRect().left - hostRect.left : 0;
        };

        const boundaryRule = (left, width, y, color, doubleLine, dotted) => {
            const rule = document.createElement('div');
            rule.style.position = 'absolute';
            rule.style.boxSizing = 'border-box';
            rule.style.left = Math.round(left) + 'px';
            rule.style.width = Math.max(0, Math.round(width)) + 'px';
            rule.style.pointerEvents = 'none';
            if (dotted) {
                const rows = doubleLine ? 3 : 2;
                rule.style.top = (y - 1) + 'px';
                rule.style.height = rows + 'px';
                rule.style.backgroundImage = 'linear-gradient(to right, ' + color + ' 2px, transparent 2px)';
                rule.style.backgroundSize = '4px ' + rows + 'px';
            }
            else {
                rule.style.top = y + 'px';
                rule.style.height = (doubleLine ? 2 : 1) + 'px';
                rule.style.backgroundColor = color;
            }
            return rule;
        };

        const renderGutterBands = () => {
            gutterBands.textContent = '';

            const bands = element.$arquillGutterBands || [];
            if (!bands.length) {
                return;
            }

            const hostRect = element.getBoundingClientRect();

            for (const band of bands) {
                const bounds = bandBounds(band.area, hostRect);
                if (!bounds) {
                    continue;
                }

                // a marker whose range is empty sits on the boundary between the two surviving lines,
                // which is how a deletion is expressed - there are no lines left for it to cover
                const boundary = band.startLine === band.endLine;

                const startLine = toViewLine(band.startLine);
                if (startLine < 0) {
                    continue;
                }

                const top = pageY(startLine) - hostRect.top;

                if (band.style === 'LINE') {
                    if (top >= -2 && top <= element.clientHeight + 2) {
                        gutterBands.appendChild(boundaryRule(bounds.left, bounds.width, Math.round(top) - 1, band.borderColor, band.doubleLine, band.dotted));
                    }
                    continue;
                }

                if (band.style === 'WAVE') {
                    const lineHeight = textView.getLineHeight();
                    if (top + lineHeight >= 0 && top <= element.clientHeight) {
                        drawWave(gutterBands, bounds.left, bounds.width, Math.round(top), lineHeight, gutterLeft(hostRect),
                            band.color, band.borderColor, band.bottomBorderColor);
                    }
                    continue;
                }

                // a strip measured by the server against the top of its line - the band of a block inlay, which no
                // line range covers
                if (band.style === 'PIXELS') {
                    const stripTop = top + band.pixelOffset;
                    if (band.pixelHeight > 0 && stripTop + band.pixelHeight >= 0 && stripTop <= element.clientHeight) {
                        const strip = document.createElement('div');
                        strip.className = 'arquill-gutter-band';
                        strip.style.position = 'absolute';
                        strip.style.boxSizing = 'border-box';
                        strip.style.setProperty('--arquill-band-left', bounds.left + 'px');
                        strip.style.setProperty('--arquill-band-width', bounds.width + 'px');
                        strip.style.top = stripTop + 'px';
                        strip.style.height = band.pixelHeight + 'px';
                        strip.style.backgroundColor = band.color;
                        gutterBands.appendChild(strip);
                    }
                    continue;
                }

                if (band.style === 'CHUNK' && boundary) {
                    if (top >= -2 && top <= element.clientHeight + 2 && band.borderColor) {
                        gutterBands.appendChild(boundaryRule(bounds.left, bounds.width, Math.round(top) - 1, band.borderColor, true, band.dotted));
                    }
                    continue;
                }

                let height;
                if (boundary) {
                    height = DELETION_HEIGHT;
                }
                else {
                    const endLine = toViewLine(band.endLine);
                    // the whole range collapsed into a single fold, nothing of it is on screen
                    if (endLine < 0) {
                        continue;
                    }
                    height = pageY(endLine) - hostRect.top - top;
                }

                if (height <= 0 || top + height < 0 || top > element.clientHeight) {
                    continue;
                }

                const bar = document.createElement('div');
                bar.className = band.area === 'LEFT_FREE_PAINTERS'
                    ? 'arquill-gutter-band arquill-gutter-band-left'
                    : 'arquill-gutter-band';
                bar.style.position = 'absolute';
                bar.style.boxSizing = 'border-box';
                bar.style.setProperty('--arquill-band-left', bounds.left + 'px');
                bar.style.setProperty('--arquill-band-width', bounds.width + 'px');
                bar.style.top = (boundary ? top - DELETION_HEIGHT / 2 : top) + 'px';
                bar.style.height = height + 'px';

                if (band.color) {
                    bar.style.backgroundColor = band.color;
                }
                if (band.borderColor) {
                    const border = '1px ' + (band.dotted ? 'dotted ' : 'solid ') + band.borderColor;
                    if (band.style === 'CHUNK') {
                        bar.style.top = (top - 1) + 'px';
                        bar.style.borderTop = border;
                        bar.style.borderBottom = border;
                    }
                    else {
                        bar.style.border = border;
                    }
                }

                if (band.clickId >= 0) {
                    bar.classList.add('arquill-gutter-band-clickable');
                    bar.appendChild(bandHitArea(band, boundary));
                }

                gutterBands.appendChild(bar);
            }
        };

        // folding is driven through orion's own machinery: a FoldingAnnotation over the base model is
        // what the folding ruler draws and toggles, and a hand rolled annotation would have to
        // reimplement both. only its projection is taken over - orion hides whole lines and
        // substitutes nothing, its projection starting at the line after the region, while the
        // platform replaces the region itself with the placeholder of the fold
        const annotationModel = element.$arquillEditor.getAnnotationModel();
        const foldAnnotations = new Map();

        // a region shown by a component reserves its line with a single character, which takes the height of the component
        const placeholderOf = region => {
            if (region && region.component) {
                return '\u00a0';
            }
            return region && region.placeholder ? region.placeholder : '';
        };

        const collapseToPlaceholder = function (checkOverlapping) {
            if (!this._collapse()) {
                return;
            }

            // projections may not overlap, so a region nested in the one being collapsed has to give
            // its own up - orion marks it and puts it back once the outer one is expanded again
            if (checkOverlapping) {
                // orion opens whatever was folded inside the region being collapsed and marks it to be folded
                // again afterwards - its own projections balancing, not a fold the user asked for. the model
                // reports those as ordinary changes, so the report is held off for the length of the pass
                const suppressed = element.$arquillSuppressFold;
                element.$arquillSuppressFold = true;
                try {
                    this._forEachOverlaping(function (other) {
                        if (!other.expanded) {
                            other._expandImpl(false);
                            other._recollapse = true;
                        }
                    });
                }
                finally {
                    element.$arquillSuppressFold = suppressed;
                }
            }

            this._projection = {
                annotation: this,
                start: this.start,
                end: this.end,
                text: placeholderOf(this.$arquillFold)
            };

            this._projectionModel.addProjection(this._projection);
        };

        // the placeholder stands where the region was, so the first line of a collapsed region is inside
        // its own projection, and every offset of a projection maps to nothing. the folding ruler then
        // finds no view line to draw the marker on and no annotation under a click - stock orion never
        // meets this because its own projection starts at the line after the region, leaving that first
        // line visible. both answers are taken from the row the placeholder ended up on
        const placeholderLine = annotation => {
            const projection = annotation._projection;
            if (annotation.expanded || !projection) {
                return -1;
            }

            const end = toViewOffset(projection.end);

            return end < 0 ? -1 : viewModel.getLineAtOffset(end - projection.text.length);
        };

        // the row the head of a region stands on - the row it begins on while it is open, the row its
        // placeholder ended up on once it is folded
        const anchorLine = annotation => {
            if (!annotation.expanded) {
                return placeholderLine(annotation);
            }

            const start = toViewOffset(annotation.start);

            return start < 0 ? -1 : viewModel.getLineAtOffset(start);
        };

        // the row the foot of an open region stands on - the row its last character ended up on. the awt gutter
        // draws an open region as a bracket reaching from its first line to its last, and this is the lower end
        // of it; a folded region is a single row and has none, and neither has one held on one row
        const anchorBottomLine = annotation => {
            if (!annotation.expanded) {
                return -1;
            }

            const last = toViewOffset(Math.max(annotation.start, annotation.end - 1));
            if (last < 0) {
                return -1;
            }

            const line = viewModel.getLineAtOffset(last);

            return line === anchorLine(annotation) ? -1 : line;
        };

        const insideCollapsedRegion = annotation => {
            for (const other of foldAnnotations.values()) {
                if (other !== annotation
                    && !other.expanded
                    && other.start <= annotation.start
                    && other.end >= annotation.end) {
                    return true;
                }
            }

            return false;
        };

        const foldingRuler = element.$arquillEditor.getFoldingRuler();
        if (foldingRuler) {
            const rulerAnnotations = foldingRuler.getAnnotations.bind(foldingRuler);

            // the ruler does not put the annotation on the row - Ruler._mergeAnnotation builds a plain
            // {html, style} out of it - so an annotation can only be kept off the ruler here. returning
            // nothing leaves the row empty, which is what getAnnotations checks before it stores one
            const mergeAnnotation = foldingRuler._mergeAnnotation.bind(foldingRuler);

            foldingRuler._mergeAnnotation = (result, annotation, index, count) => {
                const region = annotation && annotation.$arquillFold;
                if (region) {
                    // folded without a marker - shouldNeverExpand, or a region inside a single line
                    if (region.anchor === false) {
                        return undefined;
                    }

                    // a collapsed region is drawn on the row its placeholder ended up on, added below -
                    // leaving this one as well would put two anchors on screen for the one region
                    if (!annotation.expanded) {
                        return undefined;
                    }
                }

                return mergeAnnotation(result, annotation, index, count);
            };

            // a region the platform folds without marking - one which can never be opened, or one which stays
            // inside a single line - is projected like any other but carries no anchor, the way the awt ruler
            // leaves it unmarked
            const isAnchored = annotation => {
                const region = annotation && annotation.$arquillFold;
                return !region || region.anchor !== false;
            };

            foldingRuler.getAnnotations = (startLine, endLine) => {
                const result = rulerAnnotations(startLine, endLine);


                for (const annotation of foldAnnotations.values()) {
                    if (!isAnchored(annotation)) {
                        continue;
                    }

                    const line = placeholderLine(annotation);
                    if (line >= startLine && line < endLine) {
                        result[line] = annotation;
                    }
                }

                // the bundle holds one annotation per region and puts it on the row the region begins on, so the
                // foot of the bracket is a row nothing answers for. the ruler reads the markup and the style off
                // whatever object it is handed, so the foot is the annotation with its markup replaced - a click
                // on the row then still finds the region behind it
                for (const annotation of foldAnnotations.values()) {
                    if (!isAnchored(annotation)) {
                        continue;
                    }

                    const line = anchorBottomLine(annotation);
                    if (line < startLine || line >= endLine) {
                        continue;
                    }

                    // the cell holds one marker, and a row where a region begins keeps the head of it - that is
                    // the anchor worth clicking, the way the awt gutter draws the innermost one over the rest
                    if (result[line] && result[line].html) {
                        continue;
                    }

                    const foot = Object.create(annotation);
                    foot.html = annotation._expandedBottomHTML;
                    result[line] = foot;
                }

                return result;
            };

            const rulerClick = foldingRuler.onClick.bind(foldingRuler);

            foldingRuler.onClick = (lineIndex, domEvent) => {
                for (const annotation of foldAnnotations.values()) {
                    if (placeholderLine(annotation) === lineIndex) {
                        annotation.expand();
                        return;
                    }
                }

                // the bundle looks for a region beginning on the row it was clicked on, and the foot of a bracket
                // stands on the row its region ends on - it would find nothing there and the click would be lost.
                // both ends are one anchor, so the foot closes what the head opened
                let head = null;
                let foot = null;
                for (const annotation of foldAnnotations.values()) {
                    if (!isAnchored(annotation)) {
                        continue;
                    }

                    // the innermost of the regions anchored there, as the awt gutter answers a click with the
                    // nearest anchor rather than the widest one
                    if (anchorLine(annotation) === lineIndex && (!head || annotation.start > head.start)) {
                        head = annotation;
                    }

                    if (anchorBottomLine(annotation) === lineIndex && (!foot || annotation.start > foot.start)) {
                        foot = annotation;
                    }
                }

                // the head is answered here rather than by the bundle: its own click maps the row through the
                // view, and the projection of a collapsed region starts at the region rather than after it the
                // way orion builds one, so every row below a folded region resolves to the wrong offset there
                const anchor = head || foot;
                if (anchor) {
                    anchor.collapse();
                    return;
                }

                rulerClick(lineIndex, domEvent);
            };
        }

        // the placeholder stands where the region was, so its view range is what lies right before the
        // end of the projection - the document offsets it covers all map outside the view. every answer
        // about a placeholder is taken from here, so there is one derivation of the range and not four
        const foldPlaceholderRanges = () => {
            const ranges = [];

            for (const annotation of foldAnnotations.values()) {
                if (annotation.expanded || !annotation._projection) {
                    continue;
                }

                const end = toViewOffset(annotation._projection.end);
                if (end < 0) {
                    continue;
                }

                ranges.push({
                    annotation: annotation,
                    start: end - annotation._projection.text.length,
                    end: end
                });
            }

            return ranges;
        };

        foldPlaceholderStyles = () => {
            const styles = [];

            for (const range of foldPlaceholderRanges()) {
                const region = range.annotation.$arquillFold;
                if (region && region.component) {
                    styles.push({
                        start: range.start,
                        end: range.end,
                        style: { style: {}, attributes: { 'data-arquill-inlay-component': region.component } }
                    });
                    continue;
                }
                if (!region || !region.style || !placeholderOf(region)) {
                    continue;
                }

                styles.push({ start: range.start, end: range.end, style: region.style });
            }

            return styles;
        };

        // which placeholder, if any, a view offset stands in
        foldPlaceholderRangeAt = viewOffset => {
            for (const range of foldPlaceholderRanges()) {
                if (viewOffset >= range.start && viewOffset < range.end) {
                    return range;
                }
            }

            return null;
        };

        // the same question asked from the document side - the placeholder standing for the region an offset
        // is hidden in. what the server holds in document offsets is placed through this, since every offset
        // the region covers maps to nothing in the view
        foldPlaceholderRangeOf = baseOffset => {
            for (const range of foldPlaceholderRanges()) {
                const projection = range.annotation._projection;
                if (baseOffset >= projection.start && baseOffset < projection.end) {
                    return range;
                }
            }

            return null;
        };

        // the same range the styles are built from, asked the other way round - which collapsed region, if any,
        // the pointer is over
        foldPlaceholderAt = domEvent => {
            let offset;
            try {
                const point = textView.convert({ x: domEvent.clientX, y: domEvent.clientY }, 'page', 'document');
                if (!textView.isValidTextPosition(point.x, point.y)) {
                    return null;
                }
                // the view offset, not the document one - the placeholder stands only in the view
                offset = textView.getOffsetAtLocation(point.x, point.y);
            }
            catch (e) {
                return null;
            }

            const range = foldPlaceholderRangeAt(offset);

            // a region shown by a component is not opened by a click on it, the component answers the click
            return range && !(range.annotation.$arquillFold && range.annotation.$arquillFold.component) ? range.annotation : null;
        };

        // an inlay is text standing in the view without being in the document - what a fold placeholder already
        // is, so it is the same mechanism: a projection of no width, which inserts its text and hides nothing.
        // the server keeps to document offsets and the model maps them, exactly as it does across a collapse
        const inlayProjections = new Map();

        const inlayText = inlay => {
            let text = '';
            for (const segment of inlay.segments || []) {
                text += (segment.text || '') + (segment.br ? '\n' : '');
            }
            return text;
        };

        // where a projection ended up in the view. a document offset maps past everything the projection
        // inserted, so its end is what answers and the text reaches back from there
        const projectionViewRange = projection => {
            const end = viewModel.mapOffset(projection.end, true);
            if (end < 0) {
                return null;
            }

            return { start: end - projection._model.getCharCount(), end: end };
        };

        const viewLineBaseOffset = viewLine => {
            const start = viewModel.getLineStart(viewLine);
            const base = toBaseOffset(start);
            if (base >= 0) {
                return base;
            }

            const inlays = new Set(Array.from(inlayProjections.values(), held => held.projection));
            for (const projection of viewModel._projections || []) {
                const range = projectionViewRange(projection);
                if (range && start >= range.start && start < range.end) {
                    return inlays.has(projection) ? -1 : projection.start;
                }
            }
            return -1;
        };

        // projections may not overlap, and a region about to collapse takes in whatever stood inside it. so the
        // inlays step aside before the fold regions are reconciled, and renderInlays puts back the ones that
        // still have somewhere to stand once the collapse has happened
        const dropInlayProjections = () => {
            for (const held of inlayProjections.values()) {
                viewModel.removeProjection(held.projection);
            }
            inlayProjections.clear();
        };

        // a block inlay takes a view line of its own, and the bundle numbers that line by mapping its start back
        // to the document - which answers nothing for a line that is only projected text, so it numbered them
        // "0". they carry no number at all, the way a line an inlay owns has none in the awt editor either
        const escapeText = text => String(text).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);

        const lineNumberColumn = (column, documentLine, additional) => {
            const text = column.lines[documentLine];
            const width = column.max ? column.max.length : 0;
            return '<span class="arquill-line-number' + (additional ? ' arquill-line-number-additional' : '')
                + '" style="min-width:' + width + 'ch">' + (text == null ? '' : escapeText(text)) + '</span>';
        };

        const lineNumberHtml = documentLine => {
            const numbers = element.$arquillLineNumbers;
            if (!numbers) {
                return String(documentLine + 1);
            }
            let html = lineNumberColumn(numbers.primary, documentLine, false);
            if (numbers.additional && numbers.additional.max) {
                html += lineNumberColumn(numbers.additional, documentLine, true);
            }
            return html;
        };

        const lineNumberRuler = element.$arquillEditor.getLineNumberRuler();
        if (lineNumberRuler) {
            const rulerAnnotations = lineNumberRuler.getAnnotations.bind(lineNumberRuler);

            lineNumberRuler.getAnnotations = (startLine, endLine) => {
                const result = rulerAnnotations(startLine, endLine);

                for (let line = startLine; line < endLine; line++) {
                    if (!result[line]) {
                        continue;
                    }
                    const start = toBaseOffset(viewModel.getLineStart(line));
                    const placeholder = start >= 0 ? null : foldPlaceholderRangeAt(viewModel.getLineStart(line));
                    if (placeholder && placeholder.annotation.$arquillFold && placeholder.annotation.$arquillFold.component) {
                        result[line].html = '';
                        continue;
                    }
                    const base = start >= 0 ? start : viewLineBaseOffset(line);
                    result[line].html = base < 0 ? '' : lineNumberHtml(baseModel.getLineAtOffset(base));
                }

                return result;
            };
        }

        const renderInlays = () => {
            const wanted = new Map();
            for (const inlay of element.$arquillInlays ? JSON.parse(element.$arquillInlays) : []) {
                wanted.set(inlay.offset, inlay);
            }

            // reconciled rather than rebuilt, as the fold regions are - dropping and readding every projection
            // would move the view out from under the caret on each round trip
            textView.setRedraw(false);
            try {
                for (const [offset, held] of Array.from(inlayProjections)) {
                    const inlay = wanted.get(offset);

                    // kept while the anchor is still wanted, still says the same thing, and is still somewhere a
                    // projection can stand - a region collapsed over it takes the last of those away. the model
                    // itself drops a projection which a change of the text replaced around it, so it is only kept
                    // while the model still has it
                    if (inlay && inlayText(inlay) === held.text && toViewOffset(offset) >= 0
                        && (viewModel._projections || []).includes(held.projection)) {
                        held.segments = inlay.segments;
                        continue;
                    }

                    if ((viewModel._projections || []).includes(held.projection)) {
                        viewModel.removeProjection(held.projection);
                    }
                    inlayProjections.delete(offset);
                }

                for (const [offset, inlay] of wanted) {
                    if (inlayProjections.has(offset)) {
                        continue;
                    }

                    // projections may not overlap, and an offset inside a collapsed one maps to nothing
                    if (toViewOffset(offset) < 0) {
                        continue;
                    }

                    const text = inlayText(inlay);
                    if (!text) {
                        continue;
                    }

                    const projection = { start: offset, end: offset, text: text };
                    viewModel.addProjection(projection);
                    inlayProjections.set(offset, { projection: projection, text: text, segments: inlay.segments });
                }
            }
            finally {
                textView.setRedraw(true);
            }
        };

        inlayStyles = () => {
            const styles = [];

            for (const held of inlayProjections.values()) {
                const range = projectionViewRange(held.projection);
                if (!range) {
                    continue;
                }

                // the runs are laid out in the order they were concatenated into the projection, and the break a
                // block inlay ends on is a character of the projection like any other
                let start = range.start;
                for (const segment of held.segments || []) {
                    const text = segment.text || '';
                    if (text && segment.style) {
                        // a run which reaches an action is marked on the span itself - the click is answered by
                        // what it stands for and not by where it is, which is nowhere the document knows about
                        const attributes = {};
                        if (segment.click !== undefined) {
                            attributes['data-arquill-inlay-click'] = String(segment.click);
                        }
                        if (segment.plain) {
                            attributes['data-arquill-inlay-plain'] = 'true';
                        }
                        if (segment.image) {
                            attributes['data-arquill-inlay-image'] = segment.image;
                        }
                        if (segment.tooltip) {
                            attributes['data-arquill-inlay-tooltip'] = segment.tooltip;
                        }
                        if (segment.component) {
                            attributes['data-arquill-inlay-component'] = segment.component;
                        }

                        const style = Object.keys(attributes).length === 0
                            ? segment.style
                            : Object.assign({}, segment.style, {
                                styleClass: (segment.style.styleClass || '') + (segment.click === undefined ? '' : ' arquill-inlay-action'),
                                attributes: attributes
                            });

                        styles.push({ start: start, end: start + text.length, style: style, inlay: true });
                    }

                    start += text.length + (segment.br ? 1 : 0);
                }
            }

            return styles;
        };

        // orion will put the caret inside a projection, and an offset in there maps to no document offset at all -
        // the platform would keep the caret it had and quietly disagree with what is on screen. neither an inlay
        // nor a fold placeholder is somewhere the user can stand, so the caret steps over it instead
        let snappingCaret = false;

        const snapCaretOutOfProjection = viewOffset => {
            if (snappingCaret) {
                return false;
            }

            for (const projection of viewModel.getProjections()) {
                const range = projectionViewRange(projection);
                if (!range || viewOffset <= range.start || viewOffset >= range.end) {
                    continue;
                }

                // whichever edge the caret was not already on, so arrowing through moves past rather than sticking
                const previous = element.$arquillLastViewCaret;
                const target = typeof previous !== 'number' || previous <= range.start ? range.end : range.start;

                snappingCaret = true;
                try {
                    textView.setSelection(target, target, true);
                }
                finally {
                    snappingCaret = false;
                }
                return true;
            }

            return false;
        };

        const renderFoldRegions = () => {
            if (!annotationModel) {
                return;
            }

            const wanted = new Map();
            for (const region of element.$arquillFoldRegions ? JSON.parse(element.$arquillFoldRegions) : []) {
                wanted.set(region.start + ':' + region.end, region);
            }

            // the annotations are reconciled rather than rebuilt - recreating them would drop and
            // readd every projection, and the view would jump on each round trip
            element.$arquillSuppressFold = true;
            textView.setRedraw(false);
            try {
                dropInlayProjections();

                for (const [key, annotation] of Array.from(foldAnnotations)) {
                    if (wanted.has(key)) {
                        continue;
                    }

                    // the annotation model does not touch the projection model, so a collapsed
                    // annotation has to give its projection back before it is dropped
                    if (!annotation.expanded) {
                        annotation.expand();
                    }

                    annotationModel.removeAnnotation(annotation);
                    foldAnnotations.delete(key);
                }

                for (const [key, region] of wanted) {
                    let annotation = foldAnnotations.get(key);
                    if (!annotation) {
                        annotation = element.$arquillEditor.addFoldingAnnotation(region.start, region.end);
                        if (!annotation) {
                            continue;
                        }
                        annotation._collapseImpl = collapseToPlaceholder;
                        foldAnnotations.set(key, annotation);
                    }

                    annotation.$arquillFold = region;

                    // the platform can hold a region folded while it lies inside another folded one, which two
                    // projections cannot express - orion keeps the inner one open and folds it again when the
                    // outer opens. folding it here forces the outer one open and the two then take turns
                    if (region.collapsed && annotation.expanded && insideCollapsedRegion(annotation)) {
                        continue;
                    }

                    // the projection holds a copy of the placeholder, a new one only reaches the view
                    // by being built again
                    if (!annotation.expanded && annotation._projection.text !== placeholderOf(region)) {
                        annotation.expand();
                        annotation.collapse();
                    }

                    if (region.collapsed === annotation.expanded) {
                        if (region.collapsed) {
                            annotation.collapse();
                        }
                        else {
                            annotation.expand();
                        }
                    }
                }
            }
            finally {
                textView.setRedraw(true);
                element.$arquillSuppressFold = false;
            }

            // a region that just opened or closed decides whether the inlays inside it have anywhere to stand
            renderInlays();

            onProjectionChanged();
        };

        let redrawErrorStripe = null;

        // collapsing shifts every view offset after the region, so everything that was pushed in
        // document offsets has to be placed again
        // the overlays are rebuilt from scratch, and the events that invalidate them - scroll, resize, a fold
        // reconciliation - arrive in bursts of a dozen or more within the same millisecond. rebuilding on each
        // one throws the columns away and builds them again several times per frame, which reads as flicker
        let renderPending = false;

        // the view line a component inlay reserved: the run naming the component inside the projection of its anchor
        const componentInlayLines = () => {
            const lines = [];
            for (const held of inlayProjections.values()) {
                const range = projectionViewRange(held.projection);
                if (!range) {
                    continue;
                }

                let start = range.start;
                for (const segment of held.segments || []) {
                    if (segment.component) {
                        lines.push({ id: segment.component, viewLine: viewModel.getLineAtOffset(start) });
                    }
                    start += (segment.text || '').length + (segment.br ? 1 : 0);
                }
            }
            for (const range of foldPlaceholderRanges()) {
                const region = range.annotation.$arquillFold;
                if (region && region.component) {
                    lines.push({ id: region.component, viewLine: viewModel.getLineAtOffset(range.start) });
                }
            }
            return lines;
        };

        const componentInlayViewLine = id => {
            const found = componentInlayLines().find(it => it.id === id);
            return found ? found.viewLine : -1;
        };

        const componentInlayOwnerLine = viewLine => {
            const layer = element.$arquillComponentLayer;
            const found = layer ? componentInlayLines().find(it => it.viewLine === viewLine) : null;
            const host = found ? layer.querySelector('[data-arquill-component-inlay="' + found.id + '"]') : null;
            const owner = host ? parseInt(host.getAttribute('data-arquill-component-line'), 10) : NaN;
            return isNaN(owner) ? -1 : owner;
        };

        // every live component stands over the line its inlay reserved, across the visible width of the text
        const renderComponentInlays = () => {
            const layer = element.$arquillComponentLayer;
            if (!layer || layer.childElementCount === 0) {
                return;
            }

            const host = element.getBoundingClientRect();
            const area = textView.getClientArea();
            const left = textView.convert({ x: area.x, y: 0 }, 'document', 'page').x - host.left;

            const viewLines = new Map(componentInlayLines().map(it => [it.id, it.viewLine]));

            for (const child of layer.children) {
                const found = viewLines.get(child.getAttribute('data-arquill-component-inlay'));
                const viewLine = found === undefined ? -1 : found;
                if (viewLine < 0) {
                    child.style.visibility = 'hidden';
                    continue;
                }

                child.style.visibility = '';
                child.style.left = Math.round(left) + 'px';
                child.style.width = Math.max(0, Math.round(area.width)) + 'px';
                child.style.top = Math.round(pageY(viewLine) - host.top) + 'px';
            }
        };

        const renderLineSeparators = () => {
            let layer = element.$arquillLineSeparatorLayer;
            const separators = element.$arquillLineSeparators || [];
            if (!layer) {
                if (separators.length === 0) {
                    return;
                }
                layer = document.createElement('div');
                layer.className = 'arquill-line-separators';
                layer.style.cssText = 'position:absolute;inset:0;overflow:hidden;pointer-events:none;z-index:1';
                element.appendChild(layer);
                element.$arquillLineSeparatorLayer = layer;
            }
            layer.replaceChildren();

            const host = element.getBoundingClientRect();
            const area = textView.getClientArea();
            const left = textView.convert({ x: area.x, y: 0 }, 'document', 'page').x - host.left;
            const width = area.width;
            const lineHeight = textView.getLineHeight();
            const originX = gutterLeft(host);

            for (const separator of separators) {
                const viewLine = toViewLine(separator.line);
                if (viewLine < 0) {
                    continue;
                }

                const lineTop = Math.round(pageY(viewLine) - host.top);
                const y = separator.top ? lineTop - 1 : lineTop + lineHeight - 1;
                if (y < -lineHeight || y > element.clientHeight + lineHeight) {
                    continue;
                }

                if (separator.style === 'WAVE') {
                    drawWave(layer, left, width, y + 1, lineHeight, originX, separator.color, separator.topBorder, separator.bottomBorder);
                }
                else {
                    layer.appendChild(boundaryRule(left, width, separator.top ? y + 1 : y, separator.color, separator.doubleLine, separator.dotted));
                }
            }
        };

        // the frames around lines: the gutter half closed on the left, the text half on the right, open where they meet
        const renderLineFrames = () => {
            let layer = element.$arquillLineFrameLayer;
            const frames = element.$arquillLineFrames || [];
            if (!layer) {
                if (frames.length === 0) {
                    return;
                }
                layer = document.createElement('div');
                layer.className = 'arquill-line-frames';
                element.appendChild(layer);
                element.$arquillLineFrameLayer = layer;
            }
            layer.replaceChildren();

            const host = element.getBoundingClientRect();
            const ruler = element.querySelector('.textviewLeftRuler');
            const rulerRect = ruler ? ruler.getBoundingClientRect() : null;
            const area = textView.getClientArea();
            const textLeft = textView.convert({ x: area.x, y: 0 }, 'document', 'page').x - host.left;

            for (const frame of frames) {
                const startLine = toViewLine(frame.start);
                const endLine = toViewLine(frame.end);
                if (startLine < 0 || endLine < 0) {
                    continue;
                }

                const top = Math.round(pageY(startLine) - host.top);
                const bottom = Math.round(pageY(endLine) - host.top + textView.getLineHeight());

                const part = (left, width, gutter) => {
                    if (width <= 0) {
                        return;
                    }
                    const div = document.createElement('div');
                    div.className = 'arquill-line-frame ' + (gutter ? 'arquill-line-frame-gutter' : 'arquill-line-frame-text');
                    div.style.left = Math.round(left) + 'px';
                    div.style.width = Math.round(width) + 'px';
                    div.style.top = top + 'px';
                    div.style.height = Math.max(0, bottom - top) + 'px';
                    div.style.borderColor = frame.color;
                    layer.appendChild(div);
                };

                if (rulerRect) {
                    part(rulerRect.left - host.left + 2, rulerRect.width - 2, true);
                }
                part(textLeft, area.width - 15, false);
            }
        };

        const renderRangeFrames = () => {
            let layer = element.$arquillRangeFrameLayer;
            const frames = element.$arquillRangeFrames || [];
            if (!layer) {
                if (frames.length === 0) {
                    return;
                }
                layer = document.createElement('div');
                layer.className = 'arquill-range-frames';
                element.appendChild(layer);
                element.$arquillRangeFrameLayer = layer;
            }
            layer.replaceChildren();

            if (frames.length === 0) {
                return;
            }

            const host = element.getBoundingClientRect();
            const area = textView.getClientArea();
            const textLeft = textView.convert({ x: area.x, y: 0 }, 'document', 'page').x - host.left;
            const lineHeight = textView.getLineHeight();
            layer.style.left = Math.round(textLeft) + 'px';
            layer.style.width = Math.round(area.width) + 'px';

            const pageX = viewOffset => textView.convert({ x: textView.getLocationAtOffset(viewOffset).x, y: 0 }, 'document', 'page').x;

            for (const frame of frames) {
                const viewStart = toViewOffset(frame.start);
                // a hint anchored at the end - the options gear after a name being typed - stays out of the frame
                const viewEnd = frame.end > frame.start ? toViewRangeEnd(frame.end) : toViewOffset(frame.end);
                if (viewStart < 0 || viewEnd < 0) {
                    continue;
                }

                const startLine = viewModel.getLineAtOffset(viewStart);
                const endLine = viewModel.getLineAtOffset(viewEnd);
                for (let line = startLine; line <= endLine; line++) {
                    const top = Math.round(pageY(line) - host.top);
                    if (top < -lineHeight || top > element.clientHeight + lineHeight) {
                        continue;
                    }

                    const from = line === startLine ? viewStart : viewModel.getLineStart(line);
                    const to = line === endLine ? viewEnd : viewModel.getLineEnd(line);
                    const left = pageX(from) - host.left - textLeft;
                    const right = pageX(to) - host.left - textLeft;

                    const div = document.createElement('div');
                    div.className = 'arquill-range-frame' + (frame.rounded ? ' arquill-range-frame-rounded' : '');
                    div.style.left = Math.round(left - (frame.wider ? 1 : 0)) + 'px';
                    div.style.width = Math.max(1, Math.round(right - left) + 1 + (frame.wider ? 2 : 0)) + 'px';
                    div.style.top = top + 'px';
                    div.style.height = Math.round(lineHeight) + 'px';
                    div.style.borderColor = frame.color;
                    layer.appendChild(div);
                }
            }
        };

        const FRAME_EDGE_OUTSIDE = 3;
        const FRAME_EDGE_LINE_FRACTION = 0.3;

        const frameEdgeAt = domEvent => {
            const frames = element.$arquillLineFrames || [];
            const lineHeight = textView.getLineHeight();
            const y = domEvent.clientY;
            for (let index = 0; index < frames.length; index++) {
                const frame = frames[index];
                const startLine = frame.resize ? toViewLine(frame.start) : -1;
                const endLine = frame.resize ? toViewLine(frame.end) : -1;
                if (startLine < 0 || endLine < 0) {
                    continue;
                }

                const top = pageY(startLine);
                const bottom = pageY(endLine) + lineHeight;
                if (y >= top - FRAME_EDGE_OUTSIDE && y <= top + lineHeight * FRAME_EDGE_LINE_FRACTION) {
                    return { index: index, frame: frame, edge: 'TOP' };
                }
                if (y >= bottom - lineHeight * FRAME_EDGE_LINE_FRACTION && y <= bottom + FRAME_EDGE_OUTSIDE) {
                    return { index: index, frame: frame, edge: 'BOTTOM' };
                }
            }
            return null;
        };

        let frameDrag = null;

        const fireFrameDrag = (phase, frame, edge, line) => {
            element.dispatchEvent(new CustomEvent('arquill-frame-drag', {
                detail: { phase: phase, frame: frame, edge: edge, line: line }
            }));
        };

        element.addEventListener('mousedown', domEvent => {
            if (domEvent.button !== 0 || domEvent.ctrlKey || domEvent.metaKey || frameDrag) {
                return;
            }

            const hit = frameEdgeAt(domEvent);
            if (!hit || !hit.frame.resize.enabled) {
                return;
            }

            domEvent.preventDefault();
            domEvent.stopPropagation();
            hideTooltip();

            frameDrag = { line: -1 };
            document.body.classList.add('arquill-frame-resizing');
            fireFrameDrag('start', hit.index, hit.edge, -1);

            const move = moveEvent => {
                moveEvent.preventDefault();
                moveEvent.stopPropagation();

                const line = lineAtPageY(moveEvent.clientY);
                if (frameDrag && line >= 0 && line !== frameDrag.line) {
                    frameDrag.line = line;
                    fireFrameDrag('move', -1, '', line);
                }
            };

            const up = upEvent => {
                upEvent.preventDefault();
                upEvent.stopPropagation();

                document.removeEventListener('mousemove', move, true);
                document.removeEventListener('mouseup', up, true);

                frameDrag = null;
                document.body.classList.remove('arquill-frame-resizing');
                element.classList.remove('arquill-frame-resize');
                fireFrameDrag('end', -1, '', -1);
            };

            document.addEventListener('mousemove', move, true);
            document.addEventListener('mouseup', up, true);
        }, true);

        // a component changing its height changes the height of the line it reserved, which orion only learns by
        // laying the lines out again
        const componentInlayResized = entries => {
            let changed = false;
            for (const entry of entries) {
                const child = entry.target;
                const height = Math.ceil(child.getBoundingClientRect().height);
                if (child.$arquillHeight === height) {
                    continue;
                }

                child.$arquillHeight = height;
                changed = true;

                const id = child.getAttribute('data-arquill-component-inlay');
                element.dispatchEvent(new CustomEvent('arquill-component-inlay-size', {
                    detail: { id: id, width: Math.ceil(child.getBoundingClientRect().width), height: height }
                }));
                for (const span of element.querySelectorAll('[data-arquill-inlay-component="' + id + '"]')) {
                    decorateComponentInlay(span);
                }
            }

            if (changed) {
                textView._resetLineHeight();
                textView.redraw();
                scheduleOverlayRender();
            }
        };

        element.$arquillComponentInlayResized = componentInlayResized;

        const scheduleOverlayRender = () => {
            if (renderPending) {
                return;
            }

            renderPending = true;

            requestAnimationFrame(() => {
                renderPending = false;

                renderGutterMarks();
                renderGutterBands();
                renderTextAnnotations();
                renderComponentInlays();
                renderLineSeparators();
                renderLineFrames();
                renderRangeFrames();
            });
        };

        const onProjectionChanged = () => {
            pushStyleRanges();
            scheduleOverlayRender();
            relayoutCaret();

            // the stripe is built after this, and the first fold pass already runs through here
            if (redrawErrorStripe) {
                redrawErrorStripe();
            }
        };

        if (annotationModel) {
            annotationModel.addEventListener('Changed', event => {
                // a text edit shifts every annotation and reports all of them as changed, a real
                // collapse or expand goes through modifyAnnotation with no document event attached
                if (element.$arquillSuppressFold || event.textModelChangedEvent) {
                    return;
                }

                let folded = false;
                for (const annotation of event.changed || []) {
                    if (annotation.type !== FOLDING_ANNOTATION_TYPE) {
                        continue;
                    }

                    folded = true;
                    element.dispatchEvent(new CustomEvent('arquill-fold', {
                        detail: { start: annotation.start, collapsed: !annotation.expanded }
                    }));
                }

                // the annotation tells the model it changed before it adds or drops its
                // projection, so the view offsets are still the old ones right here
                if (folded) {
                    Promise.resolve().then(() => onProjectionChanged());
                }
            });
        }

        element.$arquillBridgeView = {
            lineTop: line => {
                if (line >= baseModel.getLineCount()) {
                    const last = viewModel.getLineCount() - 1;
                    return pageY(last) + textView.getLineHeight(last);
                }
                const viewLine = toViewLine(line);
                return viewLine < 0 ? null : pageY(viewLine);
            },
            lineTopInDocument: line => {
                if (line >= baseModel.getLineCount()) {
                    const last = viewModel.getLineCount() - 1;
                    return textView.getLinePixel(last) + textView.getLineHeight(last);
                }
                const viewLine = toViewLine(line);
                return viewLine < 0 ? null : textView.getLinePixel(viewLine);
            },
            lineAtY: y => {
                const viewLine = textView.getLineIndex(y);
                const offset = toBaseOffset(viewModel.getLineStart(viewLine));
                return offset < 0 ? null : baseModel.getLineAtOffset(offset);
            },
            lineHeight: () => textView.getLineHeight(),
            clientArea: () => textView.getClientArea(),
            maxTopPixel: () => {
                const last = viewModel.getLineCount() - 1;
                const height = textView.getLinePixel(last) + textView.getLineHeight(last);
                return Math.max(0, height - textView.getClientArea().height);
            },
            scrollTo: (x, y) => {
                textView.setTopPixel(Math.max(0, Math.round(y)));
                textView.setHorizontalPixel(Math.max(0, Math.round(x)));
            },
            onScroll: listener => textView.addEventListener('Scroll', listener)
        };

        const collapsedComponentInlayLine = viewLine => {
            const layer = element.$arquillComponentLayer;
            if (!layer || layer.childElementCount === 0) {
                return false;
            }
            const found = componentInlayLines().find(it => it.viewLine === viewLine);
            const host = found ? layer.querySelector('[data-arquill-component-inlay="' + found.id + '"]') : null;
            return !!host && host.$arquillHeight === 0;
        };

        textView.addEventListener('LineStyle', event => {
            if (collapsedComponentInlayLine(event.lineIndex)) {
                event.style = event.style || {};
                event.style.style = Object.assign({}, event.style.style, { height: '0px', overflow: 'hidden' });
                return;
            }

            const backgrounds = element.$arquillLineBackgrounds;
            if (!backgrounds) {
                return;
            }
            const baseOffset = toBaseOffset(event.lineStart);
            if (baseOffset < 0) {
                return;
            }
            const color = backgrounds[baseModel.getLineAtOffset(baseOffset)];
            if (!color) {
                return;
            }
            event.style = event.style || {};
            event.style.style = Object.assign({}, event.style.style, { backgroundColor: color });
        });

        const onViewChanged = () => {
            scheduleOverlayRender();
        };

        const fireViewport = () => {
            const area = textView.getClientArea();

            element.dispatchEvent(new CustomEvent('arquill-viewport', {
                detail: {
                    x: Math.round(area.x),
                    y: Math.round(area.y),
                    width: Math.round(area.width),
                    height: Math.round(area.height),
                    request: element.$arquillScrollRequest || 0
                }
            }));
        };

        textView.addEventListener('Scroll', () => {
            onViewChanged();
            placeCaret();
            fireViewport();
        });
        let resizeViewportTimer = 0;

        textView.addEventListener('Resize', () => {
            onViewChanged();

            clearTimeout(resizeViewportTimer);
            resizeViewportTimer = setTimeout(fireViewport, 100);
        });

        // orion measures its metrics while the view is created and lays every line out against what
        // it cached - update(true) is the only way back into _calculateMetrics, and the overlays are
        // placed at pixels the view reported, all of which just moved
        const remeasure = () => {
            // the row is published first: orion caches what it measures, and updating before the height
            // is set leaves every line laid out against the previous one
            const charWidth = measureTextBox();
            textView.update(true);
            reportMetrics(charWidth);
            onProjectionChanged();
            placeCaret();
        };

        let caretRevealPending = false;

        const restoreSelection = () => {
            const caret = element.$arquillCaretOffset;
            if (typeof caret !== 'number' || caret <= 0) {
                return;
            }

            const length = baseModel.getCharCount();
            const selectionStart = typeof element.$arquillSelectionStart === 'number' ? element.$arquillSelectionStart : caret;
            const selectionEnd = typeof element.$arquillSelectionEnd === 'number' ? element.$arquillSelectionEnd : caret;
            const anchor = caret === selectionStart ? selectionEnd : caret === selectionEnd ? selectionStart : caret;

            element.$arquillLastRectOffset = -1;
            element.$arquillApi.setSelection(Math.min(anchor, length), Math.min(caret, length));
        };

        const hostResizeObserver = new ResizeObserver(() => {
            if (!isHostLaidOut()) {
                placeCaret();
                return;
            }

            textView.resize();
            if (metricsPending) {
                remeasure();
            }
            else {
                textView.update();
                relayoutCaret();
            }

            if (caretRevealPending) {
                caretRevealPending = false;
                textView.showSelection();
                relayoutCaret();
            }
        });
        hostResizeObserver.observe(element);

        renderFoldRegions();

        onProjectionChanged();

        // the analyze status of the whole file, the counterpart of the awt status panel that sits over
        // the top right corner of the editor
        const status = document.createElement('div');
        status.className = 'arquill-status';
        element.appendChild(status);

        let statusTooltip = '';

        // the panel floats over the text, and without stopping the pointer here the editor wide
        // handlers answer for the line hidden behind it - its tooltip, its underline, its offset
        status.addEventListener('mousemove', domEvent => {
            domEvent.stopPropagation();
            fireHover(-1);

            if (statusTooltip) {
                showTooltip(statusTooltip, domEvent.clientX, domEvent.clientY);
            }
            else {
                hideTooltip();
            }
        });

        status.addEventListener('mouseleave', hideTooltip);

        status.addEventListener('mousedown', domEvent => domEvent.stopPropagation());

        const renderAnalyzeStatus = () => {
            status.textContent = '';

            const model = element.$arquillAnalyzeStatus ? JSON.parse(element.$arquillAnalyzeStatus) : {};
            const items = model.items || [];

            status.style.display = items.length ? 'flex' : 'none';
            // the awt panel dims the whole widget while the daemon is still running, so a stale count
            // does not read as the final one
            status.classList.toggle('arquill-status-analyzing', !!model.analyzing);

            for (const item of items) {
                const cell = document.createElement('span');
                cell.className = 'arquill-status-item';

                if (item.iconHtml) {
                    const icon = document.createElement('span');
                    icon.className = 'arquill-status-icon';
                    icon.innerHTML = item.iconHtml;

                    cell.appendChild(icon);
                }

                cell.appendChild(document.createTextNode(item.text || ''));
                status.appendChild(cell);
            }

            statusTooltip = model.tooltip || '';
        };

        renderAnalyzeStatus();

        // the error stripe is orion's own overview ruler, the marks the awt DesktopEditorErrorPanel
        // paints are annotations in the model the folding already uses. the ruler squeezes the
        // document into its own height and scrolls to a mark on click by itself
        element.$arquillEditor.setOverviewRulerVisible(true);

        const overviewRuler = element.$arquillEditor.getOverviewRuler();

        if (overviewRuler) {
            // the ruler has room for one mark per line and keeps the annotation of the type it was
            // given first, so the marks are put in front of the current line annotation orion
            // registers on it - the caret row is not wanted in the stripe
            overviewRuler.addAnnotationType(STRIPE_ANNOTATION_TYPE, 1);
        }

        const stripeAnnotations = new Map();

        // holds everything the mark is built from, so an unchanged one is left in the model
        const stripeKey = slot =>
            JSON.stringify([slot.start, slot.end, slot.color, slot.thin, slot.title]);

        redrawErrorStripe = () => {
            // a document ruler is only rebuilt when it is asked to. the annotations are in document
            // offsets while the ruler lays them out in view lines, so folding moves every mark
            if (overviewRuler) {
                textView.redrawLines(0, undefined, overviewRuler);
            }
        };

        const renderErrorStripe = () => {
            if (!annotationModel) {
                return;
            }

            const model = element.$arquillErrorStripeMarks
                ? JSON.parse(element.$arquillErrorStripeMarks)
                : {};

            element.$arquillEditor.setOverviewRulerVisible(model.visible !== false);

            const lineCount = baseModel.getLineCount();
            const wanted = new Map();

            for (const mark of model.visible === false ? [] : model.marks || []) {
                if (mark.line < 0 || mark.line >= lineCount) {
                    continue;
                }

                let slot = wanted.get(mark.line);
                if (!slot) {
                    slot = { layer: mark.layer, tooltips: [] };
                    wanted.set(mark.line, slot);
                }

                // the awt panel keeps one stripe per layer and lets the topmost one paint over the
                // ones below, here the topmost is the only one there is room for
                if (slot.color === undefined || mark.layer >= slot.layer) {
                    const lastLine = Math.min(lineCount - 1, mark.line + MAX_MARK_LINES - 1);

                    slot.layer = mark.layer;
                    slot.color = mark.color;
                    slot.thin = mark.thin;
                    slot.start = mark.start;
                    slot.end = Math.min(mark.end, baseModel.getLineEnd(lastLine));
                }

                if (mark.tooltip && slot.tooltips.indexOf(mark.tooltip) < 0) {
                    slot.tooltips.push(mark.tooltip);
                }
            }

            for (const slot of wanted.values()) {
                slot.title = slot.tooltips.map(text => '<div>' + text + '</div>').join('');
            }

            // the annotations are reconciled rather than rebuilt - every add and every remove
            // notifies the model and redraws the ruler, and the daemon pushes the whole set again
            // on each of its passes
            element.$arquillSuppressFold = true;
            try {
                for (const [line, annotation] of Array.from(stripeAnnotations)) {
                    const slot = wanted.get(line);
                    if (slot && annotation.$arquillKey === stripeKey(slot)) {
                        continue;
                    }

                    annotationModel.removeAnnotation(annotation);
                    stripeAnnotations.delete(line);
                }

                for (const [line, slot] of wanted) {
                    if (stripeAnnotations.has(line)) {
                        continue;
                    }

                    // the ruler paints an annotation through its overviewStyle alone, the color of
                    // the highlighter comes from the platform scheme rather than from the type
                    const annotation = {
                        type: STRIPE_ANNOTATION_TYPE,
                        start: slot.start,
                        end: slot.end,
                        title: slot.title,
                        $arquillKey: stripeKey(slot),
                        overviewStyle: {
                            styleClass: 'annotationOverview arquillStripe'
                                + (slot.thin ? ' arquillStripeThin' : ''),
                            style: { backgroundColor: slot.color }
                        }
                    };

                    annotationModel.addAnnotation(annotation);
                    stripeAnnotations.set(line, annotation);
                }
            }
            finally {
                element.$arquillSuppressFold = false;
            }
        };

        // the tooltip of the ruler is dead in this bundle - Ruler._getTooltipInfo has no caller and
        // Editor.getTooltip answers null - so the marks are hovered through the floating element the
        // text ranges use, which the html of the daemon messages needs anyway
        if (overviewRuler && overviewRuler.node) {
            overviewRuler.node.addEventListener('mousemove', domEvent => {
                // the host listener would hide the tooltip again on the way up, the pointer is over
                // no text range while it is over the ruler
                domEvent.stopPropagation();

                // orion hangs the annotation it drew a row from onto the row itself
                const annotation = domEvent.target.annotation;
                if (annotation && annotation.title) {
                    showTooltip(annotation.title, domEvent.clientX, domEvent.clientY);
                }
                else {
                    hideTooltip();
                }
            });

            overviewRuler.node.addEventListener('mouseleave', hideTooltip);
            overviewRuler.node.addEventListener('click', hideTooltip);
        }

        renderErrorStripe();

        let floatingToolbarTimer = 0;

        let floatingToolbarIgnoreRect = null;

        const expireFloatingToolbars = () => {
            if (element.querySelector('.arquill-floating-toolbar-auto:hover, .arquill-floating-toolbar-auto:focus-within')) {
                floatingToolbarTimer = setTimeout(expireFloatingToolbars, FLOATING_TOOLBAR_RETENTION_MS);
            }
            else {
                element.removeAttribute('data-floating-active');
            }
        };

        element.addEventListener('mousemove', domEvent => {
            const ignoreRect = floatingToolbarIgnoreRect;
            if (ignoreRect === null
                || domEvent.clientX < ignoreRect.left || domEvent.clientX > ignoreRect.right
                || domEvent.clientY < ignoreRect.top || domEvent.clientY > ignoreRect.bottom) {
                floatingToolbarIgnoreRect = null;
                element.removeAttribute('data-floating-escaped');
            }
            if (floatingToolbarIgnoreRect === null) {
                element.setAttribute('data-floating-active', '');
                clearTimeout(floatingToolbarTimer);
                floatingToolbarTimer = setTimeout(expireFloatingToolbars, FLOATING_TOOLBAR_RETENTION_MS);
            }
        });

        element.addEventListener('keydown', domEvent => {
            if (domEvent.key === 'Enter' && !domEvent.isComposing && element.classList.contains('arquill-editor-one-line')) {
                domEvent.preventDefault();
                domEvent.stopImmediatePropagation();
            }
        }, { capture: true });

        element.addEventListener('keydown', domEvent => {
            if (domEvent.key === 'Escape') {
                const layer = element.querySelector('.arquill-floating-toolbar-layer');
                if (layer && element.hasAttribute('data-floating-active')) {
                    floatingToolbarIgnoreRect = layer.getBoundingClientRect();
                }
                clearTimeout(floatingToolbarTimer);
                element.setAttribute('data-floating-escaped', '');
                element.removeAttribute('data-floating-active');
                element.dispatchEvent(new CustomEvent('arquill-floating-escape'));
            }
        }, true);

        element.$arquillApi = {
            setText: text => {
                if (element.$arquillEditor) {
                    // orion reports our own edit through the model, the flag keeps it from bouncing back to the server
                    element.$arquillSuppressChange = true;
                    try {
                        // contentsSaved must stay false, orion skips the text when it is set
                        element.$arquillEditor.setInput(null, null, text, false, true);
                    }
                    finally {
                        element.$arquillSuppressChange = false;
                    }

                    restoreSelection();
                }
            },

            replaceText: (start, end, text) => {
                if (element.$arquillEditor) {
                    // orion reports our own edit through the model, the flag keeps it from bouncing back to the server
                    element.$arquillSuppressChange = true;
                    try {
                        element.$arquillEditor.getModel().setText(text, start, end);
                    }
                    finally {
                        element.$arquillSuppressChange = false;
                    }
                }
            },

            setCaretVisible: visible => {
                caretVisible = visible;
                placeCaret();
            },

            setCaretStyle: (width, blinkPeriod) => {
                if (width > 0) {
                    element.style.setProperty('--arquill-editor-caret-width', width + 'px');
                }

                // a period of zero is a caret which does not blink at all
                if (blinkPeriod > 0) {
                    element.style.setProperty('--arquill-editor-caret-blink-period', blinkPeriod + 'ms');
                    caretElement.classList.add('arquill-caret-blinking');
                }
                else {
                    caretElement.classList.remove('arquill-caret-blinking');
                }

                placeCaret();
            },

            setReadOnly: readOnly => {
                if (element.$arquillEditor) {
                    element.$arquillEditor.getTextView().setOptions({ readonly: readOnly });
                }
            },

            focus: () => textView.focus(),

            setCaretOffset: offset => element.$arquillApi.setSelection(offset, offset),

            /**
             * Where the platform's caret is and what it has selected, as one thing. A caret is a range of no width,
             * so there is one channel and not two - two would race, and whichever of them arrived last would win:
             * a selection push followed by a caret push collapses the range that was just drawn.
             */
            setSelection: (start, end) => {
                // the caret is at the end of the range - that is the edge that moves as it grows. remembered first,
                // otherwise orion fires Selection back and the server sees its own move
                element.$arquillCaretOffset = end;
                element.$arquillSelectionStart = Math.min(start, end);
                element.$arquillSelectionEnd = Math.max(start, end);

                if (!element.$arquillEditor) {
                    return;
                }

                if (start !== end) {
                    // an edge inside a collapsed region has no view offset of its own, and the placeholder is
                    // where the region ended up - the edge is drawn against it. handing orion the -1 the mapping
                    // answers with had it clamp to the top of the document, and a selection which merely touched
                    // a fold was painted from there
                    const viewStart = toSelectionViewOffset(start, false);
                    const viewEnd = toSelectionViewOffset(end, true);
                    if (viewStart < 0 || viewEnd < 0) {
                        return;
                    }

                    element.$arquillSuppressChange = true;
                    try {
                        element.$arquillEditor.getTextView().setSelection(viewStart, viewEnd, true);
                    }
                    finally {
                        element.$arquillSuppressChange = false;
                    }

                    // a collapsed push landing on the same offset afterwards has a range to clear, so it must not be
                    // taken for a repeat of one already applied
                    element.$arquillLastRectOffset = -1;
                    caretRevealPending = !isHostLaidOut() || metricsPending;
                    placeCaret();

                    const rangeDetail = Object.assign(caretDetail(end, textView.getCaretOffset()), {
                        rectOnly: true,
                        selectionStart: element.$arquillSelectionStart,
                        selectionEnd: element.$arquillSelectionEnd
                    });
                    if (rangeDetail.caretHeight > 0) {
                        fireCaret(rangeDetail);
                    }
                    return;
                }

                // the server pushes the caret from more than one of its listeners per edit, and every push
                // answered here costs it a round trip - the same offset over an unchanged layout has the
                // same rect the server already holds
                if (element.$arquillLastRectOffset === end) {
                    return;
                }

                const viewBefore = toViewOffset(end) < 0 ? toViewOffsetBefore(end) : -1;
                if (viewBefore >= 0) {
                    textView.setCaretOffset(viewBefore, true);
                }
                else {
                    element.$arquillEditor.setCaretOffset(end, true);
                }
                element.$arquillLastRectOffset = end;
                caretRevealPending = !isHostLaidOut() || metricsPending;

                // the offset is the server's own and does not have to come back, but where it landed on screen
                // is only measurable here. suppressing the whole event left the server holding the rect from
                // wherever the caret was last put by hand, and a popup anchored to the caret opened there -
                // pressing return and asking for completion put the list beside the old line
                // rect only: the offset is the server's own and moving the platform caret to where it
                // already is counts as a caret move, which is what a lookup goes away on
                fireCaret(Object.assign(caretDetail(end, textView.getCaretOffset()), {
                    rectOnly: true,
                    selectionStart: end,
                    selectionEnd: end
                }));
                placeCaret();
            },

            setLinkHovered: hovered => element.classList.toggle('arquill-ctrl-hover', hovered),

            // the theme reads both properties, the bundled .textview rule would otherwise win over an inline
            // style set on the host
            setFont: (fontName, fontSize, lineSpacingValue) => {
                const quoted = fontName ? JSON.stringify(fontName) : '';

                if (quoted) {
                    // the browser falls back per glyph, so a family that never loaded still renders as text
                    element.style.setProperty('--arquill-editor-font-family', quoted + ', monospace');
                }

                if (fontSize > 0) {
                    element.style.setProperty('--arquill-editor-font-size', fontSize + 'px');
                }

                if (lineSpacingValue > 0) {
                    lineSpacing = lineSpacingValue;
                }

                remeasure();

                // the face arrives over http, so the first measurement above ran against whatever the
                // fallback is - it has to be taken again once the real one is in
                if (quoted && document.fonts) {
                    document.fonts.load((fontSize > 0 ? fontSize : 12) + 'px ' + quoted).then(remeasure, remeasure);
                }
            },

            setColors: (background, foreground, selectionBackground, selectionForeground, caretRowBackground) => {
                const set = (name, value) => {
                    if (value) {
                        element.style.setProperty(name, value);
                    }
                    else {
                        element.style.removeProperty(name);
                    }
                };

                set('--arquill-editor-background', background);
                set('--arquill-editor-foreground', foreground);
                set('--arquill-editor-selection-background', selectionBackground);
                set('--arquill-editor-caret-row-background', caretRowBackground);

                element.$arquillSelectionForeground = selectionForeground || null;
                element.$arquillSelectionBackground = selectionBackground || null;
                pushStyleRanges();
            },

            setGutterMarks: marksJson => {
                element.$arquillGutterMarks = marksJson;
                renderGutterMarks();
            },

            setTextAnnotations: annotationsJson => {
                element.$arquillTextAnnotations = annotationsJson === 'null' ? null : JSON.parse(annotationsJson);

                annotationTooltipLine = -1;
                annotationTooltipHtml = null;
                applyAnnotationWidth();
                renderTextAnnotations();
            },

            setAnnotationTooltip: tooltipJson => {
                const tip = tooltipJson === 'null' ? null : JSON.parse(tooltipJson);
                if (!tip) {
                    annotationTooltipLine = -1;
                    annotationTooltipHtml = null;
                    return;
                }

                annotationTooltipLine = tip.line;
                annotationTooltipHtml = tip.html;

                if (annotationTooltipHtml && annotationTooltipPoint) {
                    showTooltip(annotationTooltipHtml, annotationTooltipPoint.x, annotationTooltipPoint.y);
                }
            },

            // its own channel: the pointer crossing the column would otherwise rebuild every mark of the document
            // for one icon that moved a row
            setGutterHoverMark: markJson => {
                element.$arquillGutterHoverMark = markJson === 'null' ? null : markJson;
                renderLineNumberColumn();
            },

            setAnalyzeStatus: statusJson => {
                element.$arquillAnalyzeStatus = statusJson;
                renderAnalyzeStatus();
            },

            setFloatingToolbarLayer: layer => {
                element.appendChild(layer);

                if (layer.$arquillInstalled) {
                    return;
                }
                layer.$arquillInstalled = true;

                for (const type of ['keydown', 'keypress', 'keyup', 'mousedown', 'mouseup', 'click', 'dblclick', 'contextmenu']) {
                    layer.addEventListener(type, domEvent => domEvent.stopPropagation());
                }
            },

            // the live components of component inlays. they belong to the inlays rather than to the text, so the keys
            // and clicks typed into them stop here instead of reaching the editor listening on the host
            setComponentInlayLayer: layer => {
                element.appendChild(layer);

                if (layer.$arquillInstalled) {
                    return;
                }
                layer.$arquillInstalled = true;
                element.$arquillComponentLayer = layer;

                // a link of a content fold means something to the platform alone
                layer.addEventListener('click', domEvent => {
                    const link = domEvent.target.closest ? domEvent.target.closest('.arquill-content-fold a[href]') : null;
                    if (!link) {
                        return;
                    }
                    domEvent.preventDefault();
                    const linkEvent = new MouseEvent('arquill-fold-link', domEvent);
                    linkEvent.arquillFoldId = link.closest('.arquill-content-fold').getAttribute('data-arquill-component-inlay');
                    linkEvent.arquillFoldHref = link.getAttribute('href');
                    layer.dispatchEvent(linkEvent);
                });

                for (const type of ['keydown', 'keypress', 'keyup', 'mousedown', 'mouseup', 'mousemove', 'click', 'dblclick',
                    'contextmenu', 'input', 'paste', 'copy', 'cut', 'compositionstart', 'compositionend']) {
                    layer.addEventListener(type, domEvent => domEvent.stopPropagation());
                }

                const resizeObserver = new ResizeObserver(entries => {
                    if (element.$arquillComponentInlayResized) {
                        element.$arquillComponentInlayResized(entries);
                    }
                });
                for (const child of layer.children) {
                    resizeObserver.observe(child);
                }
                new MutationObserver(records => {
                    for (const record of records) {
                        record.addedNodes.forEach(node => node.nodeType === 1 && resizeObserver.observe(node));
                        record.removedNodes.forEach(node => node.nodeType === 1 && resizeObserver.unobserve(node));
                    }
                }).observe(layer, { childList: true });
            },

            // parsed once here, the lookup runs on every pointer move
            setTooltipRanges: rangesJson => {
                element.$arquillTooltipRanges = JSON.parse(rangesJson);
                tooltipHtmlCache.clear();
                forgetHoveredTooltip();
            },

            setTooltipHtml: (start, end, html) => {
                const key = start + ':' + end;
                tooltipHtmlCache.set(key, html);

                if (html && hoveredTooltipKey === key) {
                    placeTooltip(html, hoveredTooltipX, hoveredTooltipY);
                }
            },

            // kept parsed - folding has to remap every range into view offsets again on each collapse and expand
            setStyleRanges: rangesJson => {
                element.$arquillStyleRanges = JSON.parse(rangesJson);
                pushStyleRanges();
            },

            setSchemeStyles: css => {
                let style = element.$arquillSchemeStyle;
                if (!style) {
                    style = document.createElement('style');
                    element.$arquillSchemeStyle = style;
                    element.appendChild(style);
                }

                if (style.textContent !== css) {
                    style.textContent = css;
                }
            },

            setFoldRegions: regionsJson => {
                element.$arquillFoldRegions = regionsJson;
                renderFoldRegions();
            },

            // the icons belong to the platform, the editor only draws what it is handed. an open region has two
            // of them - the head on the row it begins on and the foot on the row it ends on
            setFoldingAnchors: (expanded, collapsed, expandedBottom) => {
                window.arquillEditor.setFoldingAnchors({
                    expanded: expanded,
                    collapsed: collapsed,
                    expandedBottom: expandedBottom
                });
                renderFoldRegions();
            },

            // adding a projection shifts every view offset after it, so the pushes keyed by offset are placed again
            setInlays: inlaysJson => {
                element.$arquillInlays = inlaysJson;
                renderInlays();
                onProjectionChanged();
            },

            setGutterBands: bands => {
                element.$arquillGutterBands = bands;
                reserveLeftBand(bands || []);
                renderGutterBands();
            },

            setLineNumbers: numbersJson => {
                element.$arquillLineNumbers = numbersJson ? JSON.parse(numbersJson) : null;
                textView.redrawRulers(0, textView.getModel().getLineCount());
            },

            setLineFrames: framesJson => {
                element.$arquillLineFrames = JSON.parse(framesJson);
                scheduleOverlayRender();
            },

            setRangeFrames: framesJson => {
                element.$arquillRangeFrames = JSON.parse(framesJson);
                scheduleOverlayRender();
            },

            setMirrored: mirrored => {
                element.$arquillMirrored = !!mirrored;
                element.classList.toggle('arquill-mirrored', !!mirrored);
                textView.setOptions({ mirrored: !!mirrored });
                scheduleOverlayRender();
            },

            scrollToPixel: (x, y, request) => {
                // every report from here on says it knows of this request, the ones before it are of a scroll which
                // the server has left behind
                element.$arquillScrollRequest = request;
                textView.setTopPixel(Math.max(0, y));
                textView.setHorizontalPixel(Math.max(0, x));

                // a view which did not move tells nothing, and it goes no further than its text - the server would
                // wait for the answer, or go on with a scroll which has never been there
                fireViewport();
            },

            scrollToLine: (line, scrollType) => {
                const viewLine = toViewLine(line);
                if (viewLine < 0) {
                    return;
                }

                const area = textView.getClientArea();
                const lineHeight = textView.getLineHeight();
                const lineTop = textView.getLinePixel(viewLine);

                let top = area.y;
                switch (scrollType) {
                    case 'CENTER':
                        top = lineTop - (area.height - lineHeight) / 2;
                        break;
                    case 'CENTER_UP':
                        top = lineTop - area.height / 3;
                        break;
                    case 'CENTER_DOWN':
                        top = lineTop - area.height * 2 / 3;
                        break;
                    default:
                        if (lineTop < area.y) {
                            top = lineTop;
                        }
                        else if (lineTop + lineHeight > area.y + area.height) {
                            top = lineTop + lineHeight - area.height;
                        }
                }

                if (Math.round(top) !== Math.round(area.y)) {
                    textView.setTopPixel(Math.max(0, Math.round(top)));
                }
            },

            setLineBackgrounds: backgroundsJson => {
                element.$arquillLineBackgrounds = JSON.parse(backgroundsJson);
                textView.redrawLines();
            },

            setLineSeparators: separatorsJson => {
                element.$arquillLineSeparators = JSON.parse(separatorsJson);
                scheduleOverlayRender();
            },

            setErrorStripeMarks: marksJson => {
                element.$arquillErrorStripeMarks = marksJson;
                renderErrorStripe();
            },

            destroy: () => {
                // the tooltip lives on the body and the modifier listener on the document, neither goes away with
                // the element
                hideTooltip();
                tooltip.remove();

                document.removeEventListener('keyup', onKeyUp);
                document.removeEventListener('keydown', onKeyDown);

                hostResizeObserver.disconnect();

                clearTimeout(floatingToolbarTimer);

                if (element.$arquillEditor) {
                    element.$arquillEditor.uninstall();
                    element.$arquillEditor = null;
                }

                window.arquillEditorStub(element);
            }
        };

        // the server pushes as soon as the editor is opened, long before the bundle is in - the stub the element
        // was given on creation collected those calls, and this is the first moment they can be answered
        const pending = element.$arquillPending || [];
        element.$arquillPending = null;

        for (const [name, args] of pending) {
            element.$arquillApi[name](...args);
        }
    };

    window.arquillEditorElement = { install: install };

    window.arquillBridge = (() => {
        const SVG = 'http://www.w3.org/2000/svg';
        const CTRL_PROXIMITY_X = 0.3;
        const SYNC_ECHO_MS = 150;

        const editorOf = host => host
            ? (host.classList && host.classList.contains('arquill-editor') ? host : host.querySelector('.arquill-editor'))
            : null;

        const viewsOf = state => [editorOf(state.leftHost), editorOf(state.rightHost)].map(editor => editor ? editor.$arquillBridgeView : null);

        const transfer = (anchors, from, to, line) => {
            let from1 = 0, to1 = 0, from2 = 0, to2 = 0;
            for (const anchor of anchors) {
                from1 = from2;
                to1 = to2;
                from2 = anchor[from];
                to2 = anchor[to];
                if (line <= from2) {
                    break;
                }
            }
            if (from1 === line) {
                return to1;
            }
            if (from2 === line) {
                return to2;
            }
            if (from2 < line) {
                return line - from2 + to2;
            }
            return Math.min(to1 + (line - from1), to2);
        };

        const svgElement = (name, attributes) => {
            const node = document.createElementNS(SVG, name);
            for (const key in attributes) {
                node.setAttribute(key, attributes[key]);
            }
            return node;
        };

        const render = divider => {
            const state = divider.$arquillBridge;
            if (!state || !state.svg) {
                return;
            }
            const svg = state.svg;
            svg.replaceChildren();

            const data = state.data;
            if (!data) {
                return;
            }
            divider.style.background = data.background || '';

            const views = viewsOf(state);
            if (!views[0] || !views[1]) {
                return;
            }

            const rect = divider.getBoundingClientRect();
            const width = rect.width;
            const height = rect.height;
            const y = (view, line) => {
                const top = view.lineTop(line);
                return top == null ? null : top - rect.top;
            };

            for (const connector of data.connectors) {
                const start1 = y(views[0], connector[0]);
                const end1 = y(views[0], connector[1]);
                const start2 = y(views[1], connector[2]);
                const end2 = y(views[1], connector[3]);
                if (start1 == null || end1 == null || start2 == null || end2 == null) {
                    continue;
                }
                if (Math.max(end1, end2) < 0 || Math.min(start1, start2) > height) {
                    continue;
                }

                const startY1 = start1 - 1;
                const startY2 = start2 - 1;
                const endY1 = end1 - 1 - startY1 < 2 ? startY1 + 1 : end1 - 1;
                const endY2 = end2 - 1 - startY2 < 2 ? startY2 + 1 : end2 - 1;
                const ctrl1 = width * CTRL_PROXIMITY_X;
                const ctrl2 = width * (1 - CTRL_PROXIMITY_X);
                const color = connector[4];
                const resolved = connector[5];

                const upper = data.curved
                    ? 'M 0 ' + startY1 + ' C ' + ctrl1 + ' ' + startY1 + ' ' + ctrl2 + ' ' + startY2 + ' ' + width + ' ' + startY2
                    : 'M 0 ' + startY1 + ' L ' + width + ' ' + startY2;

                if (resolved) {
                    const lower = data.curved
                        ? 'M ' + width + ' ' + endY2 + ' C ' + ctrl2 + ' ' + endY2 + ' ' + ctrl1 + ' ' + endY1 + ' 0 ' + endY1
                        : 'M ' + width + ' ' + endY2 + ' L 0 ' + endY1;
                    for (const d of [upper, lower]) {
                        svg.appendChild(svgElement('path', {
                            d: d, fill: 'none', stroke: color, 'stroke-width': '2.3', 'stroke-dasharray': '2 2'
                        }));
                    }
                }
                else {
                    const lower = data.curved
                        ? ' L ' + width + ' ' + (endY2 + 1) + ' C ' + ctrl2 + ' ' + (endY2 + 1) + ' ' + ctrl1 + ' ' + (endY1 + 1) + ' 0 ' + (endY1 + 1)
                        : ' L ' + width + ' ' + (endY2 + 1) + ' L 0 ' + (endY1 + 1);
                    svg.appendChild(svgElement('path', { d: upper + lower + ' Z', fill: color }));
                }
            }

            for (const fold of data.folds) {
                const y1 = y(views[0], fold[0]);
                const y2 = y(views[1], fold[1]);
                if (y1 == null || y2 == null) {
                    continue;
                }
                const lineHeight = views[0].lineHeight();
                const step = Math.max(Math.trunc(lineHeight / 3), 1);
                const bandHeight = Math.max(Math.trunc(lineHeight / 2), 1);
                const start1 = y1 + Math.trunc((lineHeight - bandHeight - step) / 2) + Math.trunc(step / 2);
                const start2 = y2 + Math.trunc((lineHeight - bandHeight - step) / 2) + Math.trunc(step / 2);
                const end1 = start1 + bandHeight - 1;
                const end2 = start2 + bandHeight - 1;

                svg.appendChild(svgElement('path', {
                    d: 'M 0 ' + start1 + ' L ' + width + ' ' + start2 + ' L ' + width + ' ' + end2 + ' L 0 ' + end1 + ' Z',
                    fill: data.separatorBackground || 'rgb(128,128,128)'
                }));
                if (data.separatorTop) {
                    svg.appendChild(svgElement('path', { d: 'M 0 ' + (start1 + 0.5) + ' L ' + width + ' ' + (start2 + 0.5), stroke: data.separatorTop, fill: 'none' }));
                }
                if (data.separatorBottom) {
                    svg.appendChild(svgElement('path', { d: 'M 0 ' + (end1 + 0.5) + ' L ' + width + ' ' + (end2 + 0.5), stroke: data.separatorBottom, fill: 'none' }));
                }
            }
        };

        const syncScroll = (divider, master) => {
            const state = divider.$arquillBridge;
            const data = state.data;
            const views = viewsOf(state);
            const masterView = views[master];
            const slaveView = views[1 - master];

            if (!data || !data.sync || !masterView || !slaveView) {
                return;
            }
            if (performance.now() < state.echoUntil[master]) {
                return;
            }

            const area = masterView.clientArea();
            if (state.pinned) {
                if (Math.round(area.y) === Math.round(state.pinned[master])) {
                    return;
                }
                state.pinned = null;
            }
            const middleY = Math.trunc(area.height / 3);
            const masterLine = masterView.lineAtY(area.y + middleY);
            if (masterLine == null) {
                return;
            }

            const convertedLine = transfer(data.anchors, master, 1 - master, masterLine);
            const top = slaveView.lineTopInDocument(convertedLine);
            if (top == null) {
                return;
            }

            const lineHeight = masterView.lineHeight();
            const correction = (area.y + middleY) % lineHeight;
            const offset = top - middleY + correction;

            const slaveArea = slaveView.clientArea();
            if (Math.round(slaveArea.y) === Math.round(Math.max(0, offset)) && Math.round(slaveArea.x) === Math.round(area.x)) {
                return;
            }

            state.echoUntil[1 - master] = performance.now() + SYNC_ECHO_MS;
            slaveView.scrollTo(area.x, offset);
        };

        const wire = (divider, attempt) => {
            const state = divider.$arquillBridge;
            const views = viewsOf(state);
            let pending = false;
            views.forEach((view, index) => {
                if (!view) {
                    pending = true;
                    return;
                }
                if (state.wired[index] === view) {
                    return;
                }
                state.wired[index] = view;
                view.onScroll(() => {
                    syncScroll(divider, index);
                    render(divider);
                });
            });
            if (pending && attempt < 400) {
                setTimeout(() => wire(divider, attempt + 1), 50);
            }
            render(divider);
        };

        const install = (divider, leftHost, rightHost) => {
            let state = divider.$arquillBridge;
            if (!state) {
                state = divider.$arquillBridge = { data: null, wired: [null, null], echoUntil: [0, 0] };
            }
            state.leftHost = leftHost;
            state.rightHost = rightHost;
            state.wired = [null, null];

            if (!state.svg || !state.svg.isConnected) {
                const svg = svgElement('svg', {});
                svg.style.position = 'absolute';
                svg.style.left = '0';
                svg.style.top = '0';
                svg.style.width = '100%';
                svg.style.height = '100%';
                svg.style.pointerEvents = 'none';
                divider.appendChild(svg);
                state.svg = svg;
                new ResizeObserver(() => render(divider)).observe(divider);
            }

            wire(divider, 0);
        };

        const update = (divider, json) => {
            const state = divider.$arquillBridge;
            if (!state) {
                return;
            }
            state.data = JSON.parse(json);
            render(divider);
        };

        const suspend = divider => {
            const state = divider.$arquillBridge;
            if (!state) {
                return;
            }
            const until = performance.now() + SYNC_ECHO_MS;
            state.echoUntil = [until, until];
        };

        const targetOffsets = (views, startLines, endLines) => {
            const count = views.length;
            const topOffsets = [], rangeHeights = [], gapLines = [], editorHeights = [], maximumOffsets = [], topShifts = [];

            for (let i = 0; i < count; i++) {
                const view = views[i];
                topOffsets[i] = view.lineTopInDocument(startLines[i]) || 0;
                rangeHeights[i] = (view.lineTopInDocument(endLines[i] + 1) || topOffsets[i]) - topOffsets[i];
                gapLines[i] = 2 * view.lineHeight();
                editorHeights[i] = view.clientArea().height;
                maximumOffsets[i] = view.maxTopPixel();

                const canShow = 2 * gapLines[i] + rangeHeights[i] <= editorHeights[i];
                const shift = Math.trunc(editorHeights[i] / 3);
                topShifts[i] = canShow ? Math.min(editorHeights[i] - gapLines[i] - rangeHeights[i], shift) : gapLines[i];
            }

            let topShift = Math.min(...topShifts);
            topShift = Math.min(topShift, Math.min(...topOffsets));

            const offsets = [];
            let haveEnoughSpace = true;
            for (let i = 0; i < count; i++) {
                offsets[i] = topOffsets[i] - topShift;
                haveEnoughSpace = haveEnoughSpace && maximumOffsets[i] > offsets[i];
            }
            if (haveEnoughSpace) {
                return offsets;
            }

            topShift = 0;
            for (let i = 0; i < count; i++) {
                topShift = Math.max(topOffsets[i] - maximumOffsets[i], topShift);
            }
            for (let i = 0; i < count; i++) {
                offsets[i] = topOffsets[i] - topShift + Math.max(topShift + rangeHeights[i] + gapLines[i] - editorHeights[i], 0);
                offsets[i] = Math.min(offsets[i], topOffsets[i] - gapLines[i]);
            }
            return offsets;
        };

        const makeVisibleAll = (dividers, master, startLines, endLines) => {
            const states = dividers.map(divider => divider.$arquillBridge);
            if (states.some(state => !state)) {
                return;
            }
            const views = [];
            states.forEach((state, index) => {
                const pair = viewsOf(state);
                if (index === 0) {
                    views.push(pair[0]);
                }
                views.push(pair[1]);
            });
            if (views.some(view => !view) || views.length !== startLines.length) {
                return;
            }
            const offsets = targetOffsets(views, startLines, endLines).map((offset, index) => Math.min(Math.max(0, offset), views[index].maxTopPixel()));
            dividers.forEach((divider, index) => {
                suspend(divider);
                divider.$arquillBridge.pinned = [offsets[index], offsets[index + 1]];
            });
            views.forEach((view, index) => view.scrollTo(0, offsets[index]));
            dividers.forEach(divider => render(divider));
        };

        return { install: install, update: update, suspend: suspend, makeVisibleAll: makeVisibleAll };
    })();
})();

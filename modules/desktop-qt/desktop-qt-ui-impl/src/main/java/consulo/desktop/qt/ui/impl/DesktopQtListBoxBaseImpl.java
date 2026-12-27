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
package consulo.desktop.qt.ui.impl;

import consulo.desktop.qt.ui.impl.clipboard.DesktopQtDragAndDropSupport;
import consulo.desktop.qt.ui.impl.clipboard.DesktopQtDrop;
import consulo.desktop.qt.ui.impl.clipboard.DesktopQtTransferTarget;
import consulo.desktop.qt.ui.impl.image.DesktopQtIconOwner;
import consulo.desktop.qt.ui.impl.image.DesktopQtImage;
import consulo.ui.*;
import consulo.localize.LocalizeValue;
import consulo.ui.color.ColorValue;
import consulo.ui.event.ClickEvent;
import consulo.ui.event.ListDoubleClickEvent;
import consulo.ui.event.details.InputDetails;
import consulo.ui.image.Image;
import consulo.ui.internal.PlainTextPresentation;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.FlatDataModelEvent;
import io.qt.core.QItemSelectionModel;
import io.qt.core.QMargins;
import io.qt.core.QModelIndex;
import io.qt.core.QPoint;
import io.qt.core.QRect;
import io.qt.core.QSize;
import io.qt.core.Qt;
import io.qt.gui.QDragEnterEvent;
import io.qt.gui.QDragLeaveEvent;
import io.qt.gui.QDragMoveEvent;
import io.qt.gui.QDropEvent;
import io.qt.gui.QFont;
import io.qt.gui.QKeyEvent;
import io.qt.gui.QMouseEvent;
import io.qt.gui.QResizeEvent;
import io.qt.widgets.QAbstractItemView;
import io.qt.widgets.QFrame;
import io.qt.widgets.QHBoxLayout;
import io.qt.widgets.QLabel;
import io.qt.gui.QPaintEvent;
import io.qt.gui.QPainter;
import io.qt.gui.QPalette;
import io.qt.widgets.QListWidget;
import io.qt.widgets.QListWidgetItem;
import io.qt.widgets.QScrollArea;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * @author VISTALL
 * @since 2026-10-02
 */
public abstract class DesktopQtListBoxBaseImpl<E> extends QtComponentDelegate<QListWidget>
    implements ListBoxBase<E>, DesktopQtIconOwner, DesktopQtTransferTarget<E> {
    /**
     * A list of a popup is as tall as it needs to be, which is only bearable up to a point - the awt popup stops
     * at fifteen rows and scrolls the rest.
     */
    private static final int ourMaxVisibleRows = 15;

    private static final int ourMaxWidth = 800;

    private static final int ourSeparatorHeight = 7;
    private static final int ourSeparatorCaptionInset = 6;
    private static final int ourSeparatorCaptionPadding = 4;
    private static final double ourSeparatorCaptionScale = 0.9;
    private static final String SEPARATOR_CAPTION_PROPERTY = "consuloSeparatorCaption";

    private static final int ourMaxMeasuredRows = 100;

    private static final class PooledRow {
        private final consulo.ui.Component myRendered;
        private final QWidget myWidget;
        private @Nullable Object myElement;
        private boolean mySelected;
        private boolean myDirty = true;

        private PooledRow(consulo.ui.Component rendered, QWidget widget) {
            myRendered = rendered;
            myWidget = widget;
        }
    }

    /**
     * A {@link QListWidget} answers a constant hint of its own - it is built to be given a size rather than to ask
     * for one - so a popup sized from it came out the same box whatever it held.
     */
    private class QtListBox extends QListWidget implements DesktopQtRequestedRows {
        QtListBox(QWidget parent) {
            super(parent);
        }

        @Override
        protected void paintEvent(QPaintEvent event) {
            super.paintEvent(event);

            myDragAndDrop.paintIndicator(this);

            if (count() != 0 || myPlaceholder.isEmpty()) {
                return;
            }

            QPainter painter = new QPainter(viewport());
            try {
                painter.setPen(palette().color(QPalette.ColorRole.PlaceholderText));
                painter.drawText(viewport().rect(), Qt.AlignmentFlag.AlignCenter.value(), myPlaceholder.get());
            }
            finally {
                painter.end();
            }
        }

        @Override
        public QSize sizeHint() {
            int rows = count();
            if (rows == 0) {
                return super.sizeHint();
            }

            int width = isPooled() ? pooledWidthHint(this) : sizeHintForColumn(0);
            int height = 0;

            int visible = Math.min(rows, myVisibleRowCount > 0 ? myVisibleRowCount : ourMaxVisibleRows);
            for (int i = 0; i < visible; i++) {
                height += sizeHintForRow(i);
            }

            if (visible < rows) {
                width += verticalScrollBar().sizeHint().width();
            }

            QMargins margins = contentsMargins();
            int frame = frameWidth() * 2;

            return new QSize(
                Math.min(width + margins.left() + margins.right() + frame, ourMaxWidth),
                height + margins.top() + margins.bottom() + frame
            );
        }

        @Override
        public QSize minimumSizeHint() {
            QSize minimum = super.minimumSizeHint();
            // who asked for a number of rows gets them, what holds the list would squeeze it to a few pixels otherwise
            return hasRequestedRows() ? new QSize(minimum.width(), sizeHint().height()) : minimum;
        }

        @Override
        public boolean hasRequestedRows() {
            return myVisibleRowCount > 0 && count() > 0;
        }

        /**
         * {@code itemClicked} is emitted from inside the release and carries only the row, so the event which
         * drove it is held for as long as the signal it raises is being answered.
         */
        @Override
        protected void mouseReleaseEvent(QMouseEvent event) {
            myClickEvent = event;
            try {
                super.mouseReleaseEvent(event);
            }
            finally {
                myClickEvent = null;
            }
        }

        @Override
        public void doItemsLayout() {
            super.doItemsLayout();

            layoutPool();
        }

        @Override
        protected void scrollContentsBy(int dx, int dy) {
            super.scrollContentsBy(dx, dy);

            layoutPool();

            myDragAndDrop.contentsScrolled(this);
        }

        @Override
        protected void resizeEvent(QResizeEvent event) {
            super.resizeEvent(event);

            layoutPool();
        }

        @Override
        protected void keyPressEvent(QKeyEvent event) {
            int key = event.key();

            if (key == Qt.Key.Key_Return.value() || key == Qt.Key.Key_Enter.value()) {
                fireClicked(currentRow(), event);
                return;
            }

            super.keyPressEvent(event);
        }

        @Override
        protected void startDrag(Qt.DropActions supportedActions) {
            myDragAndDrop.startDrag(this);
        }

        @Override
        protected void dragEnterEvent(QDragEnterEvent event) {
            myDragAndDrop.dragEnter(this, event);
        }

        @Override
        protected void dragMoveEvent(QDragMoveEvent event) {
            myDragAndDrop.dragMove(this, event);
            if (myDragAndDrop.shouldAutoScroll(this, event.position().toPoint())) {
                startAutoScroll();
            }
        }

        @Override
        protected void dragLeaveEvent(QDragLeaveEvent event) {
            stopAutoScroll();
            myDragAndDrop.dragLeave(this);
        }

        @Override
        protected void dropEvent(QDropEvent event) {
            stopAutoScroll();
            myDragAndDrop.drop(this, event);
        }
    }

    private final FlatDataModel<E> myModel;

    private TextItemRenderer<E> myRenderer = TextItemRenderer.defaultRenderer();

    private @Nullable ComponentItemRenderer<E> myComponentRenderer;

    private Predicate<E> mySeparatorPredicate = item -> false;
    private @Nullable Function<E, LocalizeValue> mySeparatorCaption;

    private int myVisibleRowCount;
    private @Nullable Function<E, Length> myItemHeightGetter;
    private LocalizeValue myPlaceholder = LocalizeValue.empty();
    private @Nullable TransferHandler<E> myTransferHandler;
    private final DesktopQtDragAndDropSupport<E> myDragAndDrop = new DesktopQtDragAndDropSupport<>(this, this);
    private final DesktopQtSpeedSearch<E> mySpeedSearch =
        new DesktopQtSpeedSearch<>(false, this::searchableItems, this::currentValue, this::selectFound);

    // clearing the widget takes the selection down to nothing on its way, which is not a value the caller chose
    protected boolean myRebuilding;

    private @Nullable QMouseEvent myClickEvent;

    private final List<PooledRow> myPool = new ArrayList<>();

    private @Nullable PooledRow myMeasureRow;

    private boolean myPoolUnsupported;

    private boolean myItemsPooled;

    private boolean myLayingOutPool;

    private int myPooledRowHeight = -1;

    private int myPooledWidthHint = -1;

    private Qt.@Nullable ItemFlags myDefaultItemFlags;

    protected DesktopQtListBoxBaseImpl(FlatDataModel<E> model) {
        myModel = model;
    }

    @Override
    protected QListWidget createQt(QWidget parent) {
        return new QtListBox(parent);
    }

    @Override
    protected void initialize(QListWidget component) {
        super.initialize(component);

        component.setFrameShape(QFrame.Shape.NoFrame);
        component.setSelectionMode(selectionMode());
        component.setItemDelegate(createItemDelegate(component));
        myDragAndDrop.install(component);
        mySpeedSearch.install(component);
        component.setHorizontalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff);

        // itemEntered is only sent while the viewport is tracking the pointer, and a list does not track by default
        component.setMouseTracking(true);
        component.viewport().setMouseTracking(true);

        component.itemSelectionChanged.connect(this::onItemSelectionChanged);
        component.itemClicked.connect(item -> fireClicked(component.row(item)));
        component.itemDoubleClicked.connect(item -> fireDoubleClicked(component.row(item)));

        destroyPool();
        myItemsPooled = false;

        component.currentRowChanged.connect(row -> layoutPool());

        myModel.addListener(this::onModelChanged);

        rebuild(component);
    }

    protected DesktopQtTextItemDelegate createItemDelegate(QListWidget component) {
        return new DesktopQtTextItemDelegate(component);
    }

    protected abstract QAbstractItemView.SelectionMode selectionMode();

    protected abstract void restoreSelection(QListWidget component);

    protected abstract void syncSelection(QListWidget component);

    protected abstract void selectionChanged(QListWidget component);

    protected abstract boolean isSelectedRow(int row);

    protected void rowActivated(int row) {
    }

    /** the icon of a row is drawn from what the renderer answered, so the rows are asked to render once more */
    @Override
    public void refreshIcons() {
        if (myComponent == null) {
            return;
        }

        rebuild(myComponent);
    }

    protected void rebuild(QListWidget component) {
        myPooledWidthHint = -1;

        myRebuilding = true;
        try {
            if (isPooled()) {
                syncPooledItems(component);
            }

            if (!isPooled()) {
                destroyPool();

                rebuildItems(component);
            }

            if (myVisibleRowCount > 0) {
                updateRowsGeometry(component);
            }

            restoreSelection(component);

            if (myItemsPooled) {
                QListWidgetItem current = component.currentItem();
                if (current != null) {
                    component.scrollToItem(current);
                }
                else {
                    component.scrollToTop();
                }
            }

            for (PooledRow row : myPool) {
                row.myDirty = true;
            }
        }
        finally {
            myRebuilding = false;
        }

        layoutPool();
    }

    protected void rowsChanged() {
    }

    private void onModelChanged(FlatDataModelEvent event) {
        QListWidget component = myComponent;
        if (component == null) {
            return;
        }

        if (!isPooled() || !myItemsPooled || event.getType() == FlatDataModelEvent.Type.RESET) {
            rebuild(component);
            return;
        }

        int from = event.getFromIndex();
        int to = event.getToIndex();
        int span = to - from + 1;
        int count = component.count();
        int size = myModel.getSize();

        boolean consistent = from >= 0 && span > 0 && switch (event.getType()) {
            case ADDED -> count + span == size && from <= count;
            case REMOVED -> count - span == size && to < count;
            case UPDATED -> count == size && to < count;
            case RESET -> false;
        };

        if (!consistent) {
            rebuild(component);
            return;
        }

        myPooledWidthHint = -1;

        rowsChanged();

        myRebuilding = true;
        try {
            switch (event.getType()) {
                case ADDED -> {
                    for (int i = from; i <= to; i++) {
                        QListWidgetItem item = new QListWidgetItem();
                        component.insertItem(i, item);
                        configurePooledItem(component, item, myModel.get(i));
                    }
                }
                case REMOVED -> {
                    for (int i = to; i >= from; i--) {
                        component.takeItem(i);
                    }
                }
                case UPDATED -> {
                    Set<Object> updated = Collections.newSetFromMap(new IdentityHashMap<>());
                    for (int i = from; i <= to; i++) {
                        E element = myModel.get(i);
                        updated.add(element);
                        configurePooledItem(component, component.item(i), element);
                    }

                    for (PooledRow row : myPool) {
                        if (row.myElement != null && updated.contains(row.myElement)) {
                            row.myDirty = true;
                        }
                    }
                }
                default -> {
                }
            }

            syncSelection(component);
        }
        finally {
            myRebuilding = false;
        }

        layoutPool();
    }

    private boolean isPooled() {
        return myComponentRenderer instanceof ReusableComponentItemRenderer<E, ?> && !myPoolUnsupported;
    }

    private void syncPooledItems(QListWidget component) {
        if (!myItemsPooled) {
            component.clear();
            myItemsPooled = true;
        }

        int size = myModel.getSize();
        while (component.count() > size) {
            component.takeItem(component.count() - 1);
        }

        for (int i = 0; i < size; i++) {
            QListWidgetItem item = component.item(i);
            if (item == null) {
                item = new QListWidgetItem();
                component.addItem(item);
            }

            configurePooledItem(component, item, myModel.get(i));
        }
    }

    private void configurePooledItem(QListWidget component, QListWidgetItem item, E element) {
        boolean separator = mySeparatorPredicate.test(element);
        QWidget separatorWidget = component.itemWidget(item);
        boolean hasSeparatorLine = separatorWidget != null;

        if (separator) {
            setItemFlags(item, new Qt.ItemFlags(0));

            String caption = separatorCaption(element);
            if (separatorWidget == null || !caption.equals(separatorWidget.property(SEPARATOR_CAPTION_PROPERTY))) {
                separatorWidget = createSeparator(component, caption);
                component.setItemWidget(item, separatorWidget);
            }
            setItemHeight(item, separatorHeight(separatorWidget));
            return;
        }

        if (hasSeparatorLine) {
            component.removeItemWidget(item);
        }

        setItemFlags(item, defaultItemFlags());
        setItemHeight(item, pooledRowHeight(component, element));
    }

    private Qt.ItemFlags defaultItemFlags() {
        Qt.ItemFlags flags = myDefaultItemFlags;
        if (flags == null) {
            flags = new QListWidgetItem().flags();
            myDefaultItemFlags = flags;
        }
        return flags;
    }

    private static void setItemFlags(QListWidgetItem item, Qt.ItemFlags flags) {
        if (item.flags().value() != flags.value()) {
            item.setFlags(flags);
        }
    }

    private static void setItemHeight(QListWidgetItem item, int height) {
        QSize hint = item.sizeHint();
        if (hint.width() != 0 || hint.height() != height) {
            item.setSizeHint(new QSize(0, height));
        }
    }

    private int pooledRowHeight(QListWidget component, E element) {
        Function<E, Length> heightGetter = myItemHeightGetter;
        if (heightGetter != null) {
            return DesktopQtLength.toPixels(component, heightGetter.apply(element));
        }

        if (myPooledRowHeight > 0) {
            return myPooledRowHeight;
        }

        int height = 0;
        PooledRow measure = measureRow(component);
        if (measure != null) {
            bindPooledRow(measure, element, false);
            measure.myWidget.ensurePolished();
            height = measure.myWidget.sizeHint().height();
        }

        if (height <= 0) {
            return component.fontMetrics().height() + 4;
        }

        int padded = height + 2 * DesktopQtSpace.toPixels(Space.X_SMALL);
        int iconRow = Image.DEFAULT_ICON_SIZE + 2 * DesktopQtSpace.toPixels(Space.SMALL);
        height = Math.max(padded, iconRow);

        myPooledRowHeight = height;
        return height;
    }

    private int pooledWidthHint(QListWidget component) {
        if (myPooledWidthHint >= 0) {
            return myPooledWidthHint;
        }

        int width = 0;
        PooledRow measure = measureRow(component);
        if (measure != null) {
            int limit = Math.min(myModel.getSize(), ourMaxMeasuredRows);
            for (int i = 0; i < limit; i++) {
                E element = myModel.get(i);
                if (mySeparatorPredicate.test(element)) {
                    continue;
                }

                bindPooledRow(measure, element, false);
                measure.myWidget.ensurePolished();
                width = Math.max(width, measure.myWidget.sizeHint().width());
            }
        }

        myPooledWidthHint = width;
        return width;
    }

    private @Nullable PooledRow measureRow(QListWidget component) {
        PooledRow measure = myMeasureRow;
        if (measure == null) {
            measure = createPooledRow(component);
            myMeasureRow = measure;
        }
        return measure;
    }

    @SuppressWarnings("unchecked")
    private @Nullable PooledRow createPooledRow(QListWidget component) {
        if (!(myComponentRenderer instanceof ReusableComponentItemRenderer<E, ?> renderer)) {
            return null;
        }

        Component rendered = renderer.createComponent();
        if (!(rendered instanceof QtComponentDelegate<?> delegate)) {
            myPoolUnsupported = true;
            return null;
        }

        delegate.setParent(this);
        delegate.bind(component.viewport(), null);

        QWidget widget = delegate.toQtComponent();
        if (widget == null) {
            myPoolUnsupported = true;
            return null;
        }

        widget.setAttribute(Qt.WidgetAttribute.WA_TransparentForMouseEvents, true);
        widget.hide();

        return new PooledRow(rendered, widget);
    }

    @SuppressWarnings("unchecked")
    private void bindPooledRow(PooledRow row, E element, boolean selected) {
        if (myComponentRenderer instanceof ReusableComponentItemRenderer<E, ?> renderer) {
            ((ReusableComponentItemRenderer<E, Component>) renderer).bind(row.myRendered, RenderItem.of(element, selected));
        }
    }

    private void destroyPool() {
        for (PooledRow row : myPool) {
            disposePooledRow(row);
        }
        myPool.clear();

        PooledRow measure = myMeasureRow;
        if (measure != null) {
            disposePooledRow(measure);
            myMeasureRow = null;
        }

        myPooledRowHeight = -1;
        myPooledWidthHint = -1;
    }

    private void disposePooledRow(PooledRow row) {
        if (row.myRendered instanceof QtComponentDelegate<?> delegate) {
            delegate.setParent(null);
        }
    }

    @SuppressWarnings("unchecked")
    protected void layoutPool() {
        QListWidget component = myComponent;
        if (component == null || component.isDisposed() || !myItemsPooled || !isPooled() || myLayingOutPool || myRebuilding) {
            return;
        }

        int count = component.count();
        if (count != myModel.getSize()) {
            return;
        }

        myPool.removeIf(pooled -> pooled.myWidget.isDisposed());

        myLayingOutPool = true;
        try {
            QWidget viewport = component.viewport();
            int viewportWidth = viewport.width();
            int viewportHeight = viewport.height();

            int first = 0;
            QModelIndex top = component.indexAt(new QPoint(0, 0));
            if (top != null && top.isValid()) {
                first = top.row();
            }

            List<Integer> rows = new ArrayList<>();
            List<QRect> rects = new ArrayList<>();
            for (int row = first; row < count; row++) {
                QRect rect = component.visualItemRect(component.item(row));
                if (rect.top() >= viewportHeight) {
                    break;
                }

                if (rect.bottom() < 0 || mySeparatorPredicate.test(myModel.get(row))) {
                    continue;
                }

                rows.add(row);
                rects.add(rect);
            }

            Map<Object, PooledRow> byElement = new IdentityHashMap<>();
            for (PooledRow pooled : myPool) {
                if (pooled.myElement != null) {
                    byElement.put(pooled.myElement, pooled);
                }
            }

            PooledRow[] chosen = new PooledRow[rows.size()];
            Set<PooledRow> used = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0; i < rows.size(); i++) {
                PooledRow pooled = byElement.get(myModel.get(rows.get(i)));
                if (pooled != null && used.add(pooled)) {
                    chosen[i] = pooled;
                }
            }

            Deque<PooledRow> free = new ArrayDeque<>();
            for (PooledRow pooled : myPool) {
                if (!used.contains(pooled)) {
                    free.add(pooled);
                }
            }

            for (int i = 0; i < rows.size(); i++) {
                if (chosen[i] != null) {
                    continue;
                }

                PooledRow pooled = free.poll();
                if (pooled == null) {
                    pooled = createPooledRow(component);
                    if (pooled == null) {
                        break;
                    }
                    myPool.add(pooled);
                }

                pooled.myDirty = true;
                chosen[i] = pooled;
            }

            for (int i = 0; i < rows.size(); i++) {
                PooledRow pooled = chosen[i];
                if (pooled == null) {
                    continue;
                }

                int row = rows.get(i);
                E element = myModel.get(row);
                boolean selected = isSelectedRow(row);
                if (pooled.myDirty || pooled.myElement != element || pooled.mySelected != selected) {
                    bindPooledRow(pooled, element, selected);
                    pooled.myElement = element;
                    pooled.mySelected = selected;
                    pooled.myDirty = false;
                }

                QRect rect = rects.get(i);
                pooled.myWidget.setGeometry(rect.x(), rect.y(), Math.max(viewportWidth - rect.x(), rect.width()), rect.height());
                if (pooled.myWidget.isHidden()) {
                    pooled.myWidget.show();
                }
            }

            for (PooledRow pooled : free) {
                pooled.myElement = null;
                if (!pooled.myWidget.isHidden()) {
                    pooled.myWidget.hide();
                }
            }
        }
        finally {
            myLayingOutPool = false;
        }

        if (myPoolUnsupported) {
            rebuild(component);
        }
    }

    protected int firstSelectableRow() {
        for (int i = 0; i < myModel.getSize(); i++) {
            if (!mySeparatorPredicate.test(myModel.get(i))) {
                return i;
            }
        }

        return -1;
    }

    private void rebuildItems(QListWidget component) {
        component.clear();
        myItemsPooled = false;

        for (int i = 0; i < myModel.getSize(); i++) {
            E element = myModel.get(i);

            if (mySeparatorPredicate.test(element)) {
                addSeparatorItem(component, element);
                continue;
            }

            if (myComponentRenderer != null) {
                addRenderedItem(component, element, i);
                continue;
            }

            component.addItem(createItem(element, i));
        }
    }

    private void addSeparatorItem(QListWidget component, E element) {
        QWidget separator = createSeparator(component, separatorCaption(element));

        QListWidgetItem item = new QListWidgetItem();
        item.setFlags(Qt.ItemFlag.NoItemFlags);
        // a hint of a negative width is not a valid size and qt drops it whole, height and all
        item.setSizeHint(new QSize(0, separatorHeight(separator)));

        component.addItem(item);

        // the row widget only exists once the row does, so it cannot be handed to the item before it is added
        component.setItemWidget(item, separator);
    }

    private String separatorCaption(E element) {
        Function<E, LocalizeValue> caption = mySeparatorCaption;
        if (caption != null) {
            return caption.apply(element).get();
        }
        if (myComponentRenderer != null) {
            return "";
        }
        return PlainTextPresentation.textOf(presentation -> myRenderer.render(presentation, RenderItem.of(element, false))).get().trim();
    }

    private static QWidget createSeparator(QListWidget component, String caption) {
        QFrame line = new QFrame();
        line.setFrameShape(QFrame.Shape.HLine);
        line.setFrameShadow(QFrame.Shadow.Sunken);

        if (caption.isEmpty()) {
            line.setParent(component);
            line.setProperty(SEPARATOR_CAPTION_PROPERTY, caption);
            return line;
        }

        QLabel label = new QLabel(caption);
        label.setForegroundRole(QPalette.ColorRole.PlaceholderText);
        QFont font = label.font();
        font.setPointSizeF(font.pointSizeF() * ourSeparatorCaptionScale);
        label.setFont(font);

        QWidget separator = new QWidget(component);
        separator.setAttribute(Qt.WidgetAttribute.WA_TransparentForMouseEvents, true);
        separator.setProperty(SEPARATOR_CAPTION_PROPERTY, caption);

        QHBoxLayout layout = new QHBoxLayout(separator);
        layout.setContentsMargins(ourSeparatorCaptionInset, ourSeparatorCaptionPadding, ourSeparatorCaptionInset, 0);
        layout.setSpacing(ourSeparatorCaptionInset);
        layout.addWidget(label);
        layout.addWidget(line, 1);
        return separator;
    }

    private static int separatorHeight(QWidget separator) {
        return Math.max(ourSeparatorHeight, separator.sizeHint().height());
    }

    /**
     * A row drawn by a component of its own rather than by a text and an icon - what the plugin list is built of.
     * The component is asked for one row at a time and each answer is a component of its own, so unlike the reuse
     * the api allows for it cannot be bound again for the next row.
     */
    private void addRenderedItem(QListWidget component, E element, int index) {
        ComponentItemRenderer<E> renderer = myComponentRenderer;
        if (renderer == null) {
            return;
        }

        Component rendered = renderer.render(RenderItem.of(element, isSelectedRow(index)));
        if (!(rendered instanceof QtComponentDelegate<?> delegate)) {
            return;
        }

        QListWidgetItem item = new QListWidgetItem();

        component.addItem(item);

        delegate.setParent(this);
        delegate.bind(component, null);

        QWidget widget = delegate.toQtComponent();
        if (widget == null) {
            return;
        }

        Function<E, Length> heightGetter = myItemHeightGetter;
        int height = heightGetter != null ? DesktopQtLength.toPixels(widget, heightGetter.apply(element)) : widget.sizeHint().height();
        item.setSizeHint(new QSize(0, height));

        component.setItemWidget(item, widget);
    }

    private QListWidgetItem createItem(E element, int index) {
        DesktopQtTextItemPresentation presentation = new DesktopQtTextItemPresentation();

        myRenderer.render(presentation, RenderItem.of(element, isSelectedRow(index)));

        QListWidgetItem item = new QListWidgetItem(presentation.toString());

        DesktopQtTextItemDelegate.bind(item, presentation);

        ColorValue background = presentation.getBackgroundColor();
        if (background != null) {
            item.setBackground(DesktopQtTextItemDelegate.toBrush(background));
        }

        Image image = presentation.getImage();
        if (image instanceof DesktopQtImage qtImage) {
            item.setIcon(qtImage.toQIcon());
        }

        Function<E, Length> heightGetter = myItemHeightGetter;
        if (heightGetter != null) {
            item.setSizeHint(new QSize(0, DesktopQtLength.toPixels(toQtComponent(), heightGetter.apply(element))));
        }

        return item;
    }

    private void onItemSelectionChanged() {
        QListWidget component = myComponent;
        if (myRebuilding || component == null) {
            return;
        }

        selectionChanged(component);
    }

    private void fireClicked(int row) {
        fireClicked(row, null);
    }

    private void fireClicked(int row, @Nullable QKeyEvent keyEvent) {
        E value = valueAt(row);
        if (value == null) {
            return;
        }

        rowActivated(row);

        QMouseEvent clickEvent = myClickEvent;

        InputDetails inputDetails;
        if (keyEvent != null) {
            inputDetails = DesktopQtInputDetails.keyboard(myComponent, keyEvent);
        }
        else if (clickEvent != null) {
            inputDetails = DesktopQtInputDetails.mouse(myComponent, clickEvent);
        }
        else {
            inputDetails = DesktopQtInputDetails.mouseAtCursor(myComponent);
        }

        getListenerDispatcher(ClickEvent.class).onEvent(new ClickEvent(this, inputDetails));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void fireDoubleClicked(int row) {
        E value = valueAt(row);
        if (value == null) {
            return;
        }

        rowActivated(row);

        getListenerDispatcher(ListDoubleClickEvent.class)
            .onEvent(new ListDoubleClickEvent(this, value, DesktopQtCurrentInput.current(myComponent)));
    }

    /**
     * The value of a row, or {@code null} when the row stands between the others rather than being one.
     */
    protected @Nullable E valueAt(int row) {
        if (row < 0 || row >= myModel.getSize()) {
            return null;
        }

        E element = myModel.get(row);

        return mySeparatorPredicate.test(element) ? null : element;
    }

    private List<E> searchableItems() {
        List<E> items = new ArrayList<>(myModel.getSize());
        for (int i = 0; i < myModel.getSize(); i++) {
            E item = myModel.get(i);
            if (!mySeparatorPredicate.test(item)) {
                items.add(item);
            }
        }
        return items;
    }

    private @Nullable E currentValue() {
        QListWidget component = myComponent;
        return component == null || component.isDisposed() ? null : valueAt(component.currentRow());
    }

    private void selectFound(E item) {
        QListWidget component = myComponent;
        int row = myModel.indexOf(item);
        if (component == null || component.isDisposed() || row < 0 || row >= component.count()) {
            return;
        }

        component.setCurrentRow(row, QItemSelectionModel.SelectionFlag.ClearAndSelect);
        component.scrollToItem(component.item(row));
    }

    private void rebuildIfBound() {
        if (myComponent != null) {
            rebuild(myComponent);
        }
    }

    @Override
    public FlatDataModel<E> getDataModel() {
        return myModel;
    }

    @Override
    public void setRenderer(TextItemRenderer<E> renderer) {
        myRenderer = renderer;

        rebuildIfBound();
    }

    @Override
    public void setRenderer(ComponentItemRenderer<E> renderer) {
        destroyPool();
        myPoolUnsupported = false;

        myComponentRenderer = renderer;

        rebuildIfBound();
    }

    @Override
    public void isSeparator(Predicate<E> predicate) {
        mySeparatorPredicate = predicate;

        rebuildIfBound();
    }

    @Override
    public void setSeparatorCaption(Function<E, LocalizeValue> caption) {
        mySeparatorCaption = caption;

        rebuildIfBound();
    }

    @Override
    public void setPlaceholder(LocalizeValue text) {
        myPlaceholder = text;

        QListWidget widget = toQtComponent();
        if (widget != null) {
            widget.viewport().update();
        }
    }

    @Override
    public void setSpeedSearchConverter(@Nullable Function<E, String> converter) {
        mySpeedSearch.setConverter(converter);
    }

    @Override
    public @Nullable String getSpeedSearchText() {
        return mySpeedSearch.getText();
    }

    @Override
    public void setVisibleRowCount(int count) {
        if (myVisibleRowCount == count) {
            return;
        }
        myVisibleRowCount = count;
        if (myComponent != null) {
            updateRowsGeometry(myComponent);
        }
    }

    private static void updateRowsGeometry(QListWidget component) {
        component.updateGeometry();

        // a scroll area takes its size from the list, and is not told that the list has another one
        QWidget viewport = component.parentWidget();
        if (viewport != null && viewport.parentWidget() instanceof QScrollArea scrollArea) {
            scrollArea.updateGeometry();
        }
    }

    @Override
    public void setItemHeightGetter(@Nullable Function<E, Length> getter) {
        myItemHeightGetter = getter;
        myPooledRowHeight = -1;

        rebuildIfBound();
    }

    @Override
    public void setTransferHandler(@Nullable TransferHandler<E> handler) {
        myTransferHandler = handler;
        myDragAndDrop.setHandler(handler, myComponent);
    }

    @Override
    public @Nullable TransferHandler<E> getTransferHandler() {
        return myTransferHandler;
    }

    @Override
    public List<E> getTransferItems() {
        QListWidget component = myComponent;
        if (component == null || component.isDisposed()) {
            return List.of();
        }

        List<Integer> rows = new ArrayList<>();
        for (QListWidgetItem item : component.selectedItems()) {
            rows.add(component.row(item));
        }
        Collections.sort(rows);

        List<E> items = new ArrayList<>(rows.size());
        for (int row : rows) {
            E value = valueAt(row);
            if (value != null) {
                items.add(value);
            }
        }
        return items;
    }

    @Override
    public @Nullable DesktopQtDrop<E> resolveDrop(QPoint position) {
        QListWidget component = myComponent;
        if (component == null || component.isDisposed()) {
            return null;
        }

        QListWidgetItem item = component.itemAt(position);
        if (item == null) {
            for (int row = component.count() - 1; row >= 0; row--) {
                E value = valueAt(row);
                if (value != null) {
                    QRect rect = component.visualItemRect(component.item(row));
                    QRect indicator = DesktopQtDragAndDropSupport.lineBelow(rect);
                    return new DesktopQtDrop<>(value, DragAndDropTransferHandler.DropPosition.BELOW, indicator);
                }
            }
            return null;
        }

        E value = valueAt(component.row(item));
        if (value == null) {
            return null;
        }

        QRect rect = component.visualItemRect(item);
        DragAndDropTransferHandler.DropPosition dropPosition = DesktopQtDragAndDropSupport.positionOf(rect, position);
        return switch (dropPosition) {
            case ABOVE -> new DesktopQtDrop<>(value, dropPosition, DesktopQtDragAndDropSupport.lineAbove(rect));
            case BELOW -> new DesktopQtDrop<>(value, dropPosition, DesktopQtDragAndDropSupport.lineBelow(rect));
            case INTO -> new DesktopQtDrop<>(value, dropPosition, rect);
        };
    }
}

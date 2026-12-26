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

import consulo.desktop.qt.ui.impl.avatar.DesktopQtAvatarImpl;
import consulo.desktop.qt.ui.impl.badge.DesktopQtBadgeImpl;
import consulo.desktop.qt.ui.impl.breadcrumbs.DesktopQtBreadcrumbsImpl;
import consulo.desktop.qt.ui.impl.chart.DesktopQtFlameGraphImpl;
import consulo.desktop.qt.ui.impl.chart.DesktopQtStateChartImpl;
import consulo.desktop.qt.ui.impl.chart.DesktopQtStopwatchTimer;
import consulo.desktop.qt.ui.impl.chart.DesktopQtTimeSeriesChartImpl;
import consulo.ui.chart.ChartUnit;
import consulo.ui.chart.FlameGraph;
import consulo.ui.chart.FlameGraphModel;
import consulo.ui.chart.StateChart;
import consulo.ui.chart.TimeAxis;
import consulo.ui.chart.TimeSeriesChart;
import consulo.ui.ex.KeyStrokeBox;
import consulo.ui.ex.MouseShortcutBox;
import consulo.ui.impl.chart.TimeAxisImpl;
import consulo.ui.graph.Graph;
import consulo.ui.graph.GraphModel;
import consulo.ui.event.ModalityStateListener;
import consulo.ui.RadioGroup;
import consulo.application.impl.internal.LaterInvocator;
import consulo.application.impl.internal.ModalityStateImpl;
import consulo.desktop.qt.ui.impl.graph.DesktopQtGraphImpl;
import consulo.desktop.qt.ui.impl.image.viewer.DesktopQtImageViewerImpl;
import consulo.ui.image.viewer.ImageViewer;
import consulo.desktop.qt.ui.impl.base.DesktopQtShowNotifier;
import consulo.desktop.qt.ui.impl.font.DesktopQtFontManagerImpl;
import consulo.desktop.qt.ui.impl.htmlView.DesktopQtHtmlViewImpl;
import consulo.desktop.qt.ui.impl.image.*;
import consulo.desktop.qt.ui.impl.layout.*;
import consulo.desktop.qt.ui.impl.messageList.DesktopQtMessageInputImpl;
import consulo.desktop.qt.ui.impl.messageList.DesktopQtMessageListImpl;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.*;
import consulo.ui.messageList.MessageInput;
import consulo.ui.messageList.MessageList;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.font.FontManager;
import consulo.ui.grid.DataGrid;
import consulo.ui.grid.DataGridAppearance;
import consulo.ui.grid.GridColumn;
import consulo.ui.grid.GridDataHookUp;
import consulo.ui.grid.GridRow;
import consulo.ui.image.EmptyImage;
import consulo.ui.image.IconLibraryManager;
import consulo.ui.image.Image;
import consulo.ui.image.ImageKey;
import consulo.ui.image.ImageState;
import consulo.ui.image.canvas.Canvas2D;
import consulo.ui.impl.DummyTaskBarImpl;
import consulo.ui.impl.model.FlatDataModelImpl;
import consulo.ui.ex.ComboBoxWithCustomPopup;
import consulo.ui.ex.internal.MemoryIndicator;
import consulo.ui.ex.internal.UIInternalEx;
import consulo.ui.internal.UIInternal;
import consulo.ui.layout.*;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.style.StyleManager;
import consulo.ui.ex.impl.internal.UnifiedAlertImpl;
import consulo.ui.event.ComponentEvent;
import consulo.ui.event.details.InputDetails;
import io.qt.core.QPoint;
import io.qt.widgets.QApplication;
import io.qt.widgets.QWidget;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import consulo.desktop.qt.ui.impl.messagebox.DesktopQtMessageBoxBuilderImpl;
import consulo.desktop.qt.ui.impl.messagebox.DesktopQtInputBoxBuilderImpl;
import consulo.ui.ex.impl.internal.UnifiedInputBoxBuilderImpl;
import consulo.ui.layout.Layout;
import java.util.ArrayList;

/**
 * @author VISTALL
 * @since 2026-08-16
 */
public class DesktopQtUIInternalImpl extends UIInternal implements UIInternalEx {

    private final TaskBar myTaskBar = new DummyTaskBarImpl();

    @Override
    public TaskBar _TaskBar_get() {
        return myTaskBar;
    }

    @Override
    public IconLibraryManager _IconLibraryManager_get() {
        return DesktopQtIconLibraryManager.INSTANCE;
    }

    @Override
    public ImageKey _ImageKey_of(String groupId, String imageId, int width, int height) {
        return new DesktopQtImageKeyImpl(groupId, imageId, width, height);
    }

    @Override
    public CheckBox _Components_checkBox() {
        return new DesktopQtCheckBoxImpl();
    }

    @Override
    public TriStateCheckBox _Components_triStateCheckBox() {
        return new DesktopQtTriStateCheckBoxImpl();
    }

    @Override
    public ToggleSwitch _Components_toggleSwitch(boolean selected) {
        return new DesktopQtToggleSwitchImpl(selected);
    }

    @Override
    public IntSlider _Components_intSlider(int min, int max, int value) {
        return new DesktopQtIntSliderImpl(min, max, value);
    }

    @Override
    public AdvancedLabel _Components_advancedLabel() {
        return new DesktopQtAdvancedLabelImpl();
    }

    @Override
    public DatePicker _Components_datePicker(@Nullable String datePattern) {
        return new DesktopQtDatePickerImpl(datePattern);
    }

    @Override
    public ColorPickerBuilder _ColorPicker_create() {
        return new DesktopQtColorPickerBuilderImpl();
    }

    @Override
    public <T> Table<T> _Table_create(FlatDataModel<T> model) {
        return new DesktopQtTableImpl<>(model);
    }

    @Override
    @RequiredUIAccess
    public DataGrid _DataGrid_create(GridDataHookUp<GridRow, GridColumn> hookUp, BiConsumer<DataGrid, DataGridAppearance> configurator) {
        return new DesktopQtDataGridImpl(hookUp, configurator);
    }

    @Override
    public DockLayout _Layouts_dock(Space gapInPixels) {
        return new DesktopQtDockLayoutImpl(gapInPixels);
    }

    @Override
    public WrappedLayout _Layouts_wrapped() {
        return new DesktopQtWrappedLayoutImpl();
    }

    @Override
    public VerticalLayout _Layouts_vertical(Space vGap) {
        return new DesktopQtVerticalLayoutImpl(vGap);
    }

    @Override
    public VerticalLayout _Layouts_vertical(Space vGap, HorizontalAlignment alignment) {
        return new DesktopQtVerticalLayoutImpl(vGap, alignment);
    }

    @Override
    public VerticalLayout _Layouts_vertical(Space vGap, HorizontalAlignment alignment, VerticalAlignment verticalAlignment) {
        return new DesktopQtVerticalLayoutImpl(vGap, alignment, verticalAlignment);
    }

    @Override
    public SwipeLayout _Layouts_swipe() {
        return new DesktopQtSwipeLayoutImpl();
    }

    @Override
    public Component _Components_editorSkeleton() {
        return new DesktopQtEditorSkeletonImpl();
    }

    @Override
    public PlaceholderLayout _Layouts_placeholder() {
        return new DesktopQtPlaceholderLayoutImpl();
    }

    @Override
    public TwoComponentSplitLayout _TwoComponentSplitLayout_create(SplitLayoutPosition position) {
        return new DesktopQtTwoComponentSplitLayoutImpl(position);
    }

    @Override
    public ThreeComponentSplitLayout _ThreeComponentSplitLayout_create(SplitLayoutPosition position) {
        return new DesktopQtThreeComponentSplitLayoutImpl(position);
    }

    @Override
    public TabbedLayout _Layouts_tabbed(StaticPosition tabPosition) {
        return new DesktopQtTabbedLayoutImpl(tabPosition);
    }

    @Override
    public LabeledLayout _Layouts_labeled(LocalizeValue label) {
        return new DesktopQtLabeledLayoutImpl(label);
    }

    @Override
    public TableLayout _Layouts_table(StaticPosition fillOption) {
        return new DesktopQtTableLayoutImpl(fillOption);
    }

    @Override
    public TileLayout _Layouts_tile(Length minTileWidth, Space gap) {
        return new DesktopQtTileLayoutImpl(minTileWidth, gap);
    }

    @Override
    public FlowLayout _Layouts_flow(Space gap) {
        return new DesktopQtFlowLayoutImpl(gap);
    }

    @Override
    public ScrollableLayout _ScrollLayout_create(Component component, ScrollableLayoutOptions options) {
        return new DesktopQtScrollableLayoutImpl(component, options);
    }

    @Override
    public <L extends Layout> LoadingLayout<L> _Layouts_LoadingLayout(L innerLayout, Disposable parent) {
        return new DesktopQtLoadingLayoutImpl<>(innerLayout, parent);
    }

    @Override
    public HorizontalLayout _Layouts_horizontal(Space gapInPixels) {
        return new DesktopQtHorizontalLayoutImpl(gapInPixels);
    }

    @Override
    public Label _Components_label(LocalizeValue text, LabelOptions options) {
        return new DesktopQtLabelImpl(text, options.getHorizontalAlignment());
    }

    @Override
    public HtmlLabel _Components_htmlLabel(LocalizeValue html, LabelOptions options) {
        return new DesktopQtHtmlLabelImpl(html);
    }

    @Override
    public <E> Graph<E> _Components_graph(GraphModel<E> model) {
        return new DesktopQtGraphImpl<>(model);
    }

    @Override
    public TimeAxis _Chart_timeAxis(Instant dataStart) {
        return new TimeAxisImpl(new DesktopQtStopwatchTimer(), dataStart);
    }

    @Override
    public TimeSeriesChart _Components_timeSeriesChart(TimeAxis axis, ChartUnit unit) {
        return new DesktopQtTimeSeriesChartImpl(axis, unit);
    }

    @Override
    public <S> StateChart<S> _Components_stateChart(TimeAxis axis) {
        return new DesktopQtStateChartImpl<>(axis);
    }

    @Override
    public <E> FlameGraph<E> _Components_flameGraph(FlameGraphModel<E> model) {
        return new DesktopQtFlameGraphImpl<>(model);
    }

    @Override
    public ImageViewer _Components_imageViewer() {
        return new DesktopQtImageViewerImpl();
    }

    @Override
    public HtmlView _Components_htmlView() {
        return new DesktopQtHtmlViewImpl();
    }

    @Override
    public <E> ComboBox<E> _Components_comboBox(FlatDataModel<E> model) {
        return new DesktopQtComboBoxImpl<>(model);
    }

    @Override
    public <E> MultiSelectComboBox<E> _Components_multiSelectComboBox(FlatDataModel<E> model) {
        return new DesktopQtMultiSelectComboBoxImpl<>(model);
    }

    @Override
    public <E> ComboBoxWithCustomPopup<E> _Components_comboBoxWithCustomPopup(FlatDataModel<E> model) {
        return new DesktopQtComboBoxWithCustomPopupImpl<>(model);
    }

    @Override
    public <E> ListBox<E> _Components_popupListBox(FlatDataModel<E> model) {
        return new DesktopQtPopupListBoxImpl<>(model);
    }

    @Override
    public <E> Tree<E> _Components_popupTree(TreeModel<E> model) {
        return new DesktopQtPopupTreeImpl<>(model);
    }

    @Override
    public TextBox _Components_textBox(String text) {
        return new DesktopQtTextBoxImpl(text);
    }

    @Override
    public TextArea _Components_textArea(String text) {
        return new DesktopQtTextAreaImpl(text);
    }

    @Override
    public PasswordBox _Components_passwordBox(String password) {
        return new DesktopQtPasswordBoxImpl(password);
    }

    @Override
    public TextBoxWithHistory _Components_textBoxWithHistory(String text) {
        return new DesktopQtTextBoxWithHistoryImpl(text);
    }

    @Override
    public ProgressBar _Components_progressBar() {
        return new DesktopQtProgressBarImpl();
    }

    @Override
    @RequiredUIAccess
    public DelayedAction _DelayedAction_start(ComponentEvent<?> anchor) {
        InputDetails details = anchor.getInputDetails();

        return DesktopQtDelayedAction.start(new QPoint(details.getXOnScreen(), details.getYOnScreen()));
    }

    @Override
    @RequiredUIAccess
    public DelayedAction _DelayedAction_start(Component target, int relativeX, int relativeY) {
        QWidget widget = target instanceof QtComponentDelegate<?> delegate ? delegate.toQtComponent() : null;
        if (widget == null || widget.isDisposed()) {
            return super._DelayedAction_start(target, relativeX, relativeY);
        }

        return DesktopQtDelayedAction.start(widget.mapToGlobal(new QPoint(relativeX, relativeY)));
    }

    @Override
    public IntBox _Components_intBox(int value) {
        return new DesktopQtIntBoxImpl(value);
    }

    @Override
    public <E> ListBox<E> _Components_listBox(FlatDataModel<E> model) {
        return new DesktopQtListBoxImpl<>(model);
    }

    @Override
    public <E> MultiSelectListBox<E> _Components_multiSelectListBox(FlatDataModel<E> model) {
        return new DesktopQtMultiSelectListBoxImpl<>(model);
    }

    @Override
    public RadioButton _Components_radioButton(LocalizeValue text, boolean selected) {
        return new DesktopQtRadioButtonImpl(text, selected);
    }

    @Override
    public Button _Components_button(LocalizeValue text) {
        return new DesktopQtButtonImpl(text);
    }

    @Override
    public OptionButton _Components_optionButton(LocalizeValue text) {
        return new DesktopQtOptionButtonImpl(text);
    }

    @Override
    public ToggleButton _Components_toggleButton(LocalizeValue text) {
        return new DesktopQtToggleButtonImpl(text);
    }

    @Override
    public Hyperlink _Components_hyperlink(LocalizeValue text) {
        return new DesktopQtHyperlinkImpl(text);
    }

    @Override
    public ImageBox _Components_imageBox(Image image) {
        return new DesktopQtImageBoxImpl(image);
    }

    @Override
    public ColorBox _Components_colorBox(@Nullable ColorValue colorValue) {
        return new DesktopQtColorBoxImpl(colorValue);
    }

    @Override
    public FontBox _Components_fontBox() {
        return new DesktopQtFontBoxImpl();
    }

    @Override
    public Image _Image_fromUrl(URL url) throws IOException {
        return DesktopQtBytesImageImpl.fromUrl(url);
    }

    /**
     * Without this a plugin icon - the only image the platform hands over as bytes rather than by an id - threw
     * out of {@link Image#fromStream}, and every plugin was drawn with the stand-in icon of the caller.
     */
    @Override
    public Image _Image_fromStream(Image.ImageType imageType, InputStream stream) throws IOException {
        return DesktopQtBytesImageImpl.create(imageType, stream.readAllBytes());
    }

    @Override
    public Image _Image_lazy(Supplier<Image> imageSupplier) {
        return new DesktopQtLazyImageImpl(imageSupplier);
    }

    @Override
    public Image _Image_deferred(Image base, Supplier<Image> imageSupplier) {
        return new DesktopQtDeferredImageImpl(base, imageSupplier);
    }

    @Override
    public <S> Image _Image_stated(ImageState<S> state, Function<S, Image> funcCall) {
        return new DesktopQtStatedImageImpl<>(state, funcCall);
    }

    @Override
    public Image _Image_busy(int widthAndHeight) {
        return DesktopQtBusyImageImpl.of(widthAndHeight, widthAndHeight);
    }

    @Override
    public Image _ImageEffects_layered(Image[] images) {
        return new DesktopQtLayeredImageImpl(images);
    }

    @Override
    public Image _ImageEffects_transparent(Image original, float alpha) {
        return new DesktopQtTransparentImageImpl(original, alpha);
    }

    @Override
    public Image _ImageEffects_grayed(Image original) {
        if (original instanceof DesktopQtGrayedImageImpl) {
            return original;
        }
        if (original instanceof DesktopQtBlinkingImageImpl blinking) {
            return _ImageEffects_grayed(blinking.getOriginal());
        }
        return new DesktopQtGrayedImageImpl(original);
    }

    @Override
    public Image _ImageEffects_blinking(Image original) {
        if (original instanceof DesktopQtBusyImageImpl || original instanceof DesktopQtBlinkingImageImpl) {
            return original;
        }
        return new DesktopQtBlinkingImageImpl(original);
    }

    @Override
    public Image _ImageEffects_appendRight(Image i0, Image i1) {
        return new DesktopQtAppendImageImpl(i0, i1);
    }

    @Override
    public EmptyImage _ImageEffects_empty(int width, int height) {
        return new DesktopQtEmptyImageImpl(width, height);
    }

    @Override
    public Image _ImageEffects_canvas(int width, int height, Consumer<Canvas2D> consumer) {
        return new DesktopQtCanvasImageImpl(width, height, consumer);
    }

    @Override
    public Image _ImageEffects_withText(Image baseImage, String text) {
        return new DesktopQtTextImageImpl(baseImage, text);
    }

    @Override
    public Image _ImageEffects_colorize(Image baseImage, ColorValue colorValue) {
        return new DesktopQtColorizeImageImpl(baseImage, colorValue);
    }

    @Override
    public Image _ImageEffects_resize(Image original, int width, int height) {
        if (original instanceof DesktopQtBusyImageImpl) {
            return DesktopQtBusyImageImpl.of(width, height);
        }
        if (original instanceof DesktopQtBlinkingImageImpl blinking) {
            return _ImageEffects_blinking(_ImageEffects_resize(blinking.getOriginal(), width, height));
        }
        return new DesktopQtResizeImageImpl(original, width, height);
    }

    @Override
    public Menu _Menu_create(LocalizeValue text) {
        return new DesktopQtMenuImpl(text);
    }

    @Override
    public PopupMenu _PopupMenu_create(Component target) {
        return new DesktopQtPopupMenuImpl(target);
    }

    @Override
    public MenuItem _MenuItem_create(LocalizeValue text) {
        return new DesktopQtMenuItemImpl(text);
    }

    @Override
    public MenuSeparator _MenuSeparator_create() {
        return new DesktopQtMenuSeparatorImpl();
    }

    @Override
    public Separator _Separator_create(SeparatorStyle style) {
        return new DesktopQtSeparatorImpl(style);
    }


    @Override
    public MenuBar _MenuItems_menuBar() {
        return new DesktopQtMenuBar();
    }

    @Override
    public StyleManager _StyleManager_get() {
        if (!DesktopQtUIAccess.THREAD_NAME.equals(Thread.currentThread().getName())) {
            Objects.requireNonNull(DesktopQtUIAccess.INSTANCE);
        }
        return DesktopQtStyleManagerImpl.INSTANCE;
    }

    @Override
    public FontManager _FontManager_get() {
        return DesktopQtFontManagerImpl.INSTANCE;
    }

    @Override
    public FocusManager _FocusManager_get() {
        return DesktopQtFocusManagerImpl.INSTANCE;
    }

    @Override
    public Window _Window_create(String title, WindowOptions options) {
        return new DesktopQtWindowImpl(title, options);
    }

    @Override
    @RequiredUIAccess
    public LightPopup _LightPopup_create(PopupOptions options) {
        return new DesktopQtLightPopupImpl(options);
    }

    @Override
    @RequiredUIAccess
    public HeavyPopup _HeavyPopup_create(PopupOptions options) {
        return new DesktopQtHeavyPopupImpl(options);
    }

    @Override
    public @Nullable Window _Window_getActiveWindow() {
        QWidget activeWindow = QApplication.activeWindow();
        if (activeWindow != null && TargetQt.from(activeWindow) instanceof Window window) {
            return window;
        }
        return null;
    }

    @Override
    @RequiredUIAccess
    public UIAccess _UIAccess_get() {
        return DesktopQtUIAccess.INSTANCE;
    }

    @Override
    public List<UIAccess> _UIAccess_all() {
        return List.of(DesktopQtUIAccess.INSTANCE);
    }

    @Override
    public boolean _UIAccess_isUIThread() {
        return DesktopQtUIAccess.INSTANCE.isUIThread();
    }

    @Override
    public TextBoxWithExpandAction _Components_textBoxWithExpandAction(
        Image editButtonImage,
        String dialogTitle,
        Function<String, List<String>> parser,
        Function<List<String>, String> joiner
    ) {
        return new DesktopQtTextBoxWithExpandActionImpl(editButtonImage, dialogTitle, parser, joiner);
    }

    @Override
    public TextBoxWithExtensions _Components_textBoxWithExtensions(String text) {
        return new DesktopQtTextBoxWithExtensionsImpl(text);
    }

    @Override
    public FoldoutLayout _Layouts_foldout(LocalizeValue titleValue, Component component, boolean show) {
        return new DesktopQtFoldoutLayoutImpl(titleValue, component, show);
    }

    @Override
    public <E> Tree<E> _Components_tree(E rootValue, TreeModel<E> model, TreeExecutor executor) {
        return new DesktopQtTreeImpl<>(rootValue, model, executor);
    }

    @Override
    public <E> TreeTable<E> _Components_treeTable(@Nullable E rootValue, TreeModel<E> model, TreeExecutor executor) {
        return new DesktopQtTreeTableImpl<>(rootValue, model, executor);
    }

    @Override
    public Card _Components_card() {
        return new DesktopQtCardImpl();
    }

    @Override
    public Badge _Components_badge(LocalizeValue text) {
        return new DesktopQtBadgeImpl(text);
    }

    @Override
    public <E> Breadcrumbs<E> _Components_breadcrumbs() {
        return new DesktopQtBreadcrumbsImpl<>();
    }

    @Override
    public Avatar _Components_avatar(LocalizeValue name, @Nullable Image image) {
        return new DesktopQtAvatarImpl(name, image);
    }

    @Override
    public Toast _Components_toast() {
        return new DesktopQtToastImpl();
    }

    @Override
    public KeyStrokeBox _Components_keyStrokeBox() {
        return new DesktopQtKeyStrokeBoxImpl();
    }

    @Override
    public MouseShortcutBox _Components_mouseShortcutBox(boolean allowDoubleClick) {
        return new DesktopQtMouseShortcutBoxImpl(allowDoubleClick);
    }

    @Override
    public MemoryIndicator _Components_memoryIndicator(LocalizeValue widestText) {
        return new DesktopQtMemoryIndicatorImpl(widestText);
    }

    @Override
    public MessageList _Components_messageList() {
        return new DesktopQtMessageListImpl();
    }

    @Override
    public MessageInput _Components_messageInput() {
        return new DesktopQtMessageInputImpl();
    }

    @Override
    public <E> CheckBoxTree<E> _Components_checkBoxTree(@Nullable E rootValue, TreeModel<E> model, TreeExecutor executor) {
        return new DesktopQtCheckBoxTreeImpl<>(rootValue, model, executor);
    }

    @Override
    public <E> TriStateCheckBoxTree<E> _Components_triStateCheckBoxTree(@Nullable E rootValue, TreeModel<E> model, TreeExecutor executor) {
        return new DesktopQtTriStateCheckBoxTreeImpl<>(rootValue, model, executor);
    }

    @Override
    public <E> CheckBoxTreeTable<E> _Components_checkBoxTreeTable(@Nullable E rootValue, TreeModel<E> model, TreeExecutor executor) {
        return new DesktopQtCheckBoxTreeTableImpl<>(rootValue, model, executor);
    }

    @Override
    public void _ShowNotifier_once(Component component, Runnable action) {
        DesktopQtShowNotifier.once(component, action);
    }

    @RequiredUIAccess
    @Override
    public Spotlight _Spotlight_over(Layout<?> layout) {
        return new DesktopQtSpotlightImpl(layout);
    }

    @Override
    public ModalityState _ModalityState_any() {
        return ModalityStateImpl.ANY;
    }

    @Override
    public ModalityState _ModalityState_nonModal() {
        return ModalityStateImpl.NON_MODAL;
    }

    @Override
    public <T> Alert<T> _Alerts_create() {
        return new UnifiedAlertImpl<>();
    }

    @Override
    public <T> MutableFlatDataModel<T> _FlatDataModel_create(Collection<? extends T> list) {
        return new FlatDataModelImpl<>(list);
    }

    @Override
    public <V> RadioGroup<V> _Components_radioGroup() {
        return new DesktopQtRadioGroupImpl<>();
    }


    @Override
    public <T> MessageBoxBuilder<T> _MessageBox_create() {
        return new DesktopQtMessageBoxBuilderImpl<>();
    }

    @Override
    public InputBoxBuilder<String, TextBox> _InputBox_text() {
        return new DesktopQtInputBoxBuilderImpl<>(DesktopQtInputBoxBuilderImpl.Mode.TEXT, TextBox::create);
    }

    @Override
    public InputBoxBuilder<Integer, IntBox> _InputBox_integer() {
        return new DesktopQtInputBoxBuilderImpl<>(DesktopQtInputBoxBuilderImpl.Mode.INTEGER, IntBox::create);
    }

    @Override
    public <V> InputBoxBuilder<V, ComboBox<V>> _InputBox_items(Collection<? extends V> items) {
        List<V> copy = new ArrayList<>(items);
        return new UnifiedInputBoxBuilderImpl<>(() -> ComboBox.create(copy));
    }

    @Override
    public InputBoxBuilder<String, PasswordBox> _InputBox_password() {
        return new DesktopQtInputBoxBuilderImpl<>(DesktopQtInputBoxBuilderImpl.Mode.PASSWORD, PasswordBox::create);
    }

    @Override
    public void addModalityStateListener(ModalityStateListener listener, Disposable parentDisposable) {
        LaterInvocator.addModalityStateListener(listener, parentDisposable);
    }
}

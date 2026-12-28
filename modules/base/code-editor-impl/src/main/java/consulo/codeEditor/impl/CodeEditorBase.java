// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.codeEditor.impl;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.dumb.DumbAware;
import consulo.application.util.Dumpable;
import consulo.application.util.Queryable;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.*;
import consulo.codeEditor.action.EditorAction;
import consulo.codeEditor.event.*;
import consulo.codeEditor.internal.CodeEditorInternalHelper;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.MarkupModelListener;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.codeEditor.util.EditorUtil;
import consulo.colorScheme.*;
import consulo.colorScheme.internal.FontPreferences;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.colorScheme.internal.ModifiableFontPreferences;
import consulo.dataContext.DataContext;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.disposer.TraceableDisposable;
import consulo.disposer.util.DisposerUtil;
import consulo.document.Document;
import consulo.document.event.DocumentEvent;
import consulo.document.impl.DocumentImpl;
import consulo.document.internal.DocumentEx;
import consulo.document.internal.EditorDocumentPriorities;
import consulo.document.internal.PrioritizedDocumentListener;
import consulo.language.psi.PsiDocumentManager;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.CopyProvider;
import consulo.ui.ex.CutProvider;
import consulo.ui.ex.DeleteProvider;
import consulo.ui.ex.PasteProvider;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.font.Font;
import consulo.ui.font.FontManager;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.Lists;
import consulo.util.collection.SmartList;
import consulo.util.dataholder.Key;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.virtualFileSystem.VirtualFile;
import kava.beans.PropertyChangeListener;
import kava.beans.PropertyChangeSupport;
import org.jspecify.annotations.Nullable;

import javax.swing.JComponent;
import java.awt.*;
import java.awt.event.FocusEvent;
import java.util.*;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Common part from desktop CodeEditor implementation
 */
public abstract class CodeEditorBase extends UserDataHolderBase implements RealEditor, HighlighterClient, Dumpable, Queryable {
    protected class MyColorSchemeDelegate extends DelegateColorScheme {
        private final ModifiableFontPreferences myFontPreferences;
        private final ModifiableFontPreferences myConsoleFontPreferences;
        private final Map<TextAttributesKey, TextAttributes> myOwnAttributes = new HashMap<>();
        private final Map<EditorColorKey, ColorValue> myOwnColors = new HashMap<>();
        private final EditorColorsScheme myCustomGlobalScheme;
        private final FontPreferencesManager myFontPreferencesManager;
        private Map<EditorFontType, consulo.ui.font.Font> myFontsMap;
        private int myMaxFontSize = EditorFontsConstants.getMaxEditorFontSize();
        private int myFontSize = -1;
        private int myConsoleFontSize = -1;
        private String myFaceName;
        private Float myLineSpacing;
        private Boolean myUseLigatures;

        private MyColorSchemeDelegate(@Nullable EditorColorsScheme globalScheme, FontPreferencesManager fontPreferencesManager) {
            super(globalScheme == null ? EditorColorsManager.getInstance().getGlobalScheme() : globalScheme);
            myFontPreferences = fontPreferencesManager.newFontPreferences();
            myConsoleFontPreferences = fontPreferencesManager.newFontPreferences();
            myCustomGlobalScheme = globalScheme;
            myFontPreferencesManager = fontPreferencesManager;
            updateGlobalScheme();
        }

        private void reinitFonts() {
            EditorColorsScheme delegate = getDelegate();
            String editorFontName = getEditorFontName();
            int editorFontSize = getEditorFontSize();
            updatePreferences(
                myFontPreferences,
                editorFontName,
                editorFontSize,
                myUseLigatures,
                delegate == null ? null : delegate.getFontPreferences()
            );
            String consoleFontName = getConsoleFontName();
            int consoleFontSize = getConsoleFontSize();
            updatePreferences(
                myConsoleFontPreferences,
                consoleFontName,
                consoleFontSize,
                myUseLigatures,
                delegate == null ? null : delegate.getConsoleFontPreferences()
            );

            FontManager fontManager = FontManager.get();
            myFontsMap = new EnumMap<>(EditorFontType.class);
            myFontsMap.put(EditorFontType.PLAIN, fontManager.createFont(editorFontName, editorFontSize, consulo.ui.font.Font.PLAIN));
            myFontsMap.put(EditorFontType.BOLD, fontManager.createFont(editorFontName, editorFontSize, consulo.ui.font.Font.BOLD));
            myFontsMap.put(EditorFontType.ITALIC, fontManager.createFont(editorFontName, editorFontSize, consulo.ui.font.Font.ITALIC));
            myFontsMap.put(EditorFontType.BOLD_ITALIC, fontManager.createFont(editorFontName, editorFontSize, consulo.ui.font.Font.BOLD | consulo.ui.font.Font.ITALIC));
            myFontsMap.put(EditorFontType.CONSOLE_PLAIN, fontManager.createFont(consoleFontName, consoleFontSize, consulo.ui.font.Font.PLAIN));
            myFontsMap.put(EditorFontType.CONSOLE_BOLD, fontManager.createFont(consoleFontName, consoleFontSize, consulo.ui.font.Font.BOLD));
            myFontsMap.put(EditorFontType.CONSOLE_ITALIC, fontManager.createFont(consoleFontName, consoleFontSize, consulo.ui.font.Font.ITALIC));
            myFontsMap.put(EditorFontType.CONSOLE_BOLD_ITALIC, fontManager.createFont(consoleFontName, consoleFontSize, consulo.ui.font.Font.BOLD | Font.ITALIC));
        }

        private void updatePreferences(
            ModifiableFontPreferences preferences,
            String fontName,
            int fontSize,
            @Nullable Boolean useLigatures,
            @Nullable FontPreferences delegatePreferences
        ) {
            preferences.clear();
            preferences.register(fontName, fontSize);
            if (delegatePreferences != null) {
                boolean first = true; //skip delegate's primary font
                for (String font : delegatePreferences.getRealFontFamilies()) {
                    if (!first) {
                        preferences.register(font, fontSize);
                    }
                    first = false;
                }
            }
            preferences.setUseLigatures(
                useLigatures != null ? useLigatures : delegatePreferences != null && delegatePreferences.useLigatures()
            );
        }

        private void reinitFontsAndSettings() {
            reinitFonts();
            reinitSettings();
        }

        @Override
        public @Nullable TextAttributes getAttributes(@Nullable TextAttributesKey key) {
            if (myOwnAttributes.containsKey(key)) {
                return myOwnAttributes.get(key);
            }
            return getDelegate().getAttributes(key);
        }

        @Override
        public void setAttributes(TextAttributesKey key, TextAttributes attributes) {
            myOwnAttributes.put(key, attributes);
        }

        @Override
        public @Nullable ColorValue getColor(EditorColorKey key) {
            if (myOwnColors.containsKey(key)) {
                return myOwnColors.get(key);
            }
            return getDelegate().getColor(key);
        }

        @Override
        public void setColor(EditorColorKey key, @Nullable ColorValue color) {
            myOwnColors.put(key, color);

            // These two are here because those attributes are cached and I do not whant the clients to call editor's reinit
            // settings in this case.
            myCaretModel.reinitSettings();
            mySelectionModel.reinitSettings();
        }

        @Override
        public int getEditorFontSize() {
            if (myFontSize == -1) {
                return getDelegate().getEditorFontSize();
            }
            return myFontSize;
        }

        @Override
        public void setEditorFontSize(int fontSize) {
            if (fontSize < MIN_FONT_SIZE) {
                fontSize = MIN_FONT_SIZE;
            }
            if (fontSize > myMaxFontSize) {
                fontSize = myMaxFontSize;
            }
            if (fontSize == myFontSize) {
                return;
            }
            myFontSize = fontSize;
            reinitFontsAndSettings();
        }

        
        @Override
        public FontPreferences getFontPreferences() {
            return myFontPreferences.getEffectiveFontFamilies().isEmpty() ? getDelegate().getFontPreferences() : myFontPreferences;
        }

        @Override
        public void setFontPreferences(FontPreferences preferences) {
            if (Objects.equals(preferences, myFontPreferences)) {
                return;
            }
            preferences.copyTo(myFontPreferences);
            reinitFontsAndSettings();
        }

        
        @Override
        public FontPreferences getConsoleFontPreferences() {
            return myConsoleFontPreferences.getEffectiveFontFamilies().isEmpty()
                ? getDelegate().getConsoleFontPreferences()
                : myConsoleFontPreferences;
        }

        @Override
        public void setConsoleFontPreferences(FontPreferences preferences) {
            if (Objects.equals(preferences, myConsoleFontPreferences)) {
                return;
            }
            preferences.copyTo(myConsoleFontPreferences);
            reinitFontsAndSettings();
        }

        @Override
        public String getEditorFontName() {
            if (myFaceName == null) {
                return getDelegate().getEditorFontName();
            }
            return myFaceName;
        }

        @Override
        public void setEditorFontName(String fontName) {
            if (Objects.equals(fontName, myFaceName)) {
                return;
            }
            myFaceName = fontName;
            reinitFontsAndSettings();
        }

        
        @Override
        public consulo.ui.font.Font getFont(EditorFontType key) {
            if (myFontsMap != null) {
                consulo.ui.font.Font font = myFontsMap.get(key);
                if (font != null) {
                    return font;
                }
            }
            return getDelegate().getFont(key);
        }

        @Override
        public void setFont(EditorFontType key, consulo.ui.font.Font font) {
            if (myFontsMap == null) {
                reinitFontsAndSettings();
            }
            myFontsMap.put(key, font);
            reinitSettings();
        }

        @Override
        public @Nullable EditorColorsScheme clone() {
            return null;
        }

        public void updateGlobalScheme() {
            setDelegate(myCustomGlobalScheme == null ? EditorColorsManager.getInstance().getGlobalScheme() : myCustomGlobalScheme);
        }

        @Override
        public void setDelegate(EditorColorsScheme delegate) {
            super.setDelegate(delegate);
            int globalFontSize = getDelegate().getEditorFontSize();
            myMaxFontSize = Math.max(EditorFontsConstants.getMaxEditorFontSize(), globalFontSize);
            reinitFonts();
        }

        @Override
        public void setConsoleFontSize(int fontSize) {
            myConsoleFontSize = fontSize;
            reinitFontsAndSettings();
        }

        @Override
        public int getConsoleFontSize() {
            return myConsoleFontSize == -1 ? super.getConsoleFontSize() : myConsoleFontSize;
        }

        @Override
        public float getLineSpacing() {
            return myLineSpacing == null ? super.getLineSpacing() : myLineSpacing;
        }

        @Override
        public void setLineSpacing(float lineSpacing) {
            myLineSpacing = EditorFontsConstants.checkAndFixEditorLineSpacing(lineSpacing);
            reinitSettings();
        }

        @Override
        public boolean isUseLigatures() {
            return myUseLigatures == null ? super.isUseLigatures() : myUseLigatures;
        }

        @Override
        public void setUseLigatures(boolean useLigatures) {
            myUseLigatures = useLigatures;
            reinitFontsAndSettings();
        }
    }

    private class DefaultPopupHandler extends ContextMenuPopupHandler.ById {
        @Override
        public @Nullable String getActionGroupId(EditorMouseEvent event) {
            String contextMenuGroupId = myContextMenuGroupId;
            Inlay inlay = myInlayModel.getElementAt(event.getMouseEvent().getPoint());
            if (inlay != null) {
                String inlayContextMenuGroupId = inlay.getRenderer().getContextMenuGroupId(inlay);
                if (inlayContextMenuGroupId != null) {
                    contextMenuGroupId = inlayContextMenuGroupId;
                }
            }
            return contextMenuGroupId;
        }
    }

    private class MyEditable implements CutProvider, CopyProvider, PasteProvider, DeleteProvider, DumbAware {
        @Override
        @RequiredUIAccess
        public void performCopy(DataContext dataContext) {
            executeAction(IdeActions.ACTION_EDITOR_COPY, dataContext);
        }

        @Override
        public boolean isCopyEnabled(DataContext dataContext) {
            return true;
        }

        @Override
        public boolean isCopyVisible(DataContext dataContext) {
            return getSelectionModel().hasSelection(true);
        }

        @Override
        @RequiredUIAccess
        public void performCut(DataContext dataContext) {
            executeAction(IdeActions.ACTION_EDITOR_CUT, dataContext);
        }

        @Override
        public boolean isCutEnabled(DataContext dataContext) {
            return !isViewer();
        }

        @Override
        public boolean isCutVisible(DataContext dataContext) {
            return isCutEnabled(dataContext) && getSelectionModel().hasSelection(true);
        }

        @Override
        @RequiredUIAccess
        public void performPaste(DataContext dataContext) {
            executeAction(IdeActions.ACTION_EDITOR_PASTE, dataContext);
        }

        @Override
        public boolean isPastePossible(DataContext dataContext) {
            // Copy of isPasteEnabled. See interface method javadoc.
            return !isViewer();
        }

        @Override
        public boolean isPasteEnabled(DataContext dataContext) {
            return !isViewer();
        }

        @Override
        @RequiredUIAccess
        public void deleteElement(DataContext dataContext) {
            executeAction(IdeActions.ACTION_EDITOR_DELETE, dataContext);
        }

        @Override
        public boolean canDeleteElement(DataContext dataContext) {
            return !isViewer();
        }

        @RequiredUIAccess
        private void executeAction(String actionId, DataContext dataContext) {
            EditorAction action = (EditorAction) ActionManager.getInstance().getAction(actionId);
            if (action != null) {
                action.actionPerformed(CodeEditorBase.this, dataContext);
            }
        }
    }

    private class EditorDocumentAdapter implements PrioritizedDocumentListener {
        @Override
        @RequiredUIAccess
        public void beforeDocumentChange(DocumentEvent e) {
            beforeChangedUpdate(e);
        }

        @Override
        public void documentChanged(DocumentEvent e) {
            changedUpdate(e);
        }

        @Override
        public void bulkUpdateStarting(Document document) {
            bulkUpdateStarted();
        }

        @Override
        public void bulkUpdateFinished(Document document) {
            CodeEditorBase.this.bulkUpdateFinished();
        }

        @Override
        public int getPriority() {
            return EditorDocumentPriorities.EDITOR_DOCUMENT_ADAPTER;
        }
    }

    private static final Logger LOG = Logger.getInstance(CodeEditorBase.class);
    public static final Key<Boolean> DISABLE_CARET_POSITION_KEEPING = Key.create("editor.disable.caret.position.keeping");

    private static final Key<consulo.ui.Component> PERMANENT_HEADER = Key.create("PERMANENT_HEADER");

    protected static final int MIN_FONT_SIZE = 8;

    protected volatile EditorHighlighter myHighlighter; // updated in EDT, but can be accessed from other threads (under read action)
    protected Disposable myHighlighterDisposable = Disposable.newDisposable();
    protected boolean isReleased;
    protected final Disposable myDisposable = Disposable.newDisposable();
    
    protected final DocumentEx myDocument;
    protected final @Nullable Project myProject;
    protected boolean myIsViewer;
    protected final EditorKind myKind;
    protected boolean myIsRendererMode;

    protected boolean myIsInsertMode = true;
    protected boolean myIsOneLineMode;
    protected boolean myIsColumnMode;

    protected final PropertyChangeSupport myPropertyChangeSupport = new PropertyChangeSupport(this);

    protected final List<FocusChangeListener> myFocusListeners = Lists.newLockFreeCopyOnWriteList();

    protected final List<EditorPopupHandler> myPopupHandlers = new ArrayList<>();

    
    protected final List<EditorMouseListener> myMouseListeners = Lists.newLockFreeCopyOnWriteList();
    
    protected final List<EditorMouseMotionListener> myMouseMotionListeners = Lists.newLockFreeCopyOnWriteList();

    
    protected EditorColorsScheme myScheme;
    private @Nullable ColorValue myForcedBackground;

    protected VirtualFile myVirtualFile;

    
    protected final SettingsImpl mySettings;

    protected CodeEditorCaretModelBase<CodeEditorCaretBase> myCaretModel;
    protected CodeEditorFoldingModelBase myFoldingModel;
    protected CodeEditorSelectionModelBase mySelectionModel;
    protected CodeEditorScrollingModelBase myScrollingModel;
    protected CodeEditorInlayModelBase myInlayModel;
    protected CodeEditorSoftWrapModelBase mySoftWrapModel;
    protected MarkupModelImpl myMarkupModel;

    
    protected IndentsModel myIndentsModel;

    protected String myContextMenuGroupId = IdeActions.GROUP_BASIC_EDITOR_POPUP;

    protected final TraceableDisposable myTraceableDisposable = TraceableDisposable.newTraceDisposable(true);

    protected Predicate<RangeHighlighter> myHighlightingFilter;

    
    protected final MarkupModelListener myMarkupModelListener;

    
    protected final EditorFilteringMarkupModelEx myDocumentMarkupModel;

    protected final List<IntFunction<Collection<LineExtensionInfo>>> myLineExtensionPainters = new SmartList<>();

    private consulo.ui.@Nullable Component myHeaderComponent;

    protected @Nullable CharSequence myPlaceholderText;
    protected @Nullable TextAttributes myPlaceholderAttributes;
    protected boolean myShowPlaceholderWhenFocused;

    protected boolean myStickySelection;
    protected int myStickySelectionStart;
    protected boolean myScrollToCaret = true;
    protected boolean myPurePaintingMode;
    protected volatile int myExpectedCaretOffset = -1;

    protected final CommandProcessor myCommandProcessor;

    protected boolean myRestoreScrollingPosition;
    protected boolean myDocumentChangeInProgress;

    protected final EditorScrollingPositionKeeper myScrollingPositionKeeper;

    private MyEditable myEditable;

    @RequiredUIAccess
    public CodeEditorBase(Document document, boolean viewer, @Nullable Project project, EditorKind kind) {
        assertIsDispatchThread();

        myIsViewer = viewer;
        myKind = kind;
        myDocument = (DocumentEx) document;
        myProject = project;
        myScheme = createBoundColorSchemeDelegate(null);

        myCommandProcessor = CommandProcessor.getInstance();

        mySettings = new SettingsImpl(this, project, kind);

        MarkupModelEx documentMarkup = DocumentMarkupModel.forDocument(myDocument, myProject, true);

        myDocumentMarkupModel = new EditorFilteringMarkupModelEx(this, documentMarkup);

        myPopupHandlers.add(new DefaultPopupHandler());

        if (!mySettings.isUseSoftWraps() && shouldSoftWrapsBeForced()) {
            mySettings.setUseSoftWrapsQuiet();
            putUserData(RealEditor.FORCED_SOFT_WRAPS, Boolean.TRUE);
        }

        mySelectionModel = createSelectionModel();
        myMarkupModel = createMarkupModel();
        myFoldingModel = createFoldingModel();
        myCaretModel = createCaretModel();
        myScrollingModel = createScrollingModel();
        myInlayModel = createInlayModel();
        Disposer.register(myCaretModel, myInlayModel);
        mySoftWrapModel = createSoftWrapModel();

        myMarkupModelListener = new MarkupModelListener() {
            @Override
            public void afterAdded(RangeHighlighterEx highlighter) {
                TextAttributes attributes = highlighter.getTextAttributes(getColorsScheme());
                onHighlighterChanged(highlighter,
                    getGutterComponentEx().canImpactSize(highlighter),
                    EditorUtil.attributesImpactFontStyle(attributes),
                    EditorUtil.attributesImpactForegroundColor(attributes)
                );
            }

            @Override
            public void afterRemoved(RangeHighlighterEx highlighter) {
                TextAttributes attributes = highlighter.getTextAttributes(getColorsScheme());
                onHighlighterChanged(highlighter,
                    getGutterComponentEx().canImpactSize(highlighter),
                    EditorUtil.attributesImpactFontStyle(attributes),
                    EditorUtil.attributesImpactForegroundColor(attributes)
                );
            }

            @Override
            public void attributesChanged(
                RangeHighlighterEx highlighter,
                boolean renderersChanged,
                boolean fontStyleChanged,
                boolean foregroundColorChanged
            ) {
                onHighlighterChanged(highlighter, renderersChanged, fontStyleChanged, foregroundColorChanged);
            }
        };

        getFilteredDocumentMarkupModel().addMarkupModelListener(myCaretModel, myMarkupModelListener);
        getMarkupModel().addMarkupModelListener(myCaretModel, myMarkupModelListener);

        myDocument.addDocumentListener(myFoldingModel, myCaretModel);
        myDocument.addDocumentListener(myCaretModel, myCaretModel);

        myDocument.addDocumentListener(new EditorDocumentAdapter(), myCaretModel);
        myDocument.addDocumentListener(mySoftWrapModel, myCaretModel);

        myFoldingModel.addListener(mySoftWrapModel, myCaretModel);

        myInlayModel.addListener(myFoldingModel, myCaretModel);
        myInlayModel.addListener(myCaretModel, myCaretModel);

        myIndentsModel = new IndentsModelImpl(this);

        myScrollingPositionKeeper = new EditorScrollingPositionKeeper(this);
        Disposer.register(myDisposable, myScrollingPositionKeeper);
    }

    protected abstract CodeEditorSelectionModelBase createSelectionModel();

    protected abstract MarkupModelImpl createMarkupModel();

    protected abstract CodeEditorFoldingModelBase createFoldingModel();

    protected abstract CodeEditorCaretModelBase createCaretModel();

    protected abstract CodeEditorScrollingModelBase createScrollingModel();

    protected abstract CodeEditorInlayModelBase createInlayModel();

    protected abstract CodeEditorSoftWrapModelBase createSoftWrapModel();

    @RequiredUIAccess
    protected abstract DataContext getComponentContext();

    protected abstract void stopDumb();

    /**
     * Shows {@code header} above the editor in place of the header shown before, or no header when it is {@code null}. The
     * header may be the {@linkplain #getPermanentHeaderComponent() permanent} one.
     */
    @RequiredUIAccess
    protected abstract void updateHeaderView(consulo.ui.@Nullable Component header);

    protected boolean canImpactGutterSize(RangeHighlighter highlighter) {
        return false;
    }

    protected void onHighlighterChanged(
        RangeHighlighterEx highlighter,
        boolean canImpactGutterSize,
        boolean fontStyleChanged,
        boolean foregroundColorChanged
    ) {
    }

    protected void bulkUpdateStarted() {
        myScrollingPositionKeeper.savePosition();

        myCaretModel.onBulkDocumentUpdateStarted();
        mySoftWrapModel.onBulkDocumentUpdateStarted();
        myFoldingModel.onBulkDocumentUpdateStarted();
    }

    @RequiredUIAccess
    protected void bulkUpdateFinished() {
        myFoldingModel.onBulkDocumentUpdateFinished();
        mySoftWrapModel.onBulkDocumentUpdateFinished();
        myCaretModel.onBulkDocumentUpdateFinished();

        //setMouseSelectionState(MOUSE_SELECTION_STATE_NONE);

        validateSize();

        //updateGutterSize();
        //repaintToScreenBottom(0);
        //updateCaretCursor();

        if (!Boolean.TRUE.equals(getUserData(DISABLE_CARET_POSITION_KEEPING))) {
            myScrollingPositionKeeper.restorePosition(true);
        }
    }

    protected void changedUpdate(DocumentEvent e) {
        myDocumentChangeInProgress = false;
        if (myDocument.isInBulkUpdate()) {
            return;
        }

        if (myRestoreScrollingPosition && !Boolean.TRUE.equals(getUserData(DISABLE_CARET_POSITION_KEEPING))) {
            myScrollingPositionKeeper.restorePosition(true);
        }
    }

    protected void invokePopupIfNeeded(EditorMouseEvent event) {
        if (event.getArea() == EditorMouseEventArea.EDITING_AREA && event.isPopupTrigger() && !event.isConsumed()) {
            for (int i = myPopupHandlers.size() - 1; i >= 0; i--) {
                if (myPopupHandlers.get(i).handlePopup(event)) {
                    break;
                }
            }
        }
    }

    @RequiredUIAccess
    private void beforeChangedUpdate(DocumentEvent e) {
        UIAccess.assertIsUIThread();

        myDocumentChangeInProgress = true;
        if (isStickySelection()) {
            setStickySelection(false);
        }
        if (myDocument.isInBulkUpdate()) {
            // Assuming that the job is done at bulk listener callback methods.
            return;
        }

        myRestoreScrollingPosition =
            getCaretModel().getOffset() < e.getOffset() || getCaretModel().getOffset() > e.getOffset() + e.getOldLength();
        if (myRestoreScrollingPosition) {
            myScrollingPositionKeeper.savePosition();
        }
    }

    @Override
    public CodeEditorScrollingModelBase getScrollingModel() {
        return myScrollingModel;
    }

    @Override
    public CodeEditorFoldingModelBase getFoldingModel() {
        return myFoldingModel;
    }

    @Override
    public CodeEditorSelectionModelBase getSelectionModel() {
        return mySelectionModel;
    }

    @Override
    public CodeEditorInlayModelBase getInlayModel() {
        return myInlayModel;
    }

    @Override
    public CodeEditorSoftWrapModelBase getSoftWrapModel() {
        return mySoftWrapModel;
    }

    @Override
    public MarkupModelEx getMarkupModel() {
        return myMarkupModel;
    }

    @Override
    public CodeEditorCaretModelBase<? extends CodeEditorCaretBase> getCaretModel() {
        return myCaretModel;
    }

    private MyEditable getViewer() {
        if (myEditable == null) {
            myEditable = new MyEditable();
        }
        return myEditable;
    }

    @Override
    @RequiredUIAccess
    public void setPrefixTextAndAttributes(@Nullable String prefixText, @Nullable TextAttributes attributes) {
        mySoftWrapModel.recalculate();
    }

    @Override
    public IndentsModel getIndentsModel() {
        return myIndentsModel;
    }

    @Override
    public boolean isViewer() {
        return myIsViewer || myIsRendererMode;
    }

    @Override
    public boolean isRendererMode() {
        return myIsRendererMode;
    }

    @Override
    public void setRendererMode(boolean isRendererMode) {
        myIsRendererMode = isRendererMode;
    }

    @Override
    public boolean shouldSoftWrapsBeForced() {
        if (myProject != null && PsiDocumentManager.getInstance(myProject).isDocumentBlockedByPsi(myDocument)) {
            // Disable checking for files in intermediate states - e.g. for files during refactoring.
            return false;
        }
        int lineWidthLimit = Registry.intValue("editor.soft.wrap.force.limit");
        for (int i = 0; i < myDocument.getLineCount(); i++) {
            if (myDocument.getLineEndOffset(i) - myDocument.getLineStartOffset(i) > lineWidthLimit) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void registerLineExtensionPainter(IntFunction<Collection<LineExtensionInfo>> lineExtensionPainter) {
        myLineExtensionPainters.add(lineExtensionPainter);
    }

    public boolean processLineExtensions(int line, Predicate<? super LineExtensionInfo> processor) {
        for (IntFunction<Collection<LineExtensionInfo>> painter : myLineExtensionPainters) {
            for (LineExtensionInfo extension : painter.apply(line)) {
                if (!processor.test(extension)) {
                    return false;
                }
            }
        }

        //noinspection SimplifiableIfStatement
        if (myProject == null || myVirtualFile == null) {
            return true;
        }

        return myProject.getApplication().getExtensionPoint(EditorLinePainter.class).allMatchSafe(painter -> {
            Collection<LineExtensionInfo> extensions = painter.getLineExtensions(myProject, myVirtualFile, line);
            if (extensions != null) {
                for (LineExtensionInfo extension : extensions) {
                    if (!processor.test(extension)) {
                        return false;
                    }
                }
            }
            return true;
        });
    }

    @Override
    @RequiredReadAction
    public int getExpectedCaretOffset() {
        int expectedCaretOffset = myExpectedCaretOffset;
        return expectedCaretOffset == -1 ? getCaretModel().getOffset() : expectedCaretOffset;
    }

    @Override
    public boolean isPurePaintingMode() {
        return myPurePaintingMode;
    }

    @Override
    public void setPurePaintingMode(boolean enabled) {
        myPurePaintingMode = enabled;
    }

    @Override
    public CopyProvider getCopyProvider() {
        return getViewer();
    }

    @Override
    public CutProvider getCutProvider() {
        return getViewer();
    }

    @Override
    public PasteProvider getPasteProvider() {
        return getViewer();
    }

    @Override
    public DeleteProvider getDeleteProvider() {
        return getViewer();
    }

    @Override
    public boolean isScrollToCaret() {
        return myScrollToCaret;
    }

    @Override
    public void setScrollToCaret(boolean scrollToCaret) {
        myScrollToCaret = scrollToCaret;
    }

    @Override
    public Disposable getDisposable() {
        return myDisposable;
    }

    @Override
    public void addEditorMouseListener(EditorMouseListener listener) {
        myMouseListeners.add(listener);
    }

    @Override
    public void removeEditorMouseListener(EditorMouseListener listener) {
        boolean success = myMouseListeners.remove(listener);
        LOG.assertTrue(success || isReleased);
    }

    @Override
    public void addEditorMouseMotionListener(EditorMouseMotionListener listener) {
        myMouseMotionListeners.add(listener);
    }

    @Override
    public void removeEditorMouseMotionListener(EditorMouseMotionListener listener) {
        boolean success = myMouseMotionListeners.remove(listener);
        LOG.assertTrue(success || isReleased);
    }

    @Override
    public boolean isStickySelection() {
        return myStickySelection;
    }

    @Override
    public void setStickySelection(boolean enable) {
        myStickySelection = enable;
        if (enable) {
            myStickySelectionStart = getCaretModel().getOffset();
        }
        else {
            mySelectionModel.removeSelection();
        }
    }

    @Override
    @RequiredUIAccess
    public void setHeaderComponent(consulo.ui.@Nullable Component header) {
        consulo.ui.Component shownHeader = header == null ? getPermanentHeaderComponent() : header;
        myHeaderComponent = shownHeader;
        updateHeaderView(shownHeader);
    }

    /**
     * @return the header which is shown: the one set last, or the permanent one
     */
    @Override
    public consulo.ui.@Nullable Component getHeaderComponent() {
        return myHeaderComponent;
    }

    /**
     * @return {@code false} while the permanent header is the one shown, so that nothing closes it
     */
    @Override
    public boolean hasHeaderComponent() {
        consulo.ui.Component header = myHeaderComponent;
        return header != null && header != getPermanentHeaderComponent();
    }

    @Override
    public consulo.ui.@Nullable Component getPermanentHeaderComponent() {
        return getUserData(PERMANENT_HEADER);
    }

    @Override
    public void setPermanentHeaderComponent(consulo.ui.@Nullable Component component) {
        putUserData(PERMANENT_HEADER, component);
    }

    @Override
    public void setPlaceholder(@Nullable CharSequence text) {
        myPlaceholderText = text;
    }

    @Override
    public void setPlaceholderAttributes(@Nullable TextAttributes attributes) {
        myPlaceholderAttributes = attributes;
    }

    public @Nullable TextAttributes getPlaceholderAttributes() {
        return myPlaceholderAttributes;
    }

    public CharSequence getPlaceholder() {
        return myPlaceholderText;
    }

    @Override
    public void setShowPlaceholderWhenFocused(boolean show) {
        myShowPlaceholderWhenFocused = show;
    }

    public boolean getShowPlaceholderWhenFocused() {
        return myShowPlaceholderWhenFocused;
    }

    @Override
    public boolean isDisposed() {
        return isReleased;
    }

    @Override
    public void stopDumbLater() {
        Application application = Application.get();
        if (application.isUnitTestMode()) {
            return;
        }
        application.invokeLater(this::stopDumb, application.getCurrentModalityState(), this::isDisposed);
    }

    @Override
    public MarkupModelEx getFilteredDocumentMarkupModel() {
        return myDocumentMarkupModel;
    }

    @Override
    public void installPopupHandler(EditorPopupHandler popupHandler) {
        myPopupHandlers.add(popupHandler);
    }

    @Override
    public void uninstallPopupHandler(EditorPopupHandler popupHandler) {
        myPopupHandlers.remove(popupHandler);
    }

    @Override
    public void setHighlightingFilter(@Nullable Predicate<RangeHighlighter> filter) {
        if (myHighlightingFilter == filter) {
            return;
        }
        Predicate<RangeHighlighter> oldFilter = myHighlightingFilter;
        myHighlightingFilter = filter;

        for (RangeHighlighter highlighter : myDocumentMarkupModel.getDelegate().getAllHighlighters()) {
            boolean oldAvailable = oldFilter == null || oldFilter.test(highlighter);
            boolean newAvailable = filter == null || filter.test(highlighter);
            if (oldAvailable != newAvailable) {
                myMarkupModelListener.attributesChanged(
                    (RangeHighlighterEx) highlighter,
                    true,
                    EditorUtil.attributesImpactFontStyleOrColor(highlighter.getTextAttributes(getColorsScheme()))
                );
            }
        }
    }

    protected boolean hasBlockInlay(Point point) {
        Inlay<?> inlay = myInlayModel.getElementAt(point);
        return inlay != null && (inlay.getPlacement() == Inlay.Placement.ABOVE_LINE || inlay.getPlacement() == Inlay.Placement.BELOW_LINE);
    }

    @Override
    public boolean isHighlighterAvailable(RangeHighlighter highlighter) {
        return myHighlightingFilter == null || myHighlightingFilter.test(highlighter);
    }

    @Override
    public void setContextMenuGroupId(@Nullable String groupId) {
        myContextMenuGroupId = groupId;
    }

    @Override
    public @Nullable String getContextMenuGroupId() {
        return myContextMenuGroupId;
    }

    @Override
    @RequiredUIAccess
    public void setInsertMode(boolean mode) {
        assertIsDispatchThread();
        boolean oldValue = myIsInsertMode;
        myIsInsertMode = mode;
        myPropertyChangeSupport.firePropertyChange(EditorEx.PROP_INSERT_MODE, oldValue, mode);
    }

    @Override
    public @Nullable Project getProject() {
        return myProject;
    }

    @Override
    public boolean isOneLineMode() {
        return myIsOneLineMode;
    }

    @Override
    public void setOneLineMode(boolean isOneLineMode) {
        myIsOneLineMode = isOneLineMode;
        reinitSettings();
    }

    protected void fireFocusLost(FocusEvent event) {
        for (FocusChangeListener listener : myFocusListeners) {
            listener.focusLost(this, event);
        }
    }

    protected void fireFocusGained(FocusEvent event) {
        for (FocusChangeListener listener : myFocusListeners) {
            listener.focusGained(this, event);
        }
    }

    @RequiredUIAccess
    public void fireFocusChanged(boolean gained) {
        FocusEvent event = new FocusEvent(getContentComponent(), gained ? FocusEvent.FOCUS_GAINED : FocusEvent.FOCUS_LOST);
        if (gained) {
            fireFocusGained(event);
        }
        else {
            fireFocusLost(event);
        }
    }

    @Override
    public void addFocusListener(FocusChangeListener listener) {
        myFocusListeners.add(listener);
    }

    @Override
    public void addFocusListener(FocusChangeListener listener, Disposable parentDisposable) {
        DisposerUtil.add(listener, myFocusListeners, parentDisposable);
    }

    @Override
    public boolean isInsertMode() {
        return myIsInsertMode;
    }

    @Override
    @RequiredUIAccess
    public void setColumnMode(boolean mode) {
        assertIsDispatchThread();
        boolean oldValue = myIsColumnMode;
        myIsColumnMode = mode;
        myPropertyChangeSupport.firePropertyChange(EditorEx.PROP_COLUMN_MODE, oldValue, mode);
    }

    @Override
    public boolean isColumnMode() {
        return myIsColumnMode;
    }

    /**
     * To be called when editor was not disposed while it should
     */
    @Override
    public void throwEditorNotDisposedError(String msg) {
        myTraceableDisposable.throwObjectNotDisposedError(msg);
    }

    @Override
    @RequiredReadAction
    public void putInfo(Map<String, String> info) {
        VisualPosition visual = getCaretModel().getVisualPosition();
        info.put("caret", visual.getLine() + ":" + visual.getColumn());
    }

    /**
     * In case of "editor not disposed error" use {@link #throwEditorNotDisposedError(String)}
     */
    public void throwDisposalError(String msg) {
        myTraceableDisposable.throwDisposalError(msg);
    }

    @Override
    public String dumpState() {
        return "allow caret inside tab: " +
            mySettings.isCaretInsideTabs() +
            ", allow caret after line end: " +
            mySettings.isVirtualSpace() +
            ", soft wraps: " +
            (mySoftWrapModel.isSoftWrappingEnabled() ? "on" : "off") +
            ", caret model: " +
            getCaretModel().dumpState() +
            ", soft wraps data: " +
            getSoftWrapModel().dumpState() +
            "\n\nfolding data: " +
            getFoldingModel().dumpState() +
            "\ninlay model: " +
            getInlayModel().dumpState() +
            (myDocument instanceof DocumentImpl document ? "\n\ndocument info: " + document.dumpState() : "") +
            "\nfont preferences: " +
            myScheme.getFontPreferences() +
            "\npure painting mode: " +
            myPurePaintingMode;
    }

    @Override
    public DataContext getDataContext() {
        return getProjectAwareDataContext(getComponentContext());
    }

    private DataContext getProjectAwareDataContext(DataContext original) {
        if (original.getData(Project.KEY) == myProject) {
            return original;
        }

        return new DataContext() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> @Nullable T getData(Key<T> dataId) {
                if (Project.KEY == dataId) {
                    return (T) myProject;
                }
                return original.getData(dataId);
            }
        };
    }

    @Override
    public EditorKind getEditorKind() {
        return myKind;
    }

    @Override
    public EditorSettings getSettings() {
        return mySettings;
    }

    @Override
    public void setFile(VirtualFile vFile) {
        myVirtualFile = vFile;
        reinitSettings();
    }

    @Override
    public VirtualFile getVirtualFile() {
        return myVirtualFile;
    }

    @Override
    public void addPropertyChangeListener(PropertyChangeListener listener) {
        myPropertyChangeSupport.addPropertyChangeListener(listener);
    }

    @Override
    public void addPropertyChangeListener(PropertyChangeListener listener, Disposable parentDisposable) {
        addPropertyChangeListener(listener);
        Disposer.register(parentDisposable, () -> removePropertyChangeListener(listener));
    }

    @Override
    public void removePropertyChangeListener(PropertyChangeListener listener) {
        myPropertyChangeSupport.removePropertyChangeListener(listener);
    }

    @Override
    @RequiredUIAccess
    public void setColorsScheme(EditorColorsScheme scheme) {
        assertIsDispatchThread();
        myScheme = scheme;
        reinitSettings();
    }

    @Override
    public EditorColorsScheme getColorsScheme() {
        return myScheme;
    }

    @Override
    public void setBackgroundColor(ColorValue color) {
        myForcedBackground = getBackgroundIgnoreForced().equals(color) ? null : color;
        onBackgroundColorChanged(color);
    }

    protected void onBackgroundColorChanged(ColorValue color) {
    }

    @Override
    public ColorValue getBackgroundColor() {
        ColorValue forcedBackground = myForcedBackground;
        if (forcedBackground != null) {
            return forcedBackground;
        }

        return getBackgroundIgnoreForced();
    }

    protected ColorValue getBackgroundIgnoreForced() {
        ColorValue color = myScheme.getDefaultBackground();
        if (myDocument.isWritable()) {
            return color;
        }
        ColorValue readOnlyColor = myScheme.getColor(EditorColors.READONLY_BACKGROUND_COLOR);
        return readOnlyColor != null ? readOnlyColor : color;
    }

    protected void updateGlobalScheme() {
        for (EditorColorsScheme scheme = myScheme; scheme instanceof DelegateColorScheme delegateScheme; scheme = delegateScheme.getDelegate()) {
            if (scheme instanceof MyColorSchemeDelegate colorSchemeDelegate) {
                colorSchemeDelegate.updateGlobalScheme();
                break;
            }
        }
    }

    @Override
    public int getFontSize() {
        return myScheme.getEditorFontSize();
    }

    @Override
    public void setViewer(boolean isViewer) {
        myIsViewer = isViewer;
    }

    @Override
    public EditorColorsScheme createBoundColorSchemeDelegate(@Nullable EditorColorsScheme customGlobalScheme) {
        return new MyColorSchemeDelegate(customGlobalScheme, Application.get().getInstance(FontPreferencesManager.class));
    }

    @Override
    @RequiredUIAccess
    public void setHighlighter(EditorHighlighter highlighter) {
        if (isReleased) {
            return; // do not set highlighter to the released editor
        }
        assertIsDispatchThread();
        Document document = getDocument();
        Disposer.dispose(myHighlighterDisposable);

        document.addDocumentListener(highlighter);
        myHighlighterDisposable = () -> document.removeDocumentListener(highlighter);
        Disposer.register(myDisposable, myHighlighterDisposable);
        highlighter.setEditor(this);
        highlighter.setText(document.getImmutableCharSequence());
        CodeEditorInternalHelper.getInstance().rememberEditorHighlighterForCachesOptimization(document, highlighter);
        myHighlighter = highlighter;
    }

    /**
     * Shows an inlay anew which looks different while its size stays the same.
     */
    protected void repaintInlay(Inlay<?> inlay) {
        JComponent contentComponent = getContentComponent();
        if (!contentComponent.isShowing()) {
            return;
        }
        Rectangle bounds = inlay.getBounds();
        if (bounds != null) {
            if (inlay instanceof BlockInlayImpl) {
                bounds.width = contentComponent.getWidth();
            }
            contentComponent.repaint(bounds);
        }
    }

    @Override
    public void repaint(int startOffset, int endOffset) {
        repaint(startOffset, endOffset, true);
    }

    @Override
    public DocumentEx getDocument() {
        return myDocument;
    }

    @Override
    @RequiredUIAccess
    public EditorHighlighter getHighlighter() {
        assertReadAccess();
        return myHighlighter;
    }

    @RequiredUIAccess
    public static void assertIsDispatchThread() {
        UIAccess.assertIsUIThread();
    }

    @RequiredReadAction
    public static void assertReadAccess() {
        Application.get().assertReadAccessAllowed();
    }

    public void setDropHandler(EditorDropHandler dropHandler) {
    }

    /**
     * The width of an inlay. A frontend draws whatever says its content by that content, so such an inlay is measured by it
     * too - only a renderer which has nothing but its painting is asked itself.
     */
    public int getInlayWidth(Inlay<?> inlay, EditorCustomElementRenderer renderer) {
        InlayContent content = renderer.getContent(inlay);
        return content == null || content.segments().isEmpty() ? renderer.calcWidthInPixels(inlay) : getInlayContentWidth(content);
    }

    protected int getInlayContentWidth(InlayContent content) {
        return content.estimateWidth(getLineHeight());
    }
}

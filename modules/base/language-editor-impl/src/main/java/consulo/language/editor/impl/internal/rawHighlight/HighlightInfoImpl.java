// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.rawHighlight;

import consulo.application.Application;
import consulo.codeEditor.CodeInsightColors;
import consulo.codeEditor.HighlighterColors;
import consulo.codeEditor.markup.GutterMark;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.ProperTextRange;
import consulo.document.util.TextRange;
import consulo.document.util.TextRangeScalarUtil;
import consulo.language.editor.Pass;
import consulo.language.editor.annotation.Annotation;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.annotation.ProblemGroup;
import consulo.language.editor.impl.internal.highlight.HighlightInfoUpdaterImpl;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.ProblemHighlightTypeInspectionRuler;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.intention.HintAction;
import consulo.language.editor.internal.InspectionCache;
import consulo.language.editor.internal.InspectionCacheService;
import consulo.language.editor.internal.intention.IntentionActionDescriptor;
import consulo.language.editor.internal.intention.IntentionFixItem;
import consulo.language.editor.internal.intention.IntentionItem;
import consulo.language.editor.internal.intention.ProblemFixItem;
import consulo.language.editor.rawHighlight.*;
import consulo.language.editor.util.HighlightTypeUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.color.ColorValue;
import consulo.util.collection.Lists;
import consulo.util.lang.BitUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.xml.XmlStringUtil;
import org.jspecify.annotations.Nullable;
import org.intellij.lang.annotations.MagicConstant;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

public class HighlightInfoImpl implements HighlightInfo {
    private class MyFixBuilder extends AbstractHighlightInfoFixBuilder<FixBuilder> implements FixBuilder {
        public MyFixBuilder(QuickFix<? super ProblemDescriptor> fix) {
            super(fix);
        }

        @Override
        public void register() {
            registerFix(myFix, myOptions, myDisplayName, myFixRange, myKey);
        }
    }

    private static final Logger LOG = Logger.getInstance(HighlightInfoImpl.class);

    private static final byte HAS_HINT_MASK = 0x2;
    private static final byte FROM_INJECTION_MASK = 0x4;
    private static final byte AFTER_END_OF_LINE_MASK = 0x8;
    private static final byte FILE_LEVEL_ANNOTATION_MASK = 0x10;
    private static final byte NEEDS_UPDATE_ON_TYPING_MASK = 0x20;

    @MagicConstant(intValues = {
        HAS_HINT_MASK,
        FROM_INJECTION_MASK,
        AFTER_END_OF_LINE_MASK,
        FILE_LEVEL_ANNOTATION_MASK,
        NEEDS_UPDATE_ON_TYPING_MASK
    })
    private @interface FlagConstant {
    }

    public final TextAttributes myForcedTextAttributes;
    public final TextAttributesKey myForcedTextAttributesKey;
    
    private final HighlightInfoType myType;
    private final int myStartOffset;
    private final int myEndOffset;

    public List<Pair<IntentionActionDescriptor, TextRange>> myQuickFixActionRanges;
    public List<Pair<IntentionActionDescriptor, RangeMarker>> myQuickFixActionMarkers;

    private final LocalizeValue myDescription;
    
    private final LocalizeValue myToolTip;
    
    private final HighlightSeverity mySeverity;
    private final GutterMark myGutterIconRenderer;
    private final ProblemGroup myProblemGroup;
    private final String myInspectionToolId;

    private int myGroup;
    private int myFixStartOffset;
    private int myFixEndOffset;
    private volatile byte myFlags;  // see `@FlagConstant`

    private final int myNavigationShift;
    public @Nullable Disposable myFileLevelComponent;

    /**
     * null means it the same as highlighter
     */
    public @Nullable RangeMarker myFixMarker;
    protected volatile RangeHighlighterEx myHighlighter; // bound atomically, may be updated off the EDT
    private PsiElement myPsiElement;
    // inspection.getShortName() in case when the inspection generated this info; Class<Annotator> in case of annotators, etc
    public volatile @Nullable Object toolId;

    private static final AtomicReferenceFieldUpdater<HighlightInfoImpl, RangeHighlighterEx> HIGHLIGHTER_UPDATER =
        AtomicReferenceFieldUpdater.newUpdater(HighlightInfoImpl.class, RangeHighlighterEx.class, "myHighlighter");

    /**
     * Returns the HighlightInfo instance from which the given range highlighter was created, or null if there isn't any.
     */
    public static @Nullable HighlightInfoImpl fromRangeHighlighter(RangeHighlighter highlighter) {
        return highlighter.getErrorStripeTooltip() instanceof HighlightInfoImpl highlightInfo ? highlightInfo : null;
    }

    
    public ProperTextRange getFixTextRange() {
        return new ProperTextRange(myFixStartOffset, myFixEndOffset);
    }

    public void setFromInjection(@SuppressWarnings("SameParameterValue") boolean fromInjection) {
        setFlag(FROM_INJECTION_MASK, fromInjection);
    }

    @Override
    public PsiElement getPsiElement() {
        return myPsiElement;
    }

    public int getNavigationShift() {
        return myNavigationShift;
    }

    @Override
    public LocalizeValue getToolTip() {
        return myToolTip;
    }

    @Override
    public LocalizeValue getDescription() {
        return myDescription;
    }

    @Override
    public HighlightInfoType getType() {
        return myType;
    }

    @Override
    public @Nullable TextAttributesKey getForcedTextAttributesKey() {
        return myForcedTextAttributesKey;
    }

    public @Nullable String getInspectionToolId() {
        return myInspectionToolId;
    }

    private boolean isFlagSet(@FlagConstant byte mask) {
        return BitUtil.isSet(myFlags, mask);
    }

    private void setFlag(@FlagConstant byte mask, boolean value) {
        myFlags = BitUtil.set(myFlags, mask, value);
    }

    @Override
    public boolean isFileLevelAnnotation() {
        return isFlagSet(FILE_LEVEL_ANNOTATION_MASK);
    }

    @Override
    public HighlightSeverity getSeverity() {
        return mySeverity;
    }

    @Override
    public RangeHighlighterEx getHighlighter() {
        return myHighlighter;
    }

    public void setHighlighter(@Nullable RangeHighlighterEx highlighter) {
        // clearing (used on the highlighter-recycling path) is always allowed
        if (highlighter == null) {
            myHighlighter = null;
            return;
        }
        // bind the highlighter atomically; it must not already be bound, otherwise this
        // HighlightInfo was (incorrectly) stored and reused
        if (!HIGHLIGHTER_UPDATER.compareAndSet(this, null, highlighter)) {
            throw new IllegalStateException(
                "Cannot set highlighter to " + highlighter + " because it is already set: " + myHighlighter +
                    ". Maybe this HighlightInfo was (incorrectly) stored and reused?");
        }
    }

    @Override
    public boolean isAfterEndOfLine() {
        return isFlagSet(AFTER_END_OF_LINE_MASK);
    }

    @Override
    public @Nullable TextAttributes getTextAttributes(@Nullable PsiElement element, @Nullable EditorColorsScheme editorColorsScheme) {
        if (myForcedTextAttributes != null) {
            return myForcedTextAttributes;
        }

        EditorColorsScheme colorsScheme = getColorsScheme(editorColorsScheme);

        if (myForcedTextAttributesKey != null) {
            return colorsScheme.getAttributes(myForcedTextAttributesKey);
        }

        return SeverityRegistrarUtil.getAttributesByType(element, myType, colorsScheme);
    }

    /**
     * @param element
     * @param colorsScheme when null, a global scheme will be used
     * @return
     */
    @SuppressWarnings("deprecation")
    public @Nullable ColorValue getErrorStripeMarkColor(PsiElement element, @Nullable EditorColorsScheme colorsScheme) {
        if (myForcedTextAttributes != null) {
            return myForcedTextAttributes.getErrorStripeColor();
        }

        EditorColorsScheme scheme = getColorsScheme(colorsScheme);
        if (myForcedTextAttributesKey != null) {
            TextAttributes forcedTextAttributes = scheme.getAttributes(myForcedTextAttributesKey);
            if (forcedTextAttributes != null) {
                ColorValue errorStripeColor = forcedTextAttributes.getErrorStripeColor();
                // let's copy above behaviour of forcedTextAttributes stripe color, but I'm not sure the behaviour is correct in general
                if (errorStripeColor != null) {
                    return errorStripeColor;
                }
            }
        }

        if (getSeverity() == HighlightSeverity.ERROR) {
            return scheme.getAttributes(CodeInsightColors.ERRORS_ATTRIBUTES).getErrorStripeColor();
        }
        if (getSeverity() == HighlightSeverity.WARNING) {
            return scheme.getAttributes(CodeInsightColors.WARNINGS_ATTRIBUTES).getErrorStripeColor();
        }
        if (getSeverity() == HighlightSeverity.INFO) {
            return scheme.getAttributes(CodeInsightColors.INFO_ATTRIBUTES).getErrorStripeColor();
        }
        if (getSeverity() == HighlightSeverity.WEAK_WARNING) {
            return scheme.getAttributes(CodeInsightColors.WEAK_WARNING_ATTRIBUTES).getErrorStripeColor();
        }
        if (getSeverity() == HighlightSeverity.GENERIC_SERVER_ERROR_OR_WARNING) {
            return scheme.getAttributes(CodeInsightColors.GENERIC_SERVER_ERROR_OR_WARNING).getErrorStripeColor();
        }

        TextAttributes attributes = SeverityRegistrarUtil.getAttributesByType(element, myType, scheme);
        return attributes == null ? null : attributes.getErrorStripeColor();
    }

    private static EditorColorsScheme getColorsScheme(@Nullable EditorColorsScheme customScheme) {
        return customScheme != null ? customScheme : EditorColorsManager.getInstance().getGlobalScheme();
    }

    static @Nullable String htmlEscapeToolTip(@Nullable String unescapedTooltip) {
        return unescapedTooltip == null ? null : XmlStringUtil.wrapInHtml(XmlStringUtil.escapeText(unescapedTooltip));
    }

    public boolean needUpdateOnTyping() {
        return isFlagSet(NEEDS_UPDATE_ON_TYPING_MASK);
    }

    public HighlightInfoImpl(
        @Nullable TextAttributes forcedTextAttributes,
        @Nullable TextAttributesKey forcedTextAttributesKey,
        HighlightInfoType type,
        int startOffset,
        int endOffset,
        LocalizeValue escapedDescription,
        LocalizeValue escapedToolTip,
        HighlightSeverity severity,
        boolean afterEndOfLine,
        @Nullable Boolean needsUpdateOnTyping,
        boolean isFileLevelAnnotation,
        int navigationShift,
        ProblemGroup problemGroup,
        @Nullable String inspectionToolId,
        GutterMark gutterIconRenderer,
        int group
    ) {
        if (startOffset < 0 || startOffset > endOffset) {
            LOG.error(
                "Incorrect highlightInfo bounds. description=" + escapedDescription + ";" +
                    " startOffset=" + startOffset + ";" +
                    " endOffset=" + endOffset + ";" +
                    "type=" + type
            );
        }
        myForcedTextAttributes = forcedTextAttributes;
        myForcedTextAttributesKey = forcedTextAttributesKey;
        myType = type;
        myStartOffset = startOffset;
        myEndOffset = endOffset;
        myFixStartOffset = startOffset;
        myFixEndOffset = endOffset;
        myDescription = escapedDescription;
        // optimization: do not retain extra memory if can recompute
        myToolTip = escapedToolTip;
        mySeverity = severity;
        setFlag(AFTER_END_OF_LINE_MASK, afterEndOfLine);
        setFlag(NEEDS_UPDATE_ON_TYPING_MASK, calcNeedUpdateOnTyping(needsUpdateOnTyping, type));
        setFlag(FILE_LEVEL_ANNOTATION_MASK, isFileLevelAnnotation);
        myNavigationShift = navigationShift;
        myProblemGroup = problemGroup;
        myGutterIconRenderer = gutterIconRenderer;
        myInspectionToolId = inspectionToolId;
        myGroup = group;
    }

    private static boolean calcNeedUpdateOnTyping(@Nullable Boolean needsUpdateOnTyping, HighlightInfoType type) {
        if (needsUpdateOnTyping != null) {
            return needsUpdateOnTyping;
        }
        //noinspection SimplifiableIfStatement
        if (type instanceof HighlightInfoType.UpdateOnTypingSuppressible updateOnTypingSuppressible) {
            return updateOnTypingSuppressible.needsUpdateOnTyping();
        }
        return true;
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (obj == this) {
            return true;
        }
        return obj instanceof HighlightInfoImpl that
            && that.getSeverity() == getSeverity()
            && that.myStartOffset == myStartOffset
            && that.myEndOffset == myEndOffset
            && Objects.equals(that.myType, myType)
            && Objects.equals(that.myGutterIconRenderer, myGutterIconRenderer)
            && Objects.equals(that.myForcedTextAttributes, myForcedTextAttributes)
            && Objects.equals(that.myForcedTextAttributesKey, myForcedTextAttributesKey)
            && that.getDescription().equals(getDescription());
    }

    public boolean equalsByActualOffset(HighlightInfoImpl that) {
        if (that == this) {
            return true;
        }
        return that.getSeverity() == getSeverity()
            && that.getActualStartOffset() == getActualStartOffset()
            && that.getActualEndOffset() == getActualEndOffset()
            && Objects.equals(that.myType, myType)
            && Objects.equals(that.myGutterIconRenderer, myGutterIconRenderer)
            && Objects.equals(that.myForcedTextAttributes, myForcedTextAttributes)
            && Objects.equals(that.myForcedTextAttributesKey, myForcedTextAttributesKey)
            && that.getDescription().equals(getDescription());
    }

    @Override
    public int hashCode() {
        return myStartOffset;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder().append("HighlightInfo(").append(myStartOffset).append(",").append(myEndOffset).append(")");
        if (getActualStartOffset() != myStartOffset || getActualEndOffset() != myEndOffset) {
            sb.append("; actual: (").append(getActualStartOffset()).append(",").append(getActualEndOffset()).append(")");
        }
        if (myHighlighter != null) {
            sb.append(" text='").append(getText()).append("'");
        }
        if (getDescription().isNotEmpty()) {
            sb.append(", description='").append(getDescription()).append("'");
        }
        sb.append(" severity=").append(getSeverity());
        sb.append(" group=").append(getGroup());
        Object toolId = this.toolId;
        if (toolId != null) {
            sb.append("; toolId: ").append(toolId instanceof Class<?> c ? c.getSimpleName() : toolId);
        }
        if (myQuickFixActionRanges != null) {
            sb.append("; quickFixes: ").append(myQuickFixActionRanges);
        }
        if (myGutterIconRenderer != null) {
            sb.append("; gutter: ").append(myGutterIconRenderer);
        }
        return sb.toString();
    }

    public static Builder newHighlightInfo(HighlightInfoType type) {
        return new HighlightInfoBuilder(type);
    }

    public void setGroup(int group) {
        myGroup = group;
    }

    /**
     * Binds the quick fix ranges and the fix range of this info to range markers in {@code document}, reusing the markers
     * of {@code range2markerCache} for equal ranges.
     */
    public void updateQuickFixFields(Document document, Map<TextRange, RangeMarker> range2markerCache, TextRange finalHighlighterRange) {
        List<Pair<IntentionActionDescriptor, TextRange>> quickFixActionRanges = myQuickFixActionRanges;
        if (quickFixActionRanges != null) {
            List<Pair<IntentionActionDescriptor, RangeMarker>> list = new ArrayList<>(quickFixActionRanges.size());
            for (Pair<IntentionActionDescriptor, TextRange> pair : quickFixActionRanges) {
                TextRange textRange = pair.second;
                RangeMarker marker = getOrCreate(document, range2markerCache, textRange);
                list.add(Pair.create(pair.first, marker));
            }
            myQuickFixActionMarkers = Lists.newLockFreeCopyOnWriteList(list);
        }
        TextRange fixRange = TextRangeScalarUtil.create(
            TextRangeScalarUtil.coerceRange(myFixStartOffset, myFixEndOffset, 0, document.getTextLength())
        );
        if (finalHighlighterRange.equals(fixRange)) {
            myFixMarker = null; // null means it the same as highlighter's
        }
        else {
            myFixMarker = getOrCreate(document, range2markerCache, fixRange);
        }
    }

    private static RangeMarker getOrCreate(Document document, Map<TextRange, RangeMarker> range2markerCache, TextRange textRange) {
        return range2markerCache.computeIfAbsent(textRange, __ -> document.createRangeMarker(textRange));
    }

    public static boolean isAcceptedByFilters(HighlightInfoImpl info, @Nullable PsiElement psiElement) {
        PsiFile file = psiElement == null ? null : psiElement.getContainingFile();
        boolean acceptedByFilters = Application.get().getExtensionPoint(HighlightInfoFilter.class)
            .allMatchSafe(filter -> filter.accept(info, file));
        if (acceptedByFilters) {
            info.myPsiElement = psiElement;
        }
        return acceptedByFilters;
    }

    @Override
    public GutterMark getGutterIconRenderer() {
        return myGutterIconRenderer;
    }

    @Override
    public @Nullable ProblemGroup getProblemGroup() {
        return myProblemGroup;
    }

    public static HighlightInfoImpl fromAnnotation(Annotation annotation) {
        return fromAnnotation(annotation, false);
    }

    public static HighlightInfoImpl fromAnnotation(Annotation annotation, boolean batchMode) {
        TextAttributes forcedAttributes = annotation.getEnforcedTextAttributes();
        TextAttributesKey key = annotation.getTextAttributes();
        TextAttributesKey forcedAttributesKey = forcedAttributes == null && key != HighlighterColors.NO_HIGHLIGHTING ? key : null;

        HighlightInfoImpl info = new HighlightInfoImpl(
            forcedAttributes,
            forcedAttributesKey,
            convertType(annotation),
            annotation.getStartOffset(),
            annotation.getEndOffset(),
            annotation.getMessage(),
            annotation.getTooltip(),
            annotation.getSeverity(),
            annotation.isAfterEndOfLine(),
            annotation.needsUpdateOnTyping(),
            annotation.isFileLevelAnnotation(),
            0,
            annotation.getProblemGroup(),
            null,
            annotation.getGutterIconRenderer(),
            Pass.UPDATE_ALL
        );

        List<? extends Annotation.QuickFixInfo> fixes = batchMode ? annotation.getBatchFixes() : annotation.getQuickFixes();
        if (fixes != null) {
            InspectionCache cache = InspectionCacheService.getInstance().get();

            for (Annotation.QuickFixInfo quickFixInfo : fixes) {
                TextRange range = quickFixInfo.textRange;
                HighlightDisplayKey k =
                    quickFixInfo.key != null ? quickFixInfo.key : cache.find(ANNOTATOR_INSPECTION_SHORT_NAME);
                IntentionItem item = quickFixInfo.problemDescriptor == null
                    ? new IntentionFixItem(quickFixInfo.quickFix)
                    : new ProblemFixItem(quickFixInfo.quickFix, quickFixInfo.problemDescriptor);
                info.registerItem(item, null, cache.getDisplayNameByKey(k), range, k);
            }
        }

        return info;
    }

    private static final String ANNOTATOR_INSPECTION_SHORT_NAME = "Annotator";

    private static HighlightInfoType convertType(Annotation annotation) {
        ProblemHighlightType type = annotation.getHighlightType();
        return switch (type) {
            case LIKE_UNKNOWN_SYMBOL -> HighlightInfoType.WRONG_REF;
            default -> {
                if (ProblemHighlightTypeInspectionRuler.REGISTRY.containsKey(type)) {
                    InspectionCache cache = InspectionCacheService.getInstance().get();
                    yield cache.getControlledHighlightType(annotation.getLanguage(), type);
                }
                yield HighlightTypeUtil.convertSeverity(annotation.getSeverity());
            }
        };
    }

    public boolean hasHint() {
        return isFlagSet(HAS_HINT_MASK);
    }

    public void setHint(boolean hasHint) {
        setFlag(HAS_HINT_MASK, hasHint);
    }

    @Override
    public int getActualStartOffset() {
        RangeHighlighter h = myHighlighter;
        return h == null || !h.isValid() ? myStartOffset : h.getStartOffset();
    }

    @Override
    public int getActualEndOffset() {
        RangeHighlighter h = myHighlighter;
        return h == null || !h.isValid() ? myEndOffset : h.getEndOffset();
    }

    @Override
    public int getStartOffset() {
        return getActualStartOffset();
    }

    @Override
    public int getEndOffset() {
        return getActualEndOffset();
    }

    public int getGroup() {
        return myGroup;
    }

    public boolean isFromInjection() {
        return isFlagSet(FROM_INJECTION_MASK);
    }

    public final @Nullable Object getToolId() {
        return toolId;
    }

    public final void setToolId(@Nullable Object toolId) {
        this.toolId = toolId;
    }

    public final boolean isFromAnnotator() {
        return HighlightInfoUpdaterImpl.isAnnotatorToolId(toolId);
    }

    public final boolean isFromInspection() {
        return HighlightInfoUpdaterImpl.isInspectionToolId(toolId);
    }

    public final boolean isFromHighlightVisitor() {
        return HighlightInfoUpdaterImpl.isHighlightVisitorToolId(toolId);
    }

    public final boolean isInjectionRelated() {
        return HighlightInfoUpdaterImpl.isInjectionRelated(toolId);
    }

    public final boolean isFromChameleonSyntax() {
        return HighlightInfoUpdaterImpl.isChameleonSyntaxToolId(toolId);
    }

    public final HighlightInfoImpl copy(boolean copyFlagsAndFixes) {
        HighlightInfoImpl newInfo = new HighlightInfoImpl(
            myForcedTextAttributes,
            myForcedTextAttributesKey,
            myType,
            myStartOffset,
            myEndOffset,
            myDescription,
            myToolTip,
            mySeverity,
            copyFlagsAndFixes && isAfterEndOfLine(),
            null,
            isFileLevelAnnotation(),
            myNavigationShift,
            myProblemGroup,
            myInspectionToolId,
            myGutterIconRenderer,
            myGroup
        );
        if (copyFlagsAndFixes) {
            newInfo.myFlags = myFlags;
            List<Pair<IntentionActionDescriptor, TextRange>> ranges = myQuickFixActionRanges;
            if (ranges != null) {
                newInfo.myQuickFixActionRanges = Lists.newLockFreeCopyOnWriteList(ranges);
            }
            newInfo.myFixStartOffset = myFixStartOffset;
            newInfo.myFixEndOffset = myFixEndOffset;
        }
        newInfo.myPsiElement = myPsiElement;
        newInfo.toolId = toolId;
        return newInfo;
    }

    // after recycled the highlighter, destroy its reference to avoid the highlighter being stored in two HIs by accident
    public void invalidate() {
        myHighlighter = null;
        myQuickFixActionMarkers = null;
        myFixMarker = null;
    }

    
    public String getText() {
        if (isFileLevelAnnotation()) {
            return "";
        }
        RangeHighlighter highlighter = myHighlighter;
        if (highlighter == null) {
            throw new RuntimeException("info not applied yet");
        }
        if (!highlighter.isValid()) {
            return "";
        }
        return highlighter.getDocument().getText(TextRange.create(highlighter));
    }

    @Override
    public FixBuilder newFix(QuickFix<? super ProblemDescriptor> action) {
        return new MyFixBuilder(action);
    }

    @Override
    public void registerFix(
        @Nullable QuickFix<? super ProblemDescriptor> action,
        @Nullable List<LocalQuickFix> options,
        LocalizeValue displayName,
        @Nullable TextRange fixRange,
        @Nullable HighlightDisplayKey key
    ) {
        if (action != null) {
            registerItem(new IntentionFixItem(action), options, displayName, fixRange, key);
        }
    }

    public void registerItem(
        IntentionItem item,
        @Nullable List<LocalQuickFix> options,
        LocalizeValue displayName,
        @Nullable TextRange fixRange,
        @Nullable HighlightDisplayKey key
    ) {
        if (fixRange == null) {
            fixRange = new TextRange(myStartOffset, myEndOffset);
        }
        if (myQuickFixActionRanges == null) {
            myQuickFixActionRanges = Lists.newLockFreeCopyOnWriteList();
        }
        IntentionActionDescriptor desc =
            new IntentionActionDescriptor(item, options, displayName, null, key, getProblemGroup(), getSeverity());
        myQuickFixActionRanges.add(Pair.create(desc, fixRange));
        myFixStartOffset = Math.min(myFixStartOffset, fixRange.getStartOffset());
        myFixEndOffset = Math.max(myFixEndOffset, fixRange.getEndOffset());
        if (item.getFix() instanceof HintAction) {
            setHint(true);
        }
    }

    @Override
    public void unregisterQuickFix(Predicate<? super QuickFix<?>> condition) {
        if (myQuickFixActionRanges != null) {
            myQuickFixActionRanges.removeIf(pair -> condition.test(pair.first.getItem().getFix()));
        }
    }

    @Override
    public void forEachQuickFix(BiConsumer<QuickFix<? super ProblemDescriptor>, TextRange> consumer) {
        if (myQuickFixActionRanges != null) {
            for (Pair<IntentionActionDescriptor, TextRange> range : myQuickFixActionRanges) {
                consumer.accept(range.getFirst().getItem().getFix(), range.getSecond());
            }
        }
    }
}
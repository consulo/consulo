// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationProperties;
import consulo.application.ReadAction;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.component.util.PluginExceptionUtil;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.ast.ASTNode;
import consulo.language.editor.annotation.Annotation;
import consulo.language.editor.annotation.AnnotationBuilder;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.annotation.ProblemGroup;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.internal.intention.ProblemFixItem;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.util.lang.xml.XmlStringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

class AnnotationBuilderImpl implements AnnotationBuilder {
    private static final Function<String, String> TOOLTIP_ESCAPE =
        message -> XmlStringUtil.wrapInHtml(XmlStringUtil.escapeText(message));

    
    private final AnnotationHolderImpl myHolder;
    
    private final LocalizeValue myMessage;
    
    private final PsiElement myCurrentElement;
    
    private final Object myCurrentAnnotator;
    
    private final HighlightSeverity mySeverity;
    private TextRange range;
    private Boolean afterEndOfLine;
    private Boolean fileLevel;
    private GutterIconRenderer gutterIconRenderer;
    private ProblemGroup problemGroup;
    private TextAttributes enforcedAttributes;
    private TextAttributesKey textAttributesKey;
    private ProblemHighlightType highlightType;
    private Boolean needsUpdateOnTyping;
    private LocalizeValue myTooltip = LocalizeValue.empty();
    private List<FixB> fixes;
    private boolean created;
    private final Throwable myDebugCreationPlace;

    private Language myLanguage;

    AnnotationBuilderImpl(
        AnnotationHolderImpl holder,
        HighlightSeverity severity,
        LocalizeValue message,
        PsiElement currentElement,
        Object currentAnnotator
    ) {
        myHolder = holder;
        mySeverity = severity;
        myMessage = message;
        myCurrentElement = currentElement;
        myCurrentAnnotator = currentAnnotator;
        myLanguage = Objects.requireNonNull(holder.myCurrentLanguage);

        holder.annotationBuilderCreated(this);

        myDebugCreationPlace = ApplicationProperties.isInSandbox() ? new Exception() : null;
    }

    private void assertNotSet(Object o, String description) {
        assertNotSet(o, null, description);
    }

    private void assertNotSet(Object o, Object nullValue, String description) {
        if (o != nullValue) {
            markNotAbandoned(); // it crashed, not abandoned
            throw new IllegalStateException(description + " was set already");
        }
    }

    private void markNotAbandoned() {
        created = true;
    }

    private class FixB implements FixBuilder {
        
        QuickFix<? super ProblemDescriptor> fix;
        @Nullable ProblemDescriptor problemDescriptor;
        TextRange range;
        HighlightDisplayKey key;
        Boolean batch;
        Boolean universal;

        FixB(QuickFix<? super ProblemDescriptor> fix, @Nullable ProblemDescriptor problemDescriptor) {
            this.fix = fix;
            this.problemDescriptor = problemDescriptor;
        }

        
        @Override
        public FixBuilder range(TextRange range) {
            assertNotSet(this.range, "range");
            this.range = range;
            return this;
        }

        
        @Override
        public FixBuilder key(HighlightDisplayKey key) {
            assertNotSet(this.key, "key");
            this.key = key;
            return this;
        }

        @Override
        public
        
        FixBuilder batch() {
            assertNotSet(this.universal, "universal");
            assertNotSet(this.batch, "batch");
            this.batch = true;
            return this;
        }

        
        @Override
        public FixBuilder universal() {
            assertNotSet(this.universal, "universal");
            assertNotSet(this.batch, "batch");
            this.universal = true;
            return this;
        }

        
        @Override
        public AnnotationBuilder registerFix() {
            if (fixes == null) {
                fixes = new ArrayList<>();
            }
            fixes.add(this);
            return AnnotationBuilderImpl.this;
        }

        @Override
        public String toString() {
            return fix + (range == null ? "" : " at " + range) + (batch == null ? "" : " batch") + (universal == null ? "" : " universal");
        }
    }

    
    @Override
    public AnnotationBuilder withFix(QuickFix<? super ProblemDescriptor> fix) {
        return newFix(fix).registerFix();
    }

    
    @Override
    public FixBuilder newFix(QuickFix<? super ProblemDescriptor> fix) {
        return new FixB(fix, null);
    }

    
    @Override
    public FixBuilder newLocalQuickFix(QuickFix<? super ProblemDescriptor> fix, ProblemDescriptor problemDescriptor) {
        return new FixB(fix, problemDescriptor);
    }

    
    @Override
    @RequiredReadAction
    public AnnotationBuilder range(TextRange range) {
        assertNotSet(this.range, "range");
        TextRange currentElementRange = myCurrentElement.getTextRange();
        if (!currentElementRange.contains(range)) {
            markNotAbandoned();
            String message = "Range must be inside element being annotated: " + currentElementRange + "; but got: " + range;
            throw PluginExceptionUtil.createByClass(message, null, myCurrentElement.getClass());
        }

        this.range = range;
        return this;
    }

    
    @Override
    @RequiredReadAction
    public AnnotationBuilder range(ASTNode element) {
        return range(element.getTextRange());
    }

    
    @Override
    @RequiredReadAction
    public AnnotationBuilder range(PsiElement element) {
        return range(element.getTextRange());
    }

    
    @Override
    public AnnotationBuilder afterEndOfLine() {
        assertNotSet(afterEndOfLine, "afterEndOfLine");
        afterEndOfLine = true;
        return this;
    }

    
    @Override
    public AnnotationBuilder fileLevel() {
        assertNotSet(fileLevel, "fileLevel");
        fileLevel = true;
        return this;
    }

    
    @Override
    public AnnotationBuilder gutterIconRenderer(GutterIconRenderer gutterIconRenderer) {
        assertNotSet(this.gutterIconRenderer, "gutterIconRenderer");
        this.gutterIconRenderer = gutterIconRenderer;
        return this;
    }

    
    @Override
    public AnnotationBuilder problemGroup(ProblemGroup problemGroup) {
        assertNotSet(this.problemGroup, "problemGroup");
        this.problemGroup = problemGroup;
        return this;
    }

    
    @Override
    public AnnotationBuilder enforcedTextAttributes(TextAttributes enforcedAttributes) {
        assertNotSet(this.enforcedAttributes, "enforcedAttributes");
        this.enforcedAttributes = enforcedAttributes;
        return this;
    }

    
    @Override
    public AnnotationBuilder textAttributes(TextAttributesKey textAttributes) {
        assertNotSet(this.textAttributesKey, "textAttributes");
        this.textAttributesKey = textAttributes;
        return this;
    }

    
    @Override
    public AnnotationBuilder highlightType(ProblemHighlightType highlightType) {
        assertNotSet(this.highlightType, "highlightType");
        this.highlightType = highlightType;
        return this;
    }

    
    @Override
    public AnnotationBuilder needsUpdateOnTyping() {
        return needsUpdateOnTyping(true);
    }

    
    @Override
    public AnnotationBuilder needsUpdateOnTyping(boolean value) {
        assertNotSet(this.needsUpdateOnTyping, "needsUpdateOnTyping");
        this.needsUpdateOnTyping = value;
        return this;
    }

    
    @Override
    public AnnotationBuilder tooltip(LocalizeValue tooltip) {
        assertNotSet(myTooltip, LocalizeValue.empty(), "tooltip");
        myTooltip = tooltip;
        return this;
    }

    @Override
    @RequiredReadAction
    public void create() {
        if (created) {
            throw new IllegalStateException("Must not call .create() twice");
        }
        created = true;
        if (range == null) {
            range = myCurrentElement.getTextRange();
        }

        if (myTooltip.isEmpty() && myMessage.isNotEmpty()) {
            myTooltip = myMessage.map(TOOLTIP_ESCAPE);
        }

        //noinspection deprecation
        Annotation annotation = new Annotation(range.getStartOffset(), range.getEndOffset(), mySeverity, myMessage, myTooltip, myLanguage);
        if (needsUpdateOnTyping != null) {
            annotation.setNeedsUpdateOnTyping(needsUpdateOnTyping);
        }
        if (highlightType != null) {
            annotation.setHighlightType(highlightType);
        }
        if (textAttributesKey != null) {
            annotation.setTextAttributes(textAttributesKey);
        }
        if (enforcedAttributes != null) {
            annotation.setEnforcedTextAttributes(enforcedAttributes);
        }
        if (problemGroup != null) {
            annotation.setProblemGroup(problemGroup);
        }
        if (gutterIconRenderer != null) {
            annotation.setGutterIconRenderer(gutterIconRenderer);
        }
        if (fileLevel != null) {
            annotation.setFileLevelAnnotation(fileLevel);
        }
        if (afterEndOfLine != null) {
            annotation.setAfterEndOfLine(afterEndOfLine);
        }
        registerFixes(annotation);
        myHolder.add(annotation);
        myHolder.annotationCreatedFrom(this);
    }

    @RequiredReadAction
    private void registerFixes(Annotation annotation) {
        if (fixes == null) {
            return;
        }
        for (FixB fb : fixes) {
            TextRange finalRange = fb.range == null ? this.range : fb.range;
            QuickFix<? super ProblemDescriptor> fix = fb.fix;
            ProblemDescriptor problemDescriptor = fb.problemDescriptor == null
                ? ProblemFixItem.createDescriptor(fix, myCurrentElement, myMessage)
                : fb.problemDescriptor;
            if (fb.batch != null && fb.batch) {
                annotation.registerBatchFix(fix, finalRange, fb.key, problemDescriptor);
            }
            else if (fb.universal != null && fb.universal) {
                annotation.registerUniversalFix(fix, finalRange, fb.key, problemDescriptor);
            }
            else {
                annotation.registerFix(fix, finalRange, fb.key, problemDescriptor);
            }
        }
    }

    void assertAnnotationCreated() {
        if (!created) {
            throw new IllegalStateException(
                "Abandoned AnnotationBuilder - its 'create()' method was never called: " + this +
                    (myDebugCreationPlace == null ? "" : "\nSee cause for the AnnotationBuilder creation stacktrace"),
                myDebugCreationPlace
            );
        }
    }

    
    private static String omitIfEmpty(Object o, String name) {
        return o == null ? "" : ", " + name + "=" + o;
    }

    @Override
    public String toString() {
        return "Builder{" +
            "message='" + myMessage + '\'' +
            ", myCurrentElement=" + myCurrentElement + " (" + myCurrentElement.getClass() + ")" +
            ", myCurrentAnnotator=" + myCurrentAnnotator +
            ", severity=" + mySeverity +
            ", range=" + (range == null ? "(implicit)" + ReadAction.compute(myCurrentElement::getTextRange) : range) +
            omitIfEmpty(afterEndOfLine, "afterEndOfLine") +
            omitIfEmpty(fileLevel, "fileLevel") +
            omitIfEmpty(gutterIconRenderer, "gutterIconRenderer") +
            omitIfEmpty(problemGroup, "problemGroup") +
            omitIfEmpty(enforcedAttributes, "enforcedAttributes") +
            omitIfEmpty(textAttributesKey, "textAttributesKey") +
            omitIfEmpty(highlightType, "highlightType") +
            omitIfEmpty(needsUpdateOnTyping, "needsUpdateOnTyping") +
            omitIfEmpty(myTooltip, "tooltip") +
            omitIfEmpty(fixes, "fixes") +
            '}';
    }

    @Override
    @RequiredReadAction
    @SuppressWarnings("removal")
    public Annotation createAnnotation() {
        PluginExceptionUtil.reportDeprecatedUsage("AnnotationBuilder#createAnnotation", "Use `#create()` instead");
        if (range == null) {
            range = myCurrentElement.getTextRange();
        }

        if (myTooltip.isEmpty() && myMessage.isNotEmpty()) {
            myTooltip = myMessage.map(TOOLTIP_ESCAPE);
        }

        //noinspection deprecation
        Annotation annotation = new Annotation(range.getStartOffset(), range.getEndOffset(), mySeverity, myMessage, myTooltip, myLanguage);
        if (needsUpdateOnTyping != null) {
            annotation.setNeedsUpdateOnTyping(needsUpdateOnTyping);
        }
        if (highlightType != null) {
            annotation.setHighlightType(highlightType);
        }
        if (textAttributesKey != null) {
            annotation.setTextAttributes(textAttributesKey);
        }
        if (enforcedAttributes != null) {
            annotation.setEnforcedTextAttributes(enforcedAttributes);
        }
        if (problemGroup != null) {
            annotation.setProblemGroup(problemGroup);
        }
        if (gutterIconRenderer != null) {
            annotation.setGutterIconRenderer(gutterIconRenderer);
        }
        if (fileLevel != null) {
            annotation.setFileLevelAnnotation(fileLevel);
        }
        if (afterEndOfLine != null) {
            annotation.setAfterEndOfLine(afterEndOfLine);
        }
        registerFixes(annotation);
        myHolder.add(annotation);
        myHolder.annotationCreatedFrom(this);
        return annotation;
    }
}

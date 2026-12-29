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
package consulo.ide.action.ui;

import consulo.disposer.Disposable;
import consulo.document.util.TextRange;
import consulo.fileTemplate.AttributesDefaults;
import consulo.ide.localize.IdeLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.event.FocusEvent;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Asks for the name of the file, and for the attributes of its template which have no value. The file is created before the dialog is
 * closed, so a name which does not fit can be corrected.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class CreateFromTemplateDialogDescriptor extends DialogDescriptor {
    /**
     * The part of a text which is replaced by typing. A frontend selects the whole text of a field when it gives the focus to it, and
     * may have no field at all before, so the selection is made when the field gets the focus for the first time.
     */
    private static final class InitialSelection implements ComponentEventListener<HasFocus, FocusEvent> {
        private final TextBox myBox;
        private final TextRange myRange;
        private boolean mySelected;

        private InitialSelection(TextBox box, TextRange range) {
            myBox = box;
            myRange = range;
        }

        @RequiredUIAccess
        @Override
        public void onEvent(FocusEvent event) {
            if (!mySelected) {
                mySelected = true;
                myBox.select(myRange.getStartOffset(), myRange.getEndOffset());
            }
        }
    }

    private static final int MAX_VISIBLE_FIELDS = 12;

    private final CreateFromTemplateRequest myRequest;
    private final @Nullable TextBox myFileNameBox;
    private final Map<String, TextBox> myAttributeBoxes = new LinkedHashMap<>();

    private @Nullable PsiElement myCreatedElement;

    @RequiredUIAccess
    CreateFromTemplateDialogDescriptor(CreateFromTemplateRequest request) {
        super(IdeLocalize.titleNewFromTemplate(request.getTemplate().getName()));
        myRequest = request;

        AttributesDefaults defaults = request.getAttributesDefaults();
        if (request.isAskFileName()) {
            String fileName = defaults == null ? null : defaults.getDefaultFileName();
            myFileNameBox = createBox(fileName, getFileNameSelection(defaults, fileName));
            myFileNameBox.addValueListener(event -> updateOkButtonState());
        }
        else {
            myFileNameBox = null;
        }

        for (String attribute : request.getUnsetAttributes()) {
            myAttributeBoxes.put(
                attribute,
                defaults == null
                    ? createBox(null, null)
                    : createBox(defaults.getDefaultValueFor(attribute), defaults.getRangeFor(attribute))
            );
        }
    }

    private static @Nullable TextRange getFileNameSelection(@Nullable AttributesDefaults defaults, @Nullable String fileName) {
        if (defaults == null || fileName == null) {
            return null;
        }

        TextRange selection = defaults.getDefaultFileNameSelection();
        if (selection != null) {
            return selection;
        }

        // without the extension
        int dot = fileName.indexOf('.');
        return dot > 0 ? new TextRange(0, dot) : null;
    }

    @RequiredUIAccess
    private static TextBox createBox(@Nullable String text, @Nullable TextRange selection) {
        TextBox box = TextBox.create(text);
        // the range comes from the action and can be longer than the text
        if (text != null && selection != null && selection.getEndOffset() <= text.length()) {
            box.addFocusListener(new InitialSelection(box, selection));
        }
        return box;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(45, 6 + 3 * Math.min(getFieldCount(), MAX_VISIBLE_FIELDS));
    }

    private int getFieldCount() {
        return myAttributeBoxes.size() + (myFileNameBox == null ? 0 : 1);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        FormBuilder form = FormBuilder.create();
        if (myFileNameBox != null) {
            form.addLabeled(IdeLocalize.labelFileName(), myFileNameBox);
        }
        for (Map.Entry<String, TextBox> entry : myAttributeBoxes.entrySet()) {
            form.addLabeled(LocalizeValue.of(entry.getKey().replace('_', ' ') + ":"), entry.getValue());
        }
        Component component = form.build();
        return getFieldCount() > MAX_VISIBLE_FIELDS ? ScrollableLayout.create(component) : component;
    }

    @RequiredUIAccess
    @Override
    public Component getPreferredFocusedComponent() {
        return myFileNameBox != null ? myFileNameBox : myAttributeBoxes.values().iterator().next();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myFileNameBox == null || !StringUtil.isEmpty(myFileNameBox.getValue());
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value != getOkValue()) {
            return true;
        }

        try {
            myCreatedElement = myRequest.createElement(myFileNameBox == null ? null : myFileNameBox.getValue(), getEnteredAttributes());
            return myCreatedElement != null;
        }
        catch (Exception e) {
            myRequest.createErrorBox(e).showAsync(window);
            return false;
        }
    }

    PsiElement getCreatedElement() {
        return Objects.requireNonNull(myCreatedElement, "the dialog is answered with OK only after the element is created");
    }

    Map<String, String> getEnteredAttributes() {
        Map<String, String> attributes = new LinkedHashMap<>();
        myAttributeBoxes.forEach((attribute, box) -> attributes.put(attribute, StringUtil.notNullize(box.getValue())));
        return attributes;
    }
}

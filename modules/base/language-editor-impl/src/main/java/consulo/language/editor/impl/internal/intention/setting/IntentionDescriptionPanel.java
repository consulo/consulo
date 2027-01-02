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
package consulo.language.editor.impl.internal.intention.setting;

import consulo.codeEditor.CodeInsightColors;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginId;
import consulo.container.plugin.PluginIds;
import consulo.container.plugin.PluginManager;
import consulo.dataContext.DataManager;
import consulo.document.Document;
import consulo.externalService.plugin.PluginsPage;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.internal.intention.TextDescriptor;
import consulo.language.editor.internal.postfixTemplate.PostfixTemplateMetaData;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.plain.PlainTextFileType;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.Hyperlink;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.internal.SearchHighlightUtil;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What an action does, with its examples. Shows intentions and postfix templates.
 *
 * @author VISTALL
 * @since 2026-10-11
 */
public class IntentionDescriptionPanel {
    private static final Logger LOG = Logger.getInstance(IntentionDescriptionPanel.class);

    private static final String SPOT_OPEN = "<spot>";
    private static final String SPOT_CLOSE = "</spot>";

    private record Example(String text, FileType fileType) {
    }

    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;

    private static final int DESCRIPTION_PROPORTION = 34;
    private static final int EXAMPLES_PROPORTION = 50;

    private final DockLayout myRoot;
    private final HtmlView myDescription;
    private final DockLayout myBefore;
    private final DockLayout myAfter;
    private final DockLayout myPoweredBy;

    private final List<EditorBox> myBeforeBoxes = new ArrayList<>();
    private final List<EditorBox> myAfterBoxes = new ArrayList<>();

    private @Nullable Component myBeforeContent;
    private @Nullable Component myAfterContent;

    @RequiredUIAccess
    public IntentionDescriptionPanel(EditorBoxBuilderFactory editorBoxBuilderFactory) {
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;

        myDescription = HtmlView.create();
        // the view has no frame of its own
        DockLayout description = DockLayout.create(Space.NONE);
        description.center(myDescription);
        description.borderBuilder().allSet().apply();

        myBefore = DockLayout.create(Space.NONE);
        myAfter = DockLayout.create(Space.NONE);
        myPoweredBy = DockLayout.create(Space.NONE);

        TwoComponentSplitLayout examples = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        examples.setFirstComponent(LabeledLayout.create(CodeInsightLocalize.intentionSettingsBeforeTitle(), myBefore));
        examples.setSecondComponent(LabeledLayout.create(CodeInsightLocalize.intentionSettingsAfterTitle(), myAfter));
        examples.setProportion(EXAMPLES_PROPORTION);

        TwoComponentSplitLayout sections = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        sections.setFirstComponent(LabeledLayout.create(CodeInsightLocalize.dialogIntentionSettingsDescriptionPanelTitle(), description));
        sections.setSecondComponent(examples);
        sections.setProportion(DESCRIPTION_PROPORTION);

        myRoot = DockLayout.create(Space.SMALL);
        myRoot.center(sections);
        myRoot.bottom(myPoweredBy);
        myRoot.paddingBuilder().allSet(Space.MEDIUM).apply();
    }

    public Component getComponent() {
        return myRoot;
    }

    @RequiredUIAccess
    public void showIntention(IntentionTool tool, @Nullable String filter) {
        List<Example> before = new ArrayList<>();
        List<Example> after = new ArrayList<>();
        for (IntentionExample example : tool.getExamples()) {
            before.add(new Example(example.before().get(), example.fileType()));
            after.add(new Example(example.after().get(), example.fileType()));
        }
        String description = tool.getDescription().orIfEmpty(CodeInsightLocalize.underConstructionString()).get();
        show(description, before, after, PluginManager.getPluginId(tool.getClass()), filter);
    }

    @RequiredUIAccess
    public void showPostfixTemplate(PostfixTemplateMetaData metaData, @Nullable PluginId pluginId) {
        show(
            loadText(metaData.getDescription(), CodeInsightLocalize.underConstructionString().get()),
            loadExamples(metaData.getExampleUsagesBefore()),
            loadExamples(metaData.getExampleUsagesAfter()),
            pluginId,
            null
        );
    }

    @RequiredUIAccess
    private void show(
        String description,
        List<Example> examplesBefore,
        List<Example> examplesAfter,
        @Nullable PluginId pluginId,
        @Nullable String filter
    ) {
        String html = SearchHighlightUtil.markupHtml(description, filter, "<b><font color=\"#d14\">", "</font></b>");
        myDescription.render(new HtmlView.RenderData(html));

        showPoweredBy(pluginId);

        showExamples(myBefore, myBeforeBoxes, examplesBefore);
        showExamples(myAfter, myAfterBoxes, examplesAfter);
    }

    @RequiredUIAccess
    public void showCategory(LocalizeValue category) {
        myDescription.render(new HtmlView.RenderData(CodeInsightLocalize.intentionSettingsCategoryText(category).get()));

        showPoweredBy(null);

        showExamples(myBefore, myBeforeBoxes, categoryExample(CodeInsightLocalize.intentionSettingsCategoryExampleBefore()));
        showExamples(myAfter, myAfterBoxes, categoryExample(CodeInsightLocalize.intentionSettingsCategoryExampleAfter()));
    }

    private static List<Example> categoryExample(LocalizeValue text) {
        return List.of(new Example(text.get(), PlainTextFileType.INSTANCE));
    }

    private static List<Example> loadExamples(TextDescriptor[] descriptors) {
        List<Example> result = new ArrayList<>(descriptors.length);
        for (TextDescriptor descriptor : descriptors) {
            result.add(new Example(
                loadText(descriptor, ""),
                FileTypeRegistry.getInstance().getFileTypeByFileName(descriptor.getFileName())
            ));
        }
        return result;
    }

    private static String loadText(TextDescriptor descriptor, String defaultText) {
        try {
            return descriptor.getText();
        }
        catch (IOException e) {
            LOG.warn(e);
            return defaultText;
        }
    }

    @RequiredUIAccess
    private void showPoweredBy(@Nullable PluginId pluginId) {
        myPoweredBy.removeAll();

        PluginDescriptor plugin = pluginId == null || PluginIds.isPlatformPlugin(pluginId) ? null : PluginManager.findPlugin(pluginId);
        if (plugin == null) {
            myPoweredBy.setVisible(false);
            return;
        }

        Hyperlink link = Hyperlink.create(CodeInsightLocalize.poweredByPlugin(plugin.getName()), event -> {
            Project project = DataManager.getInstance().getDataContext(myPoweredBy).getData(Project.KEY);
            if (project != null) {
                PluginsPage.getInstance().open(project, pluginId);
            }
        });
        myPoweredBy.left(link);
        myPoweredBy.setVisible(true);
    }

    @RequiredUIAccess
    private void showExamples(DockLayout holder, List<EditorBox> boxes, List<Example> examples) {
        while (boxes.size() < examples.size()) {
            boxes.add(createExampleBox());
        }

        for (int i = 0; i < examples.size(); i++) {
            showExample(boxes.get(i), examples.get(i));
        }

        Component content;
        if (examples.isEmpty()) {
            content = null;
        }
        else if (examples.size() == 1) {
            content = boxes.get(0);
        }
        else {
            VerticalLayout layout = VerticalLayout.create(Space.SMALL);
            for (int i = 0; i < examples.size(); i++) {
                layout.add(boxes.get(i));
            }
            content = ScrollableLayout.create(layout);
        }

        Component shown = holder == myBefore ? myBeforeContent : myAfterContent;
        if (shown == content) {
            return;
        }

        holder.removeAll();
        if (content != null) {
            holder.center(content);
        }

        if (holder == myBefore) {
            myBeforeContent = content;
        }
        else {
            myAfterContent = content;
        }
    }

    @RequiredUIAccess
    private EditorBox createExampleBox() {
        return myEditorBoxBuilderFactory.create(null)
            .viewer()
            .multiline()
            .editorFont()
            .customize(IntentionDescriptionPanel::customizeExampleEditor)
            .build();
    }

    private static void customizeExampleEditor(EditorEx editor) {
        EditorSettings settings = editor.getSettings();
        settings.setWhitespacesShown(true);
        settings.setLineMarkerAreaShown(false);
        settings.setLineNumbersShown(false);
        settings.setIndentGuidesShown(false);
        settings.setFoldingOutlineShown(false);
        settings.setAdditionalColumnsCount(0);
        settings.setAdditionalLinesCount(0);
        settings.setRightMarginShown(true);
        settings.setRightMargin(60);
    }

    @RequiredUIAccess
    private static void showExample(EditorBox box, Example example) {
        String text = StringUtil.convertLineSeparators(example.text());

        List<int[]> spots = new ArrayList<>();
        StringBuilder builder = new StringBuilder(text.length());
        int index = 0;
        while (true) {
            int start = text.indexOf(SPOT_OPEN, index);
            int end = start < 0 ? -1 : text.indexOf(SPOT_CLOSE, start);
            if (start < 0 || end < 0) {
                builder.append(text, index, text.length());
                break;
            }

            builder.append(text, index, start);
            int spotStart = builder.length();
            builder.append(text, start + SPOT_OPEN.length(), end);
            spots.add(new int[]{spotStart, builder.length()});
            index = end + SPOT_CLOSE.length();
        }

        Document document = EditorFactory.getInstance().createDocument(builder.toString());
        box.setDocument(document, example.fileType());

        Editor editor = box.getEditor();
        if (editor != null) {
            for (int[] spot : spots) {
                editor.getMarkupModel().addRangeHighlighter(
                    CodeInsightColors.BLINKING_HIGHLIGHTS_ATTRIBUTES,
                    spot[0],
                    spot[1],
                    HighlighterLayer.ADDITIONAL_SYNTAX,
                    HighlighterTargetArea.EXACT_RANGE
                );
            }
        }
    }
}

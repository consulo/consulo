// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.ide.impl.idea.openapi.vfs.encoding;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.setting.PerFileConfigurableBase;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.UIAccess;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.LabeledBuilder;
import consulo.util.io.CharsetToolkit;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.encoding.ApplicationEncodingManager;
import consulo.virtualFileSystem.encoding.EncodingProjectManager;
import consulo.virtualFileSystem.util.PerFileMappingsEx;
import consulo.webBrowser.BrowserUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

@ExtensionImpl
public class FileEncodingConfigurable extends PerFileConfigurableBase<Charset> implements ProjectConfigurable {
    private static final class Mappings implements PerFileMappingsEx<Charset> {
        private record Decision(Charset charset, IncompatibleEncodingQuestion.Answer answer) {
        }

        private final EncodingProjectManagerImpl myManager;
        /**
         * What the user wants for the files whose content does not fit the encoding chosen on the page.
         */
        private final Map<VirtualFile, Decision> myDecisions = new HashMap<>();

        private Mappings(EncodingProjectManagerImpl manager) {
            myManager = manager;
        }

        @Override
        public Map<VirtualFile, Charset> getMappings() {
            return new HashMap<>(myManager.getAllMappings());
        }

        @RequiredUIAccess
        @Override
        public void setMappings(Map<VirtualFile, Charset> mappings) {
            Map<VirtualFile, IncompatibleEncodingQuestion.Answer> answers = new HashMap<>();
            myDecisions.forEach((file, decision) -> {
                if (decision.charset().equals(mappings.get(file))) {
                    answers.put(file, decision.answer());
                }
            });
            myManager.setMapping(mappings, answers);
            myDecisions.clear();
        }

        @Override
        public void setMapping(@Nullable VirtualFile file, @Nullable Charset value) {
            myManager.setEncoding(file, value);
        }

        @Override
        public @Nullable Charset getMapping(@Nullable VirtualFile file) {
            return myManager.getEncoding(file, true);
        }

        @Override
        public @Nullable Charset getDefaultMapping(@Nullable VirtualFile file) {
            return myManager.getEncoding(file, true);
        }

        @Override
        public @Nullable Charset getImmediateMapping(@Nullable VirtualFile file) {
            return file == null ? myManager.getConfiguredDefaultCharset() : myManager.getEncoding(file, false);
        }
    }

    /**
     * The options which are not about single files. An empty optional stands for the system encoding.
     */
    private final class Options {
        private final ComboBox<Optional<Charset>> myPropertiesEncodingBox;
        private final CheckBox myNativeToAsciiBox = CheckBox.create(IdeLocalize.checkboxTransparentNativeToAsciiConversion());
        private final ComboBox<EncodingProjectManagerImpl.BOMForNewUTF8Files> myBomBox =
            ComboBox.create(EncodingProjectManagerImpl.BOMForNewUTF8Files.values());
        private final HtmlLabel myBomHint = HtmlLabel.create(LocalizeValue.empty());
        private final VerticalLayout myLayout = VerticalLayout.create();

        @RequiredUIAccess
        private Options() {
            List<Optional<Charset>> charsets = new ArrayList<>();
            charsets.add(Optional.empty());
            getValues().forEach(charset -> charsets.add(Optional.of(charset)));
            myPropertiesEncodingBox = ComboBox.create(charsets);
            myPropertiesEncodingBox.setTextRenderer(charset -> {
                if (charset == null) {
                    return LocalizeValue.empty();
                }
                return charset.map(FileEncodingConfigurable.this::getValueText).orElseGet(FileEncodingConfigurable::getSystemEncodingText);
            });
            myPropertiesEncodingBox.setSpeedSearchConverter(charset -> charset.map(Charset::displayName).orElse(""));

            myBomBox.setTextRenderer(option -> option == null ? LocalizeValue.empty() : option.getText());
            myBomBox.addValueListener(event -> updateBomHint());
            myBomHint.addHyperlinkListener(event -> BrowserUtil.browse(BOM_URL));

            VerticalLayout propertiesFiles = VerticalLayout.create();
            propertiesFiles.add(LabeledBuilder.sided(IdeLocalize.editboxDefaultEncodingForPropertiesFiles(), myPropertiesEncodingBox));
            propertiesFiles.add(myNativeToAsciiBox);

            VerticalLayout bom = VerticalLayout.create();
            bom.add(LabeledBuilder.sided(IdeLocalize.fileEncodingOptionCreateUtf8Files(), myBomBox));
            bom.add(myBomHint);

            myLayout.add(LabeledLayout.create(IdeLocalize.fileEncodingOptionPropertiesFiles(), propertiesFiles));
            myLayout.add(LabeledLayout.create(IdeLocalize.fileEncodingOptionBom(), bom));
        }

        @RequiredUIAccess
        private void updateBomHint() {
            LocalizeValue applicationName = Application.get().getName();
            myBomHint.setText(switch (getBom()) {
                case ALWAYS -> IdeLocalize.fileEncodingOptionWarningAlways(applicationName, BOM_URL);
                case NEVER -> IdeLocalize.fileEncodingOptionWarningNever(applicationName, BOM_URL);
                case WINDOWS_ONLY -> IdeLocalize.fileEncodingOptionWarningWindowsOnly(applicationName, BOM_URL);
            });
        }

        private EncodingProjectManagerImpl.BOMForNewUTF8Files getBom() {
            return Objects.requireNonNullElse(myBomBox.getValue(), EncodingProjectManagerImpl.BOMForNewUTF8Files.NEVER);
        }

        private @Nullable Charset getPropertiesEncoding() {
            Optional<Charset> charset = myPropertiesEncodingBox.getValue();
            return charset == null ? null : charset.orElse(null);
        }

        private boolean isModified() {
            return !Objects.equals(myEncodingProjectManager.getDefaultCharsetForPropertiesFiles(null), getPropertiesEncoding())
                || myEncodingProjectManager.isNative2AsciiForPropertiesFiles() != myNativeToAsciiBox.getValueOrError()
                || myEncodingProjectManager.getBOMForNewUTF8Files() != getBom();
        }

        @RequiredUIAccess
        private void reset() {
            myPropertiesEncodingBox.setValue(Optional.ofNullable(myEncodingProjectManager.getDefaultCharsetForPropertiesFiles(null)));
            myNativeToAsciiBox.setValue(myEncodingProjectManager.isNative2AsciiForPropertiesFiles());
            myBomBox.setValue(myEncodingProjectManager.getBOMForNewUTF8Files());
            updateBomHint();
        }

        private void apply() {
            myEncodingProjectManager.setDefaultCharsetForPropertiesFiles(null, getPropertiesEncoding());
            myEncodingProjectManager.setNative2AsciiForPropertiesFiles(null, myNativeToAsciiBox.getValueOrError());
            myEncodingProjectManager.setBOMForNewUtf8Files(getBom());
        }
    }

    private static final Logger LOG = Logger.getInstance(FileEncodingConfigurable.class);

    private static final String BOM_URL = "https://en.wikipedia.org/wiki/Byte_order_mark#UTF-8";

    private final ApplicationEncodingManager myApplicationEncodingManager;
    private final EncodingProjectManagerImpl myEncodingProjectManager;

    private @Nullable Options myOptions;

    @Inject
    public FileEncodingConfigurable(
        Project project,
        ApplicationEncodingManager applicationEncodingManager,
        EncodingProjectManager encodingProjectManager
    ) {
        super(project, new Mappings((EncodingProjectManagerImpl) encodingProjectManager));
        myApplicationEncodingManager = applicationEncodingManager;
        myEncodingProjectManager = (EncodingProjectManagerImpl) encodingProjectManager;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return IdeLocalize.fileEncodingsConfigurable();
    }

    @Override
    public String getId() {
        return "file.encoding";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    protected LocalizeValue getDescription() {
        return IdeLocalize.encodingsDialogCaption();
    }

    @Override
    protected LocalizeValue getMappingTitle() {
        return IdeLocalize.fileEncodingOptionEncodingColumn();
    }

    @Override
    protected LocalizeValue getTargetTitle() {
        return IdeLocalize.fileEncodingOptionPathColumn();
    }

    @Override
    protected LocalizeValue getValueText(Charset charset) {
        return LocalizeValue.of(charset.displayName());
    }

    private static LocalizeValue getSystemEncodingText() {
        return IdeLocalize.encodingNameSystemDefault(CharsetToolkit.getDefaultSystemCharset().displayName());
    }

    /**
     * The favorite ones, then all others.
     */
    @Override
    protected List<Charset> getValues() {
        List<Charset> favorites = new ArrayList<>(myApplicationEncodingManager.getFavorites());
        favorites.sort(null);

        Set<Charset> charsets = new LinkedHashSet<>(favorites);
        charsets.addAll(List.of(CharsetToolkit.getAvailableCharsets()));
        return List.copyOf(charsets);
    }

    @Override
    protected List<DefaultValue<Charset>> createDefaultValues() {
        return List.of(
            new DefaultValue<>(
                IdeLocalize.fileEncodingOptionGlobalEncoding(),
                getSystemEncodingText(),
                DefaultValueScope.GLOBAL,
                () -> myApplicationEncodingManager.getDefaultCharsetName().isEmpty()
                    ? null
                    : myApplicationEncodingManager.getDefaultCharset(),
                charset -> myApplicationEncodingManager.setDefaultCharsetName(getCharsetName(charset))
            ),
            new DefaultValue<>(
                IdeLocalize.fileEncodingOptionProjectEncoding(),
                getSystemEncodingText(),
                DefaultValueScope.PROJECT,
                myEncodingProjectManager::getConfiguredDefaultCharset,
                charset -> myEncodingProjectManager.setDefaultCharsetName(getCharsetName(charset))
            )
        );
    }

    private static String getCharsetName(@Nullable Charset charset) {
        return charset == null ? "" : charset.name();
    }

    @Override
    protected LocalizeValue getReadOnlyReason(VirtualFile file) {
        EncodingUtil.FailReason reason = file.isDirectory() ? null : EncodingUtil.checkCanConvertAndReload(file);
        return reason == null ? LocalizeValue.empty() : EncodingUtil.reasonToString(reason, file);
    }

    private Map<VirtualFile, Mappings.Decision> getDecisions() {
        return ((Mappings) myMappings).myDecisions;
    }

    @RequiredUIAccess
    @Override
    protected CompletableFuture<Boolean> confirmValue(VirtualFile file, @Nullable Charset charset, @Nullable Window owner) {
        getDecisions().remove(file);

        if (charset == null || file.isDirectory() || charset.equals(myEncodingProjectManager.getEncoding(file, false))) {
            return CompletableFuture.completedFuture(true);
        }

        Document document = FileDocumentManager.getInstance().getDocument(file);
        if (document == null) {
            return CompletableFuture.completedFuture(true);
        }

        byte[] bytes;
        try {
            bytes = file.contentsToByteArray();
        }
        catch (IOException e) {
            LOG.warn(e);
            return CompletableFuture.completedFuture(false);
        }

        String text = document.getText();
        EncodingUtil.Magic8 safeToReload = EncodingUtil.isSafeToReloadIn(file, text, bytes, charset);
        EncodingUtil.Magic8 safeToConvert = EncodingUtil.isSafeToConvertTo(file, text, bytes, charset);
        if (safeToReload == EncodingUtil.Magic8.ABSOLUTELY && safeToConvert == EncodingUtil.Magic8.ABSOLUTELY) {
            return CompletableFuture.completedFuture(true);
        }

        return new IncompatibleEncodingQuestion(file, charset, safeToReload, safeToConvert)
            .askAsync(owner)
            .thenApplyAsync(answer -> {
                if (answer == IncompatibleEncodingQuestion.Answer.CANCEL) {
                    return false;
                }
                getDecisions().put(file, new Mappings.Decision(charset, answer));
                return true;
            }, UIAccess.current());
    }

    @Override
    @RequiredUIAccess
    public Component createUIComponent(Disposable uiDisposable) {
        Options options = new Options();
        myOptions = options;

        DockLayout layout = DockLayout.create();
        layout.center(super.createUIComponent(uiDisposable));
        layout.bottom(options.myLayout);
        return layout;
    }

    @Override
    @RequiredUIAccess
    public boolean isModified() {
        Options options = myOptions;
        return super.isModified() || options != null && options.isModified();
    }

    @Override
    @RequiredUIAccess
    public void apply() throws ConfigurationException {
        super.apply();

        Options options = myOptions;
        if (options != null) {
            options.apply();
        }
    }

    @Override
    @RequiredUIAccess
    public void reset() {
        getDecisions().clear();
        super.reset();

        Options options = myOptions;
        if (options != null) {
            options.reset();
        }
    }

    @Override
    @RequiredUIAccess
    public void disposeUIResources() {
        super.disposeUIResources();
        getDecisions().clear();
        myOptions = null;
    }
}

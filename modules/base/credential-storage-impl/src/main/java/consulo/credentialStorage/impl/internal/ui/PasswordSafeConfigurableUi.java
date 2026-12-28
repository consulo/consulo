package consulo.credentialStorage.impl.internal.ui;

import consulo.ui.RadioGroup;
import consulo.application.dumb.DumbAware;
import consulo.configurable.ConfigurationException;
import consulo.credentialStorage.CredentialStore;
import consulo.credentialStorage.PasswordSafe;
import consulo.credentialStorage.impl.internal.*;
import consulo.credentialStorage.impl.internal.encrypt.EncryptionSpec;
import consulo.credentialStorage.impl.internal.encrypt.EncryptionSupportFactory;
import consulo.credentialStorage.impl.internal.encrypt.EncryptionType;
import consulo.credentialStorage.impl.internal.gpg.Pgp;
import consulo.credentialStorage.impl.internal.gpg.PgpKey;
import consulo.credentialStorage.impl.internal.kdbx.IncorrectMainPasswordException;
import consulo.credentialStorage.impl.internal.keePass.KeePassCredentialStore;
import consulo.credentialStorage.impl.internal.keePass.KeePassFileManager;
import consulo.credentialStorage.impl.internal.keePass.MainKeyFileStorage;
import consulo.credentialStorage.internal.CredentialStoreManager;
import consulo.credentialStorage.internal.ProviderType;
import consulo.credentialStorage.localize.CredentialStorageLocalize;
import consulo.disposer.Disposable;
import consulo.fileChooser.*;
import consulo.localize.LocalizeValue;
import consulo.platform.Platform;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.*;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.StringUtil;
import consulo.util.lang.lazy.LazyValue;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static consulo.credentialStorage.impl.internal.keePass.KeePassCredentialStore.getDefaultDbFile;

public class PasswordSafeConfigurableUi {
    private static class GearActionGroup extends DefaultActionGroup implements DumbAware {
        public GearActionGroup() {
        }

        @Override
        protected @Nullable Image getTemplateIcon() {
            return PlatformIconGroup.generalGearplain();
        }

        @Override
        public boolean showBelowArrow() {
            return false;
        }

        @Override
        public boolean isPopup() {
            return true;
        }
    }

    private CheckBox usePgpKey;
    private ComboBox<PgpKey> pgpKeyCombo;
    private FileChooserTextBoxBuilder.Controller keePassDbFile;

    private final MutableFlatDataModel<PgpKey> pgpListModel = FlatDataModel.of(List.of());
    private final Supplier<Pgp> pgp = LazyValue.notNull(Pgp::new);
    // https://youtrack.jetbrains.com/issue/IDEA-200188
    // reuse to avoid delays - on Linux SecureRandom is quite slow
    private final Supplier<SecureRandom> secureRandom = LazyValue.notNull(CredentialStoreUtil::createSecureRandom);

    private final PasswordSafeSettings settings;

    private static final String DB_FILE_NAME = "keepass.kdbx";

    private final RadioGroup<ProviderType> myProviderGroup = RadioGroup.create();

    private @Nullable VerticalLayout myKeePassPanel;
    private @Nullable Component myComponent;

    public PasswordSafeConfigurableUi(PasswordSafeSettings settings) {
        this.settings = settings;
    }

    @RequiredUIAccess
    public void reset(PasswordSafeSettings settings) {
        List<PgpKey> secretKeys;
        try {
            secretKeys = pgp.get().listKeys();
        }
        catch (Exception e) {
            SharedLogger.LOG.warn(e);
            secretKeys = List.of();
        }

        pgpListModel.replaceAll(secretKeys);

        usePgpKey.setLabelText(usePgpKeyText());

        CredentialStoreManager credentialStoreManager = CredentialStoreManager.getInstance();

        // a config written when the provider was still selectable can name one this build does not offer
        ProviderType providerType = settings.getProviderType();
        if (!credentialStoreManager.isSupported(providerType)) {
            providerType = credentialStoreManager.defaultProvider();
        }

        myProviderGroup.setValue(providerType);

        if (myKeePassPanel != null) {
            myKeePassPanel.setEnabledRecursive(providerType == ProviderType.KEEPASS);
        }

        if (keePassDbFile != null) {
            String keepassDb = settings.getKeepassDb();
            keePassDbFile.setValue((keepassDb == null || keepassDb.isEmpty()) ? getDefaultDbFile().toString() : keepassDb);
        }
    }

    public boolean isModified(PasswordSafeSettings settings) {
        if (getActiveProviderType() != settings.getProviderType()) {
            return true;
        }

        if (keePassDbFile == null) {
            return false;
        }

        return isKeepassFileLocationChanged(settings);
    }

    private ProviderType getActiveProviderType() {
        ProviderType providerType = myProviderGroup.getValue();
        return providerType == null ? CredentialStoreManager.getInstance().defaultProvider() : providerType;
    }

    
    @RequiredUIAccess
    public Component createUIComponent(Disposable disposable) {

        CredentialStoreManager credentialStoreManager = CredentialStoreManager.getInstance();

        VerticalLayout buttonsLayout = VerticalLayout.create();

        RadioButton nativeKeychainButton = myProviderGroup.newButton(
            CredentialStorageLocalize.passwordsafeconfigurableInNativeKeychain(),
            ProviderType.KEYCHAIN
        );
        nativeKeychainButton.setVisible(credentialStoreManager.isSupported(ProviderType.KEYCHAIN));

        buttonsLayout.add(nativeKeychainButton);

        boolean keePassSupported = credentialStoreManager.isSupported(ProviderType.KEEPASS);

        RadioButton keePassButton = myProviderGroup.newButton(
            CredentialStorageLocalize.passwordsafeconfigurableInKeepass(),
            ProviderType.KEEPASS
        );
        keePassButton.setVisible(keePassSupported);

        VerticalLayout keePassPanel = VerticalLayout.create();
        keePassPanel.paddingBuilder().leftSet(Space.XX_LARGE).apply();
        // the rows below only mean anything under the KeePass option, so they follow it out of the page
        keePassPanel.setVisible(keePassSupported);
        keePassButton.addValueListener(event -> keePassPanel.setEnabledRecursive(event.getValue()));
        myKeePassPanel = keePassPanel;

        GearActionGroup gearActionGroup = new GearActionGroup();
        gearActionGroup.addAll(
            new ClearKeePassDatabaseAction(),
            new ImportKeePassDatabaseAction(),
            new ChangeKeePassDatabaseMasterPasswordAction()
        );

        FileChooserTextBoxBuilder builder = FileChooserTextBoxBuilder.create(null);
        builder.uiDisposable(disposable);
        builder.dialogTitle(CredentialStorageLocalize.passwordsafeconfigurableKeepassDatabaseFile());
        builder.lastActions(gearActionGroup);

        FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleLocalFileDescriptor();
        descriptor.withFileFilter(file -> "kdbx".equals(file.getExtension()));
        builder.fileChooserDescriptor(descriptor);
        keePassDbFile = builder.build();

        TextBox keePassPathField = keePassDbFile.getComponent();
        Label keePassPathLabel = Label.create(CredentialStorageLocalize.settingsPasswordDatabase());
        keePassPathLabel.setTarget(keePassPathField);

        keePassPanel.add(DockLayout.create().left(keePassPathLabel).center(keePassPathField));

        usePgpKey = CheckBox.create(usePgpKeyText());

        pgpKeyCombo = ComboBox.create(pgpListModel);
        pgpKeyCombo.setTextRenderer(pgpKey -> {
            if (pgpKey == null) {
                return LocalizeValue.empty();
            }
            return LocalizeValue.localizeTODO(pgpKey.getUserId() + "(" + pgpKey.getKeyId() + ")");
        });
        keePassPanel.add(DockLayout.create().left(usePgpKey).center(pgpKeyCombo));

        buttonsLayout.add(keePassButton);
        buttonsLayout.add(keePassPanel);

        keePassPanel.setEnabledRecursive(getActiveProviderType() == ProviderType.KEEPASS);

        RadioButton doNotSaveButton = myProviderGroup.newButton(
            CredentialStorageLocalize.passwordsafeconfigurableDoNotSave(),
            ProviderType.MEMORY_ONLY
        );
        doNotSaveButton.setVisible(credentialStoreManager.isSupported(ProviderType.MEMORY_ONLY));

        buttonsLayout.add(doNotSaveButton);

        LabeledLayout labeledLayout = LabeledLayout.create(CredentialStorageLocalize.passwordsafeconfigurableSavePassword(), buttonsLayout);

        myComponent = labeledLayout;
        return labeledLayout;
    }

    @RequiredUIAccess
    private boolean isKeepassFileLocationChanged(PasswordSafeSettings settings) {
        String newDb = getNewDbFileAsString();
        String currentDb = settings.getKeepassDb();
        return getActiveProviderType() == ProviderType.KEEPASS && !StringUtil.equals(newDb, currentDb);
    }

    @RequiredUIAccess
    public void apply(PasswordSafeSettings settings) throws ConfigurationException {
        String newPgpKeyId = (getNewPgpKey() != null) ? getNewPgpKey().getKeyId() : null;
        boolean pgpKeyChanged = !StringUtil.equals(newPgpKeyId, this.settings.getState().getPgpKeyId());
        ProviderType oldProviderType = this.settings.getProviderType();

        settings.setProviderType(getActiveProviderType());

        ProviderType providerType = this.settings.getProviderType();

        // Close current store (do not save, and close even if not memory-only)
        ((PasswordSafeImpl) PasswordSafe.getInstance()).closeCurrentStore(false, providerType != ProviderType.MEMORY_ONLY);

        PasswordSafeImpl passwordSafe = (PasswordSafeImpl) PasswordSafe.getInstance();
        if (oldProviderType != providerType) {
            if (providerType == ProviderType.MEMORY_ONLY) {
                // Nothing else required.
            }
            else if (providerType == ProviderType.KEYCHAIN) {
                try {
                    CredentialStore store = BasePasswordSafe.createPersistentCredentialStore();
                    if (store == null) {
                        throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordInternalErrorNoAvailableCredentialStoreImplementation());
                    }
                    passwordSafe.setCurrentProvider(store);
                }
                catch (UnsatisfiedLinkError e) {
                    SharedLogger.LOG.warn(e);

                    if (Platform.current().os().isLinux()) {
                        throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordPackageLibsecret10IsNotInstalled());
                    }
                    else {
                        throw new ConfigurationException(LocalizeValue.of(e));
                    }
                }
            }
            else if (providerType == ProviderType.KEEPASS) {
                createAndSaveKeePassDatabaseWithNewOptions(settings);
            }
            else {
                throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordUnknownProviderType(providerType));
            }
        }
        else if (isKeepassFileLocationChanged(settings)) {
            createAndSaveKeePassDatabaseWithNewOptions(settings);
        }
        else if (providerType == ProviderType.KEEPASS && pgpKeyChanged) {
            try {
                KeePassFileManager mgr = createKeePassFileManager();
                if (mgr != null) {
                    mgr.saveMainKeyToApplyNewEncryptionSpec();
                }
            }
            catch (Exception e) {
                SharedLogger.LOG.error(e);
                throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordInternalError(e.getMessage() != null ? e.getMessage() : e.toString()));
            }
        }

        if (providerType == ProviderType.KEEPASS) {
            KeePassFileManager mgr = createKeePassFileManager();
            if (mgr != null) {
                mgr.setCustomMainPasswordIfNeeded(getDefaultDbFile(), myComponent);
            }
        }

        settings.setProviderType(providerType);
    }

    private void createAndSaveKeePassDatabaseWithNewOptions(PasswordSafeSettings settings) throws ConfigurationException {
        Path newDbFile = getNewDbFile();
        if (newDbFile == null) {
            throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordKeepassDatabasePathIsEmpty());
        }

        if (Files.isDirectory(newDbFile)) {
            throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordKeepassDatabaseFileIsDirectory());
        }

        if (!newDbFile.getFileName().toString().endsWith(".kdbx")) {
            throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordKeepassDatabaseFileShouldEndsWithKdbx());
        }

        settings.setKeepassDb(newDbFile.toString());

        KeePassFileManager manager = createKeePassFileManager(newDbFile);
        try {
            manager.useExisting();
        }
        catch (IncorrectMainPasswordException e) {
            throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordMasterPasswordForKeepassDatabaseIsNotCorrect());
        }
        catch (Exception e) {
            SharedLogger.LOG.warn(e);

            throw new ConfigurationException(CredentialStorageLocalize.settingsPasswordInternalError(e.getMessage() != null ? e.getMessage() : e.toString()));
        }
    }

    @RequiredUIAccess
    private Path getNewDbFile() {
        String pathStr = getNewDbFileAsString();
        return (pathStr != null) ? Paths.get(pathStr) : null;
    }

    @RequiredUIAccess
    private String getNewDbFileAsString() {
        if (keePassDbFile == null) {
            return null;
        }
        String text = keePassDbFile.getValue().trim();
        return text.isEmpty() ? null : text;
    }

    private LocalizeValue usePgpKeyText() {
        return (pgpListModel.getSize() == 0)
            ? CredentialStorageLocalize.passwordsafeconfigurableProtectMasterPasswordUsingPgpKeyNoKeys()
            : CredentialStorageLocalize.passwordsafeconfigurableProtectMasterPasswordUsingPgpKey();
    }

    private PgpKey getSelectedPgpKey() {
        String currentKeyId = settings.getState().getPgpKeyId();
        if (currentKeyId == null) {
            return null;
        }
        for (int i = 0; i < pgpListModel.getSize(); i++) {
            PgpKey key = pgpListModel.get(i);
            if (key.getKeyId().equals(currentKeyId)) {
                return key;
            }
        }
        return (pgpListModel.getSize() > 0) ? pgpListModel.get(0) : null;
    }

    @RequiredUIAccess
    private KeePassFileManager createKeePassFileManager() {
        Path newDb = getNewDbFile();
        if (newDb == null) {
            return null;
        }
        return createKeePassFileManager(newDb);
    }

    private KeePassFileManager createKeePassFileManager(Path dbFile) {
        return new KeePassFileManager(
            dbFile,
            KeePassCredentialStore.getDefaultMainPasswordFile(),
            getEncryptionSpec(),
            secureRandom,
            PasswordSafeConfigurableUi::closeCurrentStore
        );
    }

    private EncryptionSpec getEncryptionSpec() {
        PgpKey pgpKey = getNewPgpKey();
        if (pgpKey == null) {
            return new EncryptionSpec(EncryptionSupportFactory.getDefaultEncryptionType(), null);
        }
        else {
            return new EncryptionSpec(EncryptionType.PGP_KEY, pgpKey.getKeyId());
        }
    }

    private @Nullable PgpKey getNewPgpKey() {
        return pgpKeyCombo.getValue();
    }

    // --- Inner action classes ---

    private class ClearKeePassDatabaseAction extends LegacyDumbAwareAction {
        public ClearKeePassDatabaseAction() {
            super(CredentialStorageLocalize.actionTextPasswordSafeClear());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent event) {
            MessageBoxBuilder.<Boolean>create()
                .asQuestion()
                .title(CredentialStorageLocalize.passwordsafeconfigurableClearPasswords())
                .text(CredentialStorageLocalize.passwordsafeconfigurableAreYouSure())
                .button(MessageButtonRole.YES, CredentialStorageLocalize.passwordsafeconfigurableRemovePasswords(), Boolean.TRUE)
                .button(MessageButtonRole.CANCEL, Boolean.FALSE)
                .asDefaultButton()
                .asExitButton()
                .showAsync(myComponent)
                .whenComplete((confirmed, error) -> {
                    if (Boolean.TRUE.equals(confirmed)) {
                        clearPasswords();
                    }
                });
        }

        @RequiredUIAccess
        private void clearPasswords() {
            closeCurrentStore();

            SharedLogger.LOG.info("Passwords cleared", new Error());
            KeePassFileManager mgr = createKeePassFileManager();
            if (mgr != null) {
                mgr.clear();
            }
        }

        @Override
        @RequiredUIAccess
        public void update(AnActionEvent e) {
            Path dbFile = getNewDbFile();
            e.getPresentation().setEnabled(dbFile != null && Files.exists(dbFile));
        }
    }

    private class ImportKeePassDatabaseAction extends DumbAwareAction {
        public ImportKeePassDatabaseAction() {
            super(CredentialStorageLocalize.actionTextPasswordSafeImport());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            closeCurrentStore();

            FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor();
            descriptor.withFileFilter(file -> "kdbx".equals(file.getExtension()));

            FileChooserFactory.getInstance().newBuilder(descriptor)
                .project(e.getData(Project.KEY))
                .showSingle()
                .whenCompleteAsync((path, error) -> {
                    if (error != null) {
                        return;
                    }

                    KeePassFileManager keePassFileManager = createKeePassFileManager();
                    if (keePassFileManager != null) {
                        keePassFileManager.importDatabase(path, myComponent);
                    }
                }, UIAccess.current());
        }
    }

    private class ChangeKeePassDatabaseMasterPasswordAction extends LegacyDumbAwareAction {
        public ChangeKeePassDatabaseMasterPasswordAction() {
            super(
                new MainKeyFileStorage(KeePassCredentialStore.getDefaultMainPasswordFile()).isAutoGenerated()
                    ? CredentialStorageLocalize.actionSetPasswordText()
                    : CredentialStorageLocalize.actionChangePasswordText()
            );
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent event) {
            closeCurrentStore();
            KeePassFileManager mgr = createKeePassFileManager();
            if (mgr == null) {
                return;
            }

            mgr.askAndSetMainKey(
                myComponent,
                LocalizeValue.empty(),
                () -> getTemplatePresentation().setText(CredentialStorageLocalize.settingsPasswordChangeMasterPassword())
            );
        }

        @Override
        @RequiredUIAccess
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(getNewDbFileAsString() != null);
        }
    }

    // --- Static utility method to close the current store ---
    private static void closeCurrentStore() {
        ((PasswordSafeImpl) PasswordSafe.getInstance()).closeCurrentStore(true, false);
    }
}

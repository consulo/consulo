package consulo.credentialStorage.impl.internal.keePass;

import consulo.application.Application;
import consulo.application.ApplicationManager;
import consulo.credentialStorage.impl.internal.encrypt.EncryptionSpec;
import consulo.credentialStorage.impl.internal.kdbx.IncorrectMainPasswordException;
import consulo.credentialStorage.impl.internal.kdbx.Kdbx;
import consulo.credentialStorage.impl.internal.kdbx.KdbxPassword;
import consulo.credentialStorage.impl.internal.kdbx.KeePassDatabase;
import consulo.credentialStorage.localize.CredentialStorageLocalize;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

public class KeePassFileManager {

    private static final Logger LOG = Logger.getInstance(KeePassFileManager.class);

    private final Path file;
    private final EncryptionSpec mainKeyEncryptionSpec;
    private final Supplier<SecureRandom> secureRandomSupplier;
    private final MainKeyFileStorage mainKeyFileStorage;
    private final Runnable closeCurrentStore;

    /**
     * @param closeCurrentStore saves and forgets the store which is in use, called right before its files are replaced: one
     *                          which was opened while a dialog was shown would write its passwords over the new ones
     */
    public KeePassFileManager(
        Path file,
        Path mainKeyFile,
        EncryptionSpec mainKeyEncryptionSpec,
        Supplier<SecureRandom> secureRandomSupplier,
        Runnable closeCurrentStore
    ) {
        this.file = file;
        this.mainKeyEncryptionSpec = mainKeyEncryptionSpec;
        this.secureRandomSupplier = secureRandomSupplier;
        this.mainKeyFileStorage = new MainKeyFileStorage(mainKeyFile);
        this.closeCurrentStore = closeCurrentStore;
    }

    public void clear() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            byte[] mainPassword = mainKeyFileStorage.load();
            if (mainPassword != null) {
                KeePassDatabase db = Kdbx.loadKdbx(file, KdbxPassword.createAndClear(mainPassword));
                KeePassCredentialStore store = new KeePassCredentialStore(file, mainKeyFileStorage, db);
                store.clear();
                store.save(mainKeyEncryptionSpec);
                return;
            }
        }
        catch (Exception e) {
            if (!(e instanceof IncorrectMainPasswordException)
                && (ApplicationManager.getApplication() == null || !ApplicationManager.getApplication().isUnitTestMode())) {
                LOG.error(e);
            }
        }
        try {
            Files.deleteIfExists(file);
        }
        catch (Exception ex) {
            LOG.warn("Failed to delete file: " + file, ex);
        }
    }

    /**
     * Replaces the database with the one of the file, after asking for its password when it is not known.
     */
    @RequiredUIAccess
    public void importDatabase(Path fromFile, @Nullable Component parent) {
        if (file.equals(fromFile)) {
            return;
        }
        try {
            byte[] mainPassword = findMainPassword(fromFile);
            if (mainPassword != null) {
                useDatabase(fromFile, mainPassword);
            }
            else {
                requestDatabasePassword(fromFile, parent);
            }
        }
        catch (Exception e) {
            LOG.warn(e);
            showImportError(parent);
        }
    }

    /**
     * Asks for the password of an existing database and uses it from now on.
     */
    @RequiredUIAccess
    private void requestDatabasePassword(Path databaseFile, @Nullable Component parent) {
        requestMainPassword(
            CredentialStorageLocalize.keePassDialogRequestMainTitle(),
            LocalizeValue.empty(),
            parent,
            value -> {
                try {
                    Kdbx.loadKdbx(databaseFile, new KdbxPassword(value));
                    useDatabase(databaseFile, value);
                    return LocalizeValue.empty();
                }
                catch (IncorrectMainPasswordException e) {
                    return CredentialStorageLocalize.dialogMessageMainPasswordNotCorrect();
                }
                catch (Exception e) {
                    LOG.warn(e);
                    return CredentialStorageLocalize.keePassDialogMessage();
                }
            },
            () -> {
            }
        );
    }

    @RequiredUIAccess
    private static void showImportError(@Nullable Component parent) {
        MessageBoxes.okError(CredentialStorageLocalize.keePassDialogMessage())
            .title(CredentialStorageLocalize.keePassDialogTitleCannotImport())
            .showAsync(parent);
    }

    /**
     * @throws IncorrectMainPasswordException when the database exists, but its password is not known
     */
    public void useExisting() throws IncorrectMainPasswordException, IOException {
        if (Files.exists(file)) {
            byte[] mainPassword = findMainPassword(file);
            if (mainPassword == null) {
                throw new IncorrectMainPasswordException();
            }
            useDatabase(file, mainPassword);
        }
        else {
            // only one key is stored: the database which was used until now opens with it too
            byte[] mainPassword = mainKeyFileStorage.load();
            MainKey mainKey = mainPassword == null
                ? KeePassCredentialStore.generateRandomMainKey(mainKeyEncryptionSpec, secureRandomSupplier.get())
                : createMainKey(mainPassword, mainKeyFileStorage.isAutoGenerated());
            KeePassCredentialStore.saveDatabase(file, new KeePassDatabase(), mainKey, mainKeyFileStorage, secureRandomSupplier.get());
        }
    }

    /**
     * @return the password stored next to the database, or the one stored last, null when none of them opens it
     */
    private byte @Nullable [] findMainPassword(Path databaseFile) throws IOException {
        for (MainKeyFileStorage storage : List.of(
            new MainKeyFileStorage(databaseFile.resolveSibling(KeePassCredentialStore.MAIN_KEY_FILE_NAME)),
            mainKeyFileStorage
        )) {
            byte[] mainPassword = storage.load();
            if (mainPassword == null) {
                continue;
            }
            try {
                Kdbx.loadKdbx(databaseFile, new KdbxPassword(mainPassword));
                return mainPassword;
            }
            catch (IncorrectMainPasswordException e) {
                LOG.warn("The stored main key does not open \"" + databaseFile + "\"");
            }
        }
        return null;
    }

    private void useDatabase(Path databaseFile, byte[] mainPassword) throws IOException {
        closeCurrentStore.run();
        if (!databaseFile.equals(file)) {
            Files.copy(databaseFile, file, StandardCopyOption.REPLACE_EXISTING);
        }
        mainKeyFileStorage.save(createMainKey(mainPassword, false));
    }

    @RequiredUIAccess
    public void askAndSetMainKey(@Nullable Component parent, LocalizeValue topNote, Runnable onPasswordSet) {
        try {
            loadDatabase();
        }
        catch (IncorrectMainPasswordException e) {
            requestCurrentAndNewPassword(parent, onPasswordSet);
            return;
        }
        catch (Exception e) {
            LOG.warn(e);
            showImportError(parent);
            return;
        }

        requestMainPassword(
            CredentialStorageLocalize.keePassDialogTitleSetMainPassword(),
            topNote,
            parent,
            value -> {
                try {
                    // again, passwords can be stored while the dialog is shown
                    closeCurrentStore.run();
                    KeePassDatabase db = loadDatabase();
                    KeePassCredentialStore.saveDatabase(file, db, createMainKey(value, false), mainKeyFileStorage, secureRandomSupplier.get());
                    return LocalizeValue.empty();
                }
                catch (Exception e) {
                    LOG.warn(e);
                    return CredentialStorageLocalize.keePassDialogMessage();
                }
            },
            onPasswordSet
        );
    }

    private KeePassDatabase loadDatabase() throws IOException {
        if (!Files.exists(file)) {
            return new KeePassDatabase();
        }
        byte[] mainPassword = mainKeyFileStorage.load();
        if (mainPassword == null) {
            throw new IncorrectMainPasswordException(true);
        }
        return Kdbx.loadKdbx(file, new KdbxPassword(mainPassword));
    }

    @RequiredUIAccess
    private void requestCurrentAndNewPassword(@Nullable Component parent, Runnable onPasswordSet) {
        showDialog(parent, new ChangeMainPasswordDialogDescriptor(this::changeMainPassword)).whenComplete((value, error) -> {
            if (error == null) {
                onPasswordSet.run();
            }
        });
    }

    private LocalizeValue changeMainPassword(byte[] current, byte[] newPassword) {
        try {
            closeCurrentStore.run();
            KeePassDatabase db = Kdbx.loadKdbx(file, KdbxPassword.createAndClear(current));
            KeePassCredentialStore.saveDatabase(file, db, createMainKey(newPassword, false), mainKeyFileStorage, secureRandomSupplier.get());
            return LocalizeValue.empty();
        }
        catch (IncorrectMainPasswordException e) {
            return CredentialStorageLocalize.keePassValidationInfoCurrentPasswordIncorrect();
        }
        catch (Exception e) {
            LOG.warn(e);
            return CredentialStorageLocalize.keePassDialogMessage();
        }
    }

    @RequiredUIAccess
    private static CompletableFuture<DialogValue> showDialog(@Nullable Component parent, DialogDescriptor descriptor) {
        DialogService dialogService = Application.get().getInstance(DialogService.class);
        Dialog dialog = parent == null ? dialogService.build(descriptor) : dialogService.build(parent, descriptor);
        return dialog.showAsync();
    }

    private MainKey createMainKey(byte[] value, boolean isAutoGenerated) {
        return new MainKey(value, isAutoGenerated, mainKeyEncryptionSpec);
    }

    @RequiredUIAccess
    private static void requestMainPassword(
        LocalizeValue title,
        LocalizeValue topNote,
        @Nullable Component parent,
        Function<byte[], LocalizeValue> okHandler,
        Runnable onChanged
    ) {
        showDialog(parent, new SetMainPasswordDialogDescriptor(title, okHandler, topNote)).whenComplete((dialogValue, throwable) -> {
            if (dialogValue instanceof SetMainPasswordDialogDescriptor.NewMasterPasswordResult) {
                onChanged.run();
            }
        });
    }

    public void saveMainKeyToApplyNewEncryptionSpec() {
        byte[] existing = mainKeyFileStorage.load();
        if (existing == null) {
            return;
        }
        mainKeyFileStorage.save(createMainKey(existing, mainKeyFileStorage.isAutoGenerated()));
    }

    @RequiredUIAccess
    public void setCustomMainPasswordIfNeeded(Path defaultDbFile, @Nullable Component parent) {
        if (file.equals(defaultDbFile)) {
            return;
        }
        if (!mainKeyFileStorage.isAutoGenerated()) {
            return;
        }
        askAndSetMainKey(parent, CredentialStorageLocalize.keePassTopNote(), () -> {
        });
    }
}

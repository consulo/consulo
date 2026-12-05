package consulo.externalService.internal;

import consulo.container.boot.ContainerPathManager;
import org.jspecify.annotations.Nullable;

import java.io.File;

/**
 * @author VISTALL
 * @since 2026-12-05
 */
public final class MacAppUpdate {
    public static final String UPDATE_FOLDER = "update";
    public static final String APP_NAME = "Consulo.app";
    public static final String ERROR_FILE = "update-error.txt";

    private MacAppUpdate() {
    }

    public static File getUpdateDirectory() {
        return new File(ContainerPathManager.get().getExternalPlatformDirectory(), UPDATE_FOLDER);
    }

    public static File getStagedApp() {
        return new File(getUpdateDirectory(), APP_NAME);
    }

    public static File getErrorFile() {
        return new File(ContainerPathManager.get().getExternalPlatformDirectory(), ERROR_FILE);
    }

    public static @Nullable File findInstalledApp() {
        File appDirectory = ContainerPathManager.get().getAppHomeDirectory().getParentFile();
        if (appDirectory == null || !appDirectory.getName().toLowerCase().endsWith(".app")) {
            return null;
        }

        if (appDirectory.getPath().contains("/AppTranslocation/")) {
            return null;
        }

        return appDirectory;
    }
}

// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.impl.zombie;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionImpl;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.CachesInvalidator;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.util.io.FileUtil;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

@Singleton
@ServiceAPI(ComponentScope.APPLICATION)
@ServiceImpl
public final class NecropolisDestroyer {
    private static final Logger LOG = Logger.getInstance(NecropolisDestroyer.class);

    private boolean myCleaned;

    private static Path markerFile() {
        return NecropolisImpl.necropolisPath().resolve(".invalidated");
    }

    public synchronized void cleanGravesIfNeeded() {
        if (myCleaned) {
            return;
        }
        Path markerFile = markerFile();
        if (Files.exists(markerFile)) {
            cleanGraves(markerFile.getParent());
        }
        myCleaned = true;
    }

    private static void cleanGraves(Path cachePath) {
        LOG.info("destroying necropolis");
        if (!FileUtil.delete(cachePath)) {
            LOG.error("destroying necropolis error " + cachePath.getFileName());
        }
    }

    @Override
    public synchronized String toString() {
        return "NecropolisDestroyer(cleaned=" + myCleaned + ")";
    }

    @ExtensionImpl
    public static class InvalidationRequest extends CachesInvalidator {
        @Override
        public LocalizeValue getDescription() {
            return LocalizeValue.localizeTODO("Invalidate editor markup cache");
        }

        @Override
        public void invalidateCaches() {
            markInvalidated();
        }

        private static void markInvalidated() {
            Path markerFile = markerFile();
            try {
                Files.createDirectories(markerFile.getParent());
                Files.write(markerFile, new byte[0], StandardOpenOption.WRITE, StandardOpenOption.CREATE);
            }
            catch (IOException e) {
                LOG.error("error while creating invalidation marker file", e);
            }
        }
    }
}

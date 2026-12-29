/*
 * Copyright 2013-2017 consulo.io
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
package consulo.ide.impl.idea.unscramble;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.ApplicationPropertiesComponent;
import consulo.component.messagebus.MessageBusConnection;
import consulo.execution.unscramble.StacktraceAnalyzer;
import consulo.execution.unscramble.UnscrambleSupport;
import consulo.project.ui.wm.event.ApplicationActivationListener;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What was chosen in the dialog of a stack trace the last time, and whether the ones copied outside are shown on their own.
 *
 * @author VISTALL
 * @since 01-Nov-17
 */
@Singleton
@ServiceAPI(value = ComponentScope.APPLICATION, lazy = false)
@ServiceImpl
public class UnscrambleManager {
    private static final String KEY = "analyze.exceptions.on.the.fly";
    private static final String LOG_FILE_LAST_KEY = "UNSCRAMBLE_LOG_FILE_LAST_URL";
    private static final String LOG_FILES_KEY = "UNSCRAMBLE_LOG_FILE_URL";
    private static final String LOG_FILES_SEPARATOR = ":::";
    private static final int LOG_FILES_LIMIT = 10;
    private static final String UNSCRAMBLER_KEY = "UNSCRAMBLER_ID_USED";

    private final Application myApplication;
    private final ApplicationPropertiesComponent myProperties;
    private final StacktraceAnalyzerListener myListener;

    private @Nullable MessageBusConnection myConnection;

    @Inject
    public UnscrambleManager(Application application, ApplicationPropertiesComponent properties) {
        myApplication = application;
        myProperties = properties;
        myListener = new StacktraceAnalyzerListener(application, this);
        updateConnection();
    }

    public boolean isEnabled() {
        return myProperties.getBoolean(KEY, false);
    }

    public void setEnabled(boolean enabled) {
        myProperties.setValue(KEY, enabled, false);

        updateConnection();
    }

    private void updateConnection() {
        MessageBusConnection connection = myConnection;
        if (connection != null) {
            myConnection = null;
            connection.disconnect();
        }

        if (isEnabled()) {
            connection = myApplication.getMessageBus().connect();
            connection.subscribe(ApplicationActivationListener.class, myListener);
            myConnection = connection;
        }
    }

    /**
     * @return the unscramblers which know the stack traces of the analyzer
     */
    List<UnscrambleSupport> getUnscramblers(StacktraceAnalyzer analyzer) {
        return myApplication.getExtensionPoint(UnscrambleSupport.class).collectFiltered(support -> support.isAvailable(analyzer));
    }

    /**
     * @return null when none was used, or it does not know the stack traces of the analyzer
     */
    @Nullable UnscrambleSupport getLastUnscrambler(StacktraceAnalyzer analyzer) {
        String id = myProperties.getValue(UNSCRAMBLER_KEY);
        return id == null ? null : ContainerUtil.find(getUnscramblers(analyzer), support -> support.getId().equals(id));
    }

    void setLastUnscrambler(@Nullable UnscrambleSupport unscrambler) {
        myProperties.setValue(UNSCRAMBLER_KEY, unscrambler == null ? null : unscrambler.getId());
    }

    /**
     * @return the log files used before, the last one first
     */
    List<String> getLogFiles() {
        String saved = StringUtil.notNullize(myProperties.getValue(LOG_FILES_KEY));
        List<String> logFiles = new ArrayList<>(StringUtil.split(saved, LOG_FILES_SEPARATOR));
        String last = myProperties.getValue(LOG_FILE_LAST_KEY);
        if (!StringUtil.isEmpty(last)) {
            logFiles.remove(last);
            logFiles.addFirst(last);
        }
        return logFiles;
    }

    /**
     * @return the log file used the last time, empty when there was none
     */
    String getLastLogFile() {
        String last = myProperties.getValue(LOG_FILE_LAST_KEY);
        if (last != null) {
            return last;
        }
        List<String> logFiles = getLogFiles();
        return logFiles.isEmpty() ? "" : logFiles.getFirst();
    }

    /**
     * @param logFile empty when none is used, the ones used before are still offered then
     */
    void setLastLogFile(String logFile) {
        List<String> logFiles = getLogFiles();
        if (!logFile.isEmpty()) {
            logFiles.remove(logFile);
            logFiles.addFirst(logFile);
        }
        List<String> kept = logFiles.subList(0, Math.min(logFiles.size(), LOG_FILES_LIMIT));
        myProperties.setValue(LOG_FILES_KEY, String.join(LOG_FILES_SEPARATOR, kept));
        myProperties.setValue(LOG_FILE_LAST_KEY, logFile);
    }
}

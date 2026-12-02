// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.virtualFileSystem.nativeWatcher;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.localize.ApplicationLocalize;
import consulo.component.util.NativeFileLoader;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.process.ProcessHandler;
import consulo.process.ProcessOutputTypes;
import consulo.process.internal.OSProcessHandler;
import consulo.process.io.BaseDataReader;
import consulo.process.io.BaseOutputReader;
import consulo.util.dataholder.Key;
import consulo.util.io.CharsetToolkit;
import consulo.util.lang.*;
import consulo.util.collection.ContainerUtil;
import consulo.virtualFileSystem.ManagingFS;
import consulo.virtualFileSystem.impl.internal.watcher.FileWatcherNotificationSink;
import consulo.virtualFileSystem.impl.internal.watcher.PluggableFileWatcher;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author dslomov
 */
@ExtensionImpl(profiles = ComponentProfiles.PRODUCTION)
public class NativeFileWatcherImpl extends PluggableFileWatcher {
  private static final Logger LOG = Logger.getInstance(NativeFileWatcherImpl.class);

  @SuppressWarnings("SpellCheckingInspection")
  private static final String PROPERTY_WATCHER_DISABLED = "consulo.filewatcher.disabled";
  @SuppressWarnings("SpellCheckingInspection")
  private static final String PROPERTY_WATCHER_EXECUTABLE_PATH = "consulo.filewatcher.executable.path";
  private static final Path PLATFORM_NOT_SUPPORTED = Path.of("(platform not supported)");
  private static final String ROOTS_COMMAND = "ROOTS";
  private static final String EXIT_COMMAND = "EXIT";
  private static final int MAX_PROCESS_LAUNCH_ATTEMPT_COUNT = 10;

  private @Nullable FileWatcherNotificationSink myNotificationSink;
  private @Nullable Path myExecutable;

  private volatile @Nullable MyProcessHandler myProcessHandler;
  private final AtomicInteger myStartAttemptCount = new AtomicInteger(0);
  private volatile boolean myIsShuttingDown;
  private final AtomicInteger mySettingRoots = new AtomicInteger(0);
  private volatile List<String> myRecursiveWatchRoots = Collections.emptyList();
  private volatile List<String> myFlatWatchRoots = Collections.emptyList();
  private final String[] myLastChangedPaths = new String[2];
  private int myLastChangedPathIndex;
  private final Application myApplication;

  @Inject
  public NativeFileWatcherImpl(Application application) {
    myApplication = application;
  }

  @Override
  public void initialize(ManagingFS managingFS, FileWatcherNotificationSink notificationSink) {
    myNotificationSink = notificationSink;

    boolean disabled = isDisabled();
    myExecutable = getExecutablePath();

    if (disabled) {
      LOG.info("Native file watcher is disabled");
    }
    else if (myExecutable == PLATFORM_NOT_SUPPORTED) {
      notifyOnFailure(ApplicationLocalize.watcherExeNotExists());
    }
    else if (!Files.exists(myExecutable)) {
      notifyOnFailure(ApplicationLocalize.watcherExeNotFound());
    }
    else if (!Files.isExecutable(myExecutable)) {
      notifyOnFailure(ApplicationLocalize.watcherExeNotExe(myExecutable));
    }
    else {
      try {
        startupProcess(false);
        LOG.info("Native file watcher is operational.");
      }
      catch (IOException e) {
        LOG.warn(e);
        notifyOnFailure(ApplicationLocalize.watcherFailedToStart());
      }
    }
  }

  @Override
  public void dispose() {
    myIsShuttingDown = true;
    shutdownProcess();
  }

  @Override
  public boolean isOperational() {
    return myProcessHandler != null;
  }

  @Override
  public boolean isSettingRoots() {
    return isOperational() && mySettingRoots.get() > 0;
  }

  @Override
  public boolean isApplicable(FileSystem fileSystem) {
    return fileSystem == FileSystems.getDefault();
  }

  @Override
  public void setWatchRoots(List<Path> recursive, List<Path> flat) {
    setWatchRoots(ContainerUtil.map(recursive, Path::toString), ContainerUtil.map(flat, Path::toString), false);
  }

  /**
   * Subclasses should override this method if they want to use custom logic to disable their file watcher.
   */
  protected boolean isDisabled() {
    return Boolean.getBoolean(PROPERTY_WATCHER_DISABLED);
  }

  /**
   * Subclasses should override this method to provide a custom binary to run.
   */
  public static Path getExecutablePath() {
    Path path = getExecutablePathImpl();
    if (path == null) {
      return PLATFORM_NOT_SUPPORTED;
    }
    return path.toAbsolutePath();
  }

  @SuppressWarnings("SpellCheckingInspection")
  public static @Nullable Path getExecutablePathImpl() {
    String execPath = System.getProperty(PROPERTY_WATCHER_EXECUTABLE_PATH);
    if (execPath != null) return Path.of(execPath);

    Platform platform = Platform.current();
    return NativeFileLoader.findExecutablePath(platform.mapAnyExecutableName("fsnotifier"));
  }

  /* internal stuff */

  private void notifyOnFailure(LocalizeValue cause) {
    sink().notifyUserOnFailure(cause);
  }

  /**
   * Where the watcher reports - set when it is initialized, before it starts.
   */
  private FileWatcherNotificationSink sink() {
    return Objects.requireNonNull(myNotificationSink, "the watcher is not initialized");
  }

  private void startupProcess(boolean restart) throws IOException {
    if (myIsShuttingDown) {
      return;
    }
    if (ShutDownTracker.isShutdownHookRunning()) {
      myIsShuttingDown = true;
      return;
    }

    if (myStartAttemptCount.incrementAndGet() > MAX_PROCESS_LAUNCH_ATTEMPT_COUNT) {
      notifyOnFailure(ApplicationLocalize.watcherFailedToStart());
      return;
    }

    if (restart) {
      shutdownProcess();
    }

    Path executable = Objects.requireNonNull(myExecutable, "the watcher has no executable");
    LOG.info("Starting file watcher: " + executable);
    ProcessBuilder processBuilder = new ProcessBuilder(executable.toString());
    Process process = processBuilder.start();
    MyProcessHandler processHandler = new MyProcessHandler(process, executable.getFileName().toString());
    myProcessHandler = processHandler;
    processHandler.startNotify();

    if (restart) {
      List<String> recursive = myRecursiveWatchRoots;
      List<String> flat = myFlatWatchRoots;
      if (recursive.size() + flat.size() > 0) {
        setWatchRoots(recursive, flat, true);
      }
    }
  }

  private void shutdownProcess() {
    ProcessHandler processHandler = myProcessHandler;
    if (processHandler != null) {
      if (!processHandler.isProcessTerminated()) {
        try {
          writeLine(EXIT_COMMAND);
        }
        catch (IOException ignore) {
        }
        if (!processHandler.waitFor(10)) {
          myApplication.executeOnPooledThread(() -> {
            if (!processHandler.waitFor(500)) {
              LOG.warn("File watcher is still alive. Doing a force quit.");
              processHandler.destroyProcess();
            }
          });
        }
      }

      myProcessHandler = null;
    }
  }

  private void setWatchRoots(List<String> recursive, List<String> flat, boolean restart) {
    if (myProcessHandler == null || myProcessHandler.isProcessTerminated()) return;

    if (myApplication.isDisposeInProgress()) {
      recursive = flat = Collections.emptyList();
    }

    if (!restart && myRecursiveWatchRoots.equals(recursive) && myFlatWatchRoots.equals(flat)) {
      return;
    }

    mySettingRoots.incrementAndGet();
    myRecursiveWatchRoots = recursive;
    myFlatWatchRoots = flat;

    try {
      writeLine(ROOTS_COMMAND);
      for (String path : recursive) {
        writeLine(path);
      }
      for (String path : flat) {
        writeLine("|" + path);
      }
      writeLine("#");
    }
    catch (IOException e) {
      LOG.warn(e);
    }
  }

  private void writeLine(String line) throws IOException {
    if (LOG.isTraceEnabled()) LOG.trace("<< " + line);
    MyProcessHandler processHandler = myProcessHandler;
    if (processHandler != null) {
      processHandler.writeLine(line);
    }
  }

  @Override
  public void resetChangedPaths() {
    synchronized (myLastChangedPaths) {
      myLastChangedPathIndex = 0;
      Arrays.fill(myLastChangedPaths, null);
    }
  }

  private static final Charset CHARSET =
    Platform.current().os().isWindows() || Platform.current().os().isMac() ? StandardCharsets.UTF_8 : CharsetToolkit.getPlatformCharset();

  private static final BaseOutputReader.Options READER_OPTIONS = new BaseOutputReader.Options() {
    @Override
    public BaseDataReader.SleepingPolicy policy() {
      return BaseDataReader.SleepingPolicy.BLOCKING;
    }

    @Override
    public boolean sendIncompleteLines() {
      return false;
    }

    @Override
    public boolean withSeparators() {
      return false;
    }
  };

  @SuppressWarnings("SpellCheckingInspection")
  private enum WatcherOp {
    GIVEUP,
    RESET,
    UNWATCHEABLE,
    REMAP,
    MESSAGE,
    CREATE,
    DELETE,
    STATS,
    CHANGE,
    DIRTY,
    RECDIRTY
  }

  private class MyProcessHandler extends OSProcessHandler {
    private final BufferedWriter myWriter;
    private @Nullable WatcherOp myLastOp;
    private final List<String> myLines = new ArrayList<>();

    private MyProcessHandler(Process process, String commandLine) {
      super(process, commandLine, CHARSET);
      myWriter = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), CHARSET));
    }

    private void writeLine(String line) throws IOException {
      myWriter.write(line);
      myWriter.newLine();
      myWriter.flush();
    }

    
    @Override
    protected BaseOutputReader.Options readerOptions() {
      return READER_OPTIONS;
    }

    @Override
    protected void notifyProcessTerminated(int exitCode) {
      super.notifyProcessTerminated(exitCode);

      String message = "Watcher terminated with exit code " + exitCode;
      if (myIsShuttingDown) {
        LOG.info(message);
      }
      else {
        LOG.warn(message);
      }

      myProcessHandler = null;

      try {
        startupProcess(true);
      }
      catch (IOException e) {
        shutdownProcess();
        LOG.warn("Watcher terminated and attempt to restart has failed. Exiting watching thread.", e);
      }
    }

    @Override
    public void notifyTextAvailable(String line, Key outputType) {
      if (outputType == ProcessOutputTypes.STDERR) {
        LOG.warn(line);
      }
      if (outputType != ProcessOutputTypes.STDOUT) {
        return;
      }

      if (LOG.isTraceEnabled()) LOG.trace(">> " + line);

      if (myLastOp == null) {
        WatcherOp watcherOp;
        try {
          watcherOp = WatcherOp.valueOf(line);
        }
        catch (IllegalArgumentException e) {
          String message = "Illegal watcher command: '" + line + "'";
          if (line.length() <= 20) message += " " + Arrays.toString(line.chars().toArray());
          LOG.error(message);
          return;
        }

        if (watcherOp == WatcherOp.GIVEUP) {
          notifyOnFailure(ApplicationLocalize.watcherGaveUp());
          myIsShuttingDown = true;
        }
        else if (watcherOp == WatcherOp.RESET) {
          sink().notifyReset(null);
        }
        else {
          myLastOp = watcherOp;
        }
      }
      else if (myLastOp == WatcherOp.MESSAGE) {
        LOG.warn(line);
        notifyOnFailure(LocalizeValue.of(line));
        myLastOp = null;
      }
      else if (myLastOp == WatcherOp.REMAP || myLastOp == WatcherOp.UNWATCHEABLE) {
        if ("#".equals(line)) {
          if (myLastOp == WatcherOp.REMAP) {
            processRemap();
          }
          else {
            mySettingRoots.decrementAndGet();
            processUnwatchable();
          }
          myLines.clear();
          myLastOp = null;
        }
        else {
          myLines.add(line);
        }
      }
      else {
        String path = StringUtil.trimEnd(line.replace('\0', '\n'), File.separator);  // unescape
        processChange(path, myLastOp);
        myLastOp = null;
      }
    }

    private void processRemap() {
      Set<Couple<Path>> pairs = new HashSet<>();
      for (int i = 0; i < myLines.size() - 1; i += 2) {
        Path from = toPath(myLines.get(i));
        Path to = toPath(myLines.get(i + 1));
        if (from != null && to != null) {
          pairs.add(Couple.of(from, to));
        }
      }
      sink().notifyMapping(pairs);
    }

    private void processUnwatchable() {
      sink().notifyManualWatchRoots(ContainerUtil.mapNotNull(myLines, NativeFileWatcherImpl::toPath));
    }

    private void processChange(String pathString, WatcherOp op) {
      String path = pathString;
      Path nioPath = toPath(path);
      if (nioPath == null) {
        return;
      }
      if (Platform.current().os().isWindows() && op == WatcherOp.RECDIRTY) {
        sink().notifyReset(nioPath);
        return;
      }

      if ((op == WatcherOp.CHANGE || op == WatcherOp.STATS) && isRepetition(path)) {
        if (LOG.isTraceEnabled()) LOG.trace("repetition: " + path);
        return;
      }

      if (Platform.current().os().isMac()) {
        path = Normalizer.normalize(path, Normalizer.Form.NFC);
        nioPath = toPath(path);
        if (nioPath == null) {
          return;
        }
      }

      switch (op) {
        case STATS:
        case CHANGE:
          sink().notifyDirtyPath(nioPath);
          break;

        case CREATE:
        case DELETE:
          sink().notifyPathCreatedOrDeleted(nioPath);
          break;

        case DIRTY:
          sink().notifyDirtyDirectory(nioPath);
          break;

        case RECDIRTY:
          sink().notifyDirtyPathRecursive(nioPath);
          break;

        default:
          LOG.error("Unexpected op: " + op);
      }
    }
  }

  protected boolean isRepetition(String path) {
    // collapse subsequent change file change notifications that happen once we copy large file,
    // this allows reduction of path checks at least 20% for Windows
    synchronized (myLastChangedPaths) {
      for (int i = 0; i < myLastChangedPaths.length; ++i) {
        int last = myLastChangedPathIndex - i - 1;
        if (last < 0) last += myLastChangedPaths.length;
        String lastChangedPath = myLastChangedPaths[last];
        if (lastChangedPath != null && lastChangedPath.equals(path)) {
          return true;
        }
      }

      myLastChangedPaths[myLastChangedPathIndex++] = path;
      if (myLastChangedPathIndex == myLastChangedPaths.length) myLastChangedPathIndex = 0;
    }

    return false;
  }

  @Override
  @TestOnly
  public void startup() throws IOException {
    myIsShuttingDown = false;
    myStartAttemptCount.set(0);
    startupProcess(false);
  }

  @Override
  @TestOnly
  public void shutdown() throws InterruptedException {
    MyProcessHandler processHandler = myProcessHandler;
    if (processHandler != null) {
      myIsShuttingDown = true;
      shutdownProcess();

      long t = System.currentTimeMillis();
      while (!processHandler.isProcessTerminated()) {
        if (System.currentTimeMillis() - t > 5000) {
          throw new InterruptedException("Timed out waiting watcher process to terminate");
        }
        TimeoutUtil.sleep(100);
      }
    }
  }

  /**
   * A path the native watcher reports - of this machine.
   */
  private static @Nullable Path toPath(String path) {
    try {
      return Path.of(path);
    }
    catch (InvalidPathException e) {
      LOG.debug(e);
      return null;
    }
  }
}

package consulo.remoteServer.runtime;

import consulo.util.lang.function.ThrowingRunnable;

import java.util.concurrent.Executor;

/**
 * @author nik
 */
public interface ServerTaskExecutor extends Executor {
  void submit(Runnable command);

  void submit(ThrowingRunnable<?> command, RemoteOperationCallback callback);
}

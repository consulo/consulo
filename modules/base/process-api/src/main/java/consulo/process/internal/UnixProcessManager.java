// Copyright 2000-2017 JetBrains s.r.o.
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
// http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
package consulo.process.internal;

import com.sun.jna.Library;
import com.sun.jna.Native;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.util.jna.JnaLoader;
import consulo.util.lang.ref.SimpleReference;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.*;
import java.util.function.Predicate;

/**
 * Use {@code consulo.ide.impl.idea.execution.process.OSProcessUtil} wherever possible.
 *
 * @author traff
 */
public class UnixProcessManager {
    private static final Logger LOG = Logger.getInstance(UnixProcessManager.class);

    public static final int SIGINT = 2;
    public static final int SIGQUIT = 3;
    public static final int SIGKILL = 9;
    public static final int SIGTERM = 15;

    @SuppressWarnings("SpellCheckingInspection")
    private interface CLib extends Library {
        int getpid();

        int kill(int pid, int signal);
    }

    private static final CLib C_LIB;

    static {
        CLib lib = null;
        try {
            if (Platform.current().os().isUnix() && JnaLoader.isLoaded()) {
                lib = Native.load("c", CLib.class);
            }
        }
        catch (Throwable t) {
            Logger.getInstance(UnixProcessManager.class).warn("Can't load standard library", t);
        }
        C_LIB = lib;
    }

    private UnixProcessManager() {
    }

    @Deprecated
    public static int getProcessId(Process process) {
        return (int) process.pid();
    }

    @Deprecated
    public static int getCurrentProcessId() {
        return (int) ProcessHandle.current().pid();
    }

    public static int sendSignal(int pid, int signal) {
        checkCLib();
        return C_LIB.kill(pid, signal);
    }

    private static void checkCLib() {
        if (C_LIB == null) {
            throw new IllegalStateException(
                "Couldn't load c library, OS: " + Platform.current().os().name() + ", isUnix: " + Platform.current().os().isUnix()
            );
        }
    }

    public static boolean sendSigIntToProcessTree(Process process) {
        return sendSignalToProcessTree(process, SIGINT);
    }

    public static boolean sendSigKillToProcessTree(Process process) {
        return sendSignalToProcessTree(process, SIGKILL);
    }

    public static boolean sendSignalToProcessTree(Process process, int signal) {
        try {
            return sendSignalToProcessTree(getProcessId(process), signal);
        }
        catch (Exception e) {
            LOG.warn("Error killing the process", e);
            return false;
        }
    }

    public static boolean sendSignalToProcessTree(int processId, int signal) {
        checkCLib();

        int our_pid = C_LIB.getpid();
        if (LOG.isDebugEnabled()) {
            LOG.debug("Sending signal " + signal + " to process tree with root PID " + processId);
        }

        SimpleReference<Integer> foundPid = new SimpleReference<>();
        ProcessInfo processInfo = new ProcessInfo();
        List<Integer> childrenPids = new ArrayList<>();

        findChildProcesses(our_pid, processId, foundPid, processInfo, childrenPids);

        // result is true if signal was sent to at least one process
        boolean result;
        if (!foundPid.isNull()) {
            processInfo.killProcTree(foundPid.get(), signal);
            result = true;
        }
        else {
            for (Integer pid : childrenPids) {
                processInfo.killProcTree(pid, signal);
            }
            result = !childrenPids.isEmpty(); //we've tried to kill at least one process
        }
        if (LOG.isDebugEnabled()) {
            LOG.debug("Done sending signal " + signal + "; found: " + foundPid.get() + ", children: " + childrenPids + ", result: " + result);
        }

        return result;
    }

    private static void findChildProcesses(
        int ourPid,
        int processPid,
        SimpleReference<Integer> foundPid,
        ProcessInfo processInfo,
        List<Integer> childrenPids
    ) {
        SimpleReference<Boolean> ourPidFound = SimpleReference.create(false);
        processPSOutput(getPSCmd(false), s -> {
            StringTokenizer st = new StringTokenizer(s, " ");

            int parent_pid = Integer.parseInt(st.nextToken());
            int pid = Integer.parseInt(st.nextToken());

            processInfo.register(pid, parent_pid);

            if (parent_pid == processPid) {
                childrenPids.add(pid);
            }

            if (pid == ourPid) {
                ourPidFound.set(true);
            }
            else if (pid == processPid) {
                if (parent_pid == ourPid || ourPid == -1) {
                    foundPid.set(pid);
                }
                else {
                    throw new IllegalStateException("Process (pid=" + processPid + ") is not our child(our pid = " + ourPid + ")");
                }
            }
            return false;
        });
        if (ourPid != -1 && !ourPidFound.get()) {
            throw new IllegalStateException("IDE pid is not found in ps list(" + ourPid + ")");
        }
    }

    public static void processPSOutput(String[] cmd, Predicate<String> processor) {
        processCommandOutput(cmd, processor, true, true);
    }

    public static void processCommandOutput(String[] cmd, Predicate<String> processor, boolean skipFirstLine, boolean throwOnError) {
        try {
            Process p = Runtime.getRuntime().exec(cmd);
            processCommandOutput(p, processor, skipFirstLine, throwOnError);
        }
        catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void processCommandOutput(
        Process process,
        Predicate<String> processor,
        boolean skipFirstLine,
        boolean throwOnError
    ) throws IOException {
        BufferedReader stdOutput = new BufferedReader(new InputStreamReader(process.getInputStream()));
        try {
            BufferedReader stdError = new BufferedReader(new InputStreamReader(process.getErrorStream()));
            try {
                if (skipFirstLine) {
                    stdOutput.readLine(); //ps output header
                }
                String s;
                while ((s = stdOutput.readLine()) != null) {
                    processor.test(s);
                }

                StringBuilder errorStr = new StringBuilder();
                while ((s = stdError.readLine()) != null) {
                    if (s.contains("environment variables being ignored")) {  // PY-8160
                        continue;
                    }
                    errorStr.append(s).append("\n");
                }
                if (throwOnError && errorStr.length() > 0) {
                    throw new IOException("Error reading ps output:" + errorStr.toString());
                }
            }
            finally {
                stdError.close();
            }
        }
        finally {
            stdOutput.close();
        }
    }

    public static String[] getPSCmd(boolean commandLineOnly) {
        return getPSCmd(commandLineOnly, false);
    }

    public static String[] getPSCmd(boolean commandLineOnly, boolean isShortenCommand) {
        String psCommand = "/bin/ps";
        if (!new File(psCommand).isFile()) {
            psCommand = "ps";
        }
        if (Platform.current().os().isLinux()) {
            return new String[]{psCommand, "-e", "--format", commandLineOnly ? "%a" : "%P%p%a"};
        }
        else if (Platform.current().os().isMac() || Platform.current().os().isFreeBSD()) {
            String command = isShortenCommand ? "comm" : "command";
            return new String[]{psCommand, "-ax", "-o", commandLineOnly ? command : "ppid,pid," + command};
        }
        else {
            throw new IllegalStateException(System.getProperty("os.name") + " is not supported.");
        }
    }

    private static class ProcessInfo {
        private Map<Integer, List<Integer>> BY_PARENT = new TreeMap<>(); // pid -> list of children pids

        public void register(Integer pid, Integer parentPid) {
            List<Integer> children = BY_PARENT.get(parentPid);
            if (children == null) {
                BY_PARENT.put(parentPid, children = new LinkedList<>());
            }
            children.add(pid);
        }

        public void killProcTree(int pid, int signal) {
            List<Integer> children = BY_PARENT.get(pid);
            if (children != null) {
                for (int child : children) {
                    killProcTree(child, signal);
                }
            }
            if (LOG.isDebugEnabled()) {
                LOG.debug("Sending signal " + signal + " to PID " + pid);
            }
            sendSignal(pid, signal);
        }
    }

    /**
     * @deprecated to be removed in IDEA 2018
     */
    public static int getProcessPid(Process process) {
        return getProcessId(process);
    }
}
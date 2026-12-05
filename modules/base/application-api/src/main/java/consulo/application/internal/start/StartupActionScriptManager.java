/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.application.internal.start;

import consulo.application.internal.ApplicationInfo;
import consulo.component.util.BuildNumber;
import consulo.container.boot.ContainerPathManager;
import consulo.logging.Logger;
import consulo.util.io.FileUtil;
import consulo.util.io.zip.ZipUtil;
import org.jdom.Document;
import org.jdom.Element;
import org.jdom.input.SAXBuilder;
import org.jdom.input.sax.XMLReaders;
import org.jdom.output.Format;
import org.jdom.output.XMLOutputter;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.io.*;
import java.text.MessageFormat;
import java.util.*;

/**
 * @author cdr
 * <p>
 * FIXME [VISTALL] In ideal world this class must be moved to containter-impl module
 */
public class StartupActionScriptManager {
  public interface ActionCommand {
    void execute(Logger logger) throws IOException;
  }

  public static class UnzipCommand implements ActionCommand {
    private static final String action = "unzip";

    private File mySource;
    private @Nullable FilenameFilter myFilenameFilter;
    private File myDestination;

    public UnzipCommand(File source, File destination) {
      this(source, destination, null);
    }

    public UnzipCommand(File source, File destination, @Nullable FilenameFilter filenameFilter) {
      myDestination = destination;
      mySource = source;
      myFilenameFilter = filenameFilter;
    }

    public File getSource() {
      return mySource;
    }

    public File getDestination() {
      return myDestination;
    }

    public @Nullable FilenameFilter getFilenameFilter() {
      return myFilenameFilter;
    }

    @Override
    public String toString() {
      return action + "[" + mySource.getAbsolutePath() +
          (myDestination == null ? "" : ", " + myDestination.getAbsolutePath()) +
          (myFilenameFilter == null ? "" : "," + myFilenameFilter) + "]";
    }

    @Override
    public void execute(Logger logger) throws IOException {
      if (!mySource.exists()) {
        logger.error("Source file " + mySource.getAbsolutePath() + " does not exist for action " + this);
      }
      else if (!canCreateFile(myDestination)) {
        JOptionPane.showMessageDialog(
          JOptionPane.getRootFrame(),
          MessageFormat.format(
            "<html>Cannot unzip {0}<br>to<br>{1}<br>Please, check your access rights on folder <br>{2}",
            mySource.getAbsolutePath(),
            myDestination.getAbsolutePath(),
            myDestination
          ),
          "Installing Plugin",
          JOptionPane.ERROR_MESSAGE
        );
      }
      else {
        try {
          ZipUtil.extract(mySource, myDestination, myFilenameFilter);
        }
        catch (Exception ex) {
          logger.error(ex);

          JOptionPane.showMessageDialog(
            JOptionPane.getRootFrame(),
            MessageFormat.format(
              "<html>Failed to extract ZIP file {0}<br>to<br>{1}<br>You may need to re-download the plugin you tried to install.",
              mySource.getAbsolutePath(),
              myDestination.getAbsolutePath()
            ),
            "Installing Plugin",
            JOptionPane.ERROR_MESSAGE
          );
        }
      }
    }
  }

  public static class CreateFileCommand implements ActionCommand {
    private static final String action = "createFile";

    private final File myTargetFile;

    public CreateFileCommand(File targetFile) {
      myTargetFile = targetFile;
    }

    public File getTargetFile() {
      return myTargetFile;
    }

    @Override
    public String toString() {
      return action + "[" + myTargetFile.getAbsolutePath() + "]";
    }

    @Override
    public void execute(Logger logger) throws IOException {
      FileUtil.createIfNotExists(myTargetFile);
    }
  }

  public static class DeleteCommand implements ActionCommand {
    private static final String action = "delete";

    private final File mySource;

    public DeleteCommand(File source) {
      mySource = source;
    }

    public File getSource() {
      return mySource;
    }

    @Override
    public String toString() {
      return action + "[" + mySource.getAbsolutePath() + "]";
    }

    @Override
    public void execute(Logger logger) throws IOException {
      if (mySource == null) {
        return;
      }

      if (!mySource.exists()) {
        logger.error("Source file " + mySource.getAbsolutePath() + " does not exist for action " + this);
      }
      else if (!FileUtil.delete(mySource)) {
        logger.error("Action " + this + " failed.");

        JOptionPane.showMessageDialog(
          JOptionPane.getRootFrame(),
          MessageFormat.format(
            "<html>Cannot delete {0}<br>Please, check your access rights on folder <br>{1}",
            mySource.getAbsolutePath(),
            mySource.getAbsolutePath()
          ),
          "Installing Plugin",
          JOptionPane.ERROR_MESSAGE
        );
      }
    }
  }

  private static final String ourStartXmlFileName = "start.xml";

  private StartupActionScriptManager() {
  }

  public static synchronized void executeActionScript() throws IOException {
    executeActionScript(Logger.getInstance(StartupActionScriptManager.class), getTempDirectory(), ApplicationInfo.getInstance().getBuild());
  }

  static synchronized void executeActionScript(Logger logger, File tempDirectory, BuildNumber runningBuild) throws IOException {
    List<ScheduledActionCommand> commands = loadStartActions(logger, tempDirectory);

    List<ScheduledActionCommand> toExecute = new ArrayList<>();
    List<ScheduledActionCommand> toKeep = new ArrayList<>();
    for (ScheduledActionCommand command : commands) {
      BuildNumber build;
      try {
        build = BuildNumber.fromString(command.build());
      }
      catch (RuntimeException e) {
        logger.warn("start: drop command with invalid build " + command.build() + ": " + command.command());
        continue;
      }

      if (build == null || runningBuild.isSnapshot() || build.isSnapshot() || build.equals(runningBuild)) {
        logger.info("start: load command " + command.command());
        toExecute.add(command);
      }
      else if (build.compareTo(runningBuild) > 0) {
        logger.info("start: keep command for build " + command.build() + ": " + command.command());
        toKeep.add(command);
      }
      else {
        logger.info("start: drop command for build " + command.build() + ": " + command.command());
      }
    }

    for (ScheduledActionCommand command : toExecute) {
      try {
        logger.info("start: executing command " + command.command());
        command.command().execute(logger);
      }
      catch (IOException e) {
        logger.error(e);

        throw e;
      }
    }

    logger.info("start: saved " + toKeep.size() + " commands");

    saveStartActions(tempDirectory, toKeep);
  }

  public static synchronized void addActionCommand(ActionCommand command) throws IOException {
    addActionCommand(command, null);
  }

  public static synchronized void addActionCommand(Logger logger, ActionCommand command) throws IOException {
    addActionCommand(logger, command, null);
  }

  /**
   * @param build the platform build the command is for: it runs only at a start of that build, is kept while an older build
   *              starts and is dropped when a newer one does. {@code null} runs at the next start of any build
   */
  public static synchronized void addActionCommand(ActionCommand command, @Nullable String build) throws IOException {
    addActionCommand(Logger.getInstance(StartupActionScriptManager.class), command, build);
  }

  public static synchronized void addActionCommand(Logger logger, ActionCommand command, @Nullable String build) throws IOException {
    addActionCommand(logger, getTempDirectory(), command, build);
  }

  static synchronized void addActionCommand(Logger logger, File tempDirectory, ActionCommand command, @Nullable String build) throws IOException {
    List<ScheduledActionCommand> newCommands = new ArrayList<>(loadStartActions(logger, tempDirectory));
    newCommands.add(new ScheduledActionCommand(command, build));
    saveStartActions(tempDirectory, newCommands);
  }

  private static File getTempDirectory() {
    return new File(ContainerPathManager.get().getPluginTempPath());
  }

  private static List<ScheduledActionCommand> loadStartActions(Logger logger, File tempDirectory) throws IOException {
    List<ActionCommand> actionCommands = loadObsoleteActionScriptFile(tempDirectory);
    if (!actionCommands.isEmpty()) {
      return actionCommands.stream().map(command -> new ScheduledActionCommand(command, null)).toList();
    }

    File file = new File(tempDirectory, ourStartXmlFileName);

    if (file.exists()) {
      try {
        SAXBuilder builder = new SAXBuilder(XMLReaders.NONVALIDATING);

        Document document = builder.build(file);

        Element rootElement = document.getRootElement();
        List<ScheduledActionCommand> list = new ArrayList<>();

        for (Element element : rootElement.getChildren()) {
          String name = element.getName();
          String build = element.getAttributeValue("build");
          if (DeleteCommand.action.equals(name)) {
            String path = element.getAttributeValue("source");
            list.add(new ScheduledActionCommand(new DeleteCommand(new File(path)), build));
          }
          else if (CreateFileCommand.action.equals(name)) {
            String path = element.getAttributeValue("target");
            list.add(new ScheduledActionCommand(new CreateFileCommand(new File(path)), build));
          }
          else if (UnzipCommand.action.equals(name)) {
            String sourceValue = element.getAttributeValue("source");
            String descriptionValue = element.getAttributeValue("description");
            String filter = element.getAttributeValue("filter");
            FilenameFilter filenameFilter = null;
            if ("import".equals(filter)) {
              Set<String> names = new HashSet<>();
              for (Element child : element.getChildren()) {
                names.add(child.getTextTrim());
              }
              filenameFilter = new ImportSettingsFilenameFilter(names);
            }

            list.add(new ScheduledActionCommand(new UnzipCommand(new File(sourceValue), new File(descriptionValue), filenameFilter), build));
          }
        }

        return list;
      }
      catch (Exception e) {
        logger.error(e);
        return Collections.emptyList();
      }
    }
    else {
      logger.warn("No " + ourStartXmlFileName + " file");
      return Collections.emptyList();
    }
  }

  @SuppressWarnings("unchecked")
  private static List<ActionCommand> loadObsoleteActionScriptFile(File tempDirectory) {
    File file = new File(tempDirectory, "action.script");
    if (file.exists()) {
      ObjectInputStream stream = null;
      try {
        stream = new ObjectInputStream(new FileInputStream(file));
        return (ArrayList<ActionCommand>)stream.readObject();
      }
      catch (Exception e) {
        return Collections.emptyList();
      }
      finally {
        try {
          if (stream != null) {
            stream.close();
          }
        }
        catch (IOException ignored) {
        }

        try {
          file.delete();
        }
        catch (Exception ignored) {
        }
      }
    }
    else {
      return Collections.emptyList();
    }
  }

  private static void saveStartActions(File tempDirectory, List<ScheduledActionCommand> commands) throws IOException {
    boolean exists = true;
    if (!tempDirectory.exists()) {
      exists = tempDirectory.mkdirs();
    }

    if (exists) {
      File file = new File(tempDirectory, ourStartXmlFileName);

      Element rootElement = new Element("list");
      for (ScheduledActionCommand scheduledCommand : commands) {
        ActionCommand command = scheduledCommand.command();
        Element element;
        if (command instanceof DeleteCommand) {
          element = new Element(DeleteCommand.action);
          rootElement.addContent(element);

          element.setAttribute("source", ((DeleteCommand)command).getSource().getPath());
        }
        else if(command instanceof CreateFileCommand cf) {
          element = new Element(CreateFileCommand.action);
          rootElement.addContent(element);

          element.setAttribute("target", cf.getTargetFile().getPath());
        }
        else if (command instanceof UnzipCommand) {
          element = new Element(UnzipCommand.action);
          rootElement.addContent(element);

          element.setAttribute("source", ((UnzipCommand)command).getSource().getPath());
          element.setAttribute("description", ((UnzipCommand)command).getDestination().getPath());

          FilenameFilter filenameFilter = ((UnzipCommand)command).getFilenameFilter();
          if (filenameFilter instanceof ImportSettingsFilenameFilter) {
            element.setAttribute("filter", "import");

            Set<String> relativeNamesToExtract = ((ImportSettingsFilenameFilter)filenameFilter).getRelativeNamesToExtract();
            for (String value : relativeNamesToExtract) {
              Element child = new Element("name").setText(value);

              element.addContent(child);
            }
          }
          else if (filenameFilter != null) {
            throw new UnsupportedOperationException("Unsupported filter type: " + filenameFilter.getClass().getName());
          }
        }
        else {
          continue;
        }

        if (scheduledCommand.build() != null) {
          element.setAttribute("build", scheduledCommand.build());
        }
      }

      OutputStream stream = null;
      try {
        XMLOutputter xmlOutputter = new XMLOutputter(Format.getPrettyFormat());

        xmlOutputter.output(new Document(rootElement), stream = new FileOutputStream(file));
      }
      finally {
        if (stream != null) {
          stream.close();
        }
      }
    }
  }

  private static boolean canCreateFile(File file) {
    return FileUtil.ensureCanCreateFile(file);
  }
}

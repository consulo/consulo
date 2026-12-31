package consulo.execution.coverage;

import consulo.execution.coverage.data.CoverageUnit;
import consulo.execution.coverage.data.LineStatus;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiFile;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.project.content.TestSourcesFilter;
import consulo.util.io.FileUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author traff
 */
public abstract class SimpleCoverageAnnotator extends BaseCoverageAnnotator {
    private final Map<String, FileCoverageInfo> myFileCoverageInfos = new ConcurrentHashMap<>();
    private final Map<String, DirCoverageInfo> myTestDirCoverageInfos = new ConcurrentHashMap<>();
    private final Map<String, DirCoverageInfo> myDirCoverageInfos = new ConcurrentHashMap<>();

    public SimpleCoverageAnnotator(Project project) {
        super(project);
    }

    @Override
    public void onSuiteChosen(CoverageSuitesBundle newSuite) {
        super.onSuiteChosen(newSuite);

        myFileCoverageInfos.clear();
        myTestDirCoverageInfos.clear();
        myDirCoverageInfos.clear();
    }

    @Override
    public @Nullable DirCoverageInfo getDirCoverageInfo(PsiDirectory directory, CoverageSuitesBundle currentSuite) {
        VirtualFile dir = directory.getVirtualFile();

        ProjectFileIndex projectFileIndex = ProjectRootManager.getInstance(directory.getProject()).getFileIndex();
        //final Module module = projectFileIndex.getModuleForFile(dir);

        boolean isInTestContent = projectFileIndex.isInTestSourceContent(dir);
        if (!currentSuite.isTrackTestFolders() && isInTestContent) {
            return null;
        }

        String path = normalizeFilePath(dir.getPath());

        return isInTestContent ? myTestDirCoverageInfos.get(path) : myDirCoverageInfos.get(path);
    }

    @Override
    public @Nullable String getDirCoverageInformationString(
        PsiDirectory directory,
        CoverageSuitesBundle currentSuite,
        CoverageDataManager manager
    ) {
        DirCoverageInfo coverageInfo = getDirCoverageInfo(directory, currentSuite);
        if (coverageInfo == null) {
            return null;
        }

        if (manager.isSubCoverageActive()) {
            return coverageInfo.coveredLineCount > 0 ? "covered" : null;
        }

        String filesCoverageInfo = getFilesCoverageInformationString(coverageInfo);
        if (filesCoverageInfo != null) {
            StringBuilder builder = new StringBuilder();
            builder.append(filesCoverageInfo);
            String linesCoverageInfo = getLinesCoverageInformationString(coverageInfo);
            if (linesCoverageInfo != null) {
                builder.append(", ").append(linesCoverageInfo);
            }
            return builder.toString();
        }
        return null;
    }

    // SimpleCoverageAnnotator doesn't require normalized file paths any more
    // so now coverage report should work w/o usage of this method
    @Deprecated
    public static String getFilePath(String filePath) {
        return normalizeFilePath(filePath);
    }

    
    private static String normalizeFilePath(String filePath) {
        if (Platform.current().os().isWindows()) {
            filePath = filePath.toLowerCase();
        }
        return FileUtil.toSystemIndependentName(filePath);
    }

    @Override
    public @Nullable FileCoverageInfo getFileCoverageInfo(PsiFile psiFile, CoverageSuitesBundle currentSuite) {
        VirtualFile file = psiFile.getVirtualFile();
        return file == null ? null : myFileCoverageInfos.get(normalizeFilePath(file.getPath()));
    }

    @Override
    public @Nullable String getFileCoverageInformationString(
        PsiFile psiFile,
        CoverageSuitesBundle currentSuite,
        CoverageDataManager manager
    ) {
        FileCoverageInfo coverageInfo = getFileCoverageInfo(psiFile, currentSuite);
        if (coverageInfo == null) {
            return null;
        }

        if (manager.isSubCoverageActive()) {
            return coverageInfo.coveredLineCount > 0 ? "covered" : null;
        }

        return getLinesCoverageInformationString(coverageInfo);
    }

    protected @Nullable FileCoverageInfo collectBaseFileCoverage(
        VirtualFile file,
        Annotator annotator,
        CoverageProjectData projectData,
        Map<String, String> normalizedFiles2Files
    ) {
        String filePath = normalizeFilePath(file.getPath());

        // process file
        FileCoverageInfo info;

        CoverageUnit classData = getClassData(filePath, projectData, normalizedFiles2Files);
        if (classData != null) {
            // fill info from coverage data
            info = fileInfoForCoveredFile(classData);
        }
        else {
            // file wasn't mentioned in coverage information
            info = fillInfoForUncoveredFile(VirtualFileUtil.virtualToIoFile(file));
        }

        if (info != null) {
            annotator.annotateFile(filePath, info);
        }
        return info;
    }

    private static @Nullable CoverageUnit getClassData(
        String filePath,
        CoverageProjectData data,
        Map<String, String> normalizedFiles2Files
    ) {
        String originalFileName = normalizedFiles2Files.get(filePath);
        if (originalFileName == null) {
            return null;
        }
        return data.getUnit(originalFileName);
    }

    protected @Nullable DirCoverageInfo collectFolderCoverage(
        VirtualFile dir,
        CoverageDataManager dataManager,
        Annotator annotator,
        CoverageProjectData projectInfo,
        boolean trackTestFolders,
        ProjectFileIndex index,
        CoverageEngine coverageEngine,
        Set<VirtualFile> visitedDirs,
        Map<String, String> normalizedFiles2Files
    ) {
        if (!index.isInContent(dir)) {
            return null;
        }

        if (visitedDirs.contains(dir)) {
            return null;
        }

        visitedDirs.add(dir);

        boolean isInTestSrcContent = TestSourcesFilter.isTestSources(dir, getProject());

        // Don't count coverage for tests folders if track test folders is switched off
        if (!trackTestFolders && isInTestSrcContent) {
            return null;
        }

        VirtualFile[] children = dataManager.doInReadActionIfProjectOpen(dir::getChildren);

        if (children == null) {
            return null;
        }

        DirCoverageInfo dirCoverageInfo = new DirCoverageInfo();

        for (VirtualFile fileOrDir : children) {
            if (fileOrDir.isDirectory()) {
                DirCoverageInfo childCoverageInfo = collectFolderCoverage(
                    fileOrDir,
                    dataManager,
                    annotator,
                    projectInfo,
                    trackTestFolders,
                    index,
                    coverageEngine,
                    visitedDirs,
                    normalizedFiles2Files
                );

                if (childCoverageInfo != null) {
                    dirCoverageInfo.totalFilesCount += childCoverageInfo.totalFilesCount;
                    dirCoverageInfo.coveredFilesCount += childCoverageInfo.coveredFilesCount;
                    dirCoverageInfo.totalLineCount += childCoverageInfo.totalLineCount;
                    dirCoverageInfo.coveredLineCount += childCoverageInfo.coveredLineCount;
                }
            }
            else if (coverageEngine.coverageProjectViewStatisticsApplicableTo(fileOrDir)) {
                // let's count statistics only for ruby-based files

                FileCoverageInfo fileInfo = collectBaseFileCoverage(fileOrDir, annotator, projectInfo, normalizedFiles2Files);

                if (fileInfo != null) {
                    dirCoverageInfo.totalLineCount += fileInfo.totalLineCount;
                    dirCoverageInfo.totalFilesCount++;

                    if (fileInfo.coveredLineCount > 0) {
                        dirCoverageInfo.coveredFilesCount++;
                        dirCoverageInfo.coveredLineCount += fileInfo.coveredLineCount;
                    }
                }
            }
        }

        //TODO - toplevelFilesCoverage - is unused variable!

        // no sense to include directories without ruby files
        if (dirCoverageInfo.totalFilesCount == 0) {
            return null;
        }

        String dirPath = normalizeFilePath(dir.getPath());
        if (isInTestSrcContent) {
            annotator.annotateTestDirectory(dirPath, dirCoverageInfo);
        }
        else {
            annotator.annotateSourceDirectory(dirPath, dirCoverageInfo);
        }

        return dirCoverageInfo;
    }

    public void annotate(
        VirtualFile contentRoot,
        CoverageSuitesBundle suite,
        CoverageDataManager dataManager,
        CoverageProjectData data,
        Project project,
        Annotator annotator
    ) {
        if (!contentRoot.isValid()) {
            return;
        }

        // TODO: check name filter!!!!!

        ProjectFileIndex index = ProjectRootManager.getInstance(project).getFileIndex();

        Set<String> files = new HashSet<>();
        for (CoverageUnit unit : data.getUnits()) {
            files.add(unit.getName());
        }
        Map<String, String> normalizedFiles2Files = new HashMap<>();
        for (String file : files) {
            normalizedFiles2Files.put(normalizeFilePath(file), file);
        }
        collectFolderCoverage(
            contentRoot,
            dataManager,
            annotator,
            data,
            suite.isTrackTestFolders(),
            index,
            suite.getCoverageEngine(),
            new HashSet<>(),
            Collections.unmodifiableMap(normalizedFiles2Files)
        );
    }

    @Override
    protected @Nullable Runnable createRenewRequest(CoverageSuitesBundle suite, CoverageDataManager dataManager) {
        CoverageProjectData data = suite.getCoverageData();
        if (data == null) {
            return null;
        }

        return () -> {
            Project project = getProject();

            ProjectRootManager rootManager = ProjectRootManager.getInstance(project);

            // find all modules content roots
            VirtualFile[] modulesContentRoots = dataManager.doInReadActionIfProjectOpen(rootManager::getContentRoots);

            if (modulesContentRoots == null) {
                return;
            }

            // gather coverage from all content roots
            for (VirtualFile root : modulesContentRoots) {
                annotate(
                    root,
                    suite,
                    dataManager,
                    data,
                    project,
                    new Annotator() {
                        @Override
                        public void annotateSourceDirectory(String dirPath, DirCoverageInfo info) {
                            myDirCoverageInfos.put(dirPath, info);
                        }

                        @Override
                        public void annotateTestDirectory(String dirPath, DirCoverageInfo info) {
                            myTestDirCoverageInfos.put(dirPath, info);
                        }

                        @Override
                        public void annotateFile(String filePath, FileCoverageInfo info) {
                            myFileCoverageInfos.put(filePath, info);
                        }
                    }
                );
            }

            //final VirtualFile[] roots = ProjectRootManagerEx.getInstanceEx(project).getContentRootsFromAllModules();
            //index.iterateContentUnderDirectory(roots[0], new ContentIterator() {
            //  public boolean processFile(final VirtualFile fileOrDir) {
            //    // TODO support for libraries and sdk
            //    if (index.isInContent(fileOrDir)) {
            //      final String normalizedPath = RubyCoverageEngine.rcovalizePath(fileOrDir.getPath(), (RubyCoverageSuite)suite);
            //
            //      // TODO - check filters
            //
            //      if (fileOrDir.isDirectory()) {
            //        //// process dir
            //        //if (index.isInTestSourceContent(fileOrDir)) {
            //        //  //myTestDirCoverageInfos.put(RubyCoverageEngine.rcovalizePath(fileOrDir.getPath(), (RubyCoverageSuite)suite), )
            //        //} else {
            //        //  myDirCoverageInfos.put(normalizedPath, new FileCoverageInfo());
            //        //}
            //      } else {
            //        // process file
            //        final CoverageUnit classData = data.getOrCreateUnit(normalizedPath);
            //        if (classData != null) {
            //          final int count = classData.getLines().length;
            //          if (count != 0) {
            //            final FileCoverageInfo info = new FileCoverageInfo();
            //            info.totalLineCount = count;
            //            // let's count covered lines
            //            for (int i = 1; i <= count; i++) {
            //              final CoverageLine lineData = classData.getLine(i);
            //              if (lineData.getStatus() != LineStatus.NOT_COVERED){
            //                info.coveredLineCount++;
            //              }
            //            }
            //            myFileCoverageInfos.put(normalizedPath, info);
            //          }
            //        }
            //      }
            //    }
            //    return true;
            //  }
            //});

            dataManager.triggerPresentationUpdate();
        };
    }

    protected @Nullable String getLinesCoverageInformationString(FileCoverageInfo info) {
        return calcCoveragePercentage(info) + "% lines covered";
    }

    protected static int calcCoveragePercentage(FileCoverageInfo info) {
        return calcPercent(info.coveredLineCount, info.totalLineCount);
    }

    private static int calcPercent(int covered, int total) {
        return total != 0 ? (int) ((double) covered / total * 100) : 100;
    }

    protected @Nullable String getFilesCoverageInformationString(DirCoverageInfo info) {
        return calcPercent(info.coveredFilesCount, info.totalFilesCount) + "% files";
    }

    private static @Nullable FileCoverageInfo fileInfoForCoveredFile(CoverageUnit classData) {
        List<CoverageLine> lines = classData.getLines();

        // class data lines = [0, 1, ... count] but first element with index = #0 is fake and isn't
        // used thus count = length = 1
        int count = lines.size() - 1;

        if (count == 0) {
            return null;
        }

        FileCoverageInfo info = new FileCoverageInfo();

        int srcLinesCount = 0;
        int coveredLinesCount = 0;
        // let's count covered lines
        for (int i = 1; i <= count; i++) {
            CoverageLine lineData = classData.getLine(i);
            if (lineData == null) {
                // Ignore not src code
                continue;
            }
            LineStatus status = lineData.getStatus();
            // covered - if src code & covered (or inferred covered)
            if (status != LineStatus.NOT_COVERED) {
                coveredLinesCount++;
            }
            if (status == LineStatus.PARTIALLY_COVERED) {
                info.partiallyCoveredLineCount++;
            }
            srcLinesCount++;
        }
        info.totalLineCount = srcLinesCount;
        info.coveredLineCount = coveredLinesCount;
        return info;
    }

    protected @Nullable FileCoverageInfo fillInfoForUncoveredFile(File file) {
        return null;
    }

    private interface Annotator {
        void annotateSourceDirectory(String dirPath, DirCoverageInfo info);

        void annotateTestDirectory(String dirPath, DirCoverageInfo info);

        void annotateFile(String filePath, FileCoverageInfo info);
    }
}

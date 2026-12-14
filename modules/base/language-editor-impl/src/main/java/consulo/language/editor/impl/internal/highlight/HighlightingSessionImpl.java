/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.highlight;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.colorScheme.EditorColorsScheme;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.impl.highlight.HighlightingSession;
import consulo.language.editor.internal.DaemonCodeAnalyzerInternal;
import consulo.language.editor.internal.DaemonProgressIndicator;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.util.collection.Maps;
import consulo.util.dataholder.Key;

import org.jspecify.annotations.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class HighlightingSessionImpl implements HighlightingSession {
  
  private final PsiFile myPsiFile;
  
  private final ProgressIndicator myProgressIndicator;
  private final EditorColorsScheme myEditorColorsScheme;
  
  private final Project myProject;
  private final Document myDocument;
  private final Map<Class<?>, Object> myUIContexts;

  private HighlightingSessionImpl(PsiFile psiFile, DaemonProgressIndicator progressIndicator, EditorColorsScheme editorColorsScheme, @Nullable Map<Class<?>, Object> uiContexts) {
    myPsiFile = psiFile;
    myProgressIndicator = progressIndicator;
    myEditorColorsScheme = editorColorsScheme;
    myUIContexts = uiContexts != null && !uiContexts.isEmpty() ? new HashMap<>(uiContexts) : Map.of();
    myProject = psiFile.getProject();
    myDocument = PsiDocumentManager.getInstance(myProject).getDocument(psiFile);
  }

  private static final Key<ConcurrentMap<PsiFile, HighlightingSession>> HIGHLIGHTING_SESSION = Key.create("HIGHLIGHTING_SESSION");

  public static HighlightingSession getHighlightingSession(PsiFile psiFile, ProgressIndicator progressIndicator) {
    Map<PsiFile, HighlightingSession> map = ((DaemonProgressIndicator)progressIndicator).getUserData(HIGHLIGHTING_SESSION);
    return map == null ? null : map.get(psiFile);
  }

  
  public static HighlightingSession getOrCreateHighlightingSession(PsiFile psiFile, DaemonProgressIndicator progressIndicator, @Nullable EditorColorsScheme editorColorsScheme) {
    return getOrCreateHighlightingSession(psiFile, progressIndicator, editorColorsScheme, Map.of());
  }

  public static HighlightingSession getOrCreateHighlightingSession(PsiFile psiFile,
                                                                   DaemonProgressIndicator progressIndicator,
                                                                   @Nullable EditorColorsScheme editorColorsScheme,
                                                                   @Nullable Map<Class<?>, Object> uiContexts) {
    HighlightingSession session = getHighlightingSession(psiFile, progressIndicator);
    if (session == null) {
      ConcurrentMap<PsiFile, HighlightingSession> map = progressIndicator.getUserData(HIGHLIGHTING_SESSION);
      if (map == null) {
        map = progressIndicator.putUserDataIfAbsent(HIGHLIGHTING_SESSION, new ConcurrentHashMap<>());
      }
      session = Maps.cacheOrGet(map, psiFile, new HighlightingSessionImpl(psiFile, progressIndicator, editorColorsScheme, uiContexts));
    }
    return session;
  }

  /**
   * Retrieves the {@link HighlightingSession} for the given file from the current
   * {@link DaemonProgressIndicator}. The session (with any pre-captured EDT UI contexts)
   * must have been created earlier in the highlighting cycle.
   */
  public static HighlightingSession getFromCurrentIndicator(PsiFile psiFile) {
    ProgressIndicator indicator = ProgressManager.getInstance().getProgressIndicator();
    if (!(indicator instanceof DaemonProgressIndicator dpi)) {
      throw new IllegalStateException("Must be run under DaemonProgressIndicator, but got: " + indicator);
    }
    HighlightingSession session = getHighlightingSession(psiFile, dpi);
    if (session == null) {
      throw new IllegalStateException("No HighlightingSession for " + psiFile + " in " + indicator);
    }
    return session;
  }

  @Override
  public @Nullable Object getUIContext(Class<?> factoryClass) {
    return myUIContexts.get(factoryClass);
  }

  public static void waitForAllSessionsHighlightInfosApplied(DaemonProgressIndicator progressIndicator) {
    ConcurrentMap<PsiFile, HighlightingSession> map = progressIndicator.getUserData(HIGHLIGHTING_SESSION);
    if (map != null) {
      for (HighlightingSession session : map.values()) {
        ((HighlightingSessionImpl)session).waitForHighlightInfosApplied();
      }
    }
  }

  
  @Override
  public PsiFile getPsiFile() {
    return myPsiFile;
  }

  
  @Override
  public Document getDocument() {
    return myDocument;
  }

  
  @Override
  public ProgressIndicator getProgressIndicator() {
    return myProgressIndicator;
  }

  
  @Override
  public Project getProject() {
    return myProject;
  }

  @Override
  public EditorColorsScheme getColorsScheme() {
    return myEditorColorsScheme;
  }

  public void removeFileLevelHighlight(HighlightInfo fileLevelHighlightInfo) {
    myProject.getUIAccess().give(() -> {
      if (!myProject.isDisposed()) {
        ((DaemonCodeAnalyzerInternal)DaemonCodeAnalyzer.getInstance(myProject)).removeFileLevelHighlight(myProject, fileLevelHighlightInfo, myPsiFile);
      }
    });
  }

  public void addFileLevelHighlight(HighlightInfo fileLevelHighlightInfo) {
    myProject.getUIAccess().give(() -> {
      if (!myProject.isDisposed() && !myProgressIndicator.isCanceled()) {
        DaemonCodeAnalyzerInternal codeAnalyzer = DaemonCodeAnalyzerInternal.getInstanceEx(myProject);
        codeAnalyzer.addFileLevelHighlight(myProject, ((HighlightInfoImpl)fileLevelHighlightInfo).getGroup(), fileLevelHighlightInfo, myPsiFile);
      }
    });
  }

  // removes the old HighlightInfo and adds the new one atomically, to avoid flicker
  public void replaceFileLevelHighlight(HighlightInfo oldFileLevelInfo, HighlightInfo newFileLevelInfo) {
    myProject.getUIAccess().give(() -> {
      if (!myProject.isDisposed() && !myProgressIndicator.isCanceled()) {
        DaemonCodeAnalyzerInternal codeAnalyzer = DaemonCodeAnalyzerInternal.getInstanceEx(myProject);
        codeAnalyzer.removeFileLevelHighlight(myProject, oldFileLevelInfo, myPsiFile);
        codeAnalyzer.addFileLevelHighlight(myProject, ((HighlightInfoImpl)newFileLevelInfo).getGroup(), newFileLevelInfo, myPsiFile);
      }
    });
  }

  public void updateFileLevelHighlights(List<? extends HighlightInfo> fileLevelHighlights, int group, boolean cleanOldHighlights, PsiFile psiFile) {
    Project project = psiFile.getProject();
    DaemonCodeAnalyzerInternal codeAnalyzer = DaemonCodeAnalyzerInternal.getInstanceEx(project);
    project.getUIAccess().give(() -> {
      if (project.isDisposed() || myProgressIndicator.isCanceled()) {
        return;
      }
      if (cleanOldHighlights) {
        codeAnalyzer.cleanFileLevelHighlights(project, group, psiFile);
      }
      for (HighlightInfo fileLevelInfo : fileLevelHighlights) {
        codeAnalyzer.addFileLevelHighlight(project, group, fileLevelInfo, psiFile);
      }
    });
  }

  /**
   * No-op: highlights are now applied directly from background thread under read lock.
   * Kept for API compatibility with {@link #waitForAllSessionsHighlightInfosApplied}.
   */
  public void waitForHighlightInfosApplied() {
  }

  public static void clearProgressIndicator(DaemonProgressIndicator indicator) {
    indicator.putUserData(HIGHLIGHTING_SESSION, null);
  }
}

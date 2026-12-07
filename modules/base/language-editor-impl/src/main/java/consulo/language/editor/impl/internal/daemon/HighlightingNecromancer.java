// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.annotation.component.ExtensionImpl;
import consulo.project.DumbService;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.impl.StickyLinesModelImpl;
import consulo.codeEditor.internal.zombie.CleaverNecromancer;
import consulo.codeEditor.internal.zombie.Necropolis;
import consulo.codeEditor.internal.zombie.Recipe;
import consulo.codeEditor.internal.zombie.SpawnRecipe;
import consulo.codeEditor.internal.zombie.TurningRecipe;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.MarkupEditorFilter;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.codeEditor.markup.RangeHighlighterEx;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributesKey;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.RangeMarker;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.TextEditor;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.DaemonListener;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.image.Image;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileWithId;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

@ExtensionImpl
public class HighlightingNecromancer extends CleaverNecromancer<HighlightingZombie, HighlightingLimb> {
    private static final String GRAVED_HIGHLIGHTING = "graved-highlighting";

    private static final Logger LOG = Logger.getInstance(HighlightingNecromancer.class);

    private static final Key<Boolean> IS_ZOMBIE = Key.create("IS_ZOMBIE");

    private enum Status {
        SPAWNED,
        DISPOSED,
        NO_ZOMBIE,
    }

    private enum GraveDecision {
        BURY_NEW,
        KEEP_OLD,
        REMOVE_OLD,
    }

    private final Project myProject;
    private final ConcurrentMap<Integer, Status> myZombieStatusMap = new ConcurrentHashMap<>();

    @Inject
    public HighlightingNecromancer(Project project, Necropolis necropolis) {
        super(necropolis, GRAVED_HIGHLIGHTING, HighlightingNecromancy.INSTANCE);
        myProject = project;
        subscribeDaemonFinished();
    }

    private static boolean isEnabled() {
        return Registry.is("cache.highlighting.markup.on.disk", true);
    }

    public static boolean isZombieMarkup(RangeMarker highlighter) {
        return highlighter.getUserData(IS_ZOMBIE) != null;
    }

    public static void unmarkZombieMarkup(RangeMarker highlighter) {
        highlighter.putUserData(IS_ZOMBIE, null);
    }

    @Override
    public boolean enoughMana(Recipe recipe) {
        return isEnabled();
    }

    @Override
    public List<HighlightingLimb> cutIntoLimbs(TurningRecipe recipe) {
        MarkupModelEx markupModel = DocumentMarkupModel.forDocument(recipe.getDocument(), recipe.getProject(), false);
        if (markupModel != null) {
            EditorColorsScheme colorsScheme = recipe.getEditor().getColorsScheme();
            List<HighlightingLimb> limbs = new ArrayList<>();
            markupModel.processRangeHighlightersOverlappingWith(0, recipe.getDocument().getTextLength(), highlighter -> {
                if (shouldBuryHighlighter(highlighter)) {
                    limbs.add(HighlightingLimb.create(highlighter, highlighter.getLayer(), colorsScheme));
                }
                return true;
            });
            return limbs;
        }
        return List.of();
    }

    @Override
    public boolean shouldBuryZombie(TurningRecipe recipe, HighlightingZombie zombie) {
        Status zombieStatus = myZombieStatusMap.get(recipe.getFileId());
        GraveDecision graveDecision = getGraveDecision(zombie, zombieStatus);
        return switch (graveDecision) {
            case BURY_NEW -> true;
            case REMOVE_OLD -> {
                buryZombie(recipe.getFileId(), null);
                yield false;
            }
            case KEEP_OLD -> false;
        };
    }

    @Override
    public boolean shouldSpawnZombie(SpawnRecipe recipe) {
        return !myZombieStatusMap.containsKey(recipe.getFileId());
    }

    @Override
    public @Nullable Consumer<Editor> spawnZombie(SpawnRecipe recipe, List<HighlightingLimb> limbs) {
        MarkupModelEx markupModel = DocumentMarkupModel.forDocument(recipe.getDocument(), myProject, true);
        if (markupModel == null) {
            return null;
        }
        int spawned = 0;
        try {
            if (recipe.isValid()) {
                for (HighlightingLimb limb : limbs) {
                    createRangeHighlighter(markupModel, limb);
                    spawned++;
                }
            }
        }
        finally {
            // the zombies spawned before a cancellation are put down together with the rest ones
            myZombieStatusMap.put(recipe.getFileId(), spawned == 0 ? Status.NO_ZOMBIE : Status.SPAWNED);
        }
        if (LOG.isDebugEnabled()) {
            LOG.debug("spawned zombie with " + spawned + "/" + limbs.size() + " limbs for " + recipe.getFile().getName());
        }
        return null;
    }

    @Override
    public @Nullable Runnable spawnNoZombie(SpawnRecipe recipe) {
        myZombieStatusMap.put(recipe.getFileId(), Status.NO_ZOMBIE);
        return null;
    }

    private void subscribeDaemonFinished() {
        // as soon as highlighting kicks in and displays its own range highlighters, remove ones we applied from the on-disk cache,
        // but only after the highlighting finished, to avoid flicker
        myProject.getMessageBus().connect().subscribe(DaemonListener.class, new DaemonListener() {
            @Override
            public void daemonFinished(Collection<FileEditor> fileEditors) {
                if (!DumbService.getInstance(myProject).isDumb()) {
                    for (FileEditor fileEditor : fileEditors) {
                        if (fileEditor instanceof TextEditor textEditor && shouldPutDownActiveZombiesInFile(textEditor)) {
                            Document document = textEditor.getEditor().getDocument();
                            VirtualFile file = FileDocumentManager.getInstance().getFile(document);
                            if (!(file instanceof VirtualFileWithId fileWithId)) {
                                return;
                            }
                            putDownActiveZombiesInFile(fileWithId.getId(), document);
                        }
                    }
                }
            }
        });
    }

    private boolean shouldPutDownActiveZombiesInFile(TextEditor textEditor) {
        Editor editor = textEditor.getEditor();
        if (editor.getEditorKind() != EditorKind.MAIN_EDITOR) {
            return false;
        }
        PsiFile psiFile = PsiDocumentManager.getInstance(myProject).getCachedPsiFile(editor.getDocument());
        return psiFile != null
            && DaemonCodeAnalyzer.getInstance(myProject) instanceof DaemonCodeAnalyzerImpl daemonCodeAnalyzer
            && daemonCodeAnalyzer.isAllAnalysisFinished(psiFile);
    }

    private static boolean shouldBuryHighlighter(RangeHighlighterEx highlighter) {
        if (isZombieMarkup(highlighter)) {
            return false;
        }
        if (StickyLinesModelImpl.isStickyLine(highlighter)) {
            // hack for sticky lines since they are implemented via markupModel
            return true;
        }
        if (highlighter.getEditorFilter() != MarkupEditorFilter.EMPTY) {
            // skip highlighters with non-default filter to avoid appearing filtered highlighters
            return false;
        }
        HighlightInfo info = HighlightInfo.fromRangeHighlighter(highlighter);
        HighlightSeverity severity = info == null ? null : info.getSeverity();
        if (severity == HighlightInfoType.SYMBOL_TYPE_SEVERITY
            || severity != null && severity.compareTo(HighlightSeverity.INFORMATION) >= 0) {
            return true;
        }
        // or a line marker with a gutter icon
        return LineMarkersUtil.getLineMarkerInfo(highlighter) != null && highlighter.getGutterIconRenderer() != null;
    }

    private void putDownActiveZombiesInFile(int fileId, Document document) {
        boolean replaced = myZombieStatusMap.replace(fileId, Status.SPAWNED, Status.DISPOSED);
        if (!replaced) {
            // no zombie or zombie already disposed
            return;
        }
        MarkupModelEx markupModel = DocumentMarkupModel.forDocument(document, myProject, false);
        if (markupModel != null) {
            for (RangeHighlighter highlighter : markupModel.getAllHighlighters()) {
                if (highlighter.isValid() && isZombieMarkup(highlighter)) {
                    highlighter.dispose();
                }
            }
        }
    }

    private static void createRangeHighlighter(MarkupModelEx markupModel, HighlightingLimb limb) {
        TextAttributesKey limbKey = limb.textAttributesKey();
        // re-read TextAttributesKey because it might be read too soon, with its fallback key uninitialized.
        TextAttributesKey key = limbKey == null ? null : TextAttributesKey.find(limbKey.getExternalName());
        markupModel.addRangeHighlighterAndChangeAttributes(
            key,
            limb.startOffset(),
            limb.endOffset(),
            limb.layer(),
            limb.targetArea(),
            false,
            highlighter -> {
                if (key == null && limb.textAttributes() != null) {
                    highlighter.setTextAttributes(limb.textAttributes());
                }
                highlighter.putUserData(IS_ZOMBIE, true);
                // the mark on the error stripe has the color of the severity, which is not in the attributes
                if (limb.errorStripeColor() != null) {
                    highlighter.setErrorStripeMarkColor(limb.errorStripeColor());
                    highlighter.setThinErrorStripeMark(limb.thinErrorStripeMark());
                }
                Image gutterIcon = limb.gutterIcon();
                if (gutterIcon != null) {
                    highlighter.setGutterIconRenderer(new ZombieIcon(gutterIcon));
                }
                if (StickyLinesModelImpl.isStickyLine(highlighter)) {
                    StickyLinesModelImpl.skipInAllEditors(highlighter);
                }
            }
        );
    }

    /**
     * Shows the icon a line marker had, it is replaced by the renderer of the line marker when the marker is made again
     */
    private static final class ZombieIcon extends GutterIconRenderer {
        private final Image myIcon;

        private ZombieIcon(Image icon) {
            myIcon = icon;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return false;
        }

        @Override
        public int hashCode() {
            return 0;
        }

        @Override
        public Image getIcon() {
            return myIcon;
        }
    }

    private static GraveDecision getGraveDecision(HighlightingZombie newZombie, @Nullable Status oldZombie) {
        if (oldZombie == null) {
            return GraveDecision.KEEP_OLD;
        }
        return switch (oldZombie) {
            case SPAWNED -> GraveDecision.KEEP_OLD;
            case DISPOSED -> GraveDecision.BURY_NEW;
            case NO_ZOMBIE -> newZombie.limbs().isEmpty() ? GraveDecision.REMOVE_OLD : GraveDecision.BURY_NEW;
        };
    }
}

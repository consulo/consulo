// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.codeEditor.Editor;
import consulo.codeEditor.internal.zombie.AbstractNecromancy;
import consulo.codeEditor.internal.zombie.Zombie;
import consulo.language.editor.impl.internal.markup.AnalyzerStatus;
import consulo.language.editor.impl.internal.markup.AnalyzingType;
import consulo.language.editor.impl.internal.markup.StatusItem;
import consulo.language.editor.impl.internal.markup.UIController;
import consulo.localize.LocalizeValue;
import consulo.ui.image.Image;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The analysis status of an editor: the icon, the texts and the counts of the problems.
 * A restored one is kept in the editor and shown until the first analysis of the file is done.
 */
public final class TrafficLightZombie implements Zombie {
    public record Item(String text, @Nullable Image icon, @Nullable String type) {
    }

    private static final Key<TrafficLightZombie> ZOMBIE_KEY = Key.create("zombie.traffic.light.in.editor");

    private final @Nullable Image myIcon;
    private final String myTitle;
    private final String myDetails;
    private final boolean myShowNavigation;
    private final boolean myTextStatus;
    private final List<Item> myExpandedStatus;

    public TrafficLightZombie(
        @Nullable Image icon,
        String title,
        String details,
        boolean showNavigation,
        boolean textStatus,
        List<Item> expandedStatus
    ) {
        myIcon = icon;
        myTitle = title;
        myDetails = details;
        myShowNavigation = showNavigation;
        myTextStatus = textStatus;
        myExpandedStatus = expandedStatus;
    }

    public static @Nullable TrafficLightZombie get(Editor editor) {
        return editor.getUserData(ZOMBIE_KEY);
    }

    public static void set(Editor editor, @Nullable TrafficLightZombie zombie) {
        editor.putUserData(ZOMBIE_KEY, zombie);
    }

    public static TrafficLightZombie fromStatus(AnalyzerStatus status) {
        List<Item> items = new ArrayList<>();
        for (StatusItem item : status.getExpandedStatus()) {
            items.add(new Item(item.getText().get(), item.getIcon(), item.getType()));
        }
        return new TrafficLightZombie(
            status.getIcon(),
            status.getTitle().get(),
            status.getDetails().get(),
            status.isShowNavigation(),
            status.isTextStatus(),
            items
        );
    }

    /**
     * Makes the status to show while the analysis of the file is not done yet.
     *
     * @param iconByType gives the icon of an item by its type, the icons of the severities are made at runtime
     *                   and are not kept in the zombie
     */
    public AnalyzerStatus toStatus(Supplier<UIController> controller, Function<String, @Nullable Image> iconByType) {
        List<StatusItem> items = new ArrayList<>(myExpandedStatus.size());
        Image mainIcon = myIcon;
        for (Item item : myExpandedStatus) {
            Image icon = item.icon();
            if (icon == null && item.type() != null) {
                icon = iconByType.apply(item.type());
            }
            if (mainIcon == null) {
                mainIcon = icon;
            }
            items.add(new StatusItem(LocalizeValue.of(item.text()), icon, item.type()));
        }
        if (mainIcon == null) {
            mainIcon = Image.empty(0);
        }
        AnalyzerStatus status = new AnalyzerStatus(mainIcon, LocalizeValue.of(myTitle), LocalizeValue.of(myDetails), controller);
        if (myTextStatus && !myExpandedStatus.isEmpty()) {
            status.withTextStatus(LocalizeValue.of(myExpandedStatus.getFirst().text()));
        }
        else {
            status.withExpandedStatus(items);
        }
        if (myShowNavigation) {
            status.withNavigation();
        }
        return status.withAnalyzingType(AnalyzingType.PARTIAL);
    }

    static final class Necromancy extends AbstractNecromancy<TrafficLightZombie> {
        static final Necromancy INSTANCE = new Necromancy();

        private Necromancy() {
            super(1);
        }

        @Override
        protected void writeZombie(DataOutput output, TrafficLightZombie zombie) throws IOException {
            writeString(output, zombie.myTitle);
            writeString(output, zombie.myDetails);
            writeBool(output, zombie.myShowNavigation);
            writeBool(output, zombie.myTextStatus);
            writeList(output, zombie.myExpandedStatus, (out, item) -> {
                writeString(out, item.text());
                writeStringOrNull(out, item.type());
                writeImageOrNull(out, item.icon());
            });
            writeImageOrNull(output, zombie.myIcon);
        }

        @Override
        protected TrafficLightZombie readZombie(DataInput input) throws IOException {
            String title = readString(input);
            String details = readString(input);
            boolean showNavigation = readBool(input);
            boolean textStatus = readBool(input);
            List<Item> expandedStatus = readList(input, in -> {
                String text = readString(in);
                String type = readStringOrNull(in);
                Image icon = readImageOrNull(in);
                return new Item(text, icon, type);
            });
            Image icon = readImageOrNull(input);
            return new TrafficLightZombie(icon, title, details, showNavigation, textStatus, expandedStatus);
        }
    }
}

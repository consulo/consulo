/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
/*
 * Copyright 2013-2026 consulo.io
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
package consulo.versionControlSystem.impl.internal.history;

import consulo.application.util.DateFormatUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.TableColumn;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.history.ShortVcsRevisionNumber;
import consulo.versionControlSystem.history.VcsFileRevision;
import consulo.versionControlSystem.history.VcsFileRevisionEx;
import consulo.versionControlSystem.history.VcsHistoryColumn;
import consulo.versionControlSystem.history.VcsRevisionNumber;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Columns of a list of revisions, for a table and for a tree table.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class FileHistoryColumns<E> {
    @FunctionalInterface
    interface ColumnFactory<E> {
        TableColumn<E, VcsFileRevision> addColumn(LocalizeValue header, Function<E, VcsFileRevision> valueProvider);
    }

    private static final int REVISION_WIDTH = 100;
    private static final int DATE_WIDTH = 150;
    private static final int AUTHOR_WIDTH = 160;
    private static final int ADDITIONAL_WIDTH = 120;

    private final ColumnFactory<E> myFactory;
    private final Function<E, VcsFileRevision> myRevisionGetter;
    private final Predicate<VcsFileRevision> myCurrentRevision;
    private final boolean mySortable;

    /**
     * @param currentRevision the revision which is checked out is bold
     */
    FileHistoryColumns(
        ColumnFactory<E> factory,
        Function<E, VcsFileRevision> revisionGetter,
        Predicate<VcsFileRevision> currentRevision,
        boolean sortable
    ) {
        myFactory = factory;
        myRevisionGetter = revisionGetter;
        myCurrentRevision = currentRevision;
        mySortable = sortable;
    }

    void addRevision(Comparator<VcsFileRevision> comparator) {
        add(VcsLocalize.columnNameRevisionVersion(), FileHistoryColumns::getRevisionText, comparator).setWidth(REVISION_WIDTH);
    }

    void addDate() {
        add(
            VcsLocalize.columnNameRevisionDate(),
            FileHistoryColumns::getDateText,
            Comparator.comparing(VcsFileRevision::getRevisionDate, Comparator.nullsFirst(Comparator.naturalOrder()))
        ).setWidth(DATE_WIDTH);
    }

    void addAuthor() {
        TableColumn<E, VcsFileRevision> column =
            add(VcsLocalize.columnNameRevisionListAuthor(), FileHistoryColumns::getAuthorText, comparingText(VcsFileRevision::getAuthor));
        column.setWidth(AUTHOR_WIDTH);
        column.setRenderer((presentation, item) -> {
            VcsFileRevision revision = item.getValue();
            if (revision == null) {
                return;
            }
            renderText(presentation, revision, getAuthorText(revision));
            if (revision instanceof VcsFileRevisionEx revisionEx) {
                presentation.withTooltip(LocalizeValue.of(getAuthorDetails(revisionEx)));
            }
        });
    }

    void addAdditional(List<VcsHistoryColumn> columns) {
        for (VcsHistoryColumn column : columns) {
            add(column.getName(), column::getValue, comparingText(column::getValue)).setWidth(ADDITIONAL_WIDTH);
        }
    }

    void addMessage() {
        add(
            VcsLocalize.labelSelectedRevisionCommitMessage(),
            FileHistoryColumns::getSubject,
            comparingText(FileHistoryColumns::getSubject)
        );
    }

    private void renderText(TextItemPresentation presentation, VcsFileRevision revision, @Nullable String text) {
        presentation.append(
            StringUtil.notNullize(text),
            getAttribute(myCurrentRevision.test(revision))
        );
    }

    private TableColumn<E, VcsFileRevision> add(
        LocalizeValue header,
        Function<VcsFileRevision, @Nullable String> text,
        Comparator<VcsFileRevision> comparator
    ) {
        TableColumn<E, VcsFileRevision> column = myFactory.addColumn(header, myRevisionGetter);
        column.setRenderer((presentation, item) -> {
            VcsFileRevision revision = item.getValue();
            if (revision != null) {
                renderText(presentation, revision, text.apply(revision));
            }
        });
        if (mySortable) {
            column.setSortable(comparator);
        }
        return column;
    }

    private static Comparator<VcsFileRevision> comparingText(Function<VcsFileRevision, @Nullable String> text) {
        return Comparator.comparing(revision -> StringUtil.notNullize(text.apply(revision)));
    }

    static TextAttribute getAttribute(boolean currentRevision) {
        return currentRevision ? TextAttribute.REGULAR_BOLD : TextAttribute.REGULAR;
    }

    static String getRevisionText(VcsFileRevision revision) {
        VcsRevisionNumber number = revision.getRevisionNumber();
        return number instanceof ShortVcsRevisionNumber shortNumber ? shortNumber.toShortString() : number.asString();
    }

    private static String getDateText(VcsFileRevision revision) {
        Date date = revision.getRevisionDate();
        return date == null ? "" : DateFormatUtil.formatPrettyDateTime(date);
    }

    private static @Nullable String getAuthorText(VcsFileRevision revision) {
        if (revision instanceof VcsFileRevisionEx revisionEx && !Objects.equals(revision.getAuthor(), revisionEx.getCommitterName())) {
            return revision.getAuthor() + "*";
        }
        return revision.getAuthor();
    }

    private static String getAuthorDetails(VcsFileRevisionEx revision) {
        StringBuilder sb = new StringBuilder(StringUtil.notNullize(revision.getAuthor()));
        if (revision.getAuthorEmail() != null) {
            sb.append(" <").append(revision.getAuthorEmail()).append(">");
        }
        if (revision.getCommitterName() != null && !Objects.equals(revision.getAuthor(), revision.getCommitterName())) {
            sb.append(", via ").append(revision.getCommitterName());
            if (revision.getCommitterEmail() != null) {
                sb.append(" <").append(revision.getCommitterEmail()).append(">");
            }
        }
        return sb.toString();
    }

    static String getSubject(VcsFileRevision revision) {
        String originalMessage = revision.getCommitMessage();
        if (originalMessage == null) {
            return "";
        }

        int index = StringUtil.indexOfAny(originalMessage, "\n\r");
        return index == -1 ? originalMessage : originalMessage.substring(0, index);
    }
}

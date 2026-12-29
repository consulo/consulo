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
package consulo.language.codeStyle.property;

import consulo.localize.LocalizeValue;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a page of the code style settings shows: sections with the fields of the properties and a sample which is formatted
 * with them.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStylePage {
    /**
     * A property on the page.
     *
     * @param title usually the one of the property
     * @param level 0, or 1 for a property which belongs to the one above it
     * @param field {@code null} if the type of the property has one
     */
    public record Row<T>(CodeStyleProperty<T> property, LocalizeValue title, int level, CodeStyleField.@Nullable Factory<T> field) {
    }

    /**
     * The same few properties of several things, for example the prefix and the suffix of every kind of name: a line for each of them
     * with a column for each property.
     */
    public static final class Grid {
        /**
         * @param properties one for each column
         */
        public record Line(LocalizeValue title, List<CodeStyleProperty<?>> properties) {
        }

        private final Section mySection;
        private final List<LocalizeValue> myColumns;
        private final List<Line> myLines = new ArrayList<>();

        private Grid(Section section, List<LocalizeValue> columns) {
            mySection = section;
            myColumns = columns;
        }

        public Grid line(LocalizeValue title, CodeStyleProperty<?>... properties) {
            if (properties.length != myColumns.size()) {
                throw new IllegalArgumentException(properties.length + " properties for " + myColumns.size() + " columns");
            }
            myLines.add(new Line(title, List.of(properties)));
            for (CodeStyleProperty<?> property : properties) {
                mySection.add(property);
            }
            return this;
        }

        public List<LocalizeValue> getColumns() {
            return myColumns;
        }

        public List<Line> getLines() {
            return Collections.unmodifiableList(myLines);
        }
    }

    public static final class Section {
        private final CodeStylePage myPage;
        private final LocalizeValue myTitle;
        private final List<Row<?>> myRows = new ArrayList<>();
        private final List<Grid> myGrids = new ArrayList<>();

        private Section(CodeStylePage page, LocalizeValue title) {
            myPage = page;
            myTitle = title;
        }

        public Section add(CodeStyleProperty<?> property) {
            return add(property, property.getTitle());
        }

        /**
         * Adds a property under another title, for a language which calls it otherwise.
         */
        public Section add(CodeStyleProperty<?> property, LocalizeValue title) {
            myRows.add(new Row<>(property, title, 0, null));
            return this;
        }

        /**
         * Adds a property with a field of its own, which takes the whole width.
         */
        public <T> Section add(CodeStyleProperty<T> property, CodeStyleField.Factory<T> field) {
            myRows.add(new Row<>(property, property.getTitle(), 0, field));
            return this;
        }

        /**
         * Adds a property which belongs to the one added before.
         */
        public Section child(CodeStyleProperty<?> property) {
            myRows.add(new Row<>(property, property.getTitle(), 1, null));
            return this;
        }

        /**
         * Adds a grid of properties, its lines are added to the result.
         */
        public Grid grid(LocalizeValue... columns) {
            Grid grid = new Grid(this, List.of(columns));
            myGrids.add(grid);
            return grid;
        }

        public Section section(LocalizeValue title) {
            return myPage.section(title);
        }

        public LocalizeValue getTitle() {
            return myTitle;
        }

        /**
         * @return all properties of the section, the ones which are shown in a grid too
         */
        public List<Row<?>> getRows() {
            return Collections.unmodifiableList(myRows);
        }

        public List<Grid> getGrids() {
            return Collections.unmodifiableList(myGrids);
        }
    }

    private final CodeStylePageType myType;
    private final List<Section> mySections = new ArrayList<>();
    private LocalizeValue mySample = LocalizeValue.empty();
    private @Nullable FileType mySampleFileType;
    private int mySampleRightMargin = -1;

    CodeStylePage(CodeStylePageType type) {
        myType = type;
    }

    /**
     * @param text a file next to the yaml of the localize library, so it is translated and highlighted like other files
     */
    public CodeStylePage sample(LocalizeValue text, FileType fileType) {
        mySample = text;
        mySampleFileType = fileType;
        return this;
    }

    /**
     * The sample is formatted with this right margin, so a short text shows how it is wrapped.
     */
    public CodeStylePage sampleRightMargin(int rightMargin) {
        mySampleRightMargin = rightMargin;
        return this;
    }

    /**
     * @return the section with the title, added on the first call
     */
    public Section section(LocalizeValue title) {
        for (Section section : mySections) {
            if (section.getTitle().equals(title)) {
                return section;
            }
        }

        Section section = new Section(this, title);
        mySections.add(section);
        return section;
    }

    /**
     * Adds every property to the section it is usually in.
     */
    public CodeStylePage add(CodeStyleProperty<?>... properties) {
        for (CodeStyleProperty<?> property : properties) {
            section(property.getSection()).add(property);
        }
        return this;
    }

    public CodeStylePageType getType() {
        return myType;
    }

    public List<Section> getSections() {
        return Collections.unmodifiableList(mySections);
    }

    public LocalizeValue getSample() {
        return mySample;
    }

    public @Nullable FileType getSampleFileType() {
        return mySampleFileType;
    }

    /**
     * @return -1 if the one of the settings is used
     */
    public int getSampleRightMargin() {
        return mySampleRightMargin;
    }
}

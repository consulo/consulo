/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.language.codeStyle;

import consulo.util.lang.StringUtil;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.JDOMExternalizable;
import consulo.util.xml.serializer.WriteExternalException;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * @author cdr
 */
public class PackageEntryTable implements JDOMExternalizable, Cloneable {
    private final List<PackageEntry> myEntries = new ArrayList<>();

    @Override
    public boolean equals(@Nullable Object obj) {
        return obj == this
            || obj instanceof PackageEntryTable that && that.myEntries.equals(myEntries);
    }

    @Override
    public int hashCode() {
        return !myEntries.isEmpty() ? Objects.hashCode(myEntries.get(0)) : 0;
    }

    @Override
    public Object clone() throws CloneNotSupportedException {
        PackageEntryTable clone = new PackageEntryTable();
        clone.copyFrom(this);
        return clone;
    }

    public void copyFrom(PackageEntryTable packageTable) {
        myEntries.clear();
        myEntries.addAll(packageTable.myEntries);
    }

    public PackageEntry[] getEntries() {
        return myEntries.toArray(new PackageEntry[myEntries.size()]);
    }

    public void insertEntryAt(PackageEntry entry, int i) {
        myEntries.add(i, entry);
    }

    public void removeEntryAt(int i) {
        myEntries.remove(i);
    }

    public PackageEntry getEntryAt(int i) {
        return myEntries.get(i);
    }

    public int getEntryCount() {
        return myEntries.size();
    }

    public void setEntryAt(PackageEntry entry, int i) {
        myEntries.set(i, entry);
    }

    public boolean contains(String packageName) {
        for (PackageEntry entry : myEntries) {
            if (packageName.startsWith(entry.getPackageName())) {
                if (packageName.length() == entry.getPackageName().length()) {
                    return true;
                }
                if (entry.isWithSubpackages()) {
                    if (packageName.charAt(entry.getPackageName().length()) == '.') {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public void readExternal(Element element) throws InvalidDataException {
        myEntries.clear();
        for (Element child : element.getChildren()) {
            String name = child.getName();
            if ("package".equals(name)) {
                String packageName = child.getAttributeValue("name");
                boolean isStatic = Boolean.parseBoolean(child.getAttributeValue("static"));
                boolean isModule = Boolean.parseBoolean(child.getAttributeValue("module"));
                boolean withSubpackages = Boolean.parseBoolean(child.getAttributeValue("withSubpackages"));
                if (packageName == null) {
                    throw new InvalidDataException();
                }
                PackageEntry entry;
                if (packageName.isEmpty() && isModule) {
                    entry = PackageEntry.ALL_MODULE_IMPORTS;
                }
                else if (packageName.isEmpty()) {
                    entry = isStatic ? PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY : PackageEntry.ALL_OTHER_IMPORTS_ENTRY;
                }
                else {
                    entry = new PackageEntry(isStatic, packageName, withSubpackages);
                }
                myEntries.add(entry);
            }
            else if ("emptyLine".equals(name)) {
                myEntries.add(PackageEntry.BLANK_LINE_ENTRY);
            }
        }
    }

    @Override
    public void writeExternal(Element parentNode) throws WriteExternalException {
        for (PackageEntry entry : myEntries) {
            if (entry == PackageEntry.BLANK_LINE_ENTRY) {
                Element element = new Element("emptyLine");
                parentNode.addContent(element);
            }
            else {
                Element element = new Element("package");
                parentNode.addContent(element);
                String packageName = entry.getPackageName();
                element.setAttribute("name", entry.isSpecial() ? "" : packageName);
                element.setAttribute("withSubpackages", entry.isWithSubpackages() ? "true" : "false");
                element.setAttribute("static", entry.isStatic() ? "true" : "false");
                if (entry == PackageEntry.ALL_MODULE_IMPORTS) {
                    element.setAttribute("module", "true");
                }
            }
        }
    }

    public void removeEmptyPackages() {
        for (int i = myEntries.size() - 1; i >= 0; i--) {
            PackageEntry entry = myEntries.get(i);
            if (StringUtil.isEmptyOrSpaces(entry.getPackageName())) {
                removeEntryAt(i);
            }
        }
    }

    public void addEntry(PackageEntry entry) {
        myEntries.add(entry);
    }
}

/*
 * Copyright 2006 Sascha Weinreuter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.language.inject.advanced;

import consulo.application.progress.ProgressManager;
import consulo.component.persist.PersistentStateComponent;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.inject.advanced.pattern.PatternCompiler;
import consulo.language.inject.advanced.pattern.PatternCompilerFactory;
import consulo.language.pattern.StringPattern;
import consulo.language.psi.ElementManipulators;
import consulo.language.psi.LiteralTextEscaper;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.logging.Logger;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.SmartList;
import consulo.util.dataholder.Key;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;
import org.intellij.lang.annotations.RegExp;
import org.jdom.CDATA;
import org.jdom.Element;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Injection base class: Contains properties for language-id, prefix and suffix.
 */
public class BaseInjection implements Injection, PersistentStateComponent<Element> {
  public static final Key<BaseInjection> INJECTION_KEY = Key.create("INJECTION_KEY");

  private final String mySupportId;
  private String myDisplayName;

  private String myInjectedLanguageId = "";
  private String myPrefix = "";
  private String mySuffix = "";

  private String myValuePattern = "";
  private Pattern myCompiledValuePattern;
  private boolean mySingleFile;

  public BaseInjection(String id) {
    mySupportId = id;
  }

  private InjectionPlace[] myPlaces = InjectionPlace.EMPTY_ARRAY;

  public InjectionPlace[] getInjectionPlaces() {
    return myPlaces;
  }

  public void setInjectionPlaces(InjectionPlace... places) {
    myPlaces = places;
  }

  public String getSupportId() {
    return mySupportId;
  }

  @Override
  public @Nullable Language getInjectedLanguage() {
    return InjectorUtils.getLanguage(this);
  }

  @Override
  public String getInjectedLanguageId() {
    return myInjectedLanguageId;
  }

  @Override
  public String getDisplayName() {
    return myDisplayName;
  }

  public void setDisplayName(String displayName) {
    myDisplayName = displayName;
  }

  public void setInjectedLanguageId(String injectedLanguageId) {
    myInjectedLanguageId = injectedLanguageId;
  }

  @Override
  public String getPrefix() {
    return myPrefix;
  }

  public void setPrefix(String prefix) {
    myPrefix = prefix;
  }

  @Override
  public String getSuffix() {
    return mySuffix;
  }

  public void setSuffix(String suffix) {
    mySuffix = suffix;
  }

  @Override
  public List<TextRange> getInjectedArea(PsiElement element) {
    TextRange textRange = ElementManipulators.getValueTextRange(element);
    if (myCompiledValuePattern == null) {
      return Collections.singletonList(textRange);
    }
    else {
      LiteralTextEscaper<? extends PsiLanguageInjectionHost> textEscaper =
        ((PsiLanguageInjectionHost)element).createLiteralTextEscaper();
      StringBuilder sb = new StringBuilder();
      textEscaper.decode(textRange, sb);
      List<TextRange> ranges = getMatchingRanges(myCompiledValuePattern.matcher(StringPattern.newBombedCharSequence(sb)), sb.length());
      return !ranges.isEmpty() ? ContainerUtil.map(ranges, s -> new TextRange(textEscaper.getOffsetInHost(s.getStartOffset(), textRange), textEscaper.getOffsetInHost(s.getEndOffset(), textRange))) : Collections.<TextRange>emptyList();
    }
  }

  public boolean isEnabled() {
    for (InjectionPlace place : myPlaces) {
      if (place.getElementPattern() != null && place.isEnabled()) return true;
    }
    return false;
  }

  @Override
  public boolean acceptsPsiElement(PsiElement element) {
    ProgressManager.checkCanceled();
    for (InjectionPlace place : myPlaces) {
      if (place.isEnabled() && place.getElementPattern() != null && place.getElementPattern().accepts(element)) {
        return true;
      }
    }
    return false;
  }

  public boolean intersectsWith(BaseInjection template) {
    if (!Comparing.equal(getInjectedLanguageId(), template.getInjectedLanguageId())) return false;
    for (InjectionPlace other : template.getInjectionPlaces()) {
      if (ArrayUtil.contains(other, myPlaces)) return true;
    }
    return false;
  }

  public boolean sameLanguageParameters(BaseInjection that) {
    return myInjectedLanguageId.equals(that.myInjectedLanguageId)
      && myPrefix.equals(that.myPrefix)
      && mySuffix.equals(that.mySuffix)
      && myValuePattern.equals(that.myValuePattern)
      && mySingleFile == that.mySingleFile;
  }

  @SuppressWarnings({"unchecked"})
  public BaseInjection copy() {
    return new BaseInjection(mySupportId).copyFrom(this);
  }

  @Override
  public boolean equals(@Nullable Object o) {
    if (this == o) return true;
    if (o == null || !(o instanceof BaseInjection)) return false;

    BaseInjection that = (BaseInjection)o;

    if (!Objects.equals(getDisplayName(), that.getDisplayName())) return false;
    if (!sameLanguageParameters(that)) return false;
    return samePlaces(that, true);
  }

  /**
   * The order of the places means nothing, they are stored sorted.
   *
   * @param withEnabled whether a place which is turned off differs from the same one which is on
   */
  public boolean samePlaces(BaseInjection that, boolean withEnabled) {
    if (myPlaces.length != that.myPlaces.length) return false;

    InjectionPlace[] places = getSortedPlaces();
    InjectionPlace[] otherPlaces = that.getSortedPlaces();
    for (int i = 0; i < places.length; i++) {
      if (withEnabled && places[i].isEnabled() != otherPlaces[i].isEnabled() || !places[i].equals(otherPlaces[i])) {
        return false;
      }
    }
    return true;
  }

  private InjectionPlace[] getSortedPlaces() {
    InjectionPlace[] places = myPlaces.clone();
    Arrays.sort(places, (o1, o2) -> Comparing.compare(o1.getText(), o2.getText()));
    return places;
  }

  @Override
  public int hashCode() {
    int result = myInjectedLanguageId.hashCode();
    result = 31 * result + myPrefix.hashCode();
    result = 31 * result + mySuffix.hashCode();
    result = 31 * result + myValuePattern.hashCode();
    return result;
  }

  public BaseInjection copyFrom(BaseInjection other) {
    assert this != other;

    myInjectedLanguageId = other.getInjectedLanguageId();
    myPrefix = other.getPrefix();
    mySuffix = other.getSuffix();

    myDisplayName = other.getDisplayName();

    setValuePattern(other.getValuePattern());
    mySingleFile = other.mySingleFile;

    myPlaces = other.getInjectionPlaces().clone();
    return this;
  }

  @Override
  public void loadState(Element element) {
    PatternCompiler<PsiElement> helper = getCompiler();
    myDisplayName = StringUtil.notNullize(element.getChildText("display-name"));
    myInjectedLanguageId = StringUtil.notNullize(element.getAttributeValue("language"));
    myPrefix = StringUtil.notNullize(element.getChildText("prefix"));
    mySuffix = StringUtil.notNullize(element.getChildText("suffix"));
    setValuePattern(element.getChildText("value-pattern"));
    mySingleFile = element.getChild("single-file") != null;
    readExternalImpl(element);
    List<Element> placeElements = element.getChildren("place");
    myPlaces = InjectionPlace.ARRAY_FACTORY.create(placeElements.size());
    for (int i = 0, placeElementsSize = placeElements.size(); i < placeElementsSize; i++) {
      Element placeElement = placeElements.get(i);
      boolean enabled = !Boolean.parseBoolean(placeElement.getAttributeValue("disabled"));
      String text = placeElement.getText();
      myPlaces[i] = new InjectionPlace(helper.createElementPattern(text, getDisplayName()), enabled);
    }
    if (myPlaces.length == 0) {
      generatePlaces();
    }
  }

  public PatternCompiler<PsiElement> getCompiler() {
    return PatternCompilerFactory.getFactory().getPatternCompiler(InjectorUtils.getPatternClasses(getSupportId()));
  }

  public void generatePlaces() {
  }

  protected void readExternalImpl(Element e) {}

  @Override
  public final Element getState() {
    Element e = new Element("injection");
    e.setAttribute("language", myInjectedLanguageId);
    e.setAttribute("injector-id", mySupportId);
    e.addContent(new Element("display-name").setText(getDisplayName()));
    if (StringUtil.isNotEmpty(myPrefix)) {
      e.addContent(new Element("prefix").setText(myPrefix));
    }
    if (StringUtil.isNotEmpty(mySuffix)) {
      e.addContent(new Element("suffix").setText(mySuffix));
    }
    if (StringUtil.isNotEmpty(myValuePattern)) {
      e.addContent(new Element("value-pattern").setText(myValuePattern));
    }
    if (mySingleFile) {
      e.addContent(new Element("single-file"));
    }
    for (InjectionPlace place : getSortedPlaces()) {
      Element child = new Element("place").setContent(new CDATA(place.getText()));
      if (!place.isEnabled()) child.setAttribute("disabled", "true");
      e.addContent(child);
    }
    writeExternalImpl(e);
    return e;
  }

  protected void writeExternalImpl(Element e) {}

  public String getValuePattern() {
    return myValuePattern;
  }

  public void setValuePattern(@RegExp @Nullable String pattern) {
    try {
      if (pattern != null && pattern.length() > 0) {
        myValuePattern = pattern;
        myCompiledValuePattern = Pattern.compile(pattern, Pattern.DOTALL);
      }
      else {
        myValuePattern = "";
        myCompiledValuePattern = null;
      }
    }
    catch (Exception e1) {
      myCompiledValuePattern = null;
      Logger.getInstance(getClass().getName()).info("Invalid pattern", e1);
    }
  }

  public boolean isSingleFile() {
    return mySingleFile;
  }

  public void setSingleFile(boolean singleFile) {
    mySingleFile = singleFile;
  }

  /**
   * Determines if further injections should be examined if <code>isApplicable</code> has returned true.
   * <p/>
   * This is determined by the presence of a value-pattern: If none is present, the entry is considered
   * to be a terminal one.
   *
   * @return true to stop, false to continue
   */
  public boolean isTerminal() {
    return myCompiledValuePattern == null;
  }

  private static List<TextRange> getMatchingRanges(Matcher matcher, int length) {
    List<TextRange> list = new SmartList<>();
    int start = 0;
    while (start < length && matcher.find(start)) {
      int groupCount = matcher.groupCount();
      if (groupCount == 0) {
        start = matcher.end();
      }
      else {
        for (int i=1; i<=groupCount; i++) {
          start = matcher.start(i);
          if (start == -1) continue;
          list.add(new TextRange(start, matcher.end(i)));
        }
        if (start >= matcher.end()) break;
        start = matcher.end();
      }
    }
    return list;
  }

  public void mergeOriginalPlacesFrom(BaseInjection injection, boolean enabled) {
    for (InjectionPlace place : injection.getInjectionPlaces()) {
      if (!ArrayUtil.contains(place, myPlaces)) {
        myPlaces = ArrayUtil.append(myPlaces, enabled || !place.isEnabled() ? place : place.enabled(false), InjectionPlace.ARRAY_FACTORY);
      }
    }
  }

  public void setPlaceEnabled(@Nullable String text, boolean enabled) {
    for (int i = 0; i < myPlaces.length; i++) {
      InjectionPlace cur = myPlaces[i];
      if (text == null || Comparing.equal(text, cur.getText())) {
        if (cur.isEnabled() != enabled) {
          myPlaces[i] = cur.enabled(enabled);
        }
      }
    }
  }

  public boolean acceptForReference(PsiElement element) {
    return acceptsPsiElement(element);
  }

  @Override
  public String toString() {
    return getInjectedLanguageId()+ "->" +getDisplayName();
  }
}

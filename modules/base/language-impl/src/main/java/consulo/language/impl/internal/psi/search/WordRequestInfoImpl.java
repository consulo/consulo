package consulo.language.impl.internal.psi.search;

import consulo.content.scope.SearchScope;
import consulo.language.psi.search.SearchSession;

import org.jspecify.annotations.Nullable;
import java.util.Objects;

public final class WordRequestInfoImpl implements WordRequestInfo {
  private String word;

  private SearchScope searchScope;

  private boolean caseSensitive;

  private short searchContext;

  private String containerName;

  public WordRequestInfoImpl(String word, SearchScope searchScope, boolean caseSensitive, short searchContext, @Nullable String containerName) {
    this.word = word;
    this.searchScope = searchScope;
    this.caseSensitive = caseSensitive;
    this.searchContext = searchContext;
    this.containerName = containerName;
  }

  
  public String getWord() {
    return word;
  }

  
  public SearchScope getSearchScope() {
    return searchScope;
  }

  public boolean isCaseSensitive() {
    return caseSensitive;
  }

  public short getSearchContext() {
    return searchContext;
  }

  public @Nullable String getContainerName() {
    return containerName;
  }

  
  public SearchSession getSearchSession() {
    return new SearchSession();
  }

  
  private String component1() {
    return word;
  }

  
  private SearchScope component2() {
    return searchScope;
  }

  private boolean component3() {
    return caseSensitive;
  }

  private short component4() {
    return searchContext;
  }

  private @Nullable String component5() {
    return containerName;
  }

  
  public final WordRequestInfoImpl copy(String word, SearchScope searchScope, boolean caseSensitive, short searchContext, @Nullable String containerName) {
    return new WordRequestInfoImpl(word, searchScope, caseSensitive, searchContext, containerName);
  }

  
  public String toString() {
    StringBuilder __builder = new StringBuilder();
    __builder.append("WordRequestInfoImpl(");
    __builder.append("word=").append(word).append(",");
    __builder.append("searchScope=").append(searchScope).append(",");
    __builder.append("caseSensitive=").append(caseSensitive).append(",");
    __builder.append("searchContext=").append(searchContext).append(",");
    __builder.append("containerName=").append(containerName);
    __builder.append(")");
    return __builder.toString();
  }

  public int hashCode() {
    return Objects.hash(word, searchScope, caseSensitive, searchContext, containerName);
  }

  public boolean equals(@Nullable Object other) {
    if (other == this) return true;
    if (other == null || other.getClass() != this.getClass()) return false;
    if (!Objects.equals(word, ((WordRequestInfoImpl)other).word)) return false;
    if (!Objects.equals(searchScope, ((WordRequestInfoImpl)other).searchScope)) return false;
    if (!Objects.equals(caseSensitive, ((WordRequestInfoImpl)other).caseSensitive)) return false;
    if (!Objects.equals(searchContext, ((WordRequestInfoImpl)other).searchContext)) return false;
    if (!Objects.equals(containerName, ((WordRequestInfoImpl)other).containerName)) return false;
    return true;
  }
}

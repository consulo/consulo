package consulo.language.impl.internal.model.search;

import consulo.application.internal.query.XTransformation;
import consulo.language.impl.internal.psi.search.LeafOccurrence;
import consulo.language.impl.internal.psi.search.WordRequestInfoImpl;

// from kotlin
public final class WordRequest<R> {
  private WordRequestInfoImpl searchWordRequest;

  private InjectionInfo injectionInfo;

  private XTransformation<? super LeafOccurrence, ? extends R> transformation;

  public WordRequest(WordRequestInfoImpl searchWordRequest, InjectionInfo injectionInfo, XTransformation<? super LeafOccurrence, ? extends R> transformation) {
    this.searchWordRequest = searchWordRequest;
    this.injectionInfo = injectionInfo;
    this.transformation = transformation;
  }

  
  public final WordRequestInfoImpl getSearchWordRequest() {
    return searchWordRequest;
  }

  
  public final InjectionInfo getInjectionInfo() {
    return injectionInfo;
  }

  
  public final XTransformation<? super LeafOccurrence, ? extends R> getTransformation() {
    return transformation;
  }
}

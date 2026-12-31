// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.language.editor.todo.impl.internal.node;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.EditorHighlighter;
import consulo.codeEditor.HighlighterIterator;
import consulo.colorScheme.TextAttributes;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.language.editor.todo.TodoAttributesUtil;
import consulo.language.editor.todo.impl.internal.TodoTreeBuilder;
import consulo.language.editor.todo.impl.internal.localize.LanguageTodoLocalize;
import consulo.language.psi.search.TodoItem;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.ex.util.TextAttributeUtil;
import consulo.ui.font.Font;
import consulo.ui.image.Image;
import consulo.util.lang.CharArrayUtil;
import consulo.util.lang.Comparing;

import consulo.util.lang.Pair;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

public final class TodoItemNode extends BaseToDoNode<SmartTodoItemPointer> {
  private static final Logger LOG = Logger.getInstance(TodoItemNode.class);

  private static final int MAX_DISPLAYED_LINES = 10;

  /**
   * @param end exclusive
   */
  private record HighlightedRegion(int start, int end, TextAttributes attributes) {
  }

  /**
   * The lines with their colors, made by the update and only read by the renderer.
   */
  private volatile List<List<Pair<String, TextAttribute>>> myLines = List.of();

  public TodoItemNode(Project project, SmartTodoItemPointer value, TodoTreeBuilder builder) {
    super(project, value, builder);
    RangeMarker rangeMarker = getValue().getRangeMarker();
    LOG.assertTrue(rangeMarker.isValid());
  }

  @Override
  public boolean contains(Object element) {
    return canRepresent(element);
  }

  @Override
  public boolean canRepresent(Object element) {
    SmartTodoItemPointer value = getValue();
    TodoItem item = value != null ? value.getTodoItem() : null;
    return Comparing.equal(item, element);
  }

  @Override
  public int getFileCount(SmartTodoItemPointer val) {
    return 1;
  }

  @Override
  public int getTodoItemCount(SmartTodoItemPointer val) {
    return 1;
  }

  public void render(TextItemPresentation presentation) {
    boolean first = true;
    for (List<Pair<String, TextAttribute>> line : myLines) {
      if (!first) {
        // under the text of the first line, which stands after its place in the file
        presentation.newLine(1);
      }
      first = false;
      for (Pair<String, TextAttribute> fragment : line) {
        presentation.append(fragment.getFirst(), fragment.getSecond());
      }
    }
  }

  @RequiredReadAction
  @Override
  
  public Collection<AbstractTreeNode> getChildren() {
    return Collections.emptyList();
  }

  @Override
  public void update(PresentationData presentation) {
    SmartTodoItemPointer todoItemPointer = getValue();
    assert todoItemPointer != null;
    TodoItem todoItem = todoItemPointer.getTodoItem();
    RangeMarker myRangeMarker = todoItemPointer.getRangeMarker();
    if (!todoItem.getFile().isValid() || !myRangeMarker.isValid() || myRangeMarker.getStartOffset() == myRangeMarker.getEndOffset()) {
      myRangeMarker.dispose();
      setValue(null);
      return;
    }

    // Update name

    Document document = todoItemPointer.getDocument();
    CharSequence chars = document.getCharsSequence();
    int startOffset = myRangeMarker.getStartOffset();
    int endOffset = myRangeMarker.getEndOffset();
    int lineNumber = document.getLineNumber(startOffset);
    int lineStartOffset = document.getLineStartOffset(lineNumber);
    int columnNumber = startOffset - lineStartOffset;

    // skip all white space characters

    while (lineStartOffset < document.getTextLength() && (chars.charAt(lineStartOffset) == '\t' || chars.charAt(lineStartOffset) == ' ')) {
      lineStartOffset++;
    }

    int lineEndOffset = document.getLineEndOffset(lineNumber);

    String lineColumnPrefix = "(" + (lineNumber + 1) + ", " + (columnNumber + 1) + ") ";

    String highlightedText = chars.subSequence(lineStartOffset, Math.min(lineEndOffset, chars.length())).toString();

    String newName = lineColumnPrefix + highlightedText;

    // Update icon

    Image newIcon = todoItem.getPattern().getAttributes().getIcon();

    // Update highlighted regions

    List<HighlightedRegion> regions = new ArrayList<>();
    EditorHighlighter highlighter = myBuilder.getHighlighter(todoItem.getFile(), document);
    collectHighlights(regions, highlighter, lineStartOffset, lineEndOffset);
    TextAttributes attributes = TodoAttributesUtil.getTextAttributes(todoItem.getPattern().getAttributes());
    regions.add(new HighlightedRegion(startOffset - lineStartOffset, endOffset - lineStartOffset, attributes));

    List<List<Pair<String, TextAttribute>>> result = new ArrayList<>();
    List<Pair<String, TextAttribute>> firstLine = new ArrayList<>();
    firstLine.add(Pair.create(lineColumnPrefix, TextAttribute.REGULAR));
    addFragments(firstLine, highlightedText, regions);
    result.add(firstLine);
    StringBuilder tooltip = new StringBuilder(highlightedText);

    presentation.setPresentableText(newName);
    presentation.setIcon(newIcon);

    int lines = 1;
    for (RangeMarker additionalMarker : todoItemPointer.getAdditionalRangeMarkers()) {
      if (!additionalMarker.isValid()) break;
      if (lines++ == MAX_DISPLAYED_LINES) {
        result.add(List.of(Pair.create(LanguageTodoLocalize.nodeTodoMoreItems().get(), TextAttribute.GRAYED)));
        break;
      }
      List<HighlightedRegion> highlights = new ArrayList<>();
      int lineNum = document.getLineNumber(additionalMarker.getStartOffset());
      int lineStart = document.getLineStartOffset(lineNum);
      int lineEnd = document.getLineEndOffset(lineNum);
      int lineStartNonWs = CharArrayUtil.shiftForward(chars, lineStart, " \t");
      if (lineStartNonWs > additionalMarker.getStartOffset() || lineEnd < additionalMarker.getEndOffset()) {
        // can happen for an invalid (obsolete) node, tree implementation can call this method for such a node
        break;
      }
      collectHighlights(highlights, highlighter, lineStartNonWs, lineEnd);
      highlights.add(new HighlightedRegion(
        additionalMarker.getStartOffset() - lineStartNonWs,
        additionalMarker.getEndOffset() - lineStartNonWs,
        attributes
      ));

      String line = document.getText(new TextRange(lineStartNonWs, lineEnd));
      List<Pair<String, TextAttribute>> fragments = new ArrayList<>();
      addFragments(fragments, line, highlights);
      result.add(fragments);
      tooltip.append('\n').append(line);
    }
    presentation.setTooltip(lines == 1 ? null : tooltip.toString());
    myLines = List.copyOf(result);
  }

  /**
   * Splits the text where the attributes change. The regions may overlap, the last one of them wins.
   */
  private static void addFragments(List<Pair<String, TextAttribute>> fragments, String text, List<HighlightedRegion> regions) {
    TreeSet<Integer> borders = new TreeSet<>(List.of(0, text.length()));
    for (HighlightedRegion region : regions) {
      borders.add(Math.clamp(region.start(), 0, text.length()));
      borders.add(Math.clamp(region.end(), 0, text.length()));
    }

    int start = 0;
    for (int end : borders.tailSet(1)) {
      TextAttribute attribute = TextAttribute.REGULAR;
      for (HighlightedRegion region : regions) {
        if (region.start() <= start && end <= region.end()) {
          attribute = TextAttributeUtil.toTextAttribute(region.attributes());
        }
      }
      fragments.add(Pair.create(text.substring(start, end), attribute));
      start = end;
    }
  }

  private static void collectHighlights(
    List<? super HighlightedRegion> highlights,
    EditorHighlighter highlighter,
    int startOffset,
    int endOffset
  ) {
    HighlighterIterator iterator = highlighter.createIterator(startOffset);
    while (!iterator.atEnd()) {
      int start = Math.max(iterator.getStart(), startOffset);
      int end = Math.min(iterator.getEnd(), endOffset);
      if (start >= endOffset) break;

      TextAttributes attributes = iterator.getTextAttributes();
      int fontType = attributes.getFontType();
      if ((fontType & Font.BOLD) != 0) { // suppress bold attribute
        attributes = attributes.clone();
        attributes.setFontType(fontType & ~Font.BOLD);
      }
      HighlightedRegion region = new HighlightedRegion(start - startOffset, end - startOffset, attributes);
      highlights.add(region);
      iterator.advance();
    }
  }

  @Override
  public String getTestPresentation() {
    return "Item: " + getValue().getTodoItem().getTextRange();
  }

  @Override
  public int getWeight() {
    return 5;
  }
}

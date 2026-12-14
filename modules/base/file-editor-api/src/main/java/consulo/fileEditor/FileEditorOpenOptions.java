// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.fileEditor;

import consulo.ui.event.ComponentEvent;
import org.jspecify.annotations.Nullable;

/**
 * @author yole
 */
public class FileEditorOpenOptions {
  private boolean myCurrentTab = false;
  private boolean myFocusEditor = false;
  private @Nullable Boolean myPin = null;
  private int myIndex = -1;
  private boolean myExactState = false;
  private boolean myReopeningEditorsOnStartup = false;
  private boolean mySearchForOpen = false;
  private @Nullable FileEditorWindow myWindow;
  private @Nullable ComponentEvent<?> myEvent;

  /**
   * The options of an ordinary open: the file becomes the current tab of the current window.
   */
  public static FileEditorOpenOptions open(boolean focusEditor) {
    return new FileEditorOpenOptions().withCurrentTab(true).withFocusEditor(focusEditor);
  }

  /**
   * Look for the file in all windows first, and show the tab it is already opened in.
   */
  public FileEditorOpenOptions withSearchForOpen(boolean searchForOpen) {
    mySearchForOpen = searchForOpen;
    return this;
  }

  /**
   * Open in this window, not in the current one.
   */
  public FileEditorOpenOptions withWindow(@Nullable FileEditorWindow window) {
    myWindow = window;
    return this;
  }

  /**
   * The UI event the open comes from - a click, an action - when there is one: it tells which component the user acted
   * on, so that what the open shows meanwhile is shown there.
   */
  public FileEditorOpenOptions withEvent(@Nullable ComponentEvent<?> event) {
    myEvent = event;
    return this;
  }

  public @Nullable ComponentEvent<?> getEvent() {
    return myEvent;
  }

  public boolean isSearchForOpen() {
    return mySearchForOpen;
  }

  public @Nullable FileEditorWindow getWindow() {
    return myWindow;
  }

  public FileEditorOpenOptions withCurrentTab(boolean current) {
    myCurrentTab = current;
    return this;
  }

  public FileEditorOpenOptions withFocusEditor(boolean focusEditor) {
    myFocusEditor = focusEditor;
    return this;
  }

  public FileEditorOpenOptions withPin(@Nullable Boolean pin) {
    myPin = pin;
    return this;
  }

  public FileEditorOpenOptions withIndex(int index) {
    myIndex = index;
    return this;
  }

  public FileEditorOpenOptions withExactState() {
    myExactState = true;
    return this;
  }

  public FileEditorOpenOptions withReopeningEditorsOnStartup() {
    myReopeningEditorsOnStartup = true;
    return this;
  }

  public boolean isCurrentTab() {
    return myCurrentTab;
  }

  public boolean isFocusEditor() {
    return myFocusEditor;
  }

  public @Nullable Boolean getPin() {
    return myPin;
  }

  public int getIndex() {
    return myIndex;
  }

  public boolean isExactState() {
    return myExactState;
  }

  public boolean isReopeningEditorsOnStartup() {
    return myReopeningEditorsOnStartup;
  }
}

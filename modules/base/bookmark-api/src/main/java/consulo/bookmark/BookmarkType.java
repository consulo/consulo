// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark;

import consulo.bookmark.internal.BookmarkIcon;
import consulo.ui.image.Image;

public enum BookmarkType {
    DIGIT_1('1'), DIGIT_2('2'), DIGIT_3('3'), DIGIT_4('4'), DIGIT_5('5'), DIGIT_6('6'), DIGIT_7('7'),
    DIGIT_8('8'), DIGIT_9('9'), DIGIT_0('0'),

    LETTER_A('A'), LETTER_B('B'), LETTER_C('C'), LETTER_D('D'), LETTER_E('E'), LETTER_F('F'), LETTER_G('G'),
    LETTER_H('H'), LETTER_I('I'), LETTER_J('J'), LETTER_K('K'), LETTER_L('L'), LETTER_M('M'), LETTER_N('N'),
    LETTER_O('O'), LETTER_P('P'), LETTER_Q('Q'), LETTER_R('R'), LETTER_S('S'), LETTER_T('T'), LETTER_U('U'),
    LETTER_V('V'), LETTER_W('W'), LETTER_X('X'), LETTER_Y('Y'), LETTER_Z('Z'),

    DEFAULT((char) 0);

    private final char myMnemonic;

    BookmarkType(char mnemonic) {
        myMnemonic = mnemonic;
    }

    public char getMnemonic() {
        return myMnemonic;
    }

    public Image getIcon() {
        return createIcon(false);
    }

    public Image getGutterIcon() {
        return createIcon(true);
    }

    private Image createIcon(boolean gutter) {
        return this == DEFAULT ? BookmarkIcon.getDefaultIcon(gutter) : BookmarkIcon.getMnemonicIcon(myMnemonic, gutter);
    }

    public static BookmarkType get(char mnemonic) {
        for (BookmarkType type : values()) {
            if (type.myMnemonic == mnemonic) {
                return type;
            }
        }
        return DEFAULT;
    }
}

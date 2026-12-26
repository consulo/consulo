package consulo.sandboxPlugin.lang.lexer;

import java.util.*;
import consulo.language.lexer.LexerBase;
import consulo.language.ast.IElementType;
import consulo.sandboxPlugin.lang.psi.Sand2Tokens;

%%

%public
%class Sand2Lexer
%extends LexerBase
%unicode
%function advanceImpl
%type IElementType
%eof{  return;
%eof}

%state MACRO
%state MACRO_ENTERED
%state MACRO_EXPRESSION

DIGIT=[0-9]
LETTER=[a-z]|[A-Z]
WHITE_SPACE=[ \n\r\t\f]+
SINGLE_LINE_COMMENT="/""/"[^\r\n]*
MULTI_LINE_STYLE_COMMENT=("/*"[^"*"]{COMMENT_TAIL})|"/*"

COMMENT_TAIL=([^"*"]*("*"+[^"*""/"])?)*("*"+"/")?
CHARACTER_LITERAL="'"([^\\\'\r\n]|{ESCAPE_SEQUENCE})*("'"|\\)?
STRING_LITERAL=\"([^\\\"\r\n]|{ESCAPE_SEQUENCE})*(\"|\\)?
ESCAPE_SEQUENCE=\\[^\r\n]


IDENTIFIER=[:jletter:] [:jletterdigit:]*

%%

<YYINITIAL>
{
  "class"                   { return Sand2Tokens.CLASS_KEYWORD; }
  "def"                     { return Sand2Tokens.DEF_KEYWORD; }
  "{"                       { return Sand2Tokens.LBRACE; }
  "}"                       { return Sand2Tokens.RBRACE; }
  ":"                       { return Sand2Tokens.COLON; }
  {STRING_LITERAL}          { return Sand2Tokens.STRING_LITERAL; }
  {SINGLE_LINE_COMMENT}     { return Sand2Tokens.LINE_COMMENT; }
  {IDENTIFIER}              { return Sand2Tokens.IDENTIFIER; }
  {WHITE_SPACE}             { return Sand2Tokens.WHITE_SPACE; }
  .                         { return Sand2Tokens.BAD_CHARACTER; }
}

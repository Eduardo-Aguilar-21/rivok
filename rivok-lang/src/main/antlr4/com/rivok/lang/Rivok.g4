grammar Rivok;

// ---------------- PROGRAM / TOP LEVEL ----------------

program
  : topLevel* EOF
  ;

topLevel
  : importStmt
  | fnDecl
  | structDecl
  | stmt
  ;

importStmt
  : IMPORT dottedName (AS ID)? SEMI
  ;

dottedName
  : ID (DOT ID)*
  ;

// ---------------- STATEMENTS ----------------

stmt
  : varDecl SEMI
  | assign SEMI
  | expr SEMI                 // llamadas: println(...); foo(...);
  | ifStmt
  | whileStmt
  | doWhileStmt SEMI
  | forStmt
  | breakStmt SEMI
  | continueStmt SEMI
  | returnStmt SEMI
  | caseStmt
  | block
  ;

block
  : LBRACE stmt* RBRACE
  ;

varDecl
  : V IMMUT? typeSpec ID (ASSIGN expr)?
  ;

assign
  : lvalue ASSIGN expr
  ;

lvalue
  : ID ( (LBRACK expr RBRACK) | (DOT ID) )*
  ;

ifStmt
  : IF LPAREN expr RPAREN block (ELSE block)?
  ;

whileStmt
  : WHILE LPAREN expr RPAREN block
  ;

doWhileStmt
  : DO block WHILE LPAREN expr RPAREN
  ;

forStmt
  : FOR LPAREN forInit? SEMI expr? SEMI forStep? RPAREN block
  ;

forInit
  : varDecl
  | assign
  | expr
  ;

forStep
  : assign
  | expr
  ;

breakStmt
  : BREAK
  ;

continueStmt
  : CONTINUE
  ;

returnStmt
  : RETURN expr?
  ;

caseStmt
  : CASE LPAREN expr RPAREN LBRACE caseArm* (ELSE block)? RBRACE
  ;

caseArm
  : WHEN expr (COMMA expr)* block
  ;

// ---------------- FUNCTIONS / STRUCTS ----------------

fnDecl
  : FN ID LPAREN params? RPAREN (COLON typeSpec)? block
  ;

params
  : param (COMMA param)*
  ;

param
  : ID COLON typeSpec
  ;

structDecl
  : STRUCT ID LBRACE structMember* RBRACE
  ;

structMember
  : fieldDecl
  | fnDecl
  ;

fieldDecl
  : ID COLON typeSpec SEMI
  ;

// ---------------- TYPES ----------------

typeSpec
  : baseType (LBRACK typeArgs RBRACK)? QMARK?
  ;

typeArgs
  : typeSpec (COMMA typeSpec)*
  ;

baseType
  : STR | INT | DBL | BOOL | LIST | MAP | STREAM | RESULT | ID
  ;

// ---------------- EXPRESSIONS (precedencia) ----------------

expr        : conditional ;

conditional : logicOr (QMARK expr COLON expr)? ;

logicOr     : logicAnd (OR logicAnd)* ;
logicAnd    : equality (AND equality)* ;

equality    : relational ((EQEQ | EQEQEQ | NEQ | NEQEQ) relational)* ;

relational  : additive ((LT | LTE | GT | GTE) additive)* ;

additive    : unary ((PLUS | MINUS) unary)* ;

unary       : (BANG | MINUS) unary
            | postfix
            ;

postfix     : primary postfixPart* ;

postfixPart : call
            | index
            | member
            ;

call        : LPAREN (expr (COMMA expr)*)? RPAREN ;
index       : LBRACK expr RBRACK ;
member      : DOT ID ;

primary
  : literal
  | structLit
  | listLit
  | mapLit
  | ID
  | LPAREN expr RPAREN
  ;

structLit
  : ID LBRACE (structEntry (COMMA structEntry)*)? RBRACE
  ;

structEntry
  : ID COLON expr
  ;

literal
  : STRING
  | MULTI_STRING
  | INT_LIT
  | DBL_LIT
  | TRUE
  | FALSE
  | NULL
  ;

listLit
  : LBRACK (expr (COMMA expr)*)? RBRACK
  ;

mapLit
  : LBRACE (mapEntry (COMMA mapEntry)*)? RBRACE
  ;

mapEntry
  : (STRING | ID) COLON expr
  ;

// ---------------- LEXER ----------------

// keywords
V        : 'v';
IMMUT    : '-lt';

IF       : 'if';
ELSE     : 'else';
WHILE    : 'while';
DO       : 'do';
FOR      : 'for';
BREAK    : 'break';
CONTINUE : 'continue';
RETURN   : 'return';
FN       : 'fn';
STRUCT   : 'struct';
IMPORT   : 'import';
AS       : 'as';
CASE     : 'case';
WHEN     : 'when';

// literals/keywords
TRUE     : 'true';
FALSE    : 'false';
NULL     : 'null';

// types
STR      : 'str';
INT      : 'int';
DBL      : 'dbl';
BOOL     : 'bool';
LIST     : 'list';
MAP      : 'map';
STREAM   : 'stream';
RESULT   : 'result';

// ops
EQEQEQ   : '===';
NEQEQ    : '!==';
EQEQ     : '==';
NEQ      : '!=';
LTE      : '<=';
GTE      : '>=';
LT       : '<';
GT       : '>';

AND      : '&&';
OR       : '||';
BANG     : '!';
ASSIGN   : '=';
PLUS     : '+';
MINUS    : '-';

// punct
SEMI     : ';';
COMMA    : ',';
COLON    : ':';
QMARK    : '?';
DOT      : '.';

LPAREN   : '(';
RPAREN   : ')';
LBRACE   : '{';
RBRACE   : '}';
LBRACK   : '[';
RBRACK   : ']';

// shebang solo primera línea
SHEBANG
  : {getLine()==1 && getCharPositionInLine()==0}? '#!' ~[\r\n]* -> skip
  ;

// comments
LINE_COMMENT  : '//' ~[\r\n]* -> skip ;
BLOCK_COMMENT : '/*' .*? '*/' -> skip ;

// strings
MULTI_STRING : '"""' .*? '"""' ;
STRING       : '"' ( '\\' . | ~["\\] )* '"' ;

DBL_LIT  : '-'? DIGIT+ '.' DIGIT+ ;
INT_LIT  : '-'? DIGIT+ ;

ID       : [a-zA-Z_][a-zA-Z0-9_]* ;

WS       : [ \t\r\n]+ -> skip ;

fragment DIGIT : [0-9];

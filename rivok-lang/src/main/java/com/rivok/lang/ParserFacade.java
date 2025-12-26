package com.rivok.lang;

import com.rivok.lang.ast.*;
import org.antlr.v4.runtime.*;
import org.antlr.v4.runtime.tree.ParseTree;

import java.util.ArrayList;
import java.util.List;

public final class ParserFacade {

    public Program parse(String source) {
        CharStream input = CharStreams.fromString(source);
        RivokLexer lexer = new RivokLexer(input);
        CommonTokenStream tokens = new CommonTokenStream(lexer);
        RivokParser parser = new RivokParser(tokens);

        parser.removeErrorListeners();
        parser.addErrorListener(new BaseErrorListener() {
            @Override
            public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol,
                                    int line, int charPositionInLine, String msg, RecognitionException e) {
                throw new RuntimeException("Syntax error at " + line + ":" + charPositionInLine + " - " + msg);
            }
        });

        ParseTree tree = parser.program();
        return (Program) new AstBuilder().visit(tree);
    }

    static final class AstBuilder extends RivokBaseVisitor<Object> {

        // -------- program / top-level --------

        @Override
        public Program visitProgram(RivokParser.ProgramContext ctx) {
            List<Stmt> out = new ArrayList<>();
            for (var tl : ctx.topLevel()) out.add((Stmt) visit(tl));
            return new Program(out);
        }

        @Override
        public Object visitTopLevel(RivokParser.TopLevelContext ctx) {
            if (ctx.importStmt() != null) return visit(ctx.importStmt());
            if (ctx.fnDecl() != null) return visit(ctx.fnDecl());
            if (ctx.structDecl() != null) return visit(ctx.structDecl());
            return visit(ctx.stmt());
        }

        @Override
        public Stmt visitImportStmt(RivokParser.ImportStmtContext ctx) {
            String name = ctx.dottedName().getText();          // foo.bar
            String alias = ctx.ID() != null ? ctx.ID().getText() : null;
            return new Stmt.Import(name, alias);
        }

        // -------- statements --------

        @Override
        public Stmt visitStmt(RivokParser.StmtContext ctx) {
            if (ctx.varDecl() != null) return (Stmt) visit(ctx.varDecl());
            if (ctx.assign() != null) return (Stmt) visit(ctx.assign());

            if (ctx.expr() != null && ctx.SEMI() != null) {
                return new Stmt.ExprStmt((Expr) visit(ctx.expr()));
            }

            if (ctx.ifStmt() != null) return (Stmt) visit(ctx.ifStmt());
            if (ctx.whileStmt() != null) return (Stmt) visit(ctx.whileStmt());
            if (ctx.doWhileStmt() != null) return (Stmt) visit(ctx.doWhileStmt());
            if (ctx.forStmt() != null) return (Stmt) visit(ctx.forStmt());
            if (ctx.breakStmt() != null) return (Stmt) visit(ctx.breakStmt());
            if (ctx.continueStmt() != null) return (Stmt) visit(ctx.continueStmt());
            if (ctx.returnStmt() != null) return (Stmt) visit(ctx.returnStmt());
            if (ctx.caseStmt() != null) return (Stmt) visit(ctx.caseStmt());
            if (ctx.block() != null) return (Stmt) visit(ctx.block());

            throw new RuntimeException("Unknown stmt");
        }

        @Override
        public Stmt visitBlock(RivokParser.BlockContext ctx) {
            List<Stmt> list = new ArrayList<>();
            for (var s : ctx.stmt()) list.add((Stmt) visit(s));
            return new Stmt.Block(list);
        }

        @Override
        public Stmt visitVarDecl(RivokParser.VarDeclContext ctx) {
            boolean mutable = (ctx.IMMUT() == null);
            TypeRef type = (TypeRef) visit(ctx.typeSpec());
            String name = ctx.ID().getText();
            Expr init = ctx.expr() == null ? null : (Expr) visit(ctx.expr());
            return new Stmt.VarDecl(mutable, type, name, init);
        }

        @Override
        public Stmt visitAssign(RivokParser.AssignContext ctx) {
            Expr target = (Expr) visit(ctx.lvalue());
            Expr value = (Expr) visit(ctx.expr());
            return new Stmt.Assign(target, value);
        }

        @Override
        public Expr visitLvalue(RivokParser.LvalueContext ctx) {
            // ID ( [expr] | .ID )*
            Expr cur = new Expr.Identifier(ctx.ID(0).getText());

            int exprIdx = 0;
            int dotIdIdx = 1;

            for (int i = 1; i < ctx.getChildCount();) {
                String t = ctx.getChild(i).getText();

                if ("[".equals(t)) {
                    Expr index = (Expr) visit(ctx.expr(exprIdx++));
                    cur = new Expr.Index(cur, index);
                    i += 3; // [ expr ]
                    continue;
                }

                if (".".equals(t)) {
                    String name = ctx.ID(dotIdIdx++).getText();
                    cur = new Expr.Member(cur, name);
                    i += 2; // . ID
                    continue;
                }

                i++;
            }

            return cur;
        }

        @Override
        public Stmt visitIfStmt(RivokParser.IfStmtContext ctx) {
            Expr cond = (Expr) visit(ctx.expr());
            Stmt.Block thenB = (Stmt.Block) visit(ctx.block(0));
            Stmt.Block elseB = ctx.block().size() > 1 ? (Stmt.Block) visit(ctx.block(1)) : null;
            return new Stmt.If(cond, thenB, elseB);
        }

        @Override
        public Stmt visitWhileStmt(RivokParser.WhileStmtContext ctx) {
            Expr cond = (Expr) visit(ctx.expr());
            Stmt.Block body = (Stmt.Block) visit(ctx.block());
            return new Stmt.While(cond, body);
        }

        @Override
        public Stmt visitDoWhileStmt(RivokParser.DoWhileStmtContext ctx) {
            Stmt.Block body = (Stmt.Block) visit(ctx.block());
            Expr cond = (Expr) visit(ctx.expr());
            return new Stmt.DoWhile(body, cond);
        }

        @Override
        public Stmt visitForStmt(RivokParser.ForStmtContext ctx) {
            Stmt init = ctx.forInit() != null ? (Stmt) visit(ctx.forInit()) : null;
            Expr cond = ctx.expr() != null ? (Expr) visit(ctx.expr()) : null;
            Stmt step = ctx.forStep() != null ? (Stmt) visit(ctx.forStep()) : null;
            Stmt.Block body = (Stmt.Block) visit(ctx.block());
            return new Stmt.For(init, cond, step, body);
        }

        @Override
        public Object visitForInit(RivokParser.ForInitContext ctx) {
            if (ctx.varDecl() != null) return visit(ctx.varDecl());
            if (ctx.assign() != null) return visit(ctx.assign());
            return new Stmt.ExprStmt((Expr) visit(ctx.expr()));
        }

        @Override
        public Object visitForStep(RivokParser.ForStepContext ctx) {
            if (ctx.assign() != null) return visit(ctx.assign());
            return new Stmt.ExprStmt((Expr) visit(ctx.expr()));
        }

        @Override
        public Stmt visitBreakStmt(RivokParser.BreakStmtContext ctx) {
            return new Stmt.Break();
        }

        @Override
        public Stmt visitContinueStmt(RivokParser.ContinueStmtContext ctx) {
            return new Stmt.Continue();
        }

        @Override
        public Stmt visitReturnStmt(RivokParser.ReturnStmtContext ctx) {
            Expr v = ctx.expr() != null ? (Expr) visit(ctx.expr()) : null;
            return new Stmt.Return(v);
        }

        @Override
        public Stmt visitCaseStmt(RivokParser.CaseStmtContext ctx) {
            Expr value = (Expr) visit(ctx.expr());
            List<Stmt.CaseArm> arms = new ArrayList<>();
            for (var arm : ctx.caseArm()) arms.add((Stmt.CaseArm) visit(arm));
            Stmt.Block elseB = ctx.block() != null ? (Stmt.Block) visit(ctx.block()) : null;
            return new Stmt.Case(value, arms, elseB);
        }

        @Override
        public Object visitCaseArm(RivokParser.CaseArmContext ctx) {
            List<Expr> matches = new ArrayList<>();
            for (var e : ctx.expr()) matches.add((Expr) visit(e));
            Stmt.Block body = (Stmt.Block) visit(ctx.block());
            return new Stmt.CaseArm(matches, body);
        }

        // -------- functions / structs --------

        @Override
        public Stmt visitFnDecl(RivokParser.FnDeclContext ctx) {
            String name = ctx.ID().getText();

            List<Stmt.Param> params = new ArrayList<>();
            if (ctx.params() != null) {
                for (var p : ctx.params().param()) params.add((Stmt.Param) visit(p));
            }

            TypeRef ret = ctx.typeSpec() != null ? (TypeRef) visit(ctx.typeSpec()) : null;
            Stmt.Block body = (Stmt.Block) visit(ctx.block());

            return new Stmt.FnDecl(name, params, ret, body);
        }

        @Override
        public Object visitParam(RivokParser.ParamContext ctx) {
            String name = ctx.ID().getText();
            TypeRef type = (TypeRef) visit(ctx.typeSpec());
            return new Stmt.Param(name, type);
        }

        @Override
        public Stmt visitStructDecl(RivokParser.StructDeclContext ctx) {
            String name = ctx.ID().getText();
            List<Stmt.StructDecl.StructMember> members = new ArrayList<>();
            for (var sm : ctx.structMember()) {
                Object o = visit(sm);
                members.add((Stmt.StructDecl.StructMember) o);
            }
            return new Stmt.StructDecl(name, members);
        }

        @Override
        public Object visitStructMember(RivokParser.StructMemberContext ctx) {
            if (ctx.fieldDecl() != null) return visit(ctx.fieldDecl());
            return new Stmt.StructDecl.Method((Stmt.FnDecl) visit(ctx.fnDecl()));
        }

        @Override
        public Object visitFieldDecl(RivokParser.FieldDeclContext ctx) {
            String name = ctx.ID().getText();
            TypeRef type = (TypeRef) visit(ctx.typeSpec());
            return new Stmt.StructDecl.Field(name, type);
        }

        // -------- types --------

        @Override
        public TypeRef visitTypeSpec(RivokParser.TypeSpecContext ctx) {
            String base = ctx.baseType().getText();
            boolean nullable = ctx.QMARK() != null;

            List<TypeRef> args = new ArrayList<>();
            if (ctx.typeArgs() != null) {
                for (var t : ctx.typeArgs().typeSpec()) args.add((TypeRef) visit(t));
            }

            return new TypeRef(base, args, nullable);
        }

        // -------- expressions --------

        @Override
        public Object visitConditional(RivokParser.ConditionalContext ctx) {
            Expr cond = (Expr) visit(ctx.logicOr());
            if (ctx.QMARK() == null) return cond;

            Expr thenE = (Expr) visit(ctx.expr(0));
            Expr elseE = (Expr) visit(ctx.expr(1));
            return new Expr.Ternary(cond, thenE, elseE);
        }

        @Override
        public Object visitLogicOr(RivokParser.LogicOrContext ctx) {
            Expr left = (Expr) visit(ctx.logicAnd(0));
            for (int i = 1; i < ctx.logicAnd().size(); i++) {
                Expr right = (Expr) visit(ctx.logicAnd(i));
                left = new Expr.Binary(left, "||", right);
            }
            return left;
        }

        @Override
        public Object visitLogicAnd(RivokParser.LogicAndContext ctx) {
            Expr left = (Expr) visit(ctx.equality(0));
            for (int i = 1; i < ctx.equality().size(); i++) {
                Expr right = (Expr) visit(ctx.equality(i));
                left = new Expr.Binary(left, "&&", right);
            }
            return left;
        }

        @Override
        public Object visitEquality(RivokParser.EqualityContext ctx) {
            Expr left = (Expr) visit(ctx.relational(0));
            for (int i = 1; i < ctx.relational().size(); i++) {
                String op = ctx.getChild(2 * i - 1).getText();
                Expr right = (Expr) visit(ctx.relational(i));
                left = new Expr.Binary(left, op, right);
            }
            return left;
        }

        @Override
        public Object visitRelational(RivokParser.RelationalContext ctx) {
            Expr left = (Expr) visit(ctx.additive(0));
            for (int i = 1; i < ctx.additive().size(); i++) {
                String op = ctx.getChild(2 * i - 1).getText();
                Expr right = (Expr) visit(ctx.additive(i));
                left = new Expr.Binary(left, op, right);
            }
            return left;
        }

        @Override
        public Object visitAdditive(RivokParser.AdditiveContext ctx) {
            Expr left = (Expr) visit(ctx.unary(0));
            for (int i = 1; i < ctx.unary().size(); i++) {
                String op = ctx.getChild(2 * i - 1).getText();
                Expr right = (Expr) visit(ctx.unary(i));
                left = new Expr.Binary(left, op, right);
            }
            return left;
        }

        @Override
        public Object visitUnary(RivokParser.UnaryContext ctx) {
            if (ctx.postfix() != null) return visit(ctx.postfix());
            String op = ctx.getChild(0).getText();
            Expr e = (Expr) visit(ctx.unary());
            return new Expr.Unary(op, e);
        }

        @Override
        public Object visitPostfix(RivokParser.PostfixContext ctx) {
            Expr cur = (Expr) visit(ctx.primary());
            for (var part : ctx.postfixPart()) {
                if (part.call() != null) {
                    List<Expr> args = new ArrayList<>();
                    for (var e : part.call().expr()) args.add((Expr) visit(e));
                    cur = new Expr.Call(cur, args);
                } else if (part.index() != null) {
                    Expr idx = (Expr) visit(part.index().expr());
                    cur = new Expr.Index(cur, idx);
                } else if (part.member() != null) {
                    String name = part.member().ID().getText();
                    cur = new Expr.Member(cur, name);
                }
            }
            return cur;
        }

        @Override
        public Object visitPrimary(RivokParser.PrimaryContext ctx) {
            if (ctx.literal() != null) return visit(ctx.literal());
            if (ctx.structLit() != null) return visit(ctx.structLit());
            if (ctx.listLit() != null) return visit(ctx.listLit());
            if (ctx.mapLit() != null) return visit(ctx.mapLit());
            if (ctx.ID() != null) return new Expr.Identifier(ctx.ID().getText());
            return visit(ctx.expr());
        }

        @Override
        public Object visitStructLit(RivokParser.StructLitContext ctx) {
            String typeName = ctx.ID().getText();
            List<Expr.StructEntry> entries = new ArrayList<>();
            for (var se : ctx.structEntry()) {
                String field = se.ID().getText();
                Expr value = (Expr) visit(se.expr());
                entries.add(new Expr.StructEntry(field, value));
            }
            return new Expr.StructLit(typeName, entries);
        }

        @Override
        public Object visitListLit(RivokParser.ListLitContext ctx) {
            List<Expr> items = new ArrayList<>();
            for (var e : ctx.expr()) items.add((Expr) visit(e));
            return new Expr.ListLit(items);
        }

        @Override
        public Object visitMapLit(RivokParser.MapLitContext ctx) {
            List<Expr.MapEntry> entries = new ArrayList<>();
            for (var me : ctx.mapEntry()) {
                String key;
                if (me.STRING() != null) key = unescapeStringToken(me.STRING().getText());
                else key = me.ID().getText();
                Expr value = (Expr) visit(me.expr());
                entries.add(new Expr.MapEntry(key, value));
            }
            return new Expr.MapLit(entries);
        }

        @Override
        public Object visitLiteral(RivokParser.LiteralContext ctx) {
            if (ctx.NULL() != null) return new Expr.Literal(null);
            if (ctx.TRUE() != null) return new Expr.Literal(true);
            if (ctx.FALSE() != null) return new Expr.Literal(false);
            if (ctx.INT_LIT() != null) return new Expr.Literal(Long.parseLong(ctx.INT_LIT().getText()));
            if (ctx.DBL_LIT() != null) return new Expr.Literal(Double.parseDouble(ctx.DBL_LIT().getText()));

            if (ctx.STRING() != null) {
                return new Expr.Literal(unescapeStringToken(ctx.STRING().getText()));
            }

            if (ctx.MULTI_STRING() != null) {
                String raw = ctx.MULTI_STRING().getText();
                String inner = raw.substring(3, raw.length() - 3); // """ ... """
                return new Expr.Literal(inner);
            }

            throw new RuntimeException("Unknown literal");
        }

        private static String unescapeStringToken(String tokenText) {
            // tokenText incluye comillas "
            String s = tokenText.substring(1, tokenText.length() - 1);
            return s.replace("\\n", "\n")
                    .replace("\\t", "\t")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }
    }
}

package com.rivok.lang.ast;

import java.util.List;

public sealed interface Expr permits
        Expr.Literal,
        Expr.Identifier,
        Expr.Unary,
        Expr.Binary,
        Expr.Ternary,
        Expr.Call,
        Expr.Index,
        Expr.Member,
        Expr.ListLit,
        Expr.MapLit,
        Expr.StructLit
{
    record Literal(Object value) implements Expr {}
    record Identifier(String name) implements Expr {}

    record Unary(String op, Expr expr) implements Expr {}
    record Binary(Expr left, String op, Expr right) implements Expr {}

    record Ternary(Expr condition, Expr thenExpr, Expr elseExpr) implements Expr {}

    record Call(Expr callee, List<Expr> args) implements Expr {}
    record Index(Expr target, Expr index) implements Expr {}
    record Member(Expr target, String name) implements Expr {}

    record ListLit(List<Expr> elements) implements Expr {}

    record MapLit(List<MapEntry> entries) implements Expr {}
    record MapEntry(String key, Expr value) {}

    record StructLit(String typeName, List<StructEntry> entries) implements Expr {}
    record StructEntry(String field, Expr value) {}
}

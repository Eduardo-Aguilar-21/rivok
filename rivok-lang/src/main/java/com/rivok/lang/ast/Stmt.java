package com.rivok.lang.ast;

import java.util.List;

public sealed interface Stmt permits
        Stmt.VarDecl,
        Stmt.Assign,
        Stmt.ExprStmt,
        Stmt.If,
        Stmt.While,
        Stmt.DoWhile,
        Stmt.For,
        Stmt.Break,
        Stmt.Continue,
        Stmt.Return,
        Stmt.Case,
        Stmt.Block,
        Stmt.Import,
        Stmt.FnDecl,
        Stmt.StructDecl
{
    // --- básicas ---
    record VarDecl(boolean mutable, TypeRef type, String name, Expr init) implements Stmt {}
    record Assign(Expr target, Expr value) implements Stmt {}              // target = lvalue (Identifier/Index/Member)
    record ExprStmt(Expr expr) implements Stmt {}

    record Block(List<Stmt> statements) implements Stmt {}

    // --- control ---
    record If(Expr condition, Block thenBlock, Block elseBlock) implements Stmt {}
    record While(Expr condition, Block body) implements Stmt {}
    record DoWhile(Block body, Expr condition) implements Stmt {}
    record For(Stmt init, Expr condition, Stmt step, Block body) implements Stmt {}
    record Break() implements Stmt {}
    record Continue() implements Stmt {}
    record Return(Expr value) implements Stmt {} // puede ser null

    // --- case ---
    record Case(Expr value, List<CaseArm> arms, Block elseBlock) implements Stmt {}
    record CaseArm(List<Expr> matches, Block body) {}

    // --- top-level ---
    record Import(String dottedName, String alias) implements Stmt {}

    record FnDecl(String name, List<Param> params, TypeRef returnType, Block body) implements Stmt {}
    record Param(String name, TypeRef type) {}

    record StructDecl(String name, List<StructMember> members) implements Stmt {
        public sealed interface StructMember permits Field, Method {}
        public record Field(String name, TypeRef type) implements StructMember {}
        public record Method(FnDecl fn) implements StructMember {}
    }
}

package com.rivok.runtime.env;

import java.util.*;

public final class Environment {
    private final Deque<Map<String, Variable>> scopes = new ArrayDeque<>();

    public Environment() {
        scopes.push(new HashMap<>()); // global
    }

    public void enterScope() {
        scopes.push(new HashMap<>());
    }

    public void exitScope() {
        if (scopes.size() == 1) throw new RuntimeException("Cannot exit global scope");
        scopes.pop();
    }

    public boolean isDefined(String name) {
        for (var s : scopes) if (s.containsKey(name)) return true;
        return false;
    }

    public void define(String name, Variable variable) {
        var cur = scopes.peek();
        if (cur.containsKey(name)) throw new RuntimeException("Variable already declared: " + name);
        cur.put(name, variable);
    }

    public Variable getVar(String name) {
        for (var s : scopes) {
            Variable v = s.get(name);
            if (v != null) return v;
        }
        throw new RuntimeException("Unknown identifier: " + name);
    }

    public Object getValue(String name) {
        Variable v = getVar(name);
        if (v.isUninitialized()) throw new RuntimeException("Variable used before assignment: " + name);
        return v.value();
    }

    public void assign(String name, Object newValue) {
        getVar(name).setValue(newValue);
    }
}

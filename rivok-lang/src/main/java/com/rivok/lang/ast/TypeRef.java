package com.rivok.lang.ast;

import java.util.List;

public record TypeRef(String base, List<TypeRef> args, boolean nullable) {
    public String toDisplay() {
        if (args == null || args.isEmpty()) return base + (nullable ? "?" : "");
        String inner = args.stream().map(TypeRef::toDisplay).reduce((a,b) -> a + "," + b).orElse("");
        return base + "[" + inner + "]" + (nullable ? "?" : "");
    }
}

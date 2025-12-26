package com.rivok.runtime.eval;

import com.rivok.runtime.env.Environment;
import com.rivok.runtime.env.Variable;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class Builtins {
    private Builtins() {}

    public static void install(Environment env) {
        // idempotente: si ya se instaló, no volver a definir
        if (env.isDefined("println")) return;

        env.define("println", new Variable("fn", false, false, (CallableValue) args -> {
            expectArity("println", args, 0, 1);
            System.out.println(args.isEmpty() ? "" : stringify(args.get(0)));
            return null;
        }));

        env.define("eprintln", new Variable("fn", false, false, (CallableValue) args -> {
            expectArity("eprintln", args, 0, 1);
            System.err.println(args.isEmpty() ? "" : stringify(args.get(0)));
            return null;
        }));

        env.define("input", new Variable("fn", false, false, (CallableValue) args -> {
            expectArity("input", args, 0, 0);
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
                return br.readLine(); // null si EOF
            } catch (Exception e) {
                throw new RuntimeException("input() failed: " + e.getMessage());
            }
        }));

        env.define("tryParseInt", new Variable("fn", false, false, (CallableValue) args -> {
            expectArity("tryParseInt", args, 1, 1);
            Object a0 = args.get(0);
            if (a0 == null) return null;
            String s = String.valueOf(a0).trim();
            try { return Long.parseLong(s); } catch (Exception e) { return null; }
        }));

        env.define("parseInt", new Variable("fn", false, false, (CallableValue) args -> {
            expectArity("parseInt", args, 1, 1);
            Object v = ((CallableValue) env.getValue("tryParseInt")).call(args);
            if (v == null) throw new RuntimeException("parseInt: invalid integer");
            return v;
        }));
    }

    // -------- arity helpers --------

    private static void expectArity(String name, List<Object> args, int min, int max) {
        int got = args.size();
        if (got < min || got > max) {
            if (min == max) {
                throw new RuntimeException(name + " expects " + min + " args, got " + got);
            }
            throw new RuntimeException(name + " expects between " + min + " and " + max + " args, got " + got);
        }
    }

    // -------- pretty stringify (copiado para MVP) --------

    private static String stringify(Object v) {
        return stringify(v, new IdentityHashMap<>());
    }

    private static String stringify(Object v, Map<Object, Boolean> seen) {
        if (v == null) return "null";

        if (v instanceof List<?> || v instanceof Map<?, ?> || v instanceof Evaluator.StructInstance) {
            if (seen.put(v, Boolean.TRUE) != null) return "<cycle>";
        }

        if (v instanceof String s) return s;
        if (v instanceof Boolean || v instanceof Long || v instanceof Double) return v.toString();

        if (v instanceof List<?> list) {
            StringBuilder sb = new StringBuilder();
            sb.append("[");
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(stringify(list.get(i), seen));
            }
            sb.append("]");
            return sb.toString();
        }

        if (v instanceof Map<?, ?> map) {
            StringBuilder sb = new StringBuilder();
            sb.append("{");
            boolean first = true;
            for (var e : map.entrySet()) {
                if (!first) sb.append(", ");
                first = false;
                sb.append(String.valueOf(e.getKey()))
                        .append(": ")
                        .append(stringify(e.getValue(), seen));
            }
            sb.append("}");
            return sb.toString();
        }

        if (v instanceof Evaluator.StructInstance si) {
            StringBuilder sb = new StringBuilder();
            sb.append(si.typeName).append("{");
            boolean first = true;
            for (var e : si.fields.entrySet()) {
                if (!first) sb.append(", ");
                first = false;
                sb.append(e.getKey())
                        .append(": ")
                        .append(stringify(e.getValue(), seen));
            }
            sb.append("}");
            return sb.toString();
        }

        return v.toString();
    }
}

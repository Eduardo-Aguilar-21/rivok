package com.rivok.runtime.eval;

import com.rivok.lang.ast.*;
import com.rivok.runtime.env.Environment;
import com.rivok.runtime.env.Variable;
import com.rivok.runtime.module.ModuleLoader;

import java.util.*;

/**
 * Evaluator (MVP)
 * - Scopes reales (env.enterScope/exitScope)
 * - Control flow (break/continue/return)
 * - Funciones (fn) + builtins (println, eprintln, input, parseInt, tryParseInt)
 * - List/Map indexing + assignment
 * - Structs con fields + métodos (p.greet(...)) con "this" implícito
 * - import con ModuleLoader (opcional)
 *
 * Cierre MVP:
 * - Aridad estricta (funciones usuario)
 * - stringify() mejorado (listas/maps/structs + detección de ciclos)
 */
public final class Evaluator {

    private final Environment env;
    private final ModuleLoader loader; // puede ser null si no usas imports

    // -------- Struct runtime metadata --------
    private final Map<String, StructDef> structDefs = new HashMap<>();
    private final Deque<StructInstance> thisStack = new ArrayDeque<>();

    private record StructDef(String name, Set<String> fields, Map<String, Stmt.FnDecl> methods) {}

    private final class BoundMethod implements CallableValue {
        private final StructInstance self;
        private final Stmt.FnDecl fn;

        BoundMethod(StructInstance self, Stmt.FnDecl fn) {
            this.self = self;
            this.fn = fn;
        }

        @Override
        public Object call(List<Object> args) {
            return callUserFn(fn, args, self);
        }
    }

    public Evaluator(Environment env, ModuleLoader loader) {
        this.env = env;
        this.loader = loader;
        Builtins.install(env); // Builtins.install debe ser idempotente (si ya existen, no re-definir)
    }

    public Evaluator() {
        this(new Environment(), null);
    }

    public int execute(Program program) {
        try {
            for (Stmt s : program.statements()) exec(s);
            return 0;
        } catch (RuntimeException ex) {
            System.err.println("Runtime error: " + ex.getMessage());
            return 1;
        }
    }

    // ---------------- statements ----------------

    private void exec(Stmt stmt) {
        if (stmt instanceof Stmt.VarDecl vd) execVarDecl(vd);
        else if (stmt instanceof Stmt.Assign as) execAssign(as);
        else if (stmt instanceof Stmt.ExprStmt es) { eval(es.expr()); }
        else if (stmt instanceof Stmt.Block b) execBlock(b);

        else if (stmt instanceof Stmt.If is) execIf(is);
        else if (stmt instanceof Stmt.While ws) execWhile(ws);
        else if (stmt instanceof Stmt.DoWhile dw) execDoWhile(dw);
        else if (stmt instanceof Stmt.For fs) execFor(fs);

        else if (stmt instanceof Stmt.Break) throw new ControlFlow.BreakSignal();
        else if (stmt instanceof Stmt.Continue) throw new ControlFlow.ContinueSignal();
        else if (stmt instanceof Stmt.Return rs) throw new ControlFlow.ReturnSignal(rs.value() == null ? null : eval(rs.value()));

        else if (stmt instanceof Stmt.Case cs) execCase(cs);

        else if (stmt instanceof Stmt.Import im) execImport(im);
        else if (stmt instanceof Stmt.FnDecl fn) execFnDecl(fn);
        else if (stmt instanceof Stmt.StructDecl sd) execStructDecl(sd);

        else throw new RuntimeException("Unknown stmt: " + stmt.getClass().getSimpleName());
    }

    private void execBlock(Stmt.Block b) {
        env.enterScope();
        try {
            for (Stmt s : b.statements()) exec(s);
        } finally {
            env.exitScope();
        }
    }

    private void execIf(Stmt.If s) {
        Object c = eval(s.condition());
        if (!(c instanceof Boolean bb)) throw new RuntimeException("if condition must be bool");
        if (bb) exec(s.thenBlock());
        else if (s.elseBlock() != null) exec(s.elseBlock());
    }

    private void execWhile(Stmt.While s) {
        while (true) {
            Object c = eval(s.condition());
            if (!(c instanceof Boolean bb)) throw new RuntimeException("while condition must be bool");
            if (!bb) break;

            try {
                exec(s.body());
            } catch (ControlFlow.ContinueSignal ignored) {
                // sigue
            } catch (ControlFlow.BreakSignal ignored) {
                break;
            }
        }
    }

    private void execDoWhile(Stmt.DoWhile s) {
        while (true) {
            try {
                exec(s.body());
            } catch (ControlFlow.ContinueSignal ignored) {
                // sigue al check
            } catch (ControlFlow.BreakSignal ignored) {
                break;
            }

            Object c = eval(s.condition());
            if (!(c instanceof Boolean bb)) throw new RuntimeException("do-while condition must be bool");
            if (!bb) break;
        }
    }

    private void execFor(Stmt.For s) {
        env.enterScope(); // scope del for (init, var temporales, etc.)
        try {
            if (s.init() != null) exec(s.init());

            while (true) {
                if (s.condition() != null) {
                    Object c = eval(s.condition());
                    if (!(c instanceof Boolean bb)) throw new RuntimeException("for condition must be bool");
                    if (!bb) break;
                }

                try {
                    exec(s.body());
                } catch (ControlFlow.ContinueSignal ignored) {
                    // continuar a step
                } catch (ControlFlow.BreakSignal ignored) {
                    break;
                }

                if (s.step() != null) exec(s.step());
            }
        } finally {
            env.exitScope();
        }
    }

    private void execCase(Stmt.Case s) {
        Object v = eval(s.value());
        for (Stmt.CaseArm arm : s.arms()) {
            for (Expr m : arm.matches()) {
                Object mv = eval(m);
                if (looseEquals(v, mv)) {
                    exec(arm.body());
                    return;
                }
            }
        }
        if (s.elseBlock() != null) exec(s.elseBlock());
    }

    private void execImport(Stmt.Import im) {
        if (loader == null) throw new RuntimeException("import not available (no ModuleLoader configured)");
        loader.importModule(im.dottedName(), this);
        // MVP: alias sin namespaces todavía (no hace nada)
    }

    private void execFnDecl(Stmt.FnDecl fn) {
        // define función global como variable tipo "fn"
        CallableValue f = args -> callUserFn(fn, args, null);
        env.define(fn.name(), new Variable("fn", false, false, f));
    }

    private Object callUserFn(Stmt.FnDecl fn, List<Object> args, StructInstance receiver) {
        // -------- cierre MVP: aridad estricta --------
        int expected = fn.params().size();
        int got = args.size();
        if (got != expected) {
            throw new RuntimeException("Function '" + fn.name() + "' expects " + expected + " args, got " + got);
        }

        env.enterScope();
        if (receiver != null) thisStack.push(receiver);
        try {
            // opcional: exponer this
            if (receiver != null) {
                env.define("this", new Variable(receiver.typeName, false, false, receiver));
            }

            // bind params
            for (int i = 0; i < fn.params().size(); i++) {
                Stmt.Param p = fn.params().get(i);
                Object val = args.get(i);

                String typeRaw = p.type().toDisplay();
                boolean nullable = p.type().nullable();
                if (val == null && !nullable) {
                    throw new RuntimeException("Param '" + p.name() + "' cannot be null");
                }
                env.define(p.name(), new Variable(typeRaw, nullable, true, val));
            }

            // exec body
            try {
                exec(fn.body());
            } catch (ControlFlow.ReturnSignal rs) {
                return rs.value;
            }

            return null; // no return explícito
        } finally {
            if (receiver != null) thisStack.pop();
            env.exitScope();
        }
    }

    private void execStructDecl(Stmt.StructDecl sd) {
        Set<String> fields = new LinkedHashSet<>();
        Map<String, Stmt.FnDecl> methods = new LinkedHashMap<>();

        // OJO: esto asume que tu AST de StructDecl tiene miembros Field/Method
        for (var m : sd.members()) {
            if (m instanceof Stmt.StructDecl.Field f) fields.add(f.name());
            else if (m instanceof Stmt.StructDecl.Method mm) methods.put(mm.fn().name(), mm.fn());
        }

        StructDef def = new StructDef(sd.name(), fields, methods);
        structDefs.put(sd.name(), def);

        // símbolo de tipo (opcional)
        env.define(sd.name(), new Variable("type", false, false, def));
    }

    private void execAssign(Stmt.Assign a) {
        Object value = eval(a.value());
        assignToTarget(a.target(), value);
    }

    private void execVarDecl(Stmt.VarDecl vd) {
        String typeRaw = vd.type().toDisplay();
        boolean nullable = vd.type().nullable();
        boolean mutable = vd.mutable();

        Object value;
        if (vd.init() != null) {
            value = eval(vd.init());
            assertAssignable(typeRaw, nullable, value);
        } else {
            if (!mutable) throw new RuntimeException("Immutable variable must be initialized: " + vd.name());
            value = nullable ? null : Variable.uninitializedMarker();
        }

        env.define(vd.name(), new Variable(typeRaw, nullable, mutable, value));
    }

    // ---------------- expressions ----------------

    private Object eval(Expr e) {
        if (e instanceof Expr.Literal l) return l.value();

        // Identifiers: primero env, si no existe y hay "this", usar field de this
        if (e instanceof Expr.Identifier id) {
            try {
                return env.getValue(id.name());
            } catch (RuntimeException ex) {
                if (!thisStack.isEmpty()) {
                    StructInstance self = thisStack.peek();
                    if (self.fields.containsKey(id.name())) return self.fields.get(id.name());
                }
                throw ex;
            }
        }

        if (e instanceof Expr.Unary u) {
            Object v = eval(u.expr());
            return switch (u.op()) {
                case "!" -> {
                    if (!(v instanceof Boolean bb)) throw new RuntimeException("! requires bool");
                    yield !bb;
                }
                case "-" -> {
                    if (v instanceof Long l2) yield -l2;
                    if (v instanceof Double d2) yield -d2;
                    throw new RuntimeException("Unary - requires number");
                }
                default -> throw new RuntimeException("Unknown unary op: " + u.op());
            };
        }

        if (e instanceof Expr.Ternary t) {
            Object c = eval(t.condition());
            if (!(c instanceof Boolean bb)) throw new RuntimeException("ternary condition must be bool");
            return bb ? eval(t.thenExpr()) : eval(t.elseExpr());
        }

        if (e instanceof Expr.Binary b) {
            // short-circuit para && ||
            if ("&&".equals(b.op())) {
                Object l = eval(b.left());
                if (!(l instanceof Boolean lb)) throw new RuntimeException("&& requires bool");
                if (!lb) return false;
                Object r = eval(b.right());
                if (!(r instanceof Boolean rb)) throw new RuntimeException("&& requires bool");
                return lb && rb;
            }
            if ("||".equals(b.op())) {
                Object l = eval(b.left());
                if (!(l instanceof Boolean lb)) throw new RuntimeException("|| requires bool");
                if (lb) return true;
                Object r = eval(b.right());
                if (!(r instanceof Boolean rb)) throw new RuntimeException("|| requires bool");
                return lb || rb;
            }

            Object l = eval(b.left());
            Object r = eval(b.right());
            return switch (b.op()) {
                case "+" -> plus(l, r);
                case "-" -> minus(l, r);

                case "==" -> looseEquals(l, r);
                case "===" -> strictEquals(l, r);
                case "!=" -> !looseEquals(l, r);
                case "!==" -> !strictEquals(l, r);

                case "<" -> compareRel(l, r) < 0;
                case "<=" -> compareRel(l, r) <= 0;
                case ">" -> compareRel(l, r) > 0;
                case ">=" -> compareRel(l, r) >= 0;

                default -> throw new RuntimeException("Unknown binary op: " + b.op());
            };
        }

        if (e instanceof Expr.Call c) {
            Object callee = eval(c.callee());
            if (!(callee instanceof CallableValue fn)) {
                String got = (callee == null) ? "null" : callee.getClass().getSimpleName();
                throw new RuntimeException("Target is not callable (got " + got + ")");
            }
            List<Object> args = new ArrayList<>();
            for (Expr a : c.args()) args.add(eval(a));
            return fn.call(args);
        }

        if (e instanceof Expr.Index ix) {
            Object target = eval(ix.target());
            Object idx = eval(ix.index());

            if (target instanceof List<?> list) {
                if (!(idx instanceof Long li)) throw new RuntimeException("List index must be int");
                int i = Math.toIntExact(li);
                if (i < 0 || i >= list.size()) throw new RuntimeException("Index out of range");
                return list.get(i);
            }

            if (target instanceof Map<?, ?> map) {
                String key = String.valueOf(idx);
                return ((Map<?, ?>) map).get(key);
            }

            throw new RuntimeException("Indexing requires list or map");
        }

        if (e instanceof Expr.Member m) {
            Object target = eval(m.target());

            if (target instanceof StructInstance si) {
                // field?
                if (si.fields.containsKey(m.name())) return si.fields.get(m.name());

                // method?
                StructDef def = structDefs.get(si.typeName);
                if (def != null) {
                    Stmt.FnDecl fn = def.methods.get(m.name());
                    if (fn != null) return new BoundMethod(si, fn);
                }

                throw new RuntimeException("Unknown member: " + m.name());
            }

            if (target instanceof Map<?, ?> map) {
                return ((Map<?, ?>) map).get(m.name());
            }

            throw new RuntimeException("Member access requires struct or map");
        }

        if (e instanceof Expr.ListLit ll) {
            List<Object> out = new ArrayList<>();
            for (Expr it : ll.elements()) out.add(eval(it));
            return out;
        }

        if (e instanceof Expr.MapLit ml) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Expr.MapEntry me : ml.entries()) out.put(me.key(), eval(me.value()));
            return out;
        }

        if (e instanceof Expr.StructLit sl) {
            StructDef def = structDefs.get(sl.typeName());
            if (def == null) throw new RuntimeException("Unknown struct type: " + sl.typeName());

            Map<String, Object> fields = new LinkedHashMap<>();
            for (String f : def.fields) fields.put(f, null);

            for (Expr.StructEntry se : sl.entries()) {
                if (!fields.containsKey(se.field())) {
                    throw new RuntimeException("Unknown field: " + se.field() + " for struct " + sl.typeName());
                }
                fields.put(se.field(), eval(se.value()));
            }

            return new StructInstance(sl.typeName(), fields);
        }

        throw new RuntimeException("Unknown expr: " + e.getClass().getSimpleName());
    }

    // ---------------- assignment targets ----------------

    private void assignToTarget(Expr target, Object value) {
        if (target instanceof Expr.Identifier id) {
            Variable var = env.getVar(id.name());
            assertAssignable(var.typeRaw(), var.nullable(), value);
            env.assign(id.name(), value);
            return;
        }

        if (target instanceof Expr.Index ix) {
            Object container = eval(ix.target());
            Object idx = eval(ix.index());

            if (container instanceof List<?> list) {
                if (!(idx instanceof Long li)) throw new RuntimeException("List index must be int");
                int i = Math.toIntExact(li);
                @SuppressWarnings("unchecked")
                List<Object> mut = (List<Object>) list;
                if (i < 0 || i >= mut.size()) throw new RuntimeException("Index out of range");
                mut.set(i, value);
                return;
            }

            if (container instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> mut = (Map<String, Object>) map;
                String key = String.valueOf(idx);
                mut.put(key, value);
                return;
            }

            throw new RuntimeException("Index assignment requires list or map");
        }

        if (target instanceof Expr.Member m) {
            Object obj = eval(m.target());

            if (obj instanceof StructInstance si) {
                if (!si.fields.containsKey(m.name())) throw new RuntimeException("Unknown field: " + m.name());
                si.fields.put(m.name(), value);
                return;
            }

            if (obj instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> mut = (Map<String, Object>) map;
                mut.put(m.name(), value);
                return;
            }

            throw new RuntimeException("Member assignment requires struct or map");
        }

        throw new RuntimeException("Invalid assignment target");
    }

    // ---------------- helpers ----------------

    private Object plus(Object a, Object b) {
        if (a instanceof String || b instanceof String) return stringify(a) + stringify(b);
        if (a instanceof Long la && b instanceof Long lb) return la + lb;
        if (a instanceof Double da && b instanceof Double db) return da + db;
        if (a instanceof Long la2 && b instanceof Double db2) return la2 + db2;
        if (a instanceof Double da2 && b instanceof Long lb2) return da2 + lb2;
        throw new RuntimeException("Unsupported +");
    }

    private Object minus(Object a, Object b) {
        if (a instanceof Long la && b instanceof Long lb) return la - lb;
        if (a instanceof Double da && b instanceof Double db) return da - db;
        if (a instanceof Long la2 && b instanceof Double db2) return la2 - db2;
        if (a instanceof Double da2 && b instanceof Long lb2) return da2 - lb2;
        throw new RuntimeException("Unsupported -");
    }

    private int compareRel(Object a, Object b) {
        if (a instanceof Long la && b instanceof Long lb) return Long.compare(la, lb);
        if (a instanceof Double da && b instanceof Double db) return Double.compare(da, db);
        if (a instanceof Long la2 && b instanceof Double db2) return Double.compare(la2.doubleValue(), db2);
        if (a instanceof Double da2 && b instanceof Long lb2) return Double.compare(da2, lb2.doubleValue());
        if (a instanceof String sa && b instanceof String sb) return sa.compareTo(sb);
        throw new RuntimeException("Relational operators require numbers (or str/str)");
    }

    private boolean strictEquals(Object a, Object b) {
        if (a == null || b == null) return a == b;
        return a.getClass().equals(b.getClass()) && a.equals(b);
    }

    private boolean looseEquals(Object a, Object b) {
        if (a == null || b == null) return a == b;
        if (a instanceof Long la && b instanceof Double db) return la.doubleValue() == db;
        if (a instanceof Double da && b instanceof Long lb) return da == lb.doubleValue();
        return a.equals(b);
    }

    private void assertAssignable(String typeRaw, boolean nullable, Object value) {
        if (value == null) {
            if (!nullable) throw new RuntimeException("Type error: null not allowed for " + typeRaw);
            return;
        }
        String base = baseOf(typeRaw);
        boolean ok = switch (base) {
            case "str" -> value instanceof String;
            case "int" -> value instanceof Long;
            case "dbl" -> value instanceof Double;
            case "bool" -> value instanceof Boolean;
            case "list" -> value instanceof List;
            case "map" -> value instanceof Map;
            case "fn" -> value instanceof CallableValue;
            default -> true; // MVP
        };
        if (!ok) throw new RuntimeException("Type error: expected " + typeRaw);
    }

    private String baseOf(String typeRaw) {
        String t = typeRaw;
        if (t.endsWith("?")) t = t.substring(0, t.length() - 1);
        int br = t.indexOf('[');
        if (br >= 0) t = t.substring(0, br);
        return t;
    }

    // -------- cierre MVP: stringify pretty + ciclos --------

    private String stringify(Object v) {
        return stringify(v, new IdentityHashMap<>());
    }

    private String stringify(Object v, Map<Object, Boolean> seen) {
        if (v == null) return "null";

        // detectar ciclos (listas/maps/structs)
        if (v instanceof List<?> || v instanceof Map<?, ?> || v instanceof StructInstance) {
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

        if (v instanceof StructInstance si) {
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

    // -------- struct instance (MVP runtime) --------
    public static final class StructInstance {
        public final String typeName;
        public final Map<String, Object> fields;

        public StructInstance(String typeName, Map<String, Object> fields) {
            this.typeName = typeName;
            this.fields = fields;
        }

        @Override
        public String toString() {
            return typeName + fields;
        }
    }
}

package com.rivok.runtime.env;

public final class Variable {
    private static final Object UNINITIALIZED = new Object();

    private final String typeRaw;     // ej: "str", "int", "dbl", "bool", "list[int]", "map[str,int]"
    private final boolean nullable;   // true si termina con ?
    private final boolean mutable;    // true = v, false = v -lt
    private Object value;             // puede ser UNINITIALIZED, null, o valor real

    public Variable(String typeRaw, boolean nullable, boolean mutable, Object value) {
        this.typeRaw = typeRaw;
        this.nullable = nullable;
        this.mutable = mutable;
        this.value = value;
    }

    public String typeRaw() { return typeRaw; }
    public boolean nullable() { return nullable; }
    public boolean mutable() { return mutable; }

    public boolean isUninitialized() {
        return value == UNINITIALIZED;
    }

    public Object value() { return value; }

    public void setValue(Object newValue) {
        if (!mutable) throw new RuntimeException("Cannot assign to immutable variable");
        this.value = newValue;
    }

    public static Object uninitializedMarker() {
        return UNINITIALIZED;
    }
}

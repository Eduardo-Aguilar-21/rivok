package com.rivok.runtime.eval;

public final class ControlFlow {
    private ControlFlow() {}

    public static final class BreakSignal extends RuntimeException {}
    public static final class ContinueSignal extends RuntimeException {}

    public static final class ReturnSignal extends RuntimeException {
        public final Object value;
        public ReturnSignal(Object value) { this.value = value; }
    }
}

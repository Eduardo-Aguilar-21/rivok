package com.rivok.runtime.eval;

import java.util.List;

@FunctionalInterface
public interface CallableValue {
    Object call(List<Object> args);
}

package com.rivok.runtime.module;

import com.rivok.lang.ParserFacade;
import com.rivok.lang.ast.Program;
import com.rivok.runtime.eval.Evaluator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public final class ModuleLoader {

    private final Path baseDir;
    private final Set<Path> loaded = new HashSet<>();
    private final ParserFacade parser = new ParserFacade();

    public ModuleLoader(Path baseDir) {
        this.baseDir = baseDir;
    }

    public void importModule(String dottedName, Evaluator evaluator) {
        Path p = baseDir.resolve(dottedName.replace('.', '/') + ".rvk").normalize();
        if (loaded.contains(p)) return;
        loaded.add(p);

        try {
            String src = Files.readString(p);
            Program prg = parser.parse(src);
            evaluator.execute(prg); // MVP: ejecuta en el mismo global env
        } catch (Exception e) {
            throw new RuntimeException("Import failed: " + dottedName + " (" + e.getMessage() + ")");
        }
    }
}

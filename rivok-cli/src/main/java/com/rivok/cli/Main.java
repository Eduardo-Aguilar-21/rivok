package com.rivok.cli;

import com.rivok.lang.ParserFacade;
import com.rivok.lang.ast.Program;
import com.rivok.runtime.env.Environment;
import com.rivok.runtime.eval.Evaluator;
import com.rivok.runtime.module.ModuleLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class Main {
    public static void main(String[] args) throws Exception {
        if (args.length < 2 || !args[0].equals("run")) {
            System.out.println("Usage: rivok run <file.rvk>");
            System.exit(2);
        }

        String source = Files.readString(Path.of(args[1]));


        Path scriptPath = Path.of(args[1]).toAbsolutePath().normalize();
        Path baseDir = scriptPath.getParent();                 // carpeta del .rvk principal

        Environment env = new Environment();
        ModuleLoader loader = new ModuleLoader(baseDir);

        Evaluator evaluator = new Evaluator(env, loader);

        Program program = new ParserFacade().parse(source);
        int exit = evaluator.execute(program);
        System.exit(exit);
    }
}

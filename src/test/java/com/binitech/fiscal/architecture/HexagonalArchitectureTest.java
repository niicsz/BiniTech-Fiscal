package com.binitech.fiscal.architecture;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;

class HexagonalArchitectureTest {
  @TempDir Path compiled;

  @Test
  void coreCompilesWithoutFrameworksAndDependenciesPointInward() throws Exception {
    compile("domain", compiled.toString());
    compile("application", compiled + java.io.File.pathSeparator + loggingFacade());
  }

  private static String loggingFacade() throws Exception {
    return Path.of(Logger.class.getProtectionDomain().getCodeSource().getLocation().toURI())
        .toString();
  }

  private void compile(String layer, String classpath) throws Exception {
    var compiler = ToolProvider.getSystemJavaCompiler();
    assertNotNull(compiler, "Use a JDK to check architecture");
    var args =
        new ArrayList<>(
            List.of(
                "--release",
                "25",
                "-encoding",
                "UTF-8",
                "-proc:none",
                "-classpath",
                classpath,
                "-sourcepath",
                compiled.toString(),
                "-d",
                compiled.toString()));
    try (var sources = Files.walk(Path.of("src/main/java/com/binitech/fiscal", layer))) {
      args.addAll(sources.filter(p -> p.toString().endsWith(".java")).map(Path::toString).toList());
    }
    assertEquals(
        0,
        compiler.run(null, null, null, args.toArray(String[]::new)),
        layer + " must not depend on adapters, config, Spring or persistence libraries");
  }
}

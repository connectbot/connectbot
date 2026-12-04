// Copyright 2026 Kenny Root
// SPDX-License-Identifier: Apache-2.0

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.jacoco.core.analysis.Analyzer;
import org.jacoco.core.analysis.CoverageBuilder;
import org.jacoco.core.tools.ExecFileLoader;
import org.jacoco.report.DirectorySourceFileLocator;
import org.jacoco.report.xml.XMLFormatter;

/**
 * Merge local and device JaCoCo execution data for one flavor using the existing Kover class filter.
 * Fails on missing classes or bytecode mismatch.
 *
 * <p>Run with JaCoCo core/report and ASM jars on the Java classpath:
 * <pre>
 * java -cp CLASSPATH MergeTestCoverage.java OUTPUT.xml FILTER_REPORT.xml CLASSES EXEC_OR_EC...
 * </pre>
 * CLASSES is the uninstrumented {@code transform<Variant>ClassesWithAsm/dirs} directory. Use the same
 * filter report and class files for baseline and candidate.
 */
public class MergeTestCoverage {
  public static void main(String[] args) throws Exception {
    if (args.length < 4) {
      throw new IllegalArgumentException(
          "Usage: MergeTestCoverage.java OUTPUT.xml FILTER_REPORT.xml CLASSES EXEC_OR_EC...");
    }
    Set<String> names = new HashSet<>();
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    var doc = factory.newDocumentBuilder().parse(new File(args[1]));
    var classes = doc.getElementsByTagName("class");
    for (int i = 0; i < classes.getLength(); i++) {
      names.add(classes.item(i).getAttributes().getNamedItem("name").getNodeValue());
    }
    Map<String, Long> ids = new HashMap<>();
    var loader = new ExecFileLoader();
    for (int i = 3; i < args.length; i++) {
      var part = new ExecFileLoader();
      part.load(new File(args[i]));
      for (var data : part.getExecutionDataStore().getContents()) {
        if (!names.contains(data.getName())) {
          continue;
        }
        Long prior = ids.putIfAbsent(data.getName(), data.getId());
        if (prior != null && prior.longValue() != data.getId()) {
          throw new IllegalStateException("Incompatible bytecode for " + data.getName());
        }
      }
      loader.load(new File(args[i]));
    }
    var builder = new CoverageBuilder();
    var analyzer = new Analyzer(loader.getExecutionDataStore(), builder);
    for (String name : names) {
      Path file = Path.of(args[2], name + ".class");
      if (!Files.exists(file)) {
        throw new IllegalStateException("Missing class " + file);
      }
      analyzer.analyzeClass(Files.readAllBytes(file), file.toString());
    }
    for (var cls : builder.getNoMatchClasses()) {
      throw new IllegalStateException("Coverage bytecode mismatch: " + cls.getName());
    }
    try (var output = new FileOutputStream(args[0])) {
      var visitor = new XMLFormatter().createVisitor(output);
      visitor.visitInfo(
          loader.getSessionInfoStore().getInfos(), loader.getExecutionDataStore().getContents());
      visitor.visitBundle(
          builder.getBundle("ConnectBot"),
          new DirectorySourceFileLocator(new File("app/src/main/java"), "UTF-8", 4));
      visitor.visitEnd();
    }
  }
}

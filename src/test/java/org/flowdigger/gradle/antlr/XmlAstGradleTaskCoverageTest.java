package org.flowdigger.gradle.antlr;

import org.flowdigger.gradle.antlr.mini.MiniLexer;
import org.flowdigger.gradle.antlr.mini.MiniParser;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.model.ObjectFactory;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.inject.Inject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;

public class XmlAstGradleTaskCoverageTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void convertsUsingConfiguredOutputFormat() throws Exception {
        final TestXmlAstGradleTask task = newTask("modern-xmlast-xir");
        final File sourceDir = temporaryFolder.newFolder("modern-source");
        final File destinationDir = temporaryFolder.newFolder("modern-out");
        final File sample = new File(sourceDir, "sample.sql");
        Files.writeString(sample.toPath(), "SELECT * FROM employees;\n", StandardCharsets.UTF_8);

        task.getSourceDirectory().set(sourceDir);
        task.getDestinationDirectory().set(destinationDir);
        task.getParserClassName().set(MiniParser.class.getName());
        task.getLexerClassName().set(MiniLexer.class.getName());
        task.getStartRule().set("script");
        task.getTargetExtension().set(".xir");
        task.getOutputFormat().set("beautified");
        task.getRuntimeClasspath().from(runtimeLocation(MiniParser.class));

        task.convert();

        final File output = new File(destinationDir, "sample.xir");
        Assert.assertTrue("Expected generated XIR output", output.isFile());
        final String xir = Files.readString(output.toPath(), StandardCharsets.UTF_8);
        Assert.assertTrue(xir.contains("(ast"));
    }

    @Test
    public void retainsNewerExistingOutputWhenStateIsMissing() throws Exception {
        final TestXmlAstGradleTask task = newTask("modern-xmlast-migration");
        final File sourceDir = temporaryFolder.newFolder("migration-source");
        final File destinationDir = temporaryFolder.newFolder("migration-output");
        Files.writeString(new File(sourceDir, "sample.sql").toPath(), "SELECT * FROM employees;");
        final File output = new File(destinationDir, "sample.xir");
        Files.writeString(output.toPath(), "old output");
        Files.setLastModifiedTime(output.toPath(), FileTime.fromMillis(System.currentTimeMillis() + 60000));

        task.getSourceDirectory().set(sourceDir);
        task.getDestinationDirectory().set(destinationDir);
        task.getFormatStateFile().set(new File(destinationDir.getParentFile(), "migration-state.txt"));
        task.getParserClassName().set(MiniParser.class.getName());
        task.getLexerClassName().set(MiniLexer.class.getName());
        task.getStartRule().set("script");
        task.getTargetExtension().set(".xir");
        task.getOutputFormat().set("beautified");
        task.getRuntimeClasspath().from(runtimeLocation(MiniParser.class));

        task.convert();

        Assert.assertEquals("old output", Files.readString(output.toPath()));
    }

    @Test
    public void retainsExistingOutputWhenSerializerStateChanges() throws Exception {
        final TestXmlAstGradleTask task = newTask("xml-serializer-migration");
        final File sourceDir = temporaryFolder.newFolder("xml-migration-source");
        final File destinationDir = temporaryFolder.newFolder("xml-migration-output");
        final File stateFile = temporaryFolder.newFile("xml-migration-state.txt");
        Files.writeString(new File(sourceDir, "sample.sql").toPath(), "SELECT * FROM employees;");
        final File output = new File(destinationDir, "sample.xml");
        Files.writeString(output.toPath(), "<ast><t>\\nSELECT</t></ast>");
        Files.setLastModifiedTime(output.toPath(), FileTime.fromMillis(System.currentTimeMillis() + 60000));
        Files.writeString(stateFile.toPath(), sourceDir.getAbsolutePath() + "\n"
                + destinationDir.getAbsolutePath() + "\n.xml\nxml\n");
        task.getSourceDirectory().set(sourceDir);
        task.getDestinationDirectory().set(destinationDir);
        task.getFormatStateFile().set(stateFile);
        task.getParserClassName().set(MiniParser.class.getName());
        task.getLexerClassName().set(MiniLexer.class.getName());
        task.getStartRule().set("script");
        task.getTargetExtension().set(".xml");
        task.getForce().set(false);
        task.getRuntimeClasspath().from(runtimeLocation(MiniParser.class));
        task.convert();
        Assert.assertEquals("<ast><t>\\nSELECT</t></ast>", Files.readString(output.toPath()));
        Assert.assertTrue(Files.readString(stateFile.toPath()).endsWith("\n.xml\nxml-v2\n"));
    }

    @Test
    public void resumesMissingEmptyAndStaleOutputsRegardlessOfState() throws Exception {
        final TestXmlAstGradleTask task = newTask("resume-partial");
        final File sourceDir = temporaryFolder.newFolder("resume-source");
        final File destinationDir = temporaryFolder.newFolder("resume-output");
        final File stateFile = new File(destinationDir.getParentFile(), "resume-state.txt");
        for (String name : new String[]{"complete", "missing", "empty", "stale"}) {
            Files.writeString(new File(sourceDir, name + ".sql").toPath(), "SELECT * FROM employees;");
        }
        final File complete = new File(destinationDir, "complete.xir");
        final File empty = new File(destinationDir, "empty.xir");
        final File stale = new File(destinationDir, "stale.xir");
        final File interruptedWrite = new File(destinationDir, ".xmlast-interrupted.tmp");
        Files.writeString(complete.toPath(), "complete output");
        Files.writeString(empty.toPath(), "");
        Files.writeString(stale.toPath(), "old output");
        Files.writeString(interruptedWrite.toPath(), "partial output");
        Files.setLastModifiedTime(complete.toPath(), FileTime.fromMillis(System.currentTimeMillis() + 60000));
        Files.setLastModifiedTime(stale.toPath(), FileTime.fromMillis(1));
        Files.writeString(stateFile.toPath(), "different format");
        task.getSourceDirectory().set(sourceDir);
        task.getDestinationDirectory().set(destinationDir);
        task.getFormatStateFile().set(stateFile);
        task.getParserClassName().set(MiniParser.class.getName());
        task.getLexerClassName().set(MiniLexer.class.getName());
        task.getStartRule().set("script");
        task.getTargetExtension().set(".xir");
        task.getRuntimeClasspath().from(runtimeLocation(MiniParser.class));

        task.convert();

        Assert.assertEquals("complete output", Files.readString(complete.toPath()));
        for (String name : new String[]{"missing", "empty", "stale"}) {
            Assert.assertTrue(name, Files.readString(new File(destinationDir, name + ".xir").toPath()).startsWith("(ast"));
        }
        Assert.assertEquals("partial output", Files.readString(interruptedWrite.toPath()));
        task.getForce().set(true);
        task.convert();
        Assert.assertTrue(Files.readString(complete.toPath()).startsWith("(ast"));
    }

    @Test
    public void rejectsInvalidOutputFormatDuringConversionValidation() throws Exception {
        final TestXmlAstGradleTask task = newTask("modern-xmlast-invalid-format");
        final File sourceDir = temporaryFolder.newFolder("modern-source-invalid");
        final File destinationDir = temporaryFolder.newFolder("modern-out-invalid");
        final File sample = new File(sourceDir, "sample.sql");
        Files.writeString(sample.toPath(), "SELECT * FROM employees;\n", StandardCharsets.UTF_8);

        task.getSourceDirectory().set(sourceDir);
        task.getDestinationDirectory().set(destinationDir);
        task.getParserClassName().set(MiniParser.class.getName());
        task.getLexerClassName().set(MiniLexer.class.getName());
        task.getStartRule().set("script");
        task.getTargetExtension().set(".xir");
        task.getOutputFormat().set("pretty");

        final GradleException ex = Assert.assertThrows(GradleException.class, task::convert);
        Assert.assertTrue(ex.getMessage().contains("outputFormat must be 'compact' or 'beautified'"));
    }

    @Test
    public void resolvesCatalogParserAndLexerWhenNotExplicitlyConfigured() throws Exception {
        final TestXmlAstGradleTask task = newTask("modern-xmlast-catalog");
        final File sourceDir = temporaryFolder.newFolder("modern-source-catalog");
        final File destinationDir = temporaryFolder.newFolder("modern-out-catalog");
        final File sample = new File(sourceDir, "sample.sql");
        final File catalog = temporaryFolder.newFile("catalog.xml");
        Files.writeString(sample.toPath(), "SELECT * FROM employees;\n", StandardCharsets.UTF_8);
        Files.writeString(catalog.toPath(), """
                <catalog>
                  <grammar name="mini" runtimeGrammar="oracle" parser="%s" lexer="%s" start-rule="script"/>
                </catalog>
                """.formatted(MiniParser.class.getName(), MiniLexer.class.getName()), StandardCharsets.UTF_8);

        task.getSourceDirectory().set(sourceDir);
        task.getDestinationDirectory().set(destinationDir);
        task.getCatalogFile().set(catalog);
        task.getCatalogGrammar().set("mini");
        task.getTargetExtension().set(".xml");
        task.getRuntimeClasspath().from(runtimeLocation(MiniParser.class));

        task.convert();

        final File output = new File(destinationDir, "sample.xml");
        Assert.assertTrue("Expected generated XML output", output.isFile());
    }

    private TestXmlAstGradleTask newTask(final String name) {
        final Project project = ProjectBuilder.builder().build();
        return project.getTasks().register(name, TestXmlAstGradleTask.class).get();
    }

    private static File runtimeLocation(final Class<?> type) throws Exception {
        return new File(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    public abstract static class TestXmlAstGradleTask extends XmlAstGradleTask {
        @Inject
        public TestXmlAstGradleTask(final ObjectFactory objects) {
            super(objects);
        }
    }
}

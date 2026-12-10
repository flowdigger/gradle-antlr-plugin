package org.flowdigger.gradle.antlr.mini;

import org.flowdigger.gradle.antlr.DynamicAntlrXmlAstConverter;
import org.flowdigger.xir.XirParser;
import org.flowdigger.xir.XirReader;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.Token;
import org.gradle.api.GradleException;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

public class DynamicAntlrXmlAstConverterTest {

    private static final Path VALID_DIR = Paths.get("src", "test", "resources", "fixtures", "mini", "valid");
    private static final Path INVALID_DIR = Paths.get("src", "test", "resources", "fixtures", "mini", "invalid");

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void convertsValidFixturesToXmlAstFiles() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-out");
        final List<File> inputs = listSqlFiles(VALID_DIR).stream().map(Path::toFile).toList();

        new DynamicAntlrXmlAstConverter().convertFileTree(
                VALID_DIR.toFile(),
                inputs,
                outputDir,
                ".xml",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                false,
                false,
                null);

        for (Path sourcePath : listSqlFiles(VALID_DIR)) {
            final String fileName = sourcePath.getFileName().toString();
            final String xmlName = fileName.substring(0, fileName.lastIndexOf('.')) + ".xml";
            final Path xmlPath = outputDir.toPath().resolve(xmlName);

            Assert.assertTrue("Expected XML output for " + fileName, Files.exists(xmlPath));
            final String xml = Files.readString(xmlPath, StandardCharsets.UTF_8);
            Assert.assertTrue("Expected <ast root element in " + xmlName, xml.contains("<ast"));
            Assert.assertTrue("Expected script rule in " + xmlName, xml.contains("name=\"script\""));
            if (fileName.equals("05_comments_and_strings.sql")) {
                Assert.assertTrue(xml.contains("<t type=\"SELECT\" line=\"2\" column=\"0\">SELECT</t>"));
            }
        }
    }

    @Test
    public void removesOldOutputWhenReplacementFails() throws Exception {
        final File sourceDir = temporaryFolder.newFolder("failed-replacement-source");
        final File outputDir = temporaryFolder.newFolder("failed-replacement-output");
        final Path source = sourceDir.toPath().resolve("sample.sql");
        final Path output = outputDir.toPath().resolve("sample.xml");
        Files.writeString(source, "INVALID SQL;");
        Files.writeString(output, "previous output");

        Assert.assertThrows(GradleException.class, () -> new DynamicAntlrXmlAstConverter().convertFileTree(
                sourceDir, List.of(source.toFile()), outputDir, ".xml",
                MiniLexer.class.getClassLoader(), MiniLexer.class.getName(), MiniParser.class.getName(),
                "script", false, false, null));
        Assert.assertFalse("Failed replacement must be retried", Files.exists(output));
    }

    @Test
    public void cleansTemporaryOutputWhenPublicationFails() throws Exception {
        final File outputDir = temporaryFolder.newFolder("failed-publication");
        final Path output = Files.createDirectory(outputDir.toPath().resolve("sample.xml"));
        Files.writeString(output.resolve("keep"), "keep");
        final Method write = DynamicAntlrXmlAstConverter.class.getDeclaredMethod(
                "writeOutputAtomically", Path.class, String.class);
        write.setAccessible(true);

        final InvocationTargetException failure = Assert.assertThrows(InvocationTargetException.class,
                () -> write.invoke(new DynamicAntlrXmlAstConverter(), output, "new output"));
        Assert.assertTrue(failure.getCause() instanceof IOException);
        Assert.assertEquals("keep", Files.readString(output.resolve("keep")));
        try (Stream<Path> files = Files.list(outputDir.toPath())) {
            Assert.assertEquals(List.of(output), files.toList());
        }
    }

    @Test
    public void rejectsOutputThatWouldOverwriteInput() throws Exception {
        final File sourceDir = temporaryFolder.newFolder("same-input-output");
        final Path source = sourceDir.toPath().resolve("sample.sql");
        Files.writeString(source, "SELECT * FROM employees;");

        Assert.assertThrows(GradleException.class, () -> new DynamicAntlrXmlAstConverter().convertFileTree(
                sourceDir, List.of(source.toFile()), sourceDir, ".sql",
                MiniLexer.class.getClassLoader(), MiniLexer.class.getName(), MiniParser.class.getName(),
                "script", false, false, null));
        Assert.assertEquals("SELECT * FROM employees;", Files.readString(source));
    }

    @Test
    public void convertsValidFixturesToXirAstFilesWhenTargetExtensionIsXir() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xir-ast-out");
        final List<File> inputs = listSqlFiles(VALID_DIR).stream().map(Path::toFile).toList();

        new DynamicAntlrXmlAstConverter().convertFileTree(
                VALID_DIR.toFile(),
                inputs,
                outputDir,
                ".xir",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                false,
                false,
                "beautified",
                null);

        final Path xirPath = outputDir.toPath().resolve("01_select_star.xir");
        Assert.assertTrue("Expected S-expression output", Files.exists(xirPath));
        final String xir = Files.readString(xirPath, StandardCharsets.UTF_8);
        Assert.assertTrue("Expected XIR 1 AST document", xir.startsWith("(ast"));
        Assert.assertTrue("Expected beautified line breaks", xir.contains(System.lineSeparator()));
        Assert.assertTrue("Expected ast root node", xir.contains("(ast"));
        Assert.assertTrue("Expected entry rule attribute", xir.contains("entryRule=script"));
    }

    @Test
    public void xmlPreservesLexerTokensIncludingMultilineCarriageReturns() throws Exception {
        final File sourceDir = temporaryFolder.newFolder("xml-token-source");
        final Path source = sourceDir.toPath().resolve("tokens.sql");
        Files.writeString(source, "SELECT \"line1\r\nline2\" FROM books;", StandardCharsets.UTF_8);
        final List<String> expected = new ArrayList<>();
        final MiniLexer lexer = new MiniLexer(CharStreams.fromPath(source));
        Token token;
        do {
            token = lexer.nextToken();
            expected.add(token.getText());
        } while (token.getType() != Token.EOF);
        final File output = temporaryFolder.newFolder("xml-token-output");
        new DynamicAntlrXmlAstConverter().convertFileTree(
                sourceDir, List.of(source.toFile()), output, ".xml",
                MiniLexer.class.getClassLoader(), MiniLexer.class.getName(), MiniParser.class.getName(),
                "script", false, false, null);
        final Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(output.toPath().resolve("tokens.xml").toFile());
        final NodeList tokens = document.getElementsByTagName("t");
        final List<String> actual = new ArrayList<>();
        for (int i = 0; i < tokens.getLength(); i++) {
            actual.add(tokens.item(i).getTextContent());
        }
        Assert.assertEquals(expected, actual);
        Assert.assertEquals("\"line1\r\nline2\"", actual.get(1));
    }

    @Test
    public void xirFormatsPreserveActualTokensAndCompression() throws Exception {
        final Path source = VALID_DIR.resolve("05_comments_and_strings.sql");
        final MiniLexer lexer = new MiniLexer(CharStreams.fromPath(source));
        final List<String> expected = new ArrayList<>();
        Token token;
        do {
            token = lexer.nextToken();
            expected.add(token.getLine() + ":" + token.getCharPositionInLine() + ":" + token.getText());
        } while (token.getType() != Token.EOF);

        for (boolean compression : List.of(false, true)) {
            for (String format : List.of("compact", "beautified")) {
                final File output = temporaryFolder.newFolder("xir-" + format + "-" + compression);
                new DynamicAntlrXmlAstConverter().convertFileTree(
                        VALID_DIR.toFile(), List.of(source.toFile()), output, ".xir",
                        MiniLexer.class.getClassLoader(), MiniLexer.class.getName(), MiniParser.class.getName(),
                        "script", compression, false, format, null);
                final String xir = Files.readString(output.toPath().resolve("05_comments_and_strings.xir"));
                Assert.assertTrue(xir.contains("(t type=SELECT line=2 column=0 SELECT)"));
                Assert.assertTrue(xir.contains("\"'O''Reilly'\""));
                Assert.assertEquals(compression, xir.contains("(pathIndex"));
                if (format.equals("compact")) {
                    Assert.assertFalse(xir.contains("\n"));
                } else {
                    Assert.assertTrue(xir.contains("\n  (r"));
                }

                final List<String> actual = new ArrayList<>();
                final XirReader reader = new XirReader(XirParser.SyntaxMode.XIR1, true);
                reader.setContentHandler(new DefaultHandler() {
                    private StringBuilder text;
                    private String location;

                    @Override
                    public void startElement(final String uri, final String local, final String name,
                                             final Attributes attrs) {
                        if ("t".equals(name)) {
                            text = new StringBuilder();
                            location = attrs.getValue("line") + ":" + attrs.getValue("column") + ":";
                        }
                    }

                    @Override
                    public void characters(final char[] chars, final int start, final int length) {
                        if (text != null) {
                            text.append(chars, start, length);
                        }
                    }

                    @Override
                    public void endElement(final String uri, final String local, final String name) {
                        if ("t".equals(name)) {
                            actual.add(location + text);
                            text = null;
                        }
                    }
                });
                reader.parse(new InputSource(new StringReader(xir)));
                Assert.assertEquals(expected, actual);
            }
        }
    }

    @Test
    public void xirPreservesMultilineTokenWithoutXmlLineEndingNormalization() throws Exception {
        final File sourceDir = temporaryFolder.newFolder("multiline-token-source");
        final Path source = sourceDir.toPath().resolve("multiline.sql");
        Files.writeString(source, "SELECT \"line1\r\nline2\" FROM books;", StandardCharsets.UTF_8);
        final File output = temporaryFolder.newFolder("multiline-token-output");
        new DynamicAntlrXmlAstConverter().convertFileTree(
                sourceDir, List.of(source.toFile()), output, ".xir",
                MiniLexer.class.getClassLoader(), MiniLexer.class.getName(), MiniParser.class.getName(),
                "script", false, false, "beautified", null);

        final StringBuilder tokenText = new StringBuilder();
        final XirReader reader = new XirReader(XirParser.SyntaxMode.XIR1, true);
        reader.setContentHandler(new DefaultHandler() {
            private boolean quotedIdentifier;

            @Override
            public void startElement(final String uri, final String local, final String name, final Attributes attrs) {
                quotedIdentifier = "t".equals(name) && "QUOTED_IDENTIFIER".equals(attrs.getValue("type"));
            }

            @Override
            public void characters(final char[] chars, final int start, final int length) {
                if (quotedIdentifier) {
                    tokenText.append(chars, start, length);
                }
            }

            @Override
            public void endElement(final String uri, final String local, final String name) {
                if ("t".equals(name)) {
                    quotedIdentifier = false;
                }
            }
        });
        reader.parse(new InputSource(new StringReader(
                Files.readString(output.toPath().resolve("multiline.xir"), StandardCharsets.UTF_8))));
        Assert.assertEquals("\"line1\r\nline2\"", tokenText.toString());
    }

    @Test
    public void emitsPathIndexWhenCompressionEnabled() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-compressed");
        final List<File> inputs = List.of(VALID_DIR.resolve("01_select_star.sql").toFile());

        new DynamicAntlrXmlAstConverter().convertFileTree(
                VALID_DIR.toFile(),
                inputs,
                outputDir,
                ".xml",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                true,
                false,
                null);

        final Path xmlPath = outputDir.toPath().resolve("01_select_star.xml");
        Assert.assertTrue("Expected XML output", Files.exists(xmlPath));
        final String xml = Files.readString(xmlPath, StandardCharsets.UTF_8);
        Assert.assertTrue("Expected pathIndex section", xml.contains("<pathIndex>"));
        Assert.assertTrue("Expected compressed path id attribute", xml.contains("pathId=\""));
    }

    @Test
    public void emitsPathIndexInXirWhenCompressionEnabled() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xir-ast-compressed");
        final List<File> inputs = List.of(VALID_DIR.resolve("01_select_star.sql").toFile());

        new DynamicAntlrXmlAstConverter().convertFileTree(
                VALID_DIR.toFile(),
                inputs,
                outputDir,
                ".xir",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                true,
                false,
                null);

        final Path xirPath = outputDir.toPath().resolve("01_select_star.xir");
        Assert.assertTrue("Expected S-expression output", Files.exists(xirPath));
        final String xir = Files.readString(xirPath, StandardCharsets.UTF_8);
        Assert.assertTrue("Expected pathIndex node", xir.contains("(pathIndex"));
        Assert.assertTrue("Expected compressed path id attribute", xir.contains("pathId="));
    }

    @Test
    public void decodesIso88591SourceWithFallbackWhenUtf8DecodingFails() throws Exception {
        final File sourceDir = temporaryFolder.newFolder("legacy-charset-source");
        final Path sourceFile = sourceDir.toPath().resolve("legacy_input.sql");
        final String sql = "SELECT id, 'caf\u00E9' AS title FROM books;";
        Files.writeString(sourceFile, sql, StandardCharsets.ISO_8859_1);

        final File outputDir = temporaryFolder.newFolder("legacy-charset-out");
        new DynamicAntlrXmlAstConverter().convertFileTree(
                sourceDir,
                List.of(sourceFile.toFile()),
                outputDir,
                ".xml",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                false,
                false,
                null);

        final Path xmlPath = outputDir.toPath().resolve("legacy_input.xml");
        Assert.assertTrue("Expected XML output for fallback-decoded source", Files.exists(xmlPath));
        final String xml = Files.readString(xmlPath, StandardCharsets.UTF_8);
        Assert.assertTrue("Expected decoded non-UTF8 character in XML output", xml.contains("caf\u00E9"));
    }

    @Test
    public void prefersCp1252WhenIso88591ResultContainsC1Controls() throws Exception {
        final File sourceDir = temporaryFolder.newFolder("cp1252-charset-source");
        final Path sourceFile = sourceDir.toPath().resolve("cp1252_input.sql");
        final String sql = "SELECT id, '\u20AC' AS currency_symbol FROM books;";
        Files.writeString(sourceFile, sql, java.nio.charset.Charset.forName("windows-1252"));

        final File outputDir = temporaryFolder.newFolder("cp1252-charset-out");
        new DynamicAntlrXmlAstConverter().convertFileTree(
                sourceDir,
                List.of(sourceFile.toFile()),
                outputDir,
                ".xml",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                false,
                false,
                null);

        final Path xmlPath = outputDir.toPath().resolve("cp1252_input.xml");
        Assert.assertTrue("Expected XML output for cp1252 fallback-decoded source", Files.exists(xmlPath));
        final String xml = Files.readString(xmlPath, StandardCharsets.UTF_8);
        Assert.assertTrue("Expected CP1252 euro symbol in XML output", xml.contains("\u20AC"));
    }

    @Test
    public void coversFallbackHelperBranches() throws Exception {
        final DynamicAntlrXmlAstConverter converter = new DynamicAntlrXmlAstConverter();

        final Method isDecodingFailure = DynamicAntlrXmlAstConverter.class
                .getDeclaredMethod("isDecodingFailure", IOException.class);
        isDecodingFailure.setAccessible(true);
        Assert.assertEquals(Boolean.TRUE, isDecodingFailure.invoke(converter, new java.nio.charset.MalformedInputException(1)));
        Assert.assertEquals(Boolean.TRUE, isDecodingFailure.invoke(
                converter,
                new IOException("wrapped", new java.nio.charset.UnmappableCharacterException(1))));
        Assert.assertEquals(Boolean.TRUE, isDecodingFailure.invoke(
                converter,
                new IOException("nested", new RuntimeException(new java.nio.charset.UnmappableCharacterException(1)))));
        Assert.assertEquals(Boolean.FALSE, isDecodingFailure.invoke(converter, new IOException("plain-io")));

        final Method decodeSourceWithFallback = DynamicAntlrXmlAstConverter.class
                .getDeclaredMethod("decodeSourceWithFallback", Path.class, java.util.function.Consumer.class);
        decodeSourceWithFallback.setAccessible(true);
        final Path directoryPath = temporaryFolder.newFolder("not-a-file").toPath();
        try {
            decodeSourceWithFallback.invoke(converter, directoryPath, null);
            Assert.fail("Expected decodeSourceWithFallback to throw for directory input");
        } catch (InvocationTargetException ex) {
            Assert.assertTrue("Expected IOException/IsDirectoryException cause", ex.getCause() instanceof IOException);
        }

        final Method isXirTarget = DynamicAntlrXmlAstConverter.class
                .getDeclaredMethod("isXirTarget", String.class);
        isXirTarget.setAccessible(true);
        Assert.assertEquals(Boolean.FALSE, isXirTarget.invoke(converter, new Object[]{null}));

        final Method resolveOutputFormat = DynamicAntlrXmlAstConverter.class
                .getDeclaredMethod("resolveOutputFormat", String.class);
        resolveOutputFormat.setAccessible(true);
        final Object format = resolveOutputFormat.invoke(converter, new Object[]{null});
        Assert.assertEquals("COMPACT", format.toString());
    }

    @Test
    public void compressionPathIndexProvidesStableLookupForFlowgraphStyleMatching() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-compressed-lookup");
        final List<File> inputs = List.of(VALID_DIR.resolve("04_mixed_script.sql").toFile());

        new DynamicAntlrXmlAstConverter().convertFileTree(
                VALID_DIR.toFile(),
                inputs,
                outputDir,
                ".xml",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                true,
                false,
                null);

        final Path xmlPath = outputDir.toPath().resolve("04_mixed_script.xml");
        Assert.assertTrue("Expected XML output", Files.exists(xmlPath));

        final Document document = parseXml(xmlPath);
        final Map<String, String> index = readPathIndex(document);
        Assert.assertFalse("Expected non-empty pathIndex for compressed output", index.isEmpty());

        final NodeList compressedRules = document.getElementsByTagName("r");
        int compressedRuleCount = 0;

        for (int i = 0; i < compressedRules.getLength(); i++) {
            final Element rule = (Element) compressedRules.item(i);
            if (!rule.hasAttribute("pathId")) {
                continue;
            }
            compressedRuleCount++;

            final String pathId = rule.getAttribute("pathId");
            final String indexedPath = index.get(pathId);
            Assert.assertNotNull("Every pathId on a rule must exist in <pathIndex>", indexedPath);

            final String[] parts = indexedPath.split("/");
            Assert.assertTrue("Compressed path must contain a chain (>= 2 segments)", parts.length >= 2);
            Assert.assertEquals("Path must start with the current rule name", rule.getAttribute("name"), parts[0]);

            // Guard against duplicate leading segments (regression for chain collection bugs).
            for (int p = 1; p < parts.length; p++) {
                Assert.assertNotEquals("Adjacent duplicate path segments are invalid", parts[p - 1], parts[p]);
            }
        }

        Assert.assertTrue("Expected at least one compressed rule with pathId", compressedRuleCount > 0);
    }

    @Test(expected = GradleException.class)
    public void failsOnInvalidFixtureInput() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-invalid");
        final List<File> invalid = List.of(INVALID_DIR.resolve("01_missing_from.sql").toFile());

        new DynamicAntlrXmlAstConverter().convertFileTree(
                INVALID_DIR.toFile(),
                invalid,
                outputDir,
                ".xml",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                false,
                false,
                null);
    }

    @Test
    public void rejectsEmptySourceFiles() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-empty");

        final IllegalArgumentException ex = Assert.assertThrows(
                IllegalArgumentException.class,
                () -> new DynamicAntlrXmlAstConverter().convertFileTree(
                        VALID_DIR.toFile(),
                        List.of(),
                        outputDir,
                        ".xml",
                        MiniLexer.class.getClassLoader(),
                        MiniLexer.class.getName(),
                        MiniParser.class.getName(),
                        "script",
                        false,
                        false,
                        null));

        Assert.assertTrue(ex.getMessage().contains("sourceFiles cannot be empty"));
    }

    @Test
    public void rejectsBlankStartRule() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-blank-rule");
        final List<File> inputs = List.of(VALID_DIR.resolve("01_select_star.sql").toFile());

        final IllegalArgumentException ex = Assert.assertThrows(
                IllegalArgumentException.class,
                () -> new DynamicAntlrXmlAstConverter().convertFileTree(
                        VALID_DIR.toFile(),
                        inputs,
                        outputDir,
                        ".xml",
                        MiniLexer.class.getClassLoader(),
                        MiniLexer.class.getName(),
                        MiniParser.class.getName(),
                        "   ",
                        false,
                        false,
                        null));

        Assert.assertTrue(ex.getMessage().contains("startRule cannot be blank"));
    }

    @Test
    public void rejectsUnsupportedOutputFormat() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-invalid-xir-format");
        final List<File> inputs = List.of(VALID_DIR.resolve("01_select_star.sql").toFile());

        final IllegalArgumentException ex = Assert.assertThrows(
                IllegalArgumentException.class,
                () -> new DynamicAntlrXmlAstConverter().convertFileTree(
                        VALID_DIR.toFile(),
                        inputs,
                        outputDir,
                        ".xir",
                        MiniLexer.class.getClassLoader(),
                        MiniLexer.class.getName(),
                        MiniParser.class.getName(),
                        "script",
                        false,
                        false,
                        "pretty",
                        null));

        Assert.assertTrue(ex.getMessage().contains("Unsupported outputFormat"));
    }

    @Test
    public void acceptsBlankOutputFormatAsCompactDefault() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-blank-xir-format");
        final List<File> inputs = List.of(VALID_DIR.resolve("01_select_star.sql").toFile());

        new DynamicAntlrXmlAstConverter().convertFileTreeWithStats(
                VALID_DIR.toFile(),
                inputs,
                outputDir,
                ".xir",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                false,
                false,
                "   ",
                "SEQUENTIAL",
                1,
                null);

        final Path xirPath = outputDir.toPath().resolve("01_select_star.xir");
        Assert.assertTrue("Expected S-expression output", Files.exists(xirPath));
        final String xir = Files.readString(xirPath, StandardCharsets.UTF_8);
        Assert.assertTrue("Expected XIR 1 AST document", xir.startsWith("(ast"));
        Assert.assertTrue("Expected ast root node", xir.contains("(ast"));
    }

    @Test
    public void convertsMultipleFilesWithPlatformThreadsExecutionModel() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-platform-threads");
        final List<File> inputs = List.of(
                VALID_DIR.resolve("01_select_star.sql").toFile(),
                VALID_DIR.resolve("02_select_where_order.sql").toFile());

        new DynamicAntlrXmlAstConverter().convertFileTreeWithStats(
                VALID_DIR.toFile(),
                inputs,
                outputDir,
                ".xml",
                MiniLexer.class.getClassLoader(),
                MiniLexer.class.getName(),
                MiniParser.class.getName(),
                "script",
                false,
                false,
                "compact",
                "PLATFORM_THREADS",
                2,
                null);

        Assert.assertTrue(Files.exists(outputDir.toPath().resolve("01_select_star.xml")));
        Assert.assertTrue(Files.exists(outputDir.toPath().resolve("02_select_where_order.xml")));
    }

    @Test
    public void rejectsInvalidExecutionModelInStatsCall() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-invalid-model");
        final List<File> inputs = List.of(VALID_DIR.resolve("01_select_star.sql").toFile());

        final IllegalArgumentException ex = Assert.assertThrows(
                IllegalArgumentException.class,
                () -> new DynamicAntlrXmlAstConverter().convertFileTreeWithStats(
                        VALID_DIR.toFile(),
                        inputs,
                        outputDir,
                        ".xml",
                        MiniLexer.class.getClassLoader(),
                        MiniLexer.class.getName(),
                        MiniParser.class.getName(),
                        "script",
                        false,
                        false,
                        "BAD_MODEL",
                        1, null));

        Assert.assertTrue(ex.getMessage().contains("Invalid executionModelName"));
    }

    @Test
    public void rejectsNonPositiveParallelismInStatsCall() throws Exception {
        final File outputDir = temporaryFolder.newFolder("xml-ast-invalid-parallelism");
        final List<File> inputs = List.of(VALID_DIR.resolve("01_select_star.sql").toFile());

        final IllegalArgumentException ex = Assert.assertThrows(
                IllegalArgumentException.class,
                () -> new DynamicAntlrXmlAstConverter().convertFileTreeWithStats(
                        VALID_DIR.toFile(),
                        inputs,
                        outputDir,
                        ".xml",
                        MiniLexer.class.getClassLoader(),
                        MiniLexer.class.getName(),
                        MiniParser.class.getName(),
                        "script",
                        false,
                        false,
                        "SEQUENTIAL",
                        0,null));

        Assert.assertTrue(ex.getMessage().contains("configuredParallelism must be >= 1"));
    }

    private static List<Path> listSqlFiles(final Path directory) throws Exception {
        try (Stream<Path> stream = Files.list(directory)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        }
    }

    private static Document parseXml(final Path xmlPath) throws Exception {
        final var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        return factory.newDocumentBuilder().parse(xmlPath.toFile());
    }

    private static Map<String, String> readPathIndex(final Document document) {
        final Map<String, String> index = new HashMap<>();
        final NodeList paths = document.getElementsByTagName("path");
        for (int i = 0; i < paths.getLength(); i++) {
            final Element path = (Element) paths.item(i);
            index.put(path.getAttribute("id"), path.getAttribute("value"));
        }
        return index;
    }
}

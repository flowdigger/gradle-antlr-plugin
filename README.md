# Gradle ANTLR Plugin

![Conformance](https://img.shields.io/badge/Conformance-Check--All%20Passing-brightgreen)

[![Build](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/ci.yml/badge.svg)](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/ci.yml)
[![Release](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/release.yml/badge.svg)](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/release.yml)
[![Coverage CI](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/coverage.yml/badge.svg)](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/coverage.yml)
[![CodeQL](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/codeql.yml/badge.svg)](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/codeql.yml)
[![Dependency Check](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/dependency-check.yml/badge.svg)](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/dependency-check.yml)
[![SpotBugs Security](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/spotbugs-security.yml/badge.svg)](https://github.com/flowdigger/gradle-antlr-plugin/actions/workflows/spotbugs-security.yml)
[![Dependabot](https://img.shields.io/badge/dependabot-enabled-025E8C?logo=dependabot)](https://github.com/flowdigger/gradle-antlr-plugin/security/dependabot)
[![Coverage](https://codecov.io/gh/flowdigger/gradle-antlr-plugin/graph/badge.svg?branch=main)](https://codecov.io/gh/flowdigger/gradle-antlr-plugin?branch=main)
[![Maven Central](https://img.shields.io/maven-central/v/org.flowdigger.gradle/gradle-antlr-plugin.svg)](https://search.maven.org/artifact/org.flowdigger.gradle/gradle-antlr-plugin)
[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/java-21+-green.svg)](https://www.oracle.com/java/)
[![Gradle](https://img.shields.io/badge/gradle-9.5+-blue.svg)](https://gradle.org/)

## Position in XIR spine

- **Problem solved**: deterministic extraction of parser output into XML/XIR AST artifacts from source corpora.
- **Relation to XIR**: observation layer feeding derivation pipelines.
- **Why it matters**: turns language syntax into structured evidence for lineage and governance applications.

```text
Structured Knowledge -> XIR -> Observation -> Derivation -> Knowledge -> Applications
```

Next repository in reading path: [xir-g4](https://github.com/flowdigger/xir-g4).

## What plugin adds

- `xmlast` task (`org.flowdigger.gradle.antlr.XmlAstGradleTask`)
- `antlrG4XmlAst` task (`org.flowdigger.gradle.antlr.XmlAstG4GradleTask`)
- `antlrG4ToSchema` task (`org.flowdigger.gradle.xml.G4toSchemaTask`)
- runtime classpath wiring from Java `main` source set
- `classes` dependency wiring for `XmlAstGradleTask` and `XmlAstTask`

Legacy compatibility plugin id also available:

- `org.flowdigger.gradle.antlr.g4`
- adds `g4XmlAst` and `g4ToSchema`

## Task catalog

### `xmlast`

Purpose: convert source files (typically SQL) to XML AST or XIR 1 S-expression output.

Defaults:

- `sourceDirectory`: `src/main/sql`
- `destinationDirectory`: `target/xmlast`
- `includes`: `['**/*.sql']`
- `targetExtension`: `.xml`
- `startRule`: `script`
- `outputFormat`: `compact`

Minimal sample:

```groovy
tasks.named('xmlast', org.flowdigger.gradle.antlr.XmlAstGradleTask) {
    sourceDirectory.set(layout.projectDirectory.dir('src/main/sql'))
    destinationDirectory.set(layout.buildDirectory.dir('xmlast'))

    parserClassName.set('org.flowdigger.parsers.PlSqlParser')
    lexerClassName.set('org.flowdigger.parsers.PlSqlLexer')
    startRule.set('script')

    includes.set(['**/*.sql'])
    targetExtension.set('.xml')
}
```

S-expression sample:

```groovy
tasks.register('xirast', org.flowdigger.gradle.antlr.XmlAstGradleTask) {
    sourceDirectory.set(layout.projectDirectory.dir('src/main/sql'))
    destinationDirectory.set(layout.buildDirectory.dir('xir-ast'))

    parserClassName.set('org.flowdigger.parsers.PlSqlParser')
    lexerClassName.set('org.flowdigger.parsers.PlSqlLexer')
    startRule.set('script')

    includes.set(['**/*.sql'])
    targetExtension.set('.xir')
    outputFormat.set('beautified') // compact|beautified
}
```

For `.xir`, `beautified` indents AST elements and emits simple token text without
quotes. Syntax-bearing or whitespace-sensitive text is quoted. `compact` omits
structural line breaks; token values can still contain line breaks. Both formats
preserve original token text instead of XML indentation.
XML ASTs likewise preserve token text exactly; line breaks are added between
element-only AST nodes, not before token text. Actual multiline tokens retain
their original line breaks.

Read beautified ASTs with the opt-in `xir-sax` AST mode, for example
`new XirReader(XirParser.SyntaxMode.XIR1, true)` or `new Xir1Parser(true)`.
Default XIR parsing preserves indentation as text. Publish `xir-sax` and
`xir-g4` 1.1.2 before publishing this plugin version; sibling composite builds
support local development. `mavenLocal()` takes precedence over Maven Central
for dependencies, so local artifacts can override published artifacts.

With `force=false`, each nonempty output newer than its source is reused, even
when a previous run was interrupted, failed, or has no state file. Missing, empty,
or older outputs are parsed again. A task-owned state file under
`build/xmlast-state` tracks successful completion so Gradle retries failed
conversions, including tolerated failures. Output is written to a temporary file
and published atomically; abrupt termination can leave an unused temporary file.

Changing XIR `outputFormat`, the XML serializer, or parser configuration does
not invalidate existing outputs with `force=false`; output may therefore contain
mixed formats or reflect older parser settings. A different target extension
uses different output paths. Set `force=true` and ensure the task executes to
regenerate all selected files. Gradle can still mark a forced task up-to-date
on subsequent builds; use `--rerun-tasks` when a fresh execution is needed.
Existing nonempty partial outputs from older plugin versions cannot be detected
by the timestamp check; remove or force-regenerate suspect files.
Only selected outputs are registered as task outputs, so unrelated files in the
destination directory are not claimed by the task.

### `antlrG4XmlAst`

Purpose: convert `.g4` files to XML AST with ANTLRv4 defaults preconfigured.

Preconfigured defaults:

- `grammar`: `antlr4`
- `parserClassName`: `org.flowdigger.parsers.ANTLRv4Parser`
- `lexerClassName`: `org.flowdigger.parsers.ANTLRv4Lexer`
- `startRule`: `grammarSpec`
- `includes`: `['**/*.g4']`

Sample:

```groovy
tasks.named('antlrG4XmlAst', org.flowdigger.gradle.antlr.XmlAstG4GradleTask) {
    sourceDirectory.set(layout.projectDirectory.dir('src/main/antlr'))
    destinationDirectory.set(layout.buildDirectory.dir('antlr-g4-xmlast'))
    targetExtension.set('.xml')
}
```

### `antlrG4ToSchema`

Purpose: derive grammar model + AST schema XIR 1 artifacts from `.g4` files.

Preconfigured defaults:

- `parserClassName`: `org.flowdigger.parsers.ANTLRv4Parser`
- `lexerClassName`: `org.flowdigger.parsers.ANTLRv4Lexer`
- `startRule`: `grammarSpec`
- `schemaOutputExtension`: `.schema.xir`
- `modelOutputExtension`: `.model.xir`

Sample (file-set mode):

```groovy
tasks.named('antlrG4ToSchema', org.flowdigger.gradle.xml.G4toSchemaTask) {
    fileset('src/main/antlr') {
        include '**/*.g4'
    }
    outputDir.set(layout.buildDirectory.dir('g4-model'))
    failOnError.set(true)
}
```

Run:

```bash
./gradlew xmlast
./gradlew antlrG4XmlAst
./gradlew antlrG4ToSchema
./gradlew xirast
```

## Quick start

Sample uses only:

- `java`
- `org.flowdigger.antlr`

> Breaking change: plugin id was renamed from `org.flowdigger.gradle.antlr` to `org.flowdigger.antlr`.

Parser/Lexer classes come from regular runtime dependency jar. No grammar-specific Gradle plugin required.

```groovy
plugins {
    id 'java'
    id 'org.flowdigger.antlr'
}

repositories {
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    implementation 'org.antlr:antlr4-runtime'

    // Example parser jar. Replace with your own parser artifact.
    implementation 'org.flowdigger.gradle:gradle-antlr-plsql-plugin'
}

tasks.named('xmlast', org.flowdigger.gradle.antlr.XmlAstGradleTask) {
    sourceDirectory.set(layout.projectDirectory.dir('src/main/sql'))
    destinationDirectory.set(layout.buildDirectory.dir('xmlast'))

    parserClassName.set('org.flowdigger.parsers.PlSqlParser')
    lexerClassName.set('org.flowdigger.parsers.PlSqlLexer')
    startRule.set('script')

    includes.set(['**/*.sql'])
    targetExtension.set('.xml')
    continueOnError.set(true)
}
```

Run:

```bash
./gradlew xmlast
```

## G4 compatibility id

Use only when you need `g4XmlAst` or `g4ToSchema` tasks from legacy id:

```groovy
plugins {
    id 'java'
    id 'org.flowdigger.gradle.antlr.g4'
}
```

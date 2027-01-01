# Picosheet

English | [日本語](README.ja.md)

Picosheet is a Java library for doing spreadsheet-style calculations inside your own programs.
You put values and formulas into named cells, and when a cell changes, every formula that refers to it is recalculated automatically. Picosheet has no user interface; it provides only the calculation engine.

- Name your cells and refer to them by name in formulas (for example, `price * qty`)
- Change a value, and the formulas that depend on it are recalculated automatically
- Numbers are calculated with `BigDecimal`, so `0.1+0.2` gives `0.3`
- Collect cells into "groups", or lay them out in rows and columns as "tables", and aggregate them with functions such as `SUM`
- Load a sheet from a text file or from XML

## Usage

```java
import com.nissy_ki_chi.picosheet.*;

Book book = new Book("quote");
Sheet s = book.addSheet("main");

s.addCell("price").setNumberValue(1200);
s.addCell("qty").setNumberValue(3);
Cell total = s.addCell("total").setFormula("price * qty");

total.getValue().asNumber();              // 3600
s.getCell("qty").setNumberValue(5);       // total is recalculated automatically
total.getValue().asNumber();              // 6000
```

The formula syntax, the available functions, the differences from Excel, and how to check for errors are described in [AI_REFERENCE.md](picosheet-java/AI_REFERENCE.md) (in Japanese). Give this document to an AI assistant when you ask it to write code that uses Picosheet.

### Command line

If you write the calculation in a text file (`.psheet`), you can run it and get the results as JSON without writing any Java code. [Build](#building) the jar first, then run this example in the `picosheet-java` folder.

```bash
java -jar target/picosheet-0.2.0-SNAPSHOT.jar calc examples/in-gst-invoice/gst-invoice.psheet --values examples/in-gst-invoice/input-sample.psheet --get total
```

Use `--help` to see the options, and `guide` to learn how to write definitions and which functions are available. When an AI assistant uses the command, tell it to read `--help` first. The text format is described in section 9 of AI_REFERENCE.md, and the command in section 11 (both in Japanese).

## Status

Development has just restarted, and the current version is `0.2.0-SNAPSHOT`. It is not yet published to Maven Central.
Only commonly used functions are available so far (41, including `SUM`, `IF` and `VLOOKUP`), and there are known bugs. Open bugs and specifications under discussion are listed in [TODO.md](picosheet-java/TODO.md) (in Japanese).

## Requirements

- Java 21 or later (building also requires JDK 21 or later)
- You don't need to install Maven. The Maven Wrapper in the repository (`mvnw` / `mvnw.cmd`) downloads it automatically.

## Building

Run these commands in the `picosheet-java` folder.

```bash
cd picosheet-java
./mvnw test        # run the tests (on Windows: mvnw.cmd test)
./mvnw package     # build target/picosheet-0.2.0-SNAPSHOT.jar
./mvnw install     # install into your local Maven repository so other projects can use it
```

After `install`, add the following to the `pom.xml` of another project to use Picosheet.

```xml
<dependency>
    <groupId>com.nissy-ki-chi</groupId>
    <artifactId>picosheet</artifactId>
    <version>0.2.0-SNAPSHOT</version>
</dependency>
```

## Project layout

| Path | Contents |
|---|---|
| `picosheet-java/` | The Java implementation (a Maven project) |
| `picosheet-java/src/main/java/com/nissy_ki_chi/picosheet/` | The public API: books, sheets, cells, values, and functions |
| `picosheet-java/src/main/java/com/nissy_ki_chi/picosheet/io/` | Reading and writing text files and XML |
| `picosheet-java/src/main/java/com/nissy_ki_chi/picosheet/cli/` | The `psheet` command (not part of the public API) |
| `picosheet-java/src/main/java/com/nissy_ki_chi/picosheet/internal/` | Formula parsing, evaluation, and built-in functions (not part of the public API) |

## License

Picosheet is licensed under the [Apache License 2.0](LICENSE).

It was previously published as "JPicosheet" under the LGPL 2.1. Source code up to version 0.1.4 (tag `v0.1.4`) remains under the LGPL 2.1.

/*
 * Picosheet: Spreadsheet engine for Java Applications
 * Copyright (C) 2011-2026 yusuke nishikawa
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package test;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import junit.framework.TestCase;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell.CellType;
import com.nissy_ki_chi.picosheet.FunctionRegistry;
import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.ParameterKind;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.io.XMLReadException;
import com.nissy_ki_chi.picosheet.io.XMLReader;
import com.nissy_ki_chi.picosheet.io.XMLWriter;

/**
 * XML の読み込みのテスト(DESIGN.md 5.13)。書き出して元に戻ることは XMLWriterTest で確かめる
 */
public class XMLReaderTest extends TestCase {

	private static final String RESOURCES = "src/test/resources/";

	// ---- formatVersion のない、前の形のファイル ----

	public void testReadFiles() throws Exception {
		for (String file : new String[] { "XMLReaderTest_input1.xml", "XMLReaderTest_input2.xml" }) {
			Book book;
			try (InputStream is = new FileInputStream(RESOURCES + file)) {
				book = new XMLReader().read(is);
			}
			assertEquals(file, "myBook", book.getName());
			assertEquals(file, new MathContext(12, RoundingMode.CEILING), book.getSheet("sheet1").getMathContext());
			assertEquals(file, "2014-05-24T23:06:00.000", book.getCell("sheet1!cell5").getValueString());
			assertEquals(file, "1334.56", book.getCell("sheet1!cell4").getValueString());
			assertEquals(file, "10", book.getCell("sheet1!newTable#R2C1").getValueString());
			assertEquals(file, "125.0", book.getCell("sheet1!newTable#R3C1").getValueString());
			assertEquals(file, "50", book.getCell("sheet1!newTable#R3C2").getValueString());
			assertEquals(file, "日本語です", book.getCell("sheet2!cell1").getValueString());
			assertFalse(file, book.containsErrorCell());

			String xml = new XMLWriter().write(book);
			assertEquals(file, xml, new XMLWriter().write(new XMLReader().read(xml)));
		}
	}

	/** 番号が 0 から始まる古い形は、読まずに誤りにする(#42) */
	public void testZeroBasedNumbers() {
		assertProblems(sheet("<table name=\"t#\" row=\"1\" col=\"1\">\n<row num=\"0\"><col num=\"0\">1</col></row></table>"),
				"line 2, column 1: 'num' in <row> must be an integer of 1 or more: '0'",
				"line 2, column 14: 'num' in <col> must be an integer of 1 or more: '0'");
	}

	/** 型を省略したら、値から推測する */
	public void testOmittedType() throws Exception {
		Book book = new XMLReader().read(sheet("<cell name=\"a\">12</cell><cell name=\"b\">=a*2</cell><cell name=\"c\">x</cell>"
				+ "<cell name=\"d\">2026-12-31</cell><cell name=\"e\"/>"));
		assertEquals(CellType.NUMBER, book.getCell("s!a").getCellType());
		assertEquals("24", book.getCell("s!b").getValueString());
		assertEquals(CellType.STRING, book.getCell("s!c").getCellType());
		assertEquals(CellType.DATE, book.getCell("s!d").getCellType());
		assertEquals(CellType.EMPTY, book.getCell("s!e").getCellType());
	}

	public void testOmittedSheetAttributes() throws Exception {
		Book book = new XMLReader().read("<book name=\"b\"><sheet name=\"s\"/><sheet name=\"p\" precision=\"3\"/></book>");
		assertEquals(MathContext.DECIMAL64, book.getSheet("s").getMathContext());
		assertEquals(new MathContext(3, RoundingMode.HALF_EVEN), book.getSheet("p").getMathContext());
	}

	// ---- 読み方 ----

	public void testSpacesAroundValues() throws Exception {
		Book book = new XMLReader().read(sheet("<cell name=\"n\" type=\"num\">\n 1.50 </cell><cell name=\"b\" type=\"bool\"> TRUE </cell>"
				+ "<cell name=\"d\" type=\"date\"> 2026-12-31 </cell><cell name=\"s\" type=\"str\"> x </cell>"));
		assertEquals("1.50", book.getCell("s!n").getValueString());
		assertTrue(book.getCell("s!b").getValue().asBoolean());
		assertEquals("2026-12-31T00:00:00.000", book.getCell("s!d").getValueString());
		assertEquals(" x ", book.getCell("s!s").getValueString());
	}

	public void testCDataAndComments() throws Exception {
		Book book = new XMLReader().read("<!-- 1 -->" + sheet("<!-- 2 --><cell name=\"a\" type=\"str\">x<![CDATA[<&>]]><!-- 3 -->&lt;</cell>"));
		assertEquals("x<&><", book.getCell("s!a").getValueString());
	}

	public void testByteOrderMarkAndEncoding() throws Exception {
		String body = sheet("<cell name=\"a\" type=\"str\">日本</cell>");
		assertEquals("日本", new XMLReader().read("\uFEFF" + body).getCell("s!a").getValueString());
		assertEquals("日本", read(("\uFEFF" + body).getBytes(StandardCharsets.UTF_8)).getCell("s!a").getValueString());
		assertEquals("日本", read(("<?xml version=\"1.0\" encoding=\"Shift_JIS\"?>" + body).getBytes("Shift_JIS")).getCell("s!a").getValueString());
	}

	public void testFunctions() throws Exception {
		String xml = sheet("<cell name=\"a\" type=\"formula\">=TWICE(4)</cell>");
		// 登録されていない関数は、エラー値として残す
		Book book = new XMLReader().read(xml);
		assertEquals("=TWICE(4)", book.getCell("s!a").getFormula());
		assertEquals(Value.ErrorKind.UNRECOGNIZED_NAME, book.getCell("s!a").getValue().asErrorKind());

		FunctionRegistry functions = FunctionRegistry.withBuiltins().register("TWICE", FunctionSpec.of(ParameterKind.VALUE),
				(args, context) -> new Value.Numeric(BigDecimal.valueOf(8)));
		assertEquals("8", new XMLReader(functions).read(xml).getCell("s!a").getValueString());
	}

	/** 逆の順に参照する式が多くても、再計算は1回だけ */
	public void testRecalculatesOnce() throws Exception {
		int[] count = { 0 };
		FunctionRegistry functions = FunctionRegistry.withBuiltins().register("COUNTED", FunctionSpec.of(ParameterKind.VALUE),
				(args, context) -> {
					count[0]++;
					return new Value.Numeric(BigDecimal.ONE);
				});
		new XMLReader(functions).read(sheet("<cell name=\"a\" type=\"formula\">=COUNTED(b)</cell><cell name=\"b\" type=\"formula\">=COUNTED(c)</cell>"
				+ "<cell name=\"c\" type=\"num\">1</cell>"));
		assertEquals(2, count[0]);
	}

	// ---- 誤り ----

	public void testAllProblemsAreCollected() {
		assertProblems("""
				<book name="b" formatVersion="1">
				  <sheet name="s" precision="-1" roundingMode="HALF" color="red">
				    <cell name="a" type="num">abc</cell>
				    <cell name="a" type="bool">yes</cell>
				    <cell name="1" type="date">2026-02-30</cell>
				    <cell type="nmu">5</cell>
				    <cell name="e" type="empty">7</cell>
				    <cel name="x"/>
				    text
				  </sheet>
				  <sheet name="s">
				    <cell name="z" type="num"/>
				  </sheet>
				</book>
				""",
				"line 2, column 3: Unknown attribute 'color' in <sheet>",
				"line 2, column 3: 'precision' must be an integer of 0 or more: '-1'",
				"line 2, column 3: Unknown rounding mode: 'HALF'",
				"line 2, column 3: Unexpected text in <sheet>: 'text'",
				"line 3, column 5: Not a number: 'abc'",
				"line 4, column 5: Expected 'true' or 'false' but found 'yes'",
				"line 4, column 5: Cell 'a' is already defined",
				"line 5, column 5: Invalid name for <cell>: '1'",
				"line 5, column 5: Not a date-time: '2026-02-30'",
				"line 6, column 5: Attribute 'name' is required in <cell>",
				"line 6, column 5: Unknown type: 'nmu'",
				"line 7, column 5: An empty cell cannot have a value: '7'",
				"line 8, column 5: Unexpected <cel> in <sheet>",
				"line 11, column 3: Sheet 's' is already defined",
				"line 12, column 5: Not a number: ''");
	}

	public void testTableProblems() {
		assertProblems(sheet("""

				<table name="t#" row="1" col="2">
				<row num="1">
				<col num="1" label="x">1</col>
				<col num="1">1</col>
				<col num="3">1</col>
				</row>
				<row num="1"/>
				<row num="2"/>
				</table>
				<table name="t#" row="1" col="1"/>
				<table name="u" col="x"/>
				"""),
				"line 4, column 1: Unknown attribute 'label' in <col>",
				"line 5, column 1: <col> number 1 is already defined",
				"line 6, column 1: <col> number 3 is outside the table (1 to 2)",
				"line 8, column 1: <row> number 1 is already defined",
				"line 9, column 1: <row> number 2 is outside the table (1 to 1)",
				"line 11, column 1: Table 't#' is already defined",
				"line 12, column 1: Invalid name for <table>: 'u'",
				"line 12, column 1: Attribute 'row' is required in <table>",
				"line 12, column 1: 'col' in <table> must be an integer of 1 or more: 'x'");
	}

	public void testGroupProblems() {
		assertProblems(sheet("<group name=\"g\"/><group name=\"h@\"/><group name=\"h@\"/>"),
				"line 1, column 32: Invalid name for <group>: 'g'",
				"line 1, column 67: Group 'h@' is already defined");
		// 形の誤りがなければ、ないセルをすべて集める
		assertProblems(sheet("\n<group name=\"g@\"><cell name=\"a\"/>\n<cell name=\"t#R1C1\"/>\n<cell name=\"x!a\"/>\n<cell name=\"b\"/><cell name=\"s!b\"/></group><cell name=\"b\"/>"),
				"line 2, column 18: Cell not found: 'a'",
				"line 3, column 1: Cell not found: 't#R1C1'",
				"line 4, column 1: Cell not found: 'x!a'",
				"line 5, column 17: Cell 's!b' is already in the group");
	}

	public void testEscapeProblems() {
		assertProblems(sheet("<cell name=\"a\" type=\"str\" escaped=\"true\">\\n</cell><cell name=\"b\" escaped=\"yes\"/>"),
				"line 1, column 32: Expected '\\\\' or '\\uXXXX' in escaped text",
				"line 1, column 82: 'escaped' must be 'true' or 'false': 'yes'");
	}

	public void testBookProblems() {
		assertProblems("<x/>", "line 1, column 5: Expected <book> but found <x>");
		assertProblems("<book/>", "line 1, column 8: Attribute 'name' is required in <book>");
		assertProblems("<book name=\"1 a\"/>", "line 1, column 19: Invalid name for <book>: '1 a'");
		assertProblems("<book name=\"b\" xmlns=\"urn:x\"/>", "line 1, column 31: Namespaces are not supported");
	}

	/** 新しい形のファイルでは、そのことだけを知らせる */
	public void testNewerFormatVersion() {
		assertProblems("<book name=\"b\" formatVersion=\"2\" color=\"red\"><new/></book>",
				"line 1, column 46: The file is written in a newer format (formatVersion 2). The newest supported version is 1");
		assertProblems("<book name=\"b\" formatVersion=\"0\"/>",
				"line 1, column 35: 'formatVersion' in <book> must be an integer of 1 or more: '0'");
	}

	public void testMalformedXml() throws Exception {
		for (String xml : new String[] { "", "hello", "<book name=\"b\">\n<sheet></book>", "<book name=\"b\">&#1;</book>" }) {
			XMLReadException e = problems(xml);
			assertEquals(xml, 1, e.getProblems().size());
			assertTrue(e.getMessage(), e.getProblems().get(0).message().startsWith("Malformed XML: "));
		}
		assertEquals(2, problems("<book name=\"b\">\n<sheet></book>").getProblems().get(0).line());
		// UTF-8 として正しくないバイト
		try {
			read(new byte[] { '<', 'b', ' ', 'n', '=', '"', (byte) 0xFF, '"', '/', '>' });
			fail();
		} catch (XMLReadException e) {
			assertTrue(e.getMessage(), e.getMessage().contains("Malformed XML: "));
		}
	}

	/** DTD で、ほかのファイルの中身を読み込ませない */
	public void testDoctypeIsRejected() throws Exception {
		Path secret = Files.createTempFile("picosheet", ".txt");
		try {
			Files.writeString(secret, "SECRET");
			XMLReadException e = problems("<!DOCTYPE book [<!ENTITY e SYSTEM \"" + secret.toUri() + "\">]>"
					+ sheet("<cell name=\"a\" type=\"str\">&e;</cell>"));
			assertEquals(1, e.getProblems().size());
			assertEquals("DOCTYPE is not allowed", e.getProblems().get(0).message());
		} finally {
			Files.delete(secret);
		}
	}

	public void testIOException() throws Exception {
		InputStream broken = new InputStream() {
			private int _count = 0;

			@Override
			public int read() throws IOException {
				if (_count < 6) {
					return "<book ".charAt(_count++);
				}
				throw new IOException("broken stream");
			}
		};
		try {
			new XMLReader().read(broken);
			fail();
		} catch (IOException e) {
			assertEquals("broken stream", e.getMessage());
		}
	}

	// ---- 補助 ----

	private static String sheet(String body) {
		return "<book name=\"b\"><sheet name=\"s\">" + body + "</sheet></book>";
	}

	private static Book read(byte[] bytes) throws Exception {
		return new XMLReader().read(new ByteArrayInputStream(bytes));
	}

	private static XMLReadException problems(String xml) {
		try {
			new XMLReader().read(xml);
		} catch (XMLReadException e) {
			return e;
		}
		fail("No problems: " + xml);
		return null;
	}

	private static void assertProblems(String xml, String... expected) {
		assertEquals(String.join("\n", List.of(expected)), problems(xml).getMessage());
	}

}

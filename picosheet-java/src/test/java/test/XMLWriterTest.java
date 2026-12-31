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

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.TreeMap;

import junit.framework.TestCase;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.io.XMLReader;
import com.nissy_ki_chi.picosheet.io.XMLWriter;

/**
 * XML の書き出しと、書き出した XML が元のブックに戻ることのテスト(DESIGN.md 5.13)
 */
public class XMLWriterTest extends TestCase {

	private Book _book;
	private Sheet _sheet;

	@Override
	protected void setUp() {
		_book = new Book("b");
		_sheet = _book.addSheet("s");
	}

	public void testFormat() {
		_book.setLabel("見積もり");
		_sheet.addCell("price").setNumberValue(1200).setLabel("<単価>\n\"税別\"");
		_sheet.addCell("memo").setTextValue("a<b & c]]>\r\n");
		_sheet.addCell("ctrl").setTextValue("a\u0001\\b");
		_sheet.addCell("none");
		_sheet.addCell("total").setFormula("=price * 3");
		_sheet.addTable("t#", 3, 2).setLabel("表").getCell(2, 1).setBooleanValue(true);
		_sheet.addGroup("g@").addCell("total").addCell("price");
		assertEquals("""
				<?xml version="1.0" encoding="UTF-8"?>
				<book name="b" formatVersion="1" label="見積もり">
				  <sheet name="s" precision="16" roundingMode="HALF_EVEN">
				    <cell name="ctrl" type="str" escaped="true">a\\u0001\\\\b</cell>
				    <cell name="memo" type="str">a&lt;b &amp; c]]&gt;&#13;
				</cell>
				    <cell name="none" type="empty"/>
				    <cell name="price" type="num" label="&lt;単価&gt;&#10;&quot;税別&quot;">1200</cell>
				    <cell name="total" type="formula">=price * 3</cell>
				    <table name="t#" row="3" col="2" label="表">
				      <row num="2">
				        <col num="1" type="bool">true</col>
				      </row>
				    </table>
				    <group name="g@">
				      <cell name="total"/>
				      <cell name="price"/>
				    </group>
				  </sheet>
				</book>
				""", new XMLWriter().write(_book));
	}

	public void testValues() throws Exception {
		int i = 0;
		for (String number : new String[] { "12.50", "1E+3", "-1E-10", "0.00", "1234567890.123456" }) {
			_sheet.addCell("n" + i++).setNumberValue(new BigDecimal(number));
		}
		_sheet.addCell("yes").setBooleanValue(true);
		_sheet.addCell("no").setBooleanValue(false);
		_sheet.addCell("date").setDateValue(LocalDate.of(1, 1, 1));
		_sheet.addCell("time").setDateTimeValue(LocalDateTime.of(9999, 12, 31, 1, 2, 3, 4_000_000));
		_sheet.addCell("empty");
		// 真偽値のリテラルと同じ名前のセル
		_sheet.addCell("TRUE").setNumberValue(1);
		assertRoundTrip();
	}

	/** どんな文字列も、文字列とラベルの両方で元に戻る */
	public void testStrings() throws Exception {
		int i = 0;
		for (String text : new String[] { "", " ", "\t", "\n", " a ", "123", "=a+1", "TRUE", "2026-12-31", "a\rb\r\nc\n", "<a>&amp;\"'", "a]]>b",
				"\\", "\\u0041", "日本語😀", "\u007F\u0085\u00A0\u2028", "a\u0000b\u0001\\c", "\uFFFE\uFFFF", "a\uD83Db", "\uDE00\uD83D" }) {
			_sheet.addCell("text" + i).setTextValue(text);
			_sheet.addCell("label" + i++).setLabel(text);
		}
		for (char c = 0; c < 0xFFFF; c += 0x40) {
			StringBuilder sb = new StringBuilder();
			for (int j = 0; j < 0x40; j++) {
				sb.append((char) (c + j));
			}
			_sheet.addCell("c" + (int) c).setTextValue(sb.toString()).setLabel(sb.toString());
			if (c + 0x40 > 0xFFFF) {
				break;
			}
		}
		assertRoundTrip();
	}

	/** 長い文字列とラベルも、JDK の XML の制限に当たらずに読める */
	public void testLongStrings() throws Exception {
		String text = "<&\r\u0001あ".repeat(100_000);
		_sheet.addCell("a").setTextValue(text).setLabel(text);
		assertRoundTrip();
	}

	public void testLabels() throws Exception {
		_book.setLabel("ブック\u0001");
		_sheet.setLabel("シート\u0001");
		_sheet.addCell("a").setLabel("セル");
		_sheet.addGroup("g@").setLabel("グループ\u0001");
		_sheet.addTable("t#", 1, 1).setLabel("テーブル\u0001");
		assertRoundTrip();
	}

	/** setLabel(null) のラベルは、空のラベルとして戻る */
	public void testNullLabel() throws Exception {
		_sheet.addCell("a").setLabel(null);
		assertEquals("", new XMLReader().read(new XMLWriter().write(_book)).getCell("s!a").getLabel());
	}

	public void testFormulas() throws Exception {
		_sheet.addCell("a").setNumberValue(2);
		int i = 0;
		for (String formula : new String[] { "=  a *\r\n 3 & \"x\ry\u0001\" ", "=5", "=IF(a<3,\"<&>\",1)", "=1+", "=)(", "=", "", "==1", "=1/0",
				"=f8+1", "=nothing", "=NOFUNC(1)", "=f12", "=SUM(no@,no#)", "=zz!a", "=#REF!*2" }) {
			_sheet.addCell("f" + i++).setFormula(formula);
		}
		assertRoundTrip();
	}

	public void testDeletedReference() throws Exception {
		Table table = _sheet.addTable("t#", 3, 1);
		table.getCell(3, 1).setNumberValue(7);
		_sheet.addCell("a").setFormula("=t#R2C1*2");
		_sheet.addCell("b").setFormula("=SUM(t#R1C1:R3C1)");
		table.deleteRow(2);
		assertEquals("=#REF!*2", _sheet.getCell("a").getFormula());
		assertRoundTrip();
	}

	public void testReferencesToOtherSheets() throws Exception {
		Sheet other = _book.addSheet("a");
		_sheet.addCell("x").setNumberValue(4);
		_sheet.addTable("t#", 2, 1).getCell(1, 1).setNumberValue(9);
		_sheet.addGroup("g@").addCell("x");
		other.addCell("p").setFormula("=s!x*2+SUM(s!g@)+SUM(s!t#)+s!t#R1C1");
		_sheet.addCell("y").setFormula("=a!p+1");
		assertEquals("31", _sheet.getCell("y").getValueString());
		assertRoundTrip();
	}

	public void testSeveralGroupsAndTables() throws Exception {
		for (String name : new String[] { "z", "a", "m" }) {
			_sheet.addCell(name).setNumberValue(1);
			_sheet.addTable(name + "#", 25, 3).getCell(25, 3).setFormula("=R1C1+1");
		}
		_sheet.addGroup("g2@").addCells(new String[] { "z", "m#R25C3", "a", "a#R1C1" });
		_sheet.addGroup("g1@");
		_sheet.addCell("sum").setFormula("=SUM(g2@)");
		assertRoundTrip();
	}

	/** グループのセルの順番で、どのエラーが伝わるかが決まる */
	public void testGroupOrderDecidesError() throws Exception {
		_sheet.addCell("z").setFormula("=1/0");
		_sheet.addCell("a").setFormula("=nothing");
		_sheet.addGroup("g@").addCells(new String[] { "z", "a" });
		_sheet.addCell("sum").setFormula("=SUM(g@)");
		assertEquals(Value.ErrorKind.DIVIDE_BY_ZERO, _sheet.getCell("sum").getValue().asErrorKind());
		assertRoundTrip();
	}

	public void testMathContexts() throws Exception {
		for (RoundingMode mode : RoundingMode.values()) {
			for (int precision : new int[] { 0, 3 }) {
				Sheet sheet = _book.addSheet(mode.name() + precision);
				// 桁の多い数値を入れたあとで、有効桁数を減らす
				sheet.setMathContext(MathContext.UNLIMITED);
				sheet.addCell("a").setNumberValue(new BigDecimal("1.234567890123456789"));
				sheet.addTable("t#", 1, 1).getCell(1, 1).setNumberValue(new BigDecimal("9.87654321"));
				sheet.addCell("b").setFormula("=a*1");
				sheet.addCell("c").setFormula("=2/3");
				sheet.setMathContext(new MathContext(precision, mode));
			}
		}
		assertRoundTrip();
	}

	public void testEmptyBook() throws Exception {
		_book.deleteSheet("s");
		assertRoundTrip();
	}

	/** 同じブックからは、いつも同じ文字列ができる */
	public void testSortedByName() {
		Book other = new Book("b");
		String[] names = { "z", "a", "B" };
		for (int i = 0; i < names.length; i++) {
			for (Book book : new Book[] { _book, other }) {
				String name = names[book == _book ? i : names.length - 1 - i];
				book.addSheet("s").addCell(name);
				book.addSheet(name).addTable(name + "#", 1, 1);
				book.getSheet("s").addGroup(name + "@");
			}
		}
		assertEquals(new XMLWriter().write(_book), new XMLWriter().write(other));
	}

	// ---- 補助 ----

	private void assertRoundTrip() throws Exception {
		String xml = new XMLWriter().write(_book);
		Book reread = new XMLReader().read(xml);
		assertEquals(describe(_book), describe(reread));
		// ファイルに書いて読んでも同じ
		assertEquals(describe(_book), describe(new XMLReader().read(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")))));
		assertEquals(xml, new XMLWriter().write(reread));
	}

	/**
	 * ブックに設定したものと計算結果を、比べられる形にします。
	 */
	private static Map<String, String> describe(Book book) {
		Map<String, String> items = new TreeMap<>();
		items.put("", book.getName() + label(book.getLabel()));
		for (Sheet sheet : book.getSheets()) {
			items.put(sheet.getName(), sheet.getMathContext() + label(sheet.getLabel()));
			sheet.getCells().forEach(cell -> items.put(cell.getFullyQualifiedName(), cell(cell)));
			for (Table table : sheet.getTables()) {
				items.put(table.getFullyQualifiedName(), table.getRowSize() + "," + table.getColSize() + label(table.getLabel()));
				table.getCells().forEach(cell -> items.put(cell.getFullyQualifiedName(), cell(cell)));
			}
			for (Group group : sheet.getGroups()) {
				items.put(group.getFullyQualifiedName(), group.getCells().stream().map(Cell::getName).toList() + label(group.getLabel()));
			}
		}
		return items;
	}

	private static String label(String label) {
		return " label=" + label;
	}

	private static String cell(Cell cell) {
		String value = cell.getValue() instanceof Value.Error error
				? error.kind() + " " + error.origin() + " " + error.message() + " " + error.position()
				: cell.getValue().toString();
		return cell.getCellType() + " " + cell.getFormula() + " " + value + label(cell.getLabel());
	}

}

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
/**
 *
 */
package test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.Value;
import com.nissy_ki_chi.picosheet.Value.ErrorKind;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;

import junit.framework.TestCase;

/**
 * @author yusuke nishikawa
 *
 */
/**
 * @author yusuke
 *
 */
public class SheetTest extends TestCase {

	private Book book;
	private Sheet sheet;
	private final String INITIAL_SHEET_NAME = "mySheet";

	/**
	 * @param name
	 * @throws Exception
	 */
	public SheetTest(String name) throws Exception {
		super(name);
	}

	/* (非 Javadoc)
	 * @see junit.framework.TestCase#setUp()
	 */
	protected void setUp() throws Exception {
		super.setUp();
		this.book = new Book("myBook");
		this.sheet = this.book.addSheet(INITIAL_SHEET_NAME);
	}

	/* (非 Javadoc)
	 * @see junit.framework.TestCase#tearDown()
	 */
	protected void tearDown() throws Exception {
		super.tearDown();
	}


	/**
	 * {@link com.nissy_ki_chi.picosheet.Sheet#Sheet()} のためのテスト・メソッド。
	 */
	public void testSheet() throws Exception {
		book.addSheet("newsheet");
		book.addSheet("NEWSHEET");
		book.addSheet("newSheet");
		book.addSheet("new_sheet");
		book.addSheet("a");
		book.addSheet("sheet1");
		book.addSheet("_new_sheet");
		book.addSheet("_______________new_sheet");
		book.addSheet("_new_sheet_with_underscore_");
		book.addSheet("longsheetname_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");

		try {
			book.addSheet("");
			fail("空文字のシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet("new cell");
			fail("中にスペースを含むシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet("new	cell");
			fail("中にタブを含むシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet(" newcell ");
			fail("前後にスペースを含むシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet("	newcell	");
			fail("前後にタブを含むシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet("日本語");
			fail("日本語のシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet("1122");
			fail("数字のみのシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet("1abc");
			fail("先頭文字が数字のシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}
		try {
			book.addSheet("=abc");
			fail("先頭文字が記号のシート名でエラーにならない");
		} catch (Exception e) {
			// OK
		}

	}
	/**
	 * {@link com.nissy_ki_chi.picosheet.Sheet#getName()} のためのテスト・メソッド。
	 */
	public void testGetName() {
		Sheet sheet;
		try {
			sheet = this.book.getSheet(INITIAL_SHEET_NAME);
			assertEquals(sheet.getName(), INITIAL_SHEET_NAME);
		} catch (Exception e) {
			fail("シート取得時にエラー");
		}
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Sheet#getBook()} のためのテスト・メソッド。
	 */
	public void testGetBook() {
		try {
			Book tmpBook = this.book.getSheet(INITIAL_SHEET_NAME).getBook();
			assertSame(tmpBook, this.book);
		} catch (Exception e) {
			fail("getBook()でエラー");
		}
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Sheet#addCell(java.lang.String)} のためのテスト・メソッド。
	 */
	public void testAddCell() {
		try {
			this.sheet.addCell("a");
			this.sheet.addCell("asldfkasldfkasdlfksalfkasflkasdjlaksdfjlaksflaskfjlaskfjlaskdfjlasdkfalsdkfalskfjalskfjlaskdfj");
			this.sheet.addCell("a1");
			this.sheet.addCell("cell_name_with_underscore");
			this.sheet.addCell("A");
		} catch (Exception e) {
			fail("addCellでエラー");
		}
	}


	/**
	 * 
	 */
	public void testCellExists() {
		String testCellName = "cellExistTestCell";
		this.sheet.addCell(testCellName);
		assertTrue(this.sheet.cellExists(testCellName));
		assertFalse(this.sheet.cellExists(testCellName + "xxxxx"));
	}
	
	/**
	 * 
	 */
	public void testCellExists2() {
		String testCellName = "cellExistTestCell";
		Cell mySheetCell = this.sheet.addCell(testCellName);
		Cell anotherCell = this.book.addSheet("anotherSheet").addCell("anotherSheetCell");
		
		assertTrue(this.sheet.cellExists(mySheetCell));
		assertFalse(this.sheet.cellExists(anotherCell));
}
	
	/**
	 * {@link com.nissy_ki_chi.picosheet.Sheet#getCell(java.lang.String)} のためのテスト・メソッド。
	 * @throws Exception
	 */
	public void testGetCell() throws Exception {
		this.sheet.addCell("a");
		this.sheet.addCell("asldfkasldfkasdlfksalfkasflkasdjlaksdfjlaksflaskfjlaskfjlaskdfjlasdkfalsdkfalskfjalskfjlaskdfj");
		this.sheet.addCell("a1");
		this.sheet.addCell("cell_name_with_underscore");
		this.sheet.addCell("A");

		try {
			this.sheet.getCell("a");
			this.sheet.getCell("asldfkasldfkasdlfksalfkasflkasdjlaksdfjlaksflaskfjlaskfjlaskdfjlasdkfalsdkfalskfjalskfjlaskdfj");
			this.sheet.getCell("a1");
			this.sheet.getCell("cell_name_with_underscore");
			this.sheet.getCell("A");
		} catch (Exception e) {
			fail("getCellでエラー");
		}

	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Sheet#renameCell(java.lang.String, java.lang.String)} のためのテスト・メソッド。
	 */
	public void testRenameCell() {
		try {
			this.sheet.addCell("renameCellTarget");
			this.sheet.renameCell("renameCellTarget", "renameCellTarget");
			this.sheet.getCell("renameCellTarget");
		} catch (Exception e) {
			fail("renameCellでエラー");
		}
		try {
			this.sheet.renameCell("renameCellTarget", "renamedCell");
			this.sheet.getCell("renamedCell");
		} catch (Exception e) {
			fail("renameCellでエラー");
		}
		try {
			this.sheet.getCell("renameCellTarget");
		} catch (ReferenceNotFoundException e) {
			// OK
			return;
		}
		fail("リネーム前のセルが残っている");
	}

	public void testRenameCell2() {
		Cell c1 = sheet.addCell("c1").setNumberValue(1);
		Cell c2 = sheet.addCell("c2").setFormula("c1 + 100");
		Cell c3 = sheet.addCell("c3").setFormula("c10+1000");

		// セル名が変更された場合、それを参照しているセルの結果も変わらなければならない
		assertEquals(Cell.CellStatus.CALCULATED, c2.getStatus());
		assertEquals(new BigDecimal("101"), c2.getValue().asNumber());
		assertEquals(Cell.CellStatus.CALCULATED, c3.getStatus());
		assertTrue(c3.getValue() instanceof Value.Error);
		assertEquals(ErrorKind.INVALID_REFERENCE, c3.getValue().asErrorKind());

		sheet.renameCell("c1", "c10");
		// 前の名前を使う式は書き換わり、新しい名前を先に使っていた式は直る
		assertEquals("=c10 + 100", c2.getFormula());
		assertEquals(Cell.CellStatus.CALCULATED, c2.getStatus());
		assertEquals(new BigDecimal("101"), c2.getValue().asNumber());
		assertEquals(Cell.CellStatus.CALCULATED, c3.getStatus());
		assertEquals(new BigDecimal("1001"), c3.getValue().asNumber());

		sheet.renameCell("c10", "c1");
		assertEquals(Cell.CellStatus.CALCULATED, c2.getStatus());
		assertEquals(new BigDecimal("101"), c2.getValue().asNumber());
		assertEquals("=c1+1000", c3.getFormula());
		assertEquals(Cell.CellStatus.CALCULATED, c3.getStatus());
		assertEquals(new BigDecimal("1001"), c3.getValue().asNumber());

		// 書き換えた式は、そのあとも再計算される
		c1.setNumberValue(2);
		assertEquals("102", c2.getValueString());
		assertEquals("1002", c3.getValueString());
	}

	/** ほかのシートとテーブルの中の式も書き換わる。同じ名前でも、別のセルへの参照は変えない(DESIGN.md 3.22) */
	public void testRenameCellRewritesFormulas() {
		Book b = new Book("b");
		Sheet s = b.addSheet("s");
		s.addCell("x").setNumberValue(1);
		s.addCell("xx").setNumberValue(10);
		s.addGroup("x@").addCell("x");
		s.addCell("f").setFormula("= x +xx& \"x\" & x( ");
		s.addCell("g").setFormula("= x +xx + s!x+ SUM(x@, x)");
		Sheet p = b.addSheet("p");
		p.addCell("x").setNumberValue(100);
		p.addCell("f").setFormula("=x+s!x");
		Cell inTable = p.addTable("t#", 1, 2).getCell(1, 1).setFormula("=s!x+x");
		p.getTable("t#").getCell(1, 2).setNumberValue(7);

		s.renameCell("x", "price");
		assertEquals("= price +xx + s!price+ SUM(x@, price)", s.getCell("g").getFormula());
		assertEquals("14", s.getCell("g").getValueString());
		assertEquals("=x+s!price", p.getCell("f").getFormula());
		assertEquals("=s!price+x", inTable.getFormula());
		// 解析できない式は変えない
		assertEquals("= x +xx& \"x\" & x( ", s.getCell("f").getFormula());

		s.getCell("price").setNumberValue(2);
		assertEquals("18", s.getCell("g").getValueString());
		assertEquals("102", p.getCell("f").getValueString());
		assertEquals("102", inTable.getValueString());

		// 前の名前のセルを作っても、影響を受けない
		s.addCell("x").setNumberValue(1000);
		assertEquals("18", s.getCell("g").getValueString());
	}

	/** そのまま書くと別の意味になる名前には、シート名を付けて書き換える */
	public void testRenameCellToAmbiguousName() {
		Book b = new Book("b");
		Sheet s = b.addSheet("s");
		s.addCell("x").setNumberValue(5);
		Cell plain = s.addCell("f").setFormula("=x+1");
		s.addTable("t#", 1, 2).getCell(1, 1).setNumberValue(100);
		Cell inTable = s.getTable("t#").getCell(1, 2).setFormula("=x+R1C1");
		assertEquals("105", inTable.getValueString());

		// テーブルの中の式では、R1C1 はテーブルのセルを指す
		s.renameCell("x", "R1C1");
		assertEquals("=R1C1+1", plain.getFormula());
		assertEquals("=s!R1C1+R1C1", inTable.getFormula());
		assertEquals("6", plain.getValueString());
		assertEquals("105", inTable.getValueString());

		// TRUE は真偽値になる
		s.renameCell("R1C1", "true");
		assertEquals("=s!true+1", plain.getFormula());
		assertEquals("=s!true+R1C1", inTable.getFormula());
		s.getCell("true").setNumberValue(6);
		assertEquals("7", plain.getValueString());
		assertEquals("106", inTable.getValueString());
	}

	/** 式を書き換えると、エラーの位置も新しい式の中の位置になる。自分を参照する式も書き換わる */
	public void testRenameCellErrors() {
		Book b = new Book("b");
		Sheet s = b.addSheet("s");
		s.addCell("x").setNumberValue(1);
		Cell error = s.addCell("e").setFormula("=x+1/0");
		Cell loop = s.addCell("loop").setFormula("=loop+1");
		s.renameCell("x", "price");
		assertEquals("price+1/0".indexOf("1/0"), ((Value.Error) error.getValue()).position());
		s.renameCell("loop", "again");
		assertEquals("=again+1", loop.getFormula());
		assertEquals("s!again", ((Value.Error) loop.getValue()).origin());
	}

	/** 再計算を止めている間は、式だけを書き換える */
	public void testRenameCellWhileRecalcDisabled() {
		Book b = new Book("b");
		Sheet s = b.addSheet("s");
		s.addCell("x").setNumberValue(1);
		Cell f = s.addCell("f").setFormula("=x+1");
		b.recalcDisable();
		s.renameCell("x", "y");
		s.getCell("y").setNumberValue(5);
		assertEquals("=y+1", f.getFormula());
		assertEquals("2", f.getValueString());
		b.recalcEnable();
		assertEquals("6", f.getValueString());
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Sheet#deleteCell(java.lang.String)} のためのテスト・メソッド。
	 */
	public void testDeleteCell() {
		try {
			this.sheet.addCell("deleteCellTarget");
			this.sheet.deleteCell("deleteCellTarget");
			try {
				this.sheet.getCell("deleteCellTarget");
			} catch (Exception e) {
				// 成功
				return;
			}
			fail("セルが削除されていない");
		} catch (Exception e) {
			fail("renameCellでエラー");
		}
	}

	public void testErrorCellsInfo() {

		// エラーセルがあることを知ることができること
		sheet.addCell("cell1").setFormula("1+*1");
		assertEquals(true, sheet.containsErrorCell());
		try {
			sheet.getCell("cell1").setFormula("1+1");
		} catch (ReferenceNotFoundException e) {
			fail("セル参照がおかしい");
		}
		assertEquals(false, sheet.containsErrorCell());

		// エラーセルの数を正しく得られること
		sheet.addCell("cell1").setFormula("1+*1");
		sheet.addCell("cell2").setFormula("1+/2");
		sheet.addCell("cell3").setFormula("1+*3");
		List<Cell> errorCells = sheet.getErrorCells();
		assertEquals(3, errorCells.size());

		// getErrorCells()で取得したListを変更しても影響がないこと
		errorCells.clear();
		assertEquals(3, sheet.getErrorCells().size());

	}

	public void testCompare() {
		Sheet s1 = book.addSheet("compareSheet1");
		Sheet s2 = book.addSheet("compareSheet2");

		assertEquals(0, s1.compareTo(s1));
		assertEquals(-1, s1.compareTo(s2));
		assertEquals(1, s2.compareTo(s1));

	}

	/**
	 * 中身が同じでも、別のシートとは等しくないこと。シートではないものとも等しくないこと(#36)
	 */
	public void testEquals() {
		Sheet s1 = book.addSheet("sameSheetName");
		Sheet s2 = new Book("anotherBook").addSheet("sameSheetName");
		assertTrue(s1.equals(s1));
		assertFalse(s1.equals(s2));
		assertFalse(s1.equals((Object) "sameSheetName"));
	}
	
	public void testMathContext() {
		sheet.setMathContext(new MathContext(10));
		assertEquals(new MathContext(10), sheet.getMathContext());
	}

	/**
	 * 解析できなかった式のセルがあっても、setMathContext で例外にならず、ほかのセルを計算し直すこと(旧 #27)
	 */
	public void testMathContextWithInvalidFormula() {
		Cell bad = sheet.addCell("badFormula").setFormula("1+");
		Cell calc = sheet.addCell("calc").setFormula("1/3");
		sheet.setMathContext(new MathContext(5));
		assertEquals(ErrorKind.INVALID_FORMULA, bad.getValue().asErrorKind());
		assertEquals(new BigDecimal("0.33333"), calc.getValue().asNumber());
	}
}

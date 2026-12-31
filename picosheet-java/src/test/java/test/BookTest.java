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
import java.util.ArrayList;
import java.util.Arrays;

import com.nissy_ki_chi.picosheet.Argument;
import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.ParameterKind;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Value;

import junit.framework.TestCase;

/**
 * @author yusuke nishikawa
 *
 */
public class BookTest extends TestCase {


	private Book book;
	private final String BOOK_NAME = "myBook";
	private final String INITIAL_SHEET_NAME = "mySheet";
	private final String NEW_SHEET_NAME = "newMySheet";

	/**
	 * @param name
	 */
	public BookTest(String name) {
		super(name);
	}

	/* (非 Javadoc)
	 * @see junit.framework.TestCase#setUp()
	 */
	protected void setUp() throws Exception {
		super.setUp();
		this.book = new Book(BOOK_NAME);
		this.book.addSheet(INITIAL_SHEET_NAME);
	}

	/* (非 Javadoc)
	 * @see junit.framework.TestCase#tearDown()
	 */
	protected void tearDown() throws Exception {
		super.tearDown();
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#Book(java.lang.String)} のためのテスト・メソッド。
	 */
	public void testBook() {

		try {
			new Book("newBook");
		} catch (Exception e) {
			fail("Bookのnewでエラー");
		}
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#getName()} のためのテスト・メソッド。
	 */
	public void testGetName() {
		assertEquals(BOOK_NAME, this.book.getName());
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#setName(java.lang.String)} のためのテスト・メソッド。
	 */
	public void testSetName() {
		this.book.setName(NEW_SHEET_NAME);
		assertEquals(NEW_SHEET_NAME, this.book.getName());
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#addSheet(java.lang.String)} のためのテスト・メソッド。
	 */
	public void testAddSheet() {

		Sheet newSheet;
		Sheet alreadyCreatedSheet;
		try {
			newSheet = this.book.addSheet(NEW_SHEET_NAME);
			// すでに存在するシート名でシートを作成した場合、既存のSheetオブジェクトが返される
			alreadyCreatedSheet = this.book.addSheet(NEW_SHEET_NAME);
			assertSame(newSheet, alreadyCreatedSheet);
		} catch (Exception e) {
			fail("シート作成時にエラー");
		}
	}

	public void testSheetExists() {
		
		String sheetName = "sheetExistTestSheet";
		this.book.addSheet(sheetName);
		
		assertTrue(this.book.sheetExists(sheetName));
		assertFalse(this.book.sheetExists(sheetName + "xxxxxx"));
		
	}

	public void testSheetExists2() {
		
		String sheetName = "sheetExistTestSheet";
		Sheet mySheet = this.book.addSheet(sheetName);
		Sheet anotherSheet = new Book("AnotherBook").addSheet("anotherSheet");
		
		assertTrue(this.book.sheetExists(mySheet));
		assertFalse(this.book.sheetExists(anotherSheet));
		
	}
	
	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#renameSheet(java.lang.String, java.lang.String)} のためのテスト・メソッド。
	 * @throws Exception
	 */
	public void testRenameSheet() throws Exception {
		this.book.renameSheet(INITIAL_SHEET_NAME, NEW_SHEET_NAME);
		this.book.renameSheet(NEW_SHEET_NAME, INITIAL_SHEET_NAME);
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#deleteSheet(java.lang.String)} のためのテスト・メソッド。
	 * @throws Exception
	 */
	public void testDeleteSheet() throws Exception {
		String sheetName = "sheetForDelete";
		this.book.addSheet(sheetName);
		try {
			this.book.deleteSheet(sheetName);
		} catch (Exception e) {
			fail("シート削除でエラー");
		}
		try {
			this.book.getSheet(sheetName);
		} catch (ReferenceNotFoundException e) {
			// OK
			return;
		}
		fail("シートが削除されていない");
	}

	/**
	 * s の x・g@・t# を、別のシートと s の中から参照するブックを作ります。
	 */
	private static Book referencedBook() {
		Book b = new Book("b");
		Sheet s = b.addSheet("s");
		s.addCell("x").setNumberValue(1);
		s.addTable("t#", 2, 1).getCell(1, 1).setNumberValue(10);
		s.getTable("t#").getCell(2, 1).setFormula("=R1C1+x");
		s.addGroup("g@").addCell("x");
		s.addCell("inner").setFormula("=x*2");
		s.addCell("own").setFormula("=s!x*2");
		Sheet p = b.addSheet("p");
		p.addCell("cell").setFormula("=s!x+1");
		p.addCell("group").setFormula("=SUM(s!g@)");
		p.addCell("table").setFormula("=SUM(s!t#)");
		p.addCell("address").setFormula("=s!t#R2C1");
		p.addCell("chain").setFormula("=cell+1");
		p.addCell("other").setNumberValue(7);
		assertFalse(b.containsErrorCell());
		return b;
	}

	private static void assertValues(Book b, String expected, String... names) {
		StringBuilder sb = new StringBuilder();
		for (String name : names) {
			sb.append(b.getCell(name).getValueString()).append(' ');
		}
		assertEquals(expected, sb.toString().trim());
	}

	private static final String[] OUTSIDE = { "p!cell", "p!group", "p!table", "p!address", "p!chain" };
	private static final String BROKEN = "#INVALID_REFERENCE! #INVALID_REFERENCE! #INVALID_REFERENCE! #INVALID_REFERENCE! #INVALID_REFERENCE!";

	/** 消したシートを参照していた式は参照のエラーになり、同じ名前で作り直すと直る(DESIGN.md 3.22) */
	public void testDeleteSheetRecalculates() {
		Book b = referencedBook();
		Sheet deleted = b.getSheet("s");
		b.deleteSheet("s");
		assertValues(b, BROKEN, OUTSIDE);
		assertEquals("=s!x+1", b.getCell("p!cell").getFormula());

		// 消したシートのセルを変えても、残っている式は変わらない
		deleted.getCell("x").setNumberValue(100);
		assertValues(b, BROKEN, OUTSIDE);

		Sheet s = b.addSheet("s");
		s.addCell("x").setNumberValue(3);
		s.addGroup("g@").addCell("x");
		s.addTable("t#", 2, 1).getCell(2, 1).setNumberValue(5);
		assertValues(b, "4 3 5 5 5", OUTSIDE);
	}

	/** 消したシートの中の式は、残ったシートのセルが変わっても計算されない */
	public void testDeletedSheetIsNotRecalculated() {
		Book b = referencedBook();
		Cell cell = b.getSheet("s").addCell("y").setFormula("=p!other");
		b.deleteSheet("s");
		b.getCell("p!other").setNumberValue(8);
		assertEquals("7", cell.getValueString());
	}

	/** 前の名前を使う式は新しい名前に書き換わり、そのあとも再計算される(DESIGN.md 3.22) */
	public void testRenameSheetRewritesFormulas() {
		String[] all = { "p!cell", "p!group", "p!table", "p!address", "p!chain", "w!own", "w!inner", "w!t#R2C1" };
		Book b = referencedBook();
		b.getSheet("p").addCell("mixed").setFormula("= s!x +  s!t#R1C1&\"s!x\" & SUM( s!t#R1C1:RxC1,ss!x, s!none )");
		b.addSheet("ss").addCell("x").setNumberValue(1);
		b.renameSheet("s", "w2");
		b.renameSheet("w2", "w");
		assertValues(b, "2 1 21 11 3 2 2 11", all);
		assertEquals("=w!x+1", b.getCell("p!cell").getFormula());
		assertEquals("=SUM(w!g@)", b.getCell("p!group").getFormula());
		assertEquals("=SUM(w!t#)", b.getCell("p!table").getFormula());
		assertEquals("=w!t#R2C1", b.getCell("p!address").getFormula());
		assertEquals("=w!x*2", b.getCell("w!own").getFormula());
		assertEquals("=x*2", b.getCell("w!inner").getFormula());
		// 空白、文字列、名前の一部が同じ別のシートは変えない。まだないセルへの参照も書き換える
		assertEquals("= w!x +  w!t#R1C1&\"s!x\" & SUM( w!t#R1C1:RxC1,ss!x, w!none )", b.getCell("p!mixed").getFormula());

		b.getCell("w!x").setNumberValue(5);
		assertValues(b, "6 5 25 15 7 10 10 15", all);

		// 前の名前のシートを作っても、影響を受けない
		b.addSheet("s").addCell("x").setNumberValue(1000);
		assertValues(b, "6 5 25 15 7 10 10 15", all);
	}

	/** 新しい名前を先に使っていた式は、改名すると直る */
	public void testRenameSheetToReferencedName() {
		Book b = referencedBook();
		b.getSheet("p").addCell("early").setFormula("=w!x+SUM(w!t#)+SUM(w!g@)");
		assertValues(b, "#INVALID_REFERENCE!", "p!early");
		b.renameSheet("s", "w");
		assertValues(b, "23", "p!early");
		b.getCell("w!x").setNumberValue(2);
		assertValues(b, "26", "p!early");
	}

	/** 前からある名前に変えると、その名前のシートは消え、参照は新しいシートを指す */
	public void testRenameSheetOverwrites() {
		Book b = referencedBook();
		b.addSheet("w").addCell("x").setNumberValue(100);
		b.renameSheet("w", "s");
		assertEquals(2, b.getSheets().size());
		assertValues(b, "101 #INVALID_REFERENCE! #INVALID_REFERENCE! #INVALID_REFERENCE! 102", OUTSIDE);
		b.getCell("s!x").setNumberValue(1);
		assertValues(b, "2", "p!cell");
	}

	public void testRenameSheetErrorOrigin() {
		Book b = new Book("b");
		Sheet s = b.addSheet("s");
		s.addCell("a").setFormula("=1/0");
		s.addCell("b").setFormula("=1+");
		s.addCell("c").setFormula("=b+1");
		b.renameSheet("s", "w");
		assertEquals("[w!a, w!b]", b.getErrorOriginCells().stream().map(Cell::getFullyQualifiedName).toList().toString());
		assertEquals("w!b", ((Value.Error) b.getCell("w!c").getValue()).origin());
	}

	public void testRenameSheetNames() {
		Book b = referencedBook();
		// 同じ名前なら何も変わらない
		b.renameSheet("s", "s");
		assertValues(b, "2", "p!cell");
		// 正しくない名前なら、何も変えない
		try {
			b.renameSheet("s", "1 a");
			fail();
		} catch (IllegalArgumentException e) {
			assertValues(b, "2", "p!cell");
		}
		// Sheet.setName でも、ブックの一覧と参照が変わる
		b.getSheet("s").setName("w");
		assertFalse(b.sheetExists("s"));
		assertValues(b, "2 2", "w!inner", "p!cell");
		assertEquals("=w!x+1", b.getCell("p!cell").getFormula());
	}

	/** 再計算を止めている間は計算せず、recalcEnable() でまとめて計算する */
	public void testRenameAndDeleteSheetWhileRecalcDisabled() {
		Book b = referencedBook();
		b.recalcDisable();
		b.renameSheet("s", "w");
		b.getCell("w!x").setNumberValue(5);
		assertValues(b, "2", "p!cell");
		b.recalcEnable();
		assertValues(b, "6 5 25 15 7", OUTSIDE);

		b = referencedBook();
		b.recalcDisable();
		b.deleteSheet("s");
		assertValues(b, "2", "p!cell");
		b.recalcEnable();
		assertValues(b, BROKEN, OUTSIDE);
	}

	/**
	 * 最初に追加したシートを消したあとでも、ほかのシートを消せる（#44）。
	 */
	public void testDeleteFirstSheetThenAnother() {
		this.book.addSheet("second");
		this.book.addSheet("third");
		this.book.deleteSheet(INITIAL_SHEET_NAME);
		this.book.deleteSheet("second");
		assertFalse(this.book.sheetExists("second"));
		assertTrue(this.book.sheetExists("third"));
		this.book.deleteSheet("third");
		assertEquals(0, this.book.getSheets().size());

		// すべて消したあとでも、シートを足して使える
		Sheet sheet = this.book.addSheet("again");
		sheet.addCell("a").setNumberValue(1);
		sheet.addCell("b").setFormula("a+1");
		assertEquals(new BigDecimal(2), this.book.getCell("again!b").getValue().asNumber());
	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#getSheet(java.lang.String)} のためのテスト・メソッド。
	 */
	public void testSheet() {
		Sheet sheet = null;
		try {
			this.book.addSheet(INITIAL_SHEET_NAME);
			sheet = this.book.getSheet(INITIAL_SHEET_NAME);
			assertNotNull(sheet);
		} catch (Exception e) {
			fail("シート取得でエラー");
		}

		try {
			// 存在しないシート名を指定した場合、例外が発生する
			this.book.getSheet("asdfadsfasdf");
			fail("存在しないシート名を指定したのに例外が発生しなかった");
		} catch (Exception e) {
			// OK
		}


	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#recalcEnable()} のためのテスト・メソッド。
	 */
	public void testRecalcEnable() {
		try {
			this.book.recalcEnable();
		} catch (Exception e) {
			fail("再計算の有効化でエラー");
		}

	}

	/**
	 * {@link com.nissy_ki_chi.picosheet.Book#recalcDisable()} のためのテスト・メソッド。
	 */
	public void testRecalcDisable() {
		try {
			this.book.recalcDisable();
		} catch (Exception e) {
			fail("再計算の無効化でエラー");
		}
	}

	public void testFunctionNames() {

		// ブックの関数の一覧にある関数名を、名前の順で返すこと
		String[] funcNameFromBook = this.book.getFunctionNames();
		assertEquals(new ArrayList<String>(this.book.getFunctions().names()), Arrays.asList(funcNameFromBook));

		// 古い function パッケージにあった関数が、引き続き利用可能であること
		for (String function : new String[] { "AVERAGE", "ABS", "SUM", "MOD", "INT", "IF", "AND", "OR", "NOT",
				"SQRT", "SIN", "COS", "TAN", "PI", "RADIANS", "DEGREES" }) {
			assertTrue(function, Arrays.asList(funcNameFromBook).contains(function));
		}

		// ブックの関数の一覧に登録した関数が利用可能であること
		this.book.getFunctions().register("double", FunctionSpec.of(ParameterKind.VALUE),
				(args, context) -> new Value.Numeric(((Value.Numeric) ((Argument.Single) args.get(0)).value()).value().multiply(new BigDecimal(2))));
		Cell cell = this.book.addSheet("functions").addCell("cell").setFormula("DOUBLE(21)");
		assertEquals(new BigDecimal(42), cell.getValue().asNumber());
	}



	/**
	 * Book.getCell は完全な名前だけを受け付けること。
	 */
	public void testGetCellNeedsSheetName() {
		Book b = new Book("b");
		b.addSheet("s1").addCell("x").setNumberValue(1);
		assertEquals("1", b.getCell("s1!x").getValueString());
		try {
			b.getCell("x");
			fail();
		} catch (IllegalArgumentException e) {
			// 期待どおり
		}
	}

}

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

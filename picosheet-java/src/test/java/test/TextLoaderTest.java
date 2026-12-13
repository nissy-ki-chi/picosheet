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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.PicosheetException;
import com.nissy_ki_chi.picosheet.io.TextLoader;

import junit.framework.TestCase;

public class TextLoaderTest extends TestCase {

	protected void setUp() throws Exception {
		super.setUp();
	}

	public void testLoad() {
		//文字列をロードできること
		TextLoader pl = new TextLoader();

		String loadString = "# comment" + "\n" +
							"beginBook name=hogeBook" + "\n" +
							"#comment" + "\n" +
							"BEGINSHEET name=hogeSheet" + "\n" +
							"BeginCell" + "\n" +
							" cell1=123.456" + "\n" +
							" cell2=2233444" + "\n" +
							" cell3==cell1 + cell2" + "\n" +
							" cell4=123321" + "\n" +
							" cell5=12" + "\n" +
							"endcell" + "\n" +
							"begintable name=myTable# rowsize=10 colsize=10" + "\n" +
							" R1C1=123.999" + "\n" +
							" R10C10=999.9999" + "\n" +
							"endtable" + "\n" +
							"endsheet" + "\n" +
							"endbook";

		Book book = null;
		try {
			book = pl.load(new BufferedReader(new StringReader(loadString)));
		} catch (IOException e) {
			e.printStackTrace();
			fail();
		} catch (PicosheetException e) {
			e.printStackTrace();
			fail();
		}

		assertEquals("123.456", book.getCell("hogeSheet!cell1").getValue().asNumber().toString());
		assertEquals("2233444", book.getCell("hogeSheet!cell2").getValue().asNumber().toString());
		assertEquals("2233567.456", book.getCell("hogeSheet!cell3").getValue().asNumber().toString());
		assertEquals("123.999", book.getCell("hogeSheet!myTable#R1C1").getValue().asNumber().toString());
		assertEquals("999.9999", book.getCell("hogeSheet!myTable#R10C10").getValue().asNumber().toString());
	}


	public void testLoad2() throws IOException, PicosheetException {

		// 既存のBookに対し、さらにデータをロードできること

		// 最初にBook作成
		TextLoader pl = new TextLoader();

		String loadString = "beginbook name=myBook\n" +
							"beginsheet name=mySheet\n" +
							"endsheet\nendbook\n";

		Book book = null;
		book = pl.load(new BufferedReader(new StringReader(loadString)));

		// 続けて作成したBookに対しデータをロード
		String nextLoad = "beginbook name=myBook\n"+
		"beginsheet name=mySheet\n" +
		"begincell\n" +
		"fuga=12345\n"+
		"endcell\n"+
		"endsheet\n" +
		"endbook\n";

		TextLoader pl2 = new TextLoader(book);
		pl2.load(new BufferedReader(new StringReader(nextLoad)));

		assertEquals("12345", book.getCell("mySheet!fuga").getValue().asNumber().toString());
	}

	/**
	 * シートを2つ以上書いたとき、セルとテーブルはそれぞれのシートに入ること(#8)。
	 * 式の中の完全な名前でない参照は、そのセルのシートのセルを指す。
	 */
	public void testLoadMultipleSheets() throws IOException, PicosheetException {
		String loadString = "beginbook name=b\n" +
							"beginsheet name=s1\n" +
							"begincell\n" +
							"x=1\n" +
							"endcell\n" +
							"endsheet\n" +
							"beginsheet name=s2\n" +
							"begincell\n" +
							"x=10\n" +
							"y==x*2\n" +
							"endcell\n" +
							"begintable name=t# rowsize=1 colsize=1\n" +
							"R1C1=5\n" +
							"endtable\n" +
							"endsheet\n" +
							"endbook\n";

		Book book = new TextLoader().load(new BufferedReader(new StringReader(loadString)));

		assertEquals(1, book.getSheet("s1").getCells().size());
		assertEquals("1", book.getCell("s1!x").getValueString());
		assertEquals("10", book.getCell("s2!x").getValueString());
		assertEquals("20", book.getCell("s2!y").getValueString());
		assertEquals("5", book.getCell("s2!t#R1C1").getValueString());
		assertFalse(book.getSheet("s1").tableExists("t#"));
	}

	/**
	 * begincell～endcell と begintable～endtable の中の空行とコメント行は読み飛ばす（#5）。
	 */
	public void testBlankAndCommentLinesInCellsAndTables() throws IOException, PicosheetException {
		String loadString = "beginbook name=b\n" +
							"beginsheet name=s\n" +
							"begincell\n" +
							"\n" +
							"# 単価\n" +
							"price=1200\n" +
							"   \n" +
							"  # 数量\n" +
							"qty=3\n" +
							"total==price*qty\n" +
							"\n" +
							"endcell\n" +
							"begintable name=t# rowsize=2 colsize=1\n" +
							"\n" +
							"# 1行目\n" +
							"R1C1=5\n" +
							"\n" +
							"R2C1==t#R1C1*2\n" +
							"endtable\n" +
							"endsheet\n" +
							"endbook\n";

		Book book = new TextLoader().load(new BufferedReader(new StringReader(loadString)));

		assertEquals(3, book.getSheet("s").getCells().size());
		assertEquals("3600", book.getCell("s!total").getValueString());
		assertEquals("10", book.getCell("s!t#R2C1").getValueString());
	}

	/**
	 * セルの定義として読めない行は、PicosheetException にする。
	 */
	public void testInvalidCellLine() throws IOException {
		String loadString = "beginbook name=b\nbeginsheet name=s\nbegincell\n" +
							"price 1200\n" +
							"endcell\nendsheet\nendbook\n";
		try {
			new TextLoader().load(new BufferedReader(new StringReader(loadString)));
			fail();
		} catch (PicosheetException e) {
			assertTrue(e.getMessage(), e.getMessage().contains("price 1200"));
		}
	}

	/**
	 * Book.getCell は完全な名前だけを受け付けること。
	 */
	public void testBookGetCellNeedsSheetName() throws IOException, PicosheetException {
		Book book = new TextLoader().load(new BufferedReader(new StringReader(
				"beginbook name=b\nbeginsheet name=s1\nbegincell\nx=1\nendcell\nendsheet\nendbook\n")));
		try {
			book.getCell("x");
			fail();
		} catch (IllegalArgumentException e) {
			// 期待どおり
		}
	}

}

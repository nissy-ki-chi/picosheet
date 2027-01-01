package com.nissy_ki_chi.picosheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;

import com.nissy_ki_chi.picosheet.RangeIndex.Area;

import junit.framework.TestCase;

/**
 * 範囲を1件のまま登録する参照の表(RangeIndex、Resolver)のテスト(DESIGN.md 3.27)。
 */
public class RangeIndexTest extends TestCase {

	private static final int OPEN = Area.UNBOUNDED;

	/**
	 * 範囲の書き方を読めること。セルを含まない範囲は null になること
	 */
	public void testParse() {
		assertEquals(new Area(1, 1, OPEN, OPEN), Area.parse(""));
		assertEquals(new Area(1, 1, OPEN, OPEN), Area.parse("R1C1:RxCx"));
		assertEquals(new Area(1, 3, OPEN, 3), Area.parse("RxC3"));
		assertEquals(new Area(2, 1, 2, OPEN), Area.parse("R2Cx"));
		assertEquals(new Area(2, 3, 14, 5), Area.parse("R2C3:R14C5"));
		assertEquals(new Area(2, 3, OPEN, 5), Area.parse("R2C3:RxC5"));
		assertNull(Area.parse("R0C1:R2C2"));
		assertNull(Area.parse("R3C1:R2C2"));
		assertNull(Area.parse("RxC0"));
		assertNull(Area.parse("R1C1:R99999999999C1"));
	}

	/**
	 * セルを含む範囲を、1つずつ調べた結果と同じだけ、1回ずつ返すこと。取り消すと空になること
	 */
	public void testContainingMatchesScan() {
		Random random = new Random(1);
		Sheet sheet = new Book("b").addSheet("s");
		RangeIndex index = new RangeIndex();
		List<Area> areas = new ArrayList<>();
		List<Cell> cells = new ArrayList<>();
		for (int i = 0; i < 300; i++) {
			int row = 1 + random.nextInt(40);
			int column = 1 + random.nextInt(10);
			Area area = new Area(row, column, random.nextInt(4) == 0 ? OPEN : row + random.nextInt(41 - row),
					random.nextInt(4) == 0 ? OPEN : column + random.nextInt(11 - column));
			areas.add(area);
			cells.add(sheet.addCell("c" + i));
			index.add(area, cells.get(i));
		}
		for (int removed = 0; removed <= 300; removed += 100) {
			for (int row = 0; row <= 41; row++) {
				for (int column = 0; column <= 11; column++) {
					Set<Cell> expected = new HashSet<>();
					for (int i = removed; i < 300; i++) {
						Area area = areas.get(i);
						if (row > 0 && column > 0 && area.rowFrom() <= row && row <= area.rowTo()
								&& area.colFrom() <= column && column <= area.colTo() && area.fits(38, 9)) {
							expected.add(cells.get(i));
						}
					}
					Set<Cell> actual = new HashSet<>();
					Set<Referrers> seen = Collections.newSetFromMap(new IdentityHashMap<>());
					for (Referrers referrers : index.containing(row, column, 38, 9)) {
						assertTrue(seen.add(referrers));
						actual.addAll(referrers.cells());
					}
					assertEquals("R" + row + "C" + column, expected, actual);
				}
			}
			for (int i = removed; i < Math.min(300, removed + 100); i++) {
				index.remove(areas.get(i), cells.get(i));
			}
		}
		assertTrue(index.isEmpty());
	}

	/**
	 * 同じ範囲を参照する式がいくつあっても、範囲は1つにまとまること。使わない範囲は残らないこと
	 */
	public void testSharedRange() {
		Book book = new Book("b");
		Sheet sheet = book.addSheet("s");
		Table table = sheet.addTable("t#", 100, 5);
		for (int i = 0; i < 50; i++) {
			sheet.addCell("v" + i).setFormula("SUM(t#)");
		}
		Resolver resolver = book.getResolver();
		Cell last = table.getCell(100, 5);
		assertEquals(1, resolver.getReferencingAreas(last).size());
		assertEquals(0, resolver.getSingleReferencingCells(last).size());
		assertEquals(50, resolver.getDirectReferencingCells(last).size());
		last.setNumberValue(7);
		assertEquals("7", sheet.getCell("v49").getValueString());
		for (int i = 0; i < 50; i++) {
			sheet.addCell("v" + i).setEmptyValue();
		}
		assertTrue(resolver.getReferencingAreas(last).isEmpty());
	}

	/**
	 * 計算する式が範囲の中にあっても、循環がなければ、やり直さずに計算できること
	 */
	public void testNoRetry() {
		Book book = new Book("b");
		Sheet sheet = book.addSheet("s");
		Table table = sheet.addTable("t#", 200, 2);
		Group group = sheet.addGroup("g@");
		book.recalcDisable();
		Cell input = sheet.addCell("x").setNumberValue(1);
		for (int row = 200; row >= 1; row--) {
			table.getCell(row, 1).setFormula(row == 1 ? "x" : "RC2+R[-1]C1-RC2");
			table.getCell(row, 2).setFormula(row == 1 ? "x" : "SUM(R1C1:R[-1]C1)");
			group.addCell(table.getCell(row, 2));
		}
		Cell total = sheet.addCell("total").setFormula("SUM(t#RxC1)+SUM(g@)");
		book.recalcEnable();
		input.setNumberValue(2);
		// 1列目は200行とも2、2列目は1行目が2、n行目が 2(n-1)
		assertEquals(0, new java.math.BigDecimal(400 + 2 + 2 * (199 * 200 / 2)).compareTo(total.getValue().asNumber()));
		assertEquals(0, book.getCalculator().retryCount());
	}

	/**
	 * テーブルやグループがあとからできたり、大きさや中身が変わったりしても、再計算されること
	 */
	public void testAreasCreatedLater() {
		Book book = new Book("b");
		Sheet sheet = book.addSheet("s");
		Cell sum = sheet.addCell("sum").setFormula("SUM(t#R1C1:R3C1)");
		Cell all = sheet.addCell("all").setFormula("SUM(t#)");
		Cell members = sheet.addCell("members").setFormula("SUM(g@)");
		Table table = sheet.addTable("t#", 2, 1);
		table.getCell(1, 1).setNumberValue(1);
		assertTrue(sum.getValue() instanceof Value.Error);
		assertEquals("1", all.getValueString());
		table.addRow();
		assertEquals("1", sum.getValueString());
		table.getCell(3, 1).setNumberValue(4);
		assertEquals("5", sum.getValueString());
		assertEquals("5", all.getValueString());

		Group group = sheet.addGroup("g@").addCell(table.getCell(3, 1));
		assertEquals("4", members.getValueString());
		table.getCell(3, 1).setNumberValue(6);
		assertEquals("6", members.getValueString());
		table.deleteRow(1);
		table.getCell(2, 1).setNumberValue(8);
		assertEquals("8", members.getValueString());
		sheet.deleteGroup("g@");
		assertTrue(members.getValue() instanceof Value.Error);
		sheet.addGroup("g@").addCell(sheet.addCell("m").setNumberValue(3));
		table.getCell(2, 1).setNumberValue(9);
		assertEquals("3", members.getValueString());
		assertEquals(1, group.getCells().size());
		sheet.deleteTable("t#");
		assertTrue(all.getValue() instanceof Value.Error);
	}

	/**
	 * 値・式・テーブル・グループ・名前をでたらめに変え続けても、再計算の漏れがないこと。<br>
	 * 操作ごとの値が、全部のセルを計算し直した値と同じになることを確かめる。
	 * 循環参照は、計算を始めるセルで結果が変わることがあるので、式は自分より前のセルだけを参照させる
	 */
	public void testRandomChanges() {
		for (int seed = 0; seed < 150; seed++) {
			Random random = new Random(seed);
			Book book = new Book("b");
			Sheet sheet = book.addSheet("s0");
			Sheet other = book.addSheet("s1");
			Table table = sheet.addTable("t#", 4, 3);
			Group group = sheet.addGroup("g@");
			for (int i = 0; i < 5; i++) {
				group.addCell(sheet.addCell("a" + i).setNumberValue(i));
			}
			for (int step = 0; step < 60; step++) {
				int row = 1 + random.nextInt(table.getRowSize());
				int column = 1 + random.nextInt(table.getColSize());
				String range = switch (random.nextInt(6)) {
					case 0 -> "t#";
					case 1 -> "t#RxC" + column;
					case 2 -> "t#R" + row + "Cx";
					case 3 -> "t#R1C1:R" + row + "C" + column;
					case 4 -> "t#R" + row + "C" + column + ":RxCx";
					default -> "g@";
				};
				switch (random.nextInt(14)) {
					case 0, 1, 2 -> table.getCell(row, column).setNumberValue(random.nextInt(100));
					case 3 -> table.getCell(row, column).setFormula("a" + random.nextInt(5) + "+1");
					case 4, 5, 6 -> sheet.addCell("f" + random.nextInt(4)).setFormula("SUM(" + range + ")+t#R" + row + "C" + column);
					case 7 -> other.addCell("h" + random.nextInt(3))
							.setFormula("SUM(" + sheet.getName() + "!" + range + ")+" + sheet.getName() + "!f" + random.nextInt(4));
					case 8 -> table.insertRow(row, 1 + random.nextInt(2));
					case 9 -> {
						if (table.getRowSize() > 1) {
							table.deleteRow(row);
						}
					}
					case 10 -> {
						if (random.nextBoolean()) {
							table.insertColumn(column);
						} else if (table.getColSize() > 1) {
							table.deleteColumn(column);
						}
					}
					case 11 -> {
						Cell cell = table.getCell(row, column);
						if (group.getCells().contains(cell)) {
							group.deleteCell(cell);
						} else {
							group.addCell(cell);
						}
					}
					case 12 -> sheet.addCell("a" + random.nextInt(5)).setNumberValue(random.nextInt(100));
					default -> book.renameSheet(sheet.getName(), sheet.getName().equals("s0") ? "s2" : "s0");
				}
				List<String> values = values(book);
				assertFalse(values.toString().contains("CIRCULAR"));
				book.recalcEnable();
				assertEquals("seed " + seed + " step " + step, values(book), values);
			}
		}
	}

	private static List<String> values(Book book) {
		List<String> values = new ArrayList<>();
		for (Sheet sheet : book.getSheets()) {
			for (Cell cell : sheet.getCells()) {
				values.add(cell.getFullyQualifiedName() + cell.getFormula() + "=" + cell.getValueString());
			}
		}
		return values;
	}

}

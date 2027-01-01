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
package com.nissy_ki_chi.picosheet.io;

import java.io.CharConversionException;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.BookLimits;
import com.nissy_ki_chi.picosheet.Cell;
import com.nissy_ki_chi.picosheet.FunctionRegistry;
import com.nissy_ki_chi.picosheet.Group;
import com.nissy_ki_chi.picosheet.ReferenceNotFoundException;
import com.nissy_ki_chi.picosheet.Sheet;
import com.nissy_ki_chi.picosheet.Table;
import com.nissy_ki_chi.picosheet.internal.DateTimes;
import com.nissy_ki_chi.picosheet.internal.Limits;
import com.nissy_ki_chi.picosheet.internal.NamePatterns;
import com.nissy_ki_chi.picosheet.io.XMLReadException.Problem;

/**
 * {@link XMLWriter} が書き出した XML を読み込んで、新しいブックを作ります(DESIGN.md 5.13)。<br>
 * 読めない式、ない名前の参照、登録されていない関数を使う式は、誤りにしません。
 * 保存したときと同じように、エラー値を持つ式としてセルに残します。<br>
 * それ以外の誤りは、行と桁を付けてまとめて {@link XMLReadException} で知らせます。
 */
public class XMLReader {

	private static final Pattern GROUP_NAME = Pattern.compile(NamePatterns.GROUP_NAME);

	private final FunctionRegistry _functions;

	private BookLimits _limits = BookLimits.DEFAULT;

	/**
	 * 組み込みの関数だけを使えるブックを作るオブジェクトを作成します。
	 */
	public XMLReader() {
		this(FunctionRegistry.withBuiltins());
	}

	/**
	 * 使える関数を指定して、オブジェクトを作成します。
	 * @param functions 関数の一覧。作ったブックには、読み込むときの一覧の写しを持たせます
	 */
	public XMLReader(FunctionRegistry functions) {
		this._functions = functions;
	}

	/**
	 * 作るブックの、メモリと時間の上限を指定します(DESIGN.md 3.28)。既定は {@link BookLimits#DEFAULT} です。<br>
	 * 超えると、読み込みは {@link com.nissy_ki_chi.picosheet.LimitExceededException} になります。
	 * @param limits 上限
	 * @return このオブジェクトへの参照
	 */
	public XMLReader limits(BookLimits limits) {
		this._limits = Objects.requireNonNull(limits, "Limits cannot be null");
		return this;
	}

	/**
	 * XML を読み込みます。
	 * @param xml XML の文字列。XML 宣言の <code>encoding</code> は使いません
	 * @return 新しいブック
	 * @throws XMLReadException XML に誤りがある場合
	 */
	public Book read(String xml) throws XMLReadException {
		// 先頭の BOM は、文字列では XML の誤りになる
		StringReader reader = new StringReader(xml.startsWith("\uFEFF") ? xml.substring(1) : xml);
		try {
			return new Loader().load(factory -> factory.createXMLStreamReader(reader));
		} catch (IOException e) {
			// StringReader では起きない
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * XML を読み込みます。文字コードは、XML 宣言の <code>encoding</code> に従います(なければ UTF-8)。
	 * 渡されたストリームは閉じません。
	 * @param is XML のストリーム
	 * @return 新しいブック
	 * @throws IOException 読み込みに失敗した場合
	 * @throws XMLReadException XML に誤りがある場合
	 */
	public Book read(InputStream is) throws IOException, XMLReadException {
		return new Loader().load(factory -> factory.createXMLStreamReader(is));
	}

	@FunctionalInterface
	private interface Source {
		XMLStreamReader open(XMLInputFactory factory) throws XMLStreamException;
	}

	/**
	 * XML の要素1つ
	 */
	private static final class Element {

		private final String _name;
		private final int _line;
		private final int _column;
		private final Map<String, String> _attributes = new LinkedHashMap<>();
		private final List<Element> _children = new ArrayList<>();
		private final StringBuilder _text = new StringBuilder();

		Element(String name, int line, int column) {
			this._name = name;
			this._line = line;
			this._column = column;
		}
	}

	/**
	 * グループに入れるセルの名前と、それを書いた要素
	 */
	private record Member(Sheet sheet, Group group, String name, Element element) {
	}

	/**
	 * 1回の読み込みです。
	 */
	private final class Loader {

		private final List<Problem> _problems = new ArrayList<>();
		/**
		 * セルに値か式を入れる処理。すべてのセルを作ってから行う
		 */
		private final Map<Cell, Consumer<Cell>> _contents = new LinkedHashMap<>();
		private final List<Member> _members = new ArrayList<>();
		private final Map<Sheet, MathContext> _mathContexts = new LinkedHashMap<>();
		/**
		 * 名前に誤りのあるシートの中身も調べるために、代わりに使うブック
		 */
		private final Book _scratch = new Book("scratch", _limits);

		Book load(Source source) throws IOException, XMLReadException {
			// 1. XML として読む。構文が壊れていれば、そこで止まる
			Element root = parse(source);

			// 2. シート・セル・テーブル・グループを作りながら、形の誤りをすべて集める
			Book book = readBook(root);
			throwIfProblems();

			// 3. グループにセルを入れ、ないセルをすべて集める
			addMembers();
			throwIfProblems();

			// 4. 値と式を入れ、1回だけ再計算する
			_contents.forEach((cell, content) -> content.accept(cell));
			_mathContexts.forEach(Sheet::setMathContext);
			book.recalcEnable();
			return book;
		}

		// ---- XML として読む ----

		private Element parse(Source source) throws IOException, XMLReadException {
			XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
			// DTD で外部のファイルを読み込ませない
			factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
			factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
			// 文字のあとの位置を正しく求めるために要る(parse)
			factory.setProperty(XMLInputFactory.IS_COALESCING, true);
			// 長いラベルも、実体の長さの制限(10万文字)に数えられる。DTD を読まないので、制限は要らない
			factory.setProperty("jdk.xml.maxGeneralEntitySizeLimit", 0);
			factory.setProperty("jdk.xml.totalEntitySizeLimit", 0);
			try {
				XMLStreamReader reader = source.open(factory);
				try {
					return parse(reader);
				} finally {
					reader.close();
				}
			} catch (XMLStreamException e) {
				// 文字コードの誤りは XML の誤りとし、それ以外の読み込みの失敗はそのまま伝える
				if (e.getNestedException() instanceof IOException io && !(io instanceof CharConversionException)) {
					throw io;
				}
				int line = e.getLocation() == null ? 1 : Math.max(1, e.getLocation().getLineNumber());
				int column = e.getLocation() == null ? 1 : Math.max(1, e.getLocation().getColumnNumber());
				throw new XMLReadException(List.of(new Problem(line, column, "Malformed XML: " + reason(e))));
			}
		}

		/**
		 * 例外の説明から、位置を書いた部分を除きます。
		 */
		private String reason(XMLStreamException e) {
			String message = String.valueOf(e.getMessage());
			String separator = "\nMessage: ";
			int index = message.indexOf(separator);
			return index < 0 ? message : message.substring(index + separator.length());
		}

		private Element parse(XMLStreamReader reader) throws XMLStreamException, XMLReadException {
			Element root = null;
			Deque<Element> open = new ArrayDeque<>();
			// 要素の始まりは、1つ前に読んだものの終わりの位置になる
			int line = 1;
			int column = 1;
			while (reader.hasNext()) {
				int event = reader.next();
				int endLine = Math.max(1, reader.getLocation().getLineNumber());
				int endColumn = Math.max(1, reader.getLocation().getColumnNumber());
				if (root == null) {
					// 一番外の要素の前の空白は知らされず、始まりが分からないので、終わりの位置を使う
					line = endLine;
					column = endColumn;
				}
				switch (event) {
					case XMLStreamConstants.START_ELEMENT -> {
						Element element = readStart(reader, line, column);
						if (open.isEmpty()) {
							root = element;
						} else {
							open.peek()._children.add(element);
						}
						open.push(element);
					}
					case XMLStreamConstants.END_ELEMENT -> open.pop();
					case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> {
						if (!open.isEmpty()) {
							open.peek()._text.append(reader.getText());
						}
					}
					case XMLStreamConstants.DTD ->
						throw new XMLReadException(List.of(new Problem(line, column, "DOCTYPE is not allowed")));
					default -> {
						// コメントと処理命令は読み飛ばす
					}
				}
				line = endLine;
				// 文字を読んだあとは、次の < まで進んでいる
				column = event == XMLStreamConstants.CHARACTERS ? Math.max(1, endColumn - 1) : endColumn;
			}
			return root;
		}

		private Element readStart(XMLStreamReader reader, int line, int column) {
			Element element = new Element(qualified(reader.getPrefix(), reader.getLocalName()), line, column);
			for (int i = 0; i < reader.getNamespaceCount(); i++) {
				addProblem(element, "Namespaces are not supported");
			}
			for (int i = 0; i < reader.getAttributeCount(); i++) {
				element._attributes.put(qualified(reader.getAttributePrefix(i), reader.getAttributeLocalName(i)),
						reader.getAttributeValue(i));
			}
			return element;
		}

		private String qualified(String prefix, String localName) {
			return prefix == null || prefix.isEmpty() ? localName : prefix + ":" + localName;
		}

		// ---- 要素を読む ----

		private Book readBook(Element element) throws XMLReadException {
			if (!element._name.equals("book")) {
				addProblem(element, "Expected <book> but found <" + element._name + ">");
				throwIfProblems();
			}
			String version = element._attributes.get("formatVersion");
			if (version != null) {
				int number = positiveInt(element, "formatVersion");
				if (number > XMLWriter.FORMAT_VERSION) {
					// 新しい形の書き方は分からないので、ほかの誤りは調べない
					_problems.clear();
					addProblem(element, "The file is written in a newer format (formatVersion " + number
							+ "). The newest supported version is " + XMLWriter.FORMAT_VERSION);
					throwIfProblems();
				}
			}
			checkAttributes(element, Set.of("name", "formatVersion", "label", "escaped"));
			String name = name(element, Book::isValidBookName);
			Book book = new Book(name == null ? "scratch" : name, _functions, _limits);
			book.recalcDisable();
			_scratch.recalcDisable();
			book.setLabel(label(element));
			for (Element child : children(element, Set.of("sheet"))) {
				readSheet(book, child);
			}
			return book;
		}

		private void readSheet(Book book, Element element) {
			checkAttributes(element, Set.of("name", "precision", "roundingMode", "label", "escaped"));
			String name = name(element, Sheet::isValidSheetName);
			if (name != null && book.sheetExists(name)) {
				addProblem(element, "Sheet '" + name + "' is already defined");
				name = null;
			}
			Sheet sheet;
			if (name == null) {
				if (_scratch.sheetExists("s")) {
					_scratch.deleteSheet("s");
				}
				sheet = _scratch.addSheet("s");
			} else {
				sheet = book.addSheet(name);
			}
			sheet.setLabel(label(element));
			_mathContexts.put(sheet, mathContext(element));
			// 有効桁数より桁の多い数値も、丸めずに入れる。本来の設定は、値を入れたあとで戻す
			sheet.setMathContext(MathContext.UNLIMITED);

			for (Element child : children(element, Set.of("cell", "table", "group"))) {
				switch (child._name) {
					case "cell" -> readCell(sheet, child);
					case "table" -> readTable(sheet, child);
					default -> readGroup(sheet, child);
				}
			}
		}

		private MathContext mathContext(Element element) {
			int precision = Sheet.DEFAULT_MATH_CONTEXT.getPrecision();
			String text = element._attributes.get("precision");
			if (text != null) {
				Integer number = integer(text);
				if (number == null || number < 0) {
					addProblem(element, "'precision' must be an integer of 0 or more: '" + text + "'");
				} else if (number > Limits.MAX_PRECISION) {
					addProblem(element, "'precision' must be " + Limits.MAX_PRECISION + " or less: '" + text + "'");
				} else {
					precision = number;
				}
			}
			RoundingMode rounding = Sheet.DEFAULT_MATH_CONTEXT.getRoundingMode();
			text = element._attributes.get("roundingMode");
			if (text != null) {
				try {
					rounding = RoundingMode.valueOf(text.toUpperCase(Locale.ROOT));
				} catch (IllegalArgumentException e) {
					addProblem(element, "Unknown rounding mode: '" + text + "'");
				}
			}
			return new MathContext(precision, rounding);
		}

		private void readCell(Sheet sheet, Element element) {
			checkAttributes(element, Set.of("name", "type", "label", "escaped"));
			String name = name(element, Cell::isValidCellName);
			String label = label(element);
			Consumer<Cell> content = content(element);
			if (name == null) {
				return;
			}
			if (sheet.cellExists(name)) {
				addProblem(element, "Cell '" + name + "' is already defined");
				return;
			}
			_contents.put(sheet.addCell(name).setLabel(label), content);
		}

		private void readTable(Sheet sheet, Element element) {
			checkAttributes(element, Set.of("name", "row", "col", "label", "escaped"));
			String name = name(element, Table::isValidTableName);
			String label = label(element);
			int rowSize = positiveInt(element, "row");
			int columnSize = positiveInt(element, "col");
			Table table = null;
			if (name != null && sheet.tableExists(name)) {
				addProblem(element, "Table '" + name + "' is already defined");
			} else if (name != null && rowSize > 0 && columnSize > 0) {
				table = sheet.addTable(name, rowSize, columnSize).setLabel(label);
			}

			Set<Integer> rows = new HashSet<>();
			for (Element rowElement : children(element, Set.of("row"))) {
				checkAttributes(rowElement, Set.of("num"));
				int row = number(rowElement, rowSize, rows);
				Set<Integer> columns = new HashSet<>();
				for (Element cellElement : children(rowElement, Set.of("col"))) {
					checkAttributes(cellElement, Set.of("num", "type", "escaped"));
					int column = number(cellElement, columnSize, columns);
					Consumer<Cell> content = content(cellElement);
					if (table != null && row > 0 && column > 0) {
						_contents.put(table.getCell(row, column), content);
					}
				}
			}
		}

		/**
		 * 行か列の番号を読みます。
		 * @param size テーブルの大きさ。分からなければ 0
		 * @param used すでに書かれた番号
		 * @return 番号。誤りがあれば 0
		 */
		private int number(Element element, int size, Set<Integer> used) {
			int number = positiveInt(element, "num");
			if (number == 0) {
				return 0;
			}
			if (size > 0 && number > size) {
				addProblem(element, "<" + element._name + "> number " + number + " is outside the table (1 to " + size + ")");
				return 0;
			}
			if (!used.add(number)) {
				addProblem(element, "<" + element._name + "> number " + number + " is already defined");
				return 0;
			}
			return number;
		}

		private void readGroup(Sheet sheet, Element element) {
			checkAttributes(element, Set.of("name", "label", "escaped"));
			String name = name(element, text -> GROUP_NAME.matcher(text).matches());
			String label = label(element);
			Group group = null;
			if (name != null && sheet.groupExists(name)) {
				addProblem(element, "Group '" + name + "' is already defined");
			} else if (name != null) {
				group = sheet.addGroup(name).setLabel(label);
			}
			for (Element child : children(element, Set.of("cell"))) {
				checkAttributes(child, Set.of("name"));
				children(child, Set.of());
				String member = name(child, text -> true);
				if (group != null && member != null) {
					_members.add(new Member(sheet, group, member, child));
				}
			}
		}

		private void addMembers() {
			for (Member member : _members) {
				Cell cell;
				try {
					cell = member.sheet().getCell(member.name());
				} catch (ReferenceNotFoundException | IllegalArgumentException e) {
					addProblem(member.element(), "Cell not found: '" + member.name() + "'");
					continue;
				}
				if (member.group().getCells().contains(cell)) {
					addProblem(member.element(), "Cell '" + member.name() + "' is already in the group");
				} else {
					member.group().addCell(cell);
				}
			}
		}

		// ---- 値と式 ----

		/**
		 * セルの中身を読み、セルに入れる処理にして返します。誤りがあれば、何もしない処理を返します。
		 */
		private Consumer<Cell> content(Element element) {
			for (Element child : element._children) {
				addProblem(child, unexpected(child, element));
			}
			String text = unescape(element, element._text.toString());
			String type = element._attributes.get("type");
			if (type == null) {
				// 手で書いたファイルのために、型を省略したら値から推測する
				return cell -> cell.setValue(text);
			}
			String value = text.strip();
			switch (type.toLowerCase(Locale.ROOT)) {
				case "str" -> {
					return cell -> cell.setTextValue(text);
				}
				case "formula" -> {
					return cell -> cell.setFormula(text);
				}
				case "num" -> {
					try {
						BigDecimal number = new BigDecimal(value);
						if (!Limits.isAllowed(number)) {
							addProblem(element, "A number can have at most " + Limits.MAX_DIGITS + " digits on each side of the decimal point");
							return cell -> { };
						}
						return cell -> cell.setNumberValue(number);
					} catch (NumberFormatException e) {
						addProblem(element, "Not a number: '" + text + "'");
					}
				}
				case "bool" -> {
					if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) {
						return cell -> cell.setBooleanValue(value.equalsIgnoreCase("true"));
					}
					addProblem(element, "Expected 'true' or 'false' but found '" + text + "'");
				}
				case "date" -> {
					Optional<LocalDateTime> dateTime = DateTimes.parse(value);
					if (dateTime.isPresent()) {
						return cell -> cell.setDateTimeValue(dateTime.get());
					}
					addProblem(element, "Not a date-time: '" + text + "'");
				}
				case "empty" -> {
					if (!value.isEmpty()) {
						addProblem(element, "An empty cell cannot have a value: '" + text + "'");
					}
				}
				default -> addProblem(element, "Unknown type: '" + type + "'");
			}
			return cell -> { };
		}

		// ---- 属性と子の要素 ----

		private void checkAttributes(Element element, Set<String> allowed) {
			for (String name : element._attributes.keySet()) {
				if (!allowed.contains(name)) {
					addProblem(element, "Unknown attribute '" + name + "' in <" + element._name + ">");
				}
			}
			String escaped = element._attributes.get("escaped");
			if (escaped != null && allowed.contains("escaped") && !escaped.equals("true") && !escaped.equals("false")) {
				addProblem(element, "'escaped' must be 'true' or 'false': '" + escaped + "'");
			}
		}

		/**
		 * 子の要素のうち、書いてよいものを返します。それ以外の要素と文字は誤りにします。
		 */
		private List<Element> children(Element element, Set<String> allowed) {
			if (!element._text.toString().isBlank()) {
				addProblem(element, "Unexpected text in <" + element._name + ">: '" + element._text.toString().strip() + "'");
			}
			List<Element> children = new ArrayList<>();
			for (Element child : element._children) {
				if (allowed.contains(child._name)) {
					children.add(child);
				} else {
					addProblem(child, unexpected(child, element));
				}
			}
			return children;
		}

		private String unexpected(Element child, Element parent) {
			return "Unexpected <" + child._name + "> in <" + parent._name + ">";
		}

		/**
		 * 必ず書く <code>name</code> を読みます。
		 * @return 名前。誤りがあれば null
		 */
		private String name(Element element, Predicate<String> valid) {
			String name = attribute(element, "name");
			if (name != null && !valid.test(name)) {
				addProblem(element, "Invalid name for <" + element._name + ">: '" + name + "'");
				return null;
			}
			return name;
		}

		private String attribute(Element element, String name) {
			String value = element._attributes.get(name);
			if (value == null) {
				addProblem(element, "Attribute '" + name + "' is required in <" + element._name + ">");
			}
			return value;
		}

		/**
		 * 必ず書く、1以上の整数の属性を読みます。
		 * @return 整数。誤りがあれば 0
		 */
		private int positiveInt(Element element, String name) {
			String text = attribute(element, name);
			if (text == null) {
				return 0;
			}
			Integer number = integer(text);
			if (number == null || number < 1) {
				addProblem(element, "'" + name + "' in <" + element._name + "> must be an integer of 1 or more: '" + text + "'");
				return 0;
			}
			return number;
		}

		private Integer integer(String text) {
			try {
				return Integer.valueOf(text);
			} catch (NumberFormatException e) {
				return null;
			}
		}

		private String label(Element element) {
			return unescape(element, element._attributes.getOrDefault("label", ""));
		}

		private String unescape(Element element, String text) {
			if (!"true".equals(element._attributes.get("escaped"))) {
				return text;
			}
			try {
				return XmlEscapes.unescape(text);
			} catch (IllegalArgumentException e) {
				addProblem(element, e.getMessage());
				return "";
			}
		}

		// ---- 誤り ----

		private void addProblem(Element element, String message) {
			_problems.add(new Problem(element._line, element._column, message));
		}

		private void throwIfProblems() throws XMLReadException {
			if (!_problems.isEmpty()) {
				_problems.sort(Comparator.comparingInt(Problem::line).thenComparingInt(Problem::column));
				throw new XMLReadException(_problems);
			}
		}

	}

}

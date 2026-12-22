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
package com.nissy_ki_chi.picosheet;

import java.util.SortedSet;

import com.nissy_ki_chi.picosheet.internal.FunctionTable;

/**
 * 関数の一覧です(DESIGN.md 2.6、#34)。<br>
 * 関数名は大文字と小文字を区別しません(#6)。関数名は計算するときに探すので、あとから登録しても再計算すれば使えます。<br>
 * このクラスはスレッドセーフではありません。計算している間は、登録や削除をしないでください。
 */
public final class FunctionRegistry {

	private final FunctionTable _table;

	/**
	 * 空の一覧を作ります。
	 */
	public FunctionRegistry() {
		this(new FunctionTable());
	}

	private FunctionRegistry(FunctionTable table) {
		this._table = table;
	}

	/**
	 * 組み込みの関数を登録した一覧を作ります。
	 */
	public static FunctionRegistry withBuiltins() {
		return new FunctionRegistry(FunctionTable.withBuiltins());
	}

	/**
	 * 関数を登録します。同じ名前の関数があれば置き換えます。
	 * @param name 関数名
	 * @param spec 引数の種類とエラーの扱い
	 * @param function 関数
	 * @return この一覧
	 */
	public FunctionRegistry register(String name, FunctionSpec spec, SheetFunction function) {
		_table.register(name, spec, function);
		return this;
	}

	/**
	 * 関数を削除します。登録されていなければ何もしません。
	 * @return この一覧
	 */
	public FunctionRegistry remove(String name) {
		_table.remove(name);
		return this;
	}

	/**
	 * 関数が登録されているかを返します。
	 */
	public boolean contains(String name) {
		return _table.contains(name);
	}

	/**
	 * 登録されている関数名を、大文字にして名前の順で返します。
	 */
	public SortedSet<String> names() {
		return _table.names();
	}

	/**
	 * 同じ関数を登録した、別の一覧を作ります。どちらかを変えても、もう一方は変わりません。
	 */
	public FunctionRegistry copy() {
		return new FunctionRegistry(_table.copy());
	}

	/**
	 * 中身の一覧を返します。計算する側(<code>Calculator</code>)が <code>Evaluator</code> に渡すために使います。
	 */
	FunctionTable table() {
		return _table;
	}

}

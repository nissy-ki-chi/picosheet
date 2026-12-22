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
package com.nissy_ki_chi.picosheet.internal;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;

import com.nissy_ki_chi.picosheet.FunctionSpec;
import com.nissy_ki_chi.picosheet.SheetFunction;

/**
 * 関数の一覧の中身です(DESIGN.md 3.15)。公開の <code>FunctionRegistry</code> はこれを包みます。<br>
 * 遅延評価の関数と、関数を探す処理は、このパッケージの中(<code>BuiltinFunctions</code> と <code>Evaluator</code>)だけで使います。<br>
 * 関数名は大文字と小文字を区別しません(#6)。このクラスはスレッドセーフではありません。
 */
public final class FunctionTable {

	/**
	 * 一覧に入れるものです。ふつうの関数か、遅延評価の関数(組み込みだけ)です。
	 */
	sealed interface Entry {
	}

	record Eager(FunctionSpec spec, SheetFunction function) implements Entry {
	}

	record Lazy(LazyFunction function) implements Entry {
	}

	private final Map<String, Entry> _functions = new HashMap<>();

	/**
	 * 空の一覧を作ります。
	 */
	public FunctionTable() {
	}

	/**
	 * 組み込みの関数を登録した一覧を作ります。
	 */
	public static FunctionTable withBuiltins() {
		FunctionTable table = new FunctionTable();
		BuiltinFunctions.registerTo(table);
		return table;
	}

	/**
	 * 同じ関数を登録した、別の一覧を作ります。
	 */
	public FunctionTable copy() {
		FunctionTable table = new FunctionTable();
		table._functions.putAll(_functions);
		return table;
	}

	/**
	 * 関数を登録します。同じ名前の関数があれば置き換えます。
	 */
	public void register(String name, FunctionSpec spec, SheetFunction function) {
		Objects.requireNonNull(spec, "Spec cannot be null");
		Objects.requireNonNull(function, "Function cannot be null");
		_functions.put(normalize(name), new Eager(spec, function));
	}

	/**
	 * 遅延評価の関数を登録します。同じ名前の関数があれば置き換えます。
	 */
	void registerLazy(String name, LazyFunction function) {
		Objects.requireNonNull(function, "Function cannot be null");
		_functions.put(normalize(name), new Lazy(function));
	}

	/**
	 * 関数を削除します。登録されていなければ何もしません。
	 */
	public void remove(String name) {
		_functions.remove(normalize(name));
	}

	/**
	 * 関数が登録されているかを返します。
	 */
	public boolean contains(String name) {
		return _functions.containsKey(normalize(name));
	}

	/**
	 * 登録されている関数名を、大文字にして名前の順で返します。
	 */
	public SortedSet<String> names() {
		return Collections.unmodifiableSortedSet(new TreeSet<>(_functions.keySet()));
	}

	/**
	 * 関数を探します。登録されていなければ null を返します。
	 */
	Entry find(String name) {
		return _functions.get(normalize(name));
	}

	private static String normalize(String name) {
		Objects.requireNonNull(name, "Function name cannot be null");
		if (name.isEmpty()) {
			throw new IllegalArgumentException("Function name cannot be empty");
		}
		return name.toUpperCase(Locale.ROOT);
	}

}

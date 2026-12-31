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
package com.nissy_ki_chi.picosheet.internal;

import java.util.List;
import java.util.Map;

import com.nissy_ki_chi.picosheet.Book;
import com.nissy_ki_chi.picosheet.Value;

/**
 * <code>io</code> パッケージから、公開していない入力の処理を呼ぶための口です(DESIGN.md 5.14)。<br>
 * 公開 API を増やさないために、<code>Book</code> が処理をここに登録します。
 */
public final class InputAccess {

	/**
	 * 値とテーブルをまとめて入れる処理
	 */
	@FunctionalInterface
	public interface Setter {

		/**
		 * @param book 値を入れるブック
		 * @param values 完全な名前(シート名!セル名)ごとの値
		 * @param tables 丸ごと書いたテーブル。同じテーブルの列が重ならないこと
		 */
		void set(Book book, Map<String, Value> values, List<TableInput> tables);
	}

	private static volatile Setter _setter;

	private InputAccess() {
	}

	/** Book が、読み込まれたときに1回だけ呼びます。 */
	public static void register(Setter setter) {
		_setter = setter;
	}

	/** 登録された処理を返します。Book のオブジェクトがあれば、登録は済んでいます。 */
	public static Setter setter() {
		return _setter;
	}

}

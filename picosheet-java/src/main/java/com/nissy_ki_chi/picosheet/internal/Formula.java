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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.nissy_ki_chi.picosheet.Value;

/**
 * セルの式を表す不変(immutable)のオブジェクトです。<br>
 * 利用者が書いた式の文字列と、それを解析した結果を組にして持ちます。
 * 読めた式は Parsed、読めなかった式は Invalid になります。<br>
 * 式を表示・保存するときは source() を使い、Expr から作り直しません。<br>
 * FormulaParser.makeFormula() で作ります。
 *
 * @author yusuke nishikawa
 *
 */
public sealed interface Formula {

	/**
	 * 利用者が書いた式の文字列を、そのまま返します。
	 * @return 式の文字列(先頭の = は含まない)
	 */
	String source();

	/**
	 * 式の中の参照(セル・グループ・テーブル)を、式に書かれた順に返します。
	 * 同じ参照が何度も書かれていれば、その回数だけ返します。解析できなかった式では空のリストを返します。
	 * @return 参照の Expr(Expr.Reference、Expr.GroupReference、Expr.TableReference)のリスト
	 */
	default List<Expr> references() {
		if (!(this instanceof Parsed parsed)) {
			return Collections.emptyList();
		}
		List<Expr> references = new ArrayList<>();
		collectReferences(parsed.expr(), references, false);
		return Collections.unmodifiableList(references);
	}

	/**
	 * references() に、削除されたセルへの参照(#REF!)も加えて、式に書かれた順に返します。
	 * @return 参照の Expr のリスト。削除されたセルへの参照は Expr.Literal
	 */
	default List<Expr> referencesAndDeleted() {
		if (!(this instanceof Parsed parsed)) {
			return Collections.emptyList();
		}
		List<Expr> references = new ArrayList<>();
		collectReferences(parsed.expr(), references, true);
		return Collections.unmodifiableList(references);
	}

	/**
	 * 参照の、式に書かれた文字列を返します。
	 * @param reference references() が返す Expr
	 */
	static String nameOf(Expr reference) {
		return switch (reference) {
			case Expr.Reference cell -> cell.reference();
			case Expr.GroupReference group -> group.groupReference();
			case Expr.TableReference table -> table.tableReference();
			default -> throw new AssertionError("Not a reference: " + reference);
		};
	}

	private static void collectReferences(Expr expr, List<Expr> references, boolean withDeleted) {
		switch (expr) {
			case Expr.Reference reference -> references.add(reference);
			case Expr.GroupReference group -> references.add(group);
			case Expr.TableReference table -> references.add(table);
			case Expr.Literal literal -> {
				// エラー値のリテラルは #REF! だけ
				if (withDeleted && literal.value() instanceof Value.Error) {
					references.add(literal);
				}
			}
			case Expr.Unary unary -> collectReferences(unary.operand(), references, withDeleted);
			case Expr.Binary binary -> {
				collectReferences(binary.leftOperand(), references, withDeleted);
				collectReferences(binary.rightOperand(), references, withDeleted);
			}
			case Expr.Function function -> {
				for (Expr argument : function.arguments()) {
					collectReferences(argument, references, withDeleted);
				}
			}
		}
	}

	/**
	 * 解析できた式
	 * @param source 利用者が書いた式の文字列
	 * @param expr 式の構文木の根
	 */
	record Parsed(String source, Expr expr) implements Formula {
		public Parsed {
			Objects.requireNonNull(source, "Source cannot be null");
			Objects.requireNonNull(expr, "Expr cannot be null");
		}
	}

	/**
	 * 解析できなかった式
	 * @param source 利用者が書いた式の文字列
	 * @param position 誤りのある、元の式の中の位置(0始まり)。分からない場合は-1
	 * @param message 誤りの説明
	 */
	record Invalid(String source, int position, String message) implements Formula {
		public Invalid {
			Objects.requireNonNull(source, "Source cannot be null");
		}
	}

}

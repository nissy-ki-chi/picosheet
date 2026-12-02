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
package com.nissy_ki_chi.picosheet.core;

import java.math.BigDecimal;

import com.nissy_ki_chi.picosheet.core.Element.ElementType;
import com.nissy_ki_chi.picosheet.core.Element.ErrorType;
import com.nissy_ki_chi.picosheet.core.Value.ErrorKind;

/**
 * セルの値の Element と、Evaluator が扱う Value を変換します。<br>
 * セルの値を Value にするまでの間だけ使う、移行のためのクラスです。セルが Value を持つようになったら削除します。
 *
 * @author yusuke nishikawa
 *
 */
final class ElementValues {

	private ElementValues() {
	}

	/**
	 * セルの値の Element を Value にします。<br>
	 * Value に対応する種類のない INVALID_PARAMETER のエラーは、WRONG_VALUE にします。
	 * @param element セルの値(値の種類の Element)
	 * @return 値
	 */
	static Value toValue(Element element) {
		return switch (element.getType()) {
			case EMPTY -> new Value.Empty();
			case NUMBER -> new Value.Numeric(element.getNumber());
			case STRING -> new Value.Text(element.getString());
			case BOOLEAN -> new Value.Bool(element.getBoolean());
			// Element は日時を、デフォルトのタイムゾーンで調整したミリ秒で持つ。調整したまま写す
			case DATE -> new Value.Date(new java.util.Date((Long) element.getValue()));
			case ERROR -> new Value.Error(toErrorKind(element.getErrorType()));
			default -> throw new IllegalArgumentException("Not a value element: " + element);
		};
	}

	/**
	 * Value をセルの値の Element にします。
	 * @param value 値
	 * @return セルの値の Element
	 */
	static Element toElement(Value value) {
		return switch (value) {
			case Value.Empty empty -> Element.newElement(ElementType.EMPTY);
			case Value.Numeric(BigDecimal number) -> Element.newElement(ElementType.NUMBER, number);
			case Value.Text(String text) -> Element.newElement(ElementType.STRING, text);
			case Value.Bool(Boolean bool) -> Element.newElement(ElementType.BOOLEAN, bool);
			case Value.Date(java.util.Date date) -> Element.newElement(ElementType.DATE, date.getTime());
			case Value.Error(ErrorKind kind) -> Element.newElement(ElementType.ERROR, toErrorType(kind));
		};
	}

	static ErrorKind toErrorKind(ErrorType type) {
		return switch (type) {
			case DIVIDE_BY_ZERO -> ErrorKind.DIVIDE_BY_ZERO;
			case WRONG_VALUE, INVALID_PARAMETER -> ErrorKind.WRONG_VALUE;
			case INVALID_FORMULA -> ErrorKind.INVALID_FORMULA;
			case INVALID_REFERENCES -> ErrorKind.INVALID_REFERENCE;
			case UNRECOGNIZED_NAME -> ErrorKind.UNRECOGNIZED_NAME;
			case INVALID_NUMBER -> ErrorKind.INVALID_NUMBER;
			case NOT_AVAILABLE_VALUE -> ErrorKind.NOT_AVAILABLE;
			case CIRCULAR_REFERENCE -> ErrorKind.CIRCULAR_REFERENCE;
		};
	}

	static ErrorType toErrorType(ErrorKind kind) {
		return switch (kind) {
			case DIVIDE_BY_ZERO -> ErrorType.DIVIDE_BY_ZERO;
			case WRONG_VALUE -> ErrorType.WRONG_VALUE;
			case INVALID_REFERENCE -> ErrorType.INVALID_REFERENCES;
			case UNRECOGNIZED_NAME -> ErrorType.UNRECOGNIZED_NAME;
			case INVALID_NUMBER -> ErrorType.INVALID_NUMBER;
			case NOT_AVAILABLE -> ErrorType.NOT_AVAILABLE_VALUE;
			case CIRCULAR_REFERENCE -> ErrorType.CIRCULAR_REFERENCE;
			case INVALID_FORMULA -> ErrorType.INVALID_FORMULA;
		};
	}

}

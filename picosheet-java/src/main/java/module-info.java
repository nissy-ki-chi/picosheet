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
 * Picosheet のモジュールです(DESIGN.md 3.15、3.16)。<br>
 * 公開するのは <code>com.nissy_ki_chi.picosheet</code>(ブック・シート・セル・値・関数)と
 * <code>com.nissy_ki_chi.picosheet.io</code>(読み書き)だけです。
 * <code>com.nissy_ki_chi.picosheet.internal</code> と、コマンド <code>psheet</code> の
 * <code>com.nissy_ki_chi.picosheet.cli</code>(DESIGN.md 6)は公開しません。
 */
module com.nissy_ki_chi.picosheet {

	// XMLReader の中だけで使う
	requires java.xml;

	exports com.nissy_ki_chi.picosheet;
	exports com.nissy_ki_chi.picosheet.io;
}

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
package com.nissy_ki_chi.picosheet.cli;

import java.io.BufferedOutputStream;
import java.io.Console;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * コマンド <code>psheet</code> の入り口です(DESIGN.md 6)。中身は {@link PsheetCommand} にあります。<br>
 * 捕まえていない例外は、そのまま JVM に任せます。スタックトレースが標準エラーに出て、終了コードは 1 になります。
 */
public final class Main {

	private Main() {
	}

	/**
	 * コマンドを実行し、終了コードを返して JVM を終わらせます。
	 * @param args コマンドの引数
	 */
	public static void main(String[] args) {
		boolean terminal = isTerminal();
		PrintStream out = stream(FileDescriptor.out, terminal ? System.getProperty("stdout.encoding") : null);
		PrintStream err = stream(FileDescriptor.err, terminal ? System.getProperty("stderr.encoding") : null);
		int status = PsheetCommand.run(List.of(args), System.in, out, err);
		out.flush();
		err.flush();
		System.exit(status);
	}

	/**
	 * @param encoding ターミナルの文字コード。null なら UTF-8
	 */
	private static PrintStream stream(FileDescriptor descriptor, String encoding) {
		Charset charset = encoding != null && Charset.isSupported(encoding) ? Charset.forName(encoding) : StandardCharsets.UTF_8;
		return new PrintStream(new BufferedOutputStream(new FileOutputStream(descriptor)), false, charset);
	}

	/**
	 * 標準入力と標準出力の両方がターミナルにつながっているかを調べます。<br>
	 * 片方だけがつながっていることは、Java の標準の機能では分からないので、false になります。
	 */
	private static boolean isTerminal() {
		Console console = System.console();
		if (console == null) {
			return false;
		}
		try {
			// Java 22 からは、つながっていなくても Console が返ることがあり、isTerminal() で確かめる。21 にはこのメソッドがない
			return (Boolean) Console.class.getMethod("isTerminal").invoke(console);
		} catch (ReflectiveOperationException e) {
			return true;
		}
	}

}

# Picosheet TODO

まだ直していない不具合と、検討中の仕様をまとめた一覧です。人もAIも参照します。

## 使い方
- 新しく問題を見つけたら、表に1行追加してください。「再現例」には、式やコードを動かせる形で書きます。
- 直したら、その行を表から消し、「対応済み」に1行で残します（コミットのハッシュがあれば一緒に書きます）。
- 番号は付け直しません。新しい項目には、使われていない次の番号を付けます。
- 「種類」の意味は次のとおりです。
  - **不具合**：例外が出る、結果が明らかにおかしい
  - **仕様**：意図した動作か要検討、またはExcelと違う
  - **機能**：まだない機能
  - **設計**：作り直しが必要な、公開APIや内部の作りの問題
- 特に記載がないものは、このリポジトリのソース（0.2.0-SNAPSHOT。2026-11-15に全項目を再確認）で実際に動かして確認しています。2026-12-06 に、不具合と仕様の項目のうち再現例のあるものを、もう一度動かして確かめました。

## 未対応

### 例外が発生するもの（呼び出し側の処理まで止まる）
| # | 種類 | 内容 | 再現例 | 関係する箇所 |
|---|---|---|---|---|

### 結果が間違っている、または書いた式が通らないもの
| # | 種類 | 内容 | 再現例 | 関係する箇所 |
|---|---|---|---|---|

### 作りの問題・足りない機能
| # | 種類 | 内容 | 関係する箇所 |
|---|---|---|---|
| 45 | 仕様 | 別のシートのセルをグループに入れられない。テキスト形式では書けると決めた（DESIGN.md 5.4）が、今は誤りにしている | `Group.addCell`、`TextReader` |
| 20 | 機能 | よく使う関数は作った（2026-12-27 に7個、2026-12-31 に `SUMIF`・`VLOOKUP`・`DATE` など15個）。残りの候補は `SUMIFS`・`COUNTIFS`、`XLOOKUP`、`HOUR` など時刻の部分、`LEFT`・`LEN` など文字列の関数。[EXCEL_COMPATIBILITY.md](EXCEL_COMPATIBILITY.md) の方針に従い、必要になったものから足す | `BuiltinFunctions`、`LookupFunctions` |
| 23 | 仕様 | 桁の大きい数を `getValueString()` で取り出すと、指数表記になる。`&` で文字列にしたとき（1.2 の「数値を文字列にしたとき」）と形が違う（2026-12-06 に再確認） | `setNumberValue(new BigDecimal("1234567890123456789"))` → `"1.234567890123457E+18"`（桁も16桁に丸められている）。`10^20` → `"1.000000000000000E+20"`（`10^20&""` は `"100000000000000000000"`） | `Cell.getValueString`、`Cell.setNumberValue` |
| 41 | 機能 | 書式（表示の形）の機能がない。日時はいつも `2026-05-10T00:00:00.000` の形になり、`DD-MM-YYYY` などで表示したり読んだりできない | DESIGN.md 4.7 |

### 設計の見直し（0.2.0で作り直す）
0.2.0 はまだ公開していないので、公開APIの互換は保たずに作り直します（2026-11-15に決定）。式の解析（`FormulaParser`）と、依存関係の追跡（`Resolver` の参照の表と、「計算必要」の印を付けてから必要なセルを計算する仕組み）は残します。
決めた方針の詳細と理由は [DESIGN.md](DESIGN.md) に書きます。
ここの項目は、ソースを読んで確認したものです。#31 のメモリの件と #32 は、実際に動かして確認しています。上の不具合のうち、作り直しで解消するか形が変わるものは「関係する項目」に書いています。不具合を直すのは、関係する設計を決めてからにします。

| # | 種類 | 内容 | 方針の案 | 関係する箇所 | 関係する項目 |
|---|---|---|---|---|---|
| 31 | 設計 | スレッド安全でない。`ConcurrentBookWrapper` は API を手で包み直したもの（約500行）で、保守が大変（2026-12-06：`Element` の全体共通のキャッシュと、static で共有していた `SimpleDateFormat` は、`Element` と一緒に消えた） | static な可変の状態をなくし、「1つのブックは1つのスレッドで使う」ことを基本にする。値は不変にする。並行して使うための仕組みは、そのあとで決める | `ConcurrentBookWrapper`（シート名のないセル名を、`Resolver` の「今のシート」から探している。2026-12-13：#31 まで対応しない） | |

## 対応済み
- 自分の説明でエラーを出す方法がない問題（旧 #60、2027-01-02。DESIGN.md 3.29）。関数 `ERROR("説明")` と、エラーの種類 `USER_ERROR` を作った（`BuiltinFunctionsTest`）
  - 長いエラーの説明が、1回の再計算で作る文字列の上限に数えられていなかったのも直した（`BookLimitsTest`）
- `psheet guide` に、黙って間違った答えになる使い方の注意がない問題（旧 #59、2027-01-02。DESIGN.md 6.10）。時刻の差の誤差、空のセル、検索のワイルドカード、入力を検査する例を足した（`PsheetCommandTest`）
- `.psheet` の書き方と使える関数を、コマンドから知る方法がない問題（旧 #57、2027-01-02。DESIGN.md 6.9）。`psheet guide` を作った（`guide.txt`、`PsheetCommandTest`）
- 直し方が伝わらない誤りの説明（旧 #58、2027-01-02。DESIGN.md 5.15）。`SUM(t#C2)` には正しい範囲の書き方を、式の入ったセルに値を入れたときにはその式を知らせる（`TextReaderTest`）
  - `8%` のように `%` の付いた数値を、値として読むようにした（DESIGN.md 5.5）。前は式だったので、入力に書けず、定義に `0%` と書いたセルにも入力できなかった
- コマンドラインから使えない問題（旧 #56、2027-01-02。DESIGN.md 6）。定義を計算して JSON を出す `psheet calc` と、定義の誤りを確かめる `psheet check` を作った（`PsheetCommand`、`PsheetCommandTest`）
  - 今は `java -jar` で動かす。`psheet` という名前で起動する方法は、使ってみてから決める
- セルの数や計算の量に上限がなく、小さな定義や入力でメモリや時間を使い切れる問題（旧 #40 の2つ目、2027-01-01。DESIGN.md 3.28）。セルの数・1回の再計算で読むセルの数・作る文字列の長さに上限を付け、ブックごとに変えられるようにした（`BookLimits`、`LimitExceededException`、`BookLimitsTest`）
  - 式は8,192文字、入れ子100段、木の深さ500段まで。循環参照の説明に書く名前は10個まで
- 大きな範囲を参照する式が多いと、メモリを使い切る問題（旧 #40 の一部、2027-01-01。DESIGN.md 3.27）。1000行5列の表を1000個の `VLOOKUP` で引くと約720MB になっていた。範囲とグループの参照を、セルに展開せず1件として登録するようにした（`RangeIndex`、`RangeIndexTest`）。約5MB になった
- 値がどのセルから計算されたかをたどれない問題（旧 #40 の1つ目、2027-01-01。DESIGN.md 3.26）。`Cell.getReferences()` と `JsonWriter.writeTrace` を作った。計算で読まなかった参照も区別する（`Reference`、`ReferenceTest`）
- `Sheet.getCells()` と `getCellNames()` にテーブルの中のセルが含まれない問題（旧 #28、2027-01-01。DESIGN.md 3.26）。含めるようにし、名前の順の `List` にした。`cellExists` もテーブルの中のセルを調べる（`ReferenceTest`）
- `Range.getColArray` が1列右の列を返す不具合（旧 #54、2027-01-01）。最後の列を指定すると、範囲の外の列を返すか例外になっていた（`RangeTest`）
- `Group.getCells()` で返したものを変えると、再計算されないままグループの中身が変わる不具合（旧 #55、2027-01-01）。変更できないビューを返すようにした（`GroupTest`）
- 入力ファイル（`readValues`）でテーブルの値を丸ごと書けず、定義より多い行も入れられない問題（旧 #53、2027-01-01。DESIGN.md 5.14）。`t#R1C1:RxC7 = ...` と書けるようにし、足りない行は最後の行の式を写して足す（`TextReader`、`ValueSetter`、`TableInputTest`）
- テーブルの中の式で、「同じ行」や「1つ上の行」を指せない問題（旧 #52、2027-01-01。DESIGN.md 3.25）。`RC3`、`R[-1]C3`、`SUM(R1C3:RC3)` を使えるようにし、行と列の挿入・削除でも同じセルを指し続ける（`RelativeAddress`、`RelativeReferenceTest`）
- テキスト形式の数値に、見やすさのためのカンマを入れられない問題（旧 #51、2027-01-01。DESIGN.md 5.5）。値だけを書く場所で、数字の間のどこにでも入れられるようにした（`TextReader`、`TextReaderTest`）
- 1つの式で時間やメモリを使い切れる問題（旧 #50、2026-12-31。DESIGN.md 3.24）。数値は整数の部分も小数点以下も1万桁、計算で作る文字列は32,767文字、シートの有効桁数は1000桁までにした（`Limits`、`LimitsTest`）
  - `^` だけでなく、掛け算や `&` の繰り返し、`MOD(10^100000000,3)`、`10^999999999&""`（既定の16桁でも `OutOfMemoryError` になっていた）も止まる
  - 軽い計算を大量のセルで行うものは防げない。セルの数などの上限は、旧 #40 で付けた（DESIGN.md 3.28）
- `^` の指数が整数でないと、`double` で計算して精度が落ちる問題（旧 #18、2026-12-31。DESIGN.md 3.23）。指数・対数を `BigDecimal` で計算する `Powers` を作った（`PowersTest`、`EvaluatorTest`）
  - `64^(1/3)` は 4、`(-8)^(1/3)` は -2 になる（Excel と同じ）。`double` の範囲を超える値も計算できる
  - 有効桁数が0のときは、`2^0.5` と `3^-1` を `INVALID_NUMBER` にした（`SQRT(2)`、`1/3` と同じ）
- シートの改名と削除のあと、そのシートを参照する式が古い値のまま残る不具合（2026-12-31。DESIGN.md 3.22）。参照を登録し直して再計算するようにした（`BookTest`）。改名したシートの中の式が再計算されなくなる、同じ名前に改名するとシートが消える、`Sheet.setName` を呼ぶとブックの一覧とずれる、という不具合も直した
  - シートとセルの改名（`Book.renameSheet`、`Sheet.renameCell`）で、Excel と同じように、式の中の名前も書き換えるようにした（`BookTest`、`SheetTest`）
- XML で保存したブックが、そのままには戻らない問題（旧 #47、旧 #42、2026-12-31。DESIGN.md 5.13）。`XMLWriter` と `XMLReader` を作り直した（`XMLWriterTest`、`XMLReaderTest`）
  - ラベル、丸め方の `UNNECESSARY`、有効桁数より桁の多い数値、`\r` と制御文字も元に戻る。`XMLReader` に関数の一覧を渡せる
  - グループかテーブルが1つのシートに2つ以上あると書き出せない、`roundingMode` を省くと読めない、DTD で外部のファイルを読み込む、という不具合も直った
  - 誤りは、行と桁を付けて `XMLReadException` でまとめて知らせる。`XMLWriter.write` は `Document` ではなく文字列を返す
  - `XMLReaderTest_input2.xml` の行と列の番号を、1 から始まる形に直した（旧 #42）
- 行と列の挿入・削除での参照の扱い（旧 #49、2026-12-31。DESIGN.md 3.21）。Excel と同じように、式の中の参照を書き換えるようにした
  - `Table.deleteRow`・`deleteColumn` を作った。消えたセルへの参照は `#REF!` になる
  - `insertColumn` で最後の列の前に挿入できない問題を直した
  - グループの中のセルの名前が変わると、再計算されなかったり、別のセルと取り違えたりする問題を直した
  - シートからセルを消してもグループに残り、参照していた式も再計算されない問題を直した
  - `Group.removeCell`・`removeCells` の名前を `deleteCell`・`deleteCells` に変えた
- テーブルの行の不具合（旧 #7、2026-12-31。DESIGN.md 3.20）。行の持ち方を `RowsChunk` から `ArrayList` に変えた。次の不具合が直った
  - `addRow()` で足した行ができない。21行以上のテーブルに空の行が20行増え、40行以上では21行目からあとの行が使えない（`TableTest.testRowSizes`）
  - `addColumn()` で足した最後の列のセルが `null` になる。`insertRow()` が例外になることがある
  - テーブルを作る・行や列を足す・消すときに、テーブルを参照している式が再計算されない
  - `deleteTable(String)` でテーブルが消えない
- `SUM` と `AVERAGE` が範囲の中の日時を無視することの検討（旧 #48、2026-12-27）。日時の合計にはほとんど意味がないので、今の動きを仕様とした（EXCEL_COMPATIBILITY.md 1.2、2.1）
- AIエージェントが計算の道具として使うための入出力がなかった問題（旧 #39、旧 #5、旧 #8。DESIGN.md 5章）。定義の読み込み `TextReader`（2026-12-23）、入力値だけの読み込み `readValues` と結果を JSON にする `JsonWriter`（2026-12-26）、定義の書き出し `TextWriter`（2026-12-27）を作った（`TextReaderTest`、`JsonWriterTest`、`TextWriterTest`）
- 値を1つ入れるたびに再計算し、止める手段がブック全体のフラグしかなかった問題（旧 #32、2026-12-24。DESIGN.md 3.19）。`Book.setValues(Map)` と `Sheet.setValues(Map)` を作り、すでにあるセルに値をまとめて入れて、依存するセルだけを1回で再計算するようにした。誤りが1つでもあれば何も変えず、`InvalidValuesException` ですべて知らせる（`SetValuesTest`）
- セルを空にしても、そのセルを参照しているセルが再計算されない不具合（旧 #46、2026-12-23）。`setValue("")` でセルのタイプが残る不具合も直した（`CellTest.testEmptyValueRecalculates`、`testEmptyValueOnFormulaCell`）
- セルやシートを中身で比べていた問題（旧 #36、2026-12-23）。`Cell`・`Sheet`・`Group` の `equals`/`hashCode` の上書きをなくし、同じオブジェクトかどうかで比べるようにした（DESIGN.md 3.18）。名前のハッシュ値が同じで中身も同じセル（`Aa` と `BB` など）の片方が再計算されない不具合も直った（`CalculatorTest.testCellsWithSameNameHash`）
- テーブルの中の式が間違った値になる不具合3つ（2026-12-23。DESIGN.md 5.11）
  - 最初のシートでないとき、シート名のない参照が最初のシートのセルを読む（`TableTest.testFormulaInTableOnSecondSheet`）
  - `R1C1` とだけ書いた参照先を変えても再計算されない（`TableTest.testRecalcByAddressInSameTable`）
  - `recalcEnable()` で計算されない（`TableTest.testRecalcEnableCalculatesTableCells`）
- `TextLoader` の `begincell`～`endcell`（と `begintable`～`endtable`）の中に空行やコメント行があると `IllegalStateException` になる不具合（旧 #5。読み飛ばすようにした。`名前=値` の形でない行は `PicosheetException` にした。`TextLoaderTest.testBlankAndCommentLinesInCellsAndTables`、`testInvalidCellLine`）
- 最初のシートを消すと、そのあと別のシートを消すときに `NullPointerException` になる不具合（旧 #44。`Book.deleteSheet` で、デフォルトシートを名前ではなく同じオブジェクトかどうかで比べるようにした。`BookTest.testDeleteFirstSheetThenAnother`）
- 数値を `String` で渡す必要があり、`setValue(String)` だけが型を推測していた問題（旧 #37。DESIGN.md 3.17）。`setNumberValue` は `BigDecimal`・`long`・`double` を受け取り、`String` 版はなくした。`setStringValue` は `setTextValue` にした。`setValue(String)` は `TRUE`・`FALSE` も論理値として読む
- `Group.addCell(String)` が、グループのあるシートではなくデフォルトシート（最初のシート）からセルを探す不具合（旧 #29。グループのシートから探すようにした。`GroupTest.testAddCellByNameOnSecondSheet`）
- `module-info.java` を作り、公開の2つのパッケージ（`com.nissy_ki_chi.picosheet`、`...io`）だけを `exports` した（旧 #43。DESIGN.md 3.16）。モジュールパスでは `internal` が使えないことを確かめた。マニフェストの `Automatic-Module-Name` は消した
- 公開するパッケージと内部のパッケージを分けた（旧 #30、旧 #38、旧 #22。DESIGN.md 3.15）。`core` を `com.nissy_ki_chi.picosheet`（公開）と `...internal`（式の解析と計算）に分け、`util` を `...io` にした。`Resolver`・`Calculator`・`Row`・`RowsChunk` は公開のパッケージの中でパッケージプライベートにし、`Book.getResolver()` もパッケージの中だけにした（代わりに `Book.getCell("シート名!セル名")`）。jar のマニフェストに `Automatic-Module-Name` を書いた。`module-info` は旧 #43 で作った
  - 試作のクラス（`HogeShell`、`HogeCacheShell`）と作りかけのラッパー（`Elastic*`）を、テストと一緒に消した（旧 #38、旧 #22）
  - `TextLoader` でシートを2つ以上書いても、セルがすべて最初のシートに入る（旧 #8。読み込んでいるシートにセルとテーブルを作るようにした。`TextLoaderTest.testLoadMultipleSheets`）
- エラーの伝え方を決め、作った（旧 #35。DESIGN.md 3.14）。式の中で起きたことはすべてエラー値になり、エラー値は元のセル・理由・式の中の位置を持つ。登録した関数が例外を投げたり `null` を返したりしたときは `WRONG_VALUE` にし、セルが「計算中」のまま残ることもなくなった。セルの状態 `ERROR` と、使われていなかった `CircularReferenceException` は消した。`ErrorValueTest` で確かめている。あわせて次の2件が直った。
  - テーブル参照の行番号・列番号に0を使うと、エラー値ではなく例外になる（旧 #1。`t#R0C1+1`・`SUM(t#RxC0)`・`SUM(t#R3Cx)` は `INVALID_REFERENCE`）
  - `getErrorCells()` と `containsErrorCell()` に、0除算・参照切れ・循環参照のセルが含まれない（旧 #13。呼ばれたときに全セル（テーブルの中も含む）を調べるようにした。`getErrorCells()` は `List<Cell>` を返す。`Book` にも同じメソッドを足し、元のセルだけを返す `getErrorOriginCells()` を足した）
- 2026-12-06 に、未対応の不具合の再現例をすべて動かし直した。式の計算を `Evaluator`（AST）と `BuiltinFunctions` に移したことで、次の9件が直っていた（f2d62f6 から ec84bb7 までの作り直し）。どれもテストで確かめている。
  - `AVERAGE` に数値が1つもないと0で割ってしまう（旧 #2。Excel と同じく `#DIV/0!` になる）
  - 真偽値に単項の `-` を付けると例外になる（旧 #4。`-true` は -1）
  - `INVALID_FORMULA` のセルがあると `setMathContext` で例外になる（旧 #27。`SheetTest.testMathContextWithInvalidFormula`）
  - 関数名を大文字で書かないと認識されない（旧 #6。`FunctionRegistry` は大文字と小文字を区別しない）
  - エラー値が表に出ないまま計算が進む（旧 #11。`SUM(1/0, 2)`・`IF(1/0>1, 1, 2)` は `#DIV/0!`）
  - 最初に起きたエラーの種類が分からなくなる（旧 #12。`1/0+1` は `#DIV/0!`）
  - `*` `/` `^` が同じ優先順位になっている（旧 #14。`2*3^2` は 18）
  - 文字列リテラルを比較に使えない（旧 #15。`"a"="a"` は `TRUE`）
  - 空のセルを0と比較すると等しくならない（旧 #17。`empty=0`・`empty=""` は `TRUE`）
- 関数をクラス名の文字列とリフレクションで登録し、`Book` と `Calculator` が別々の関数の一覧を持っていた問題（旧 #34。ブックごとの `FunctionRegistry` にした（DESIGN.md 2.6、3.9）。古い `function` パッケージ・`Function`・`FunctionFactory`・`BuiltinFunctionsConstants` は 2026-12-06 に削除。DESIGN.md 3.13）
- 自分で作った関数を実行時に登録する公開APIがなかった問題（旧 #21。`Book.getFunctions().register(...)` で登録できる。DESIGN.md 3.9）
- 日付を `java.util.Date` で扱い、タイムゾーンのずれを手で足し引きしていた問題（旧 #33。`Value.DateTime(LocalDateTime)` にし、タイムゾーンは持たない。DESIGN.md 3.12）
- 文字列どうしの大小比較と、日付どうしの比較が常に false になる問題（旧 #16。`Evaluator` で、文字列は大文字と小文字を区別せずに、日時は時間の順で比べる。DESIGN.md 1.2、3.12）
- 長くつながった式で `StackOverflowError` になる不具合（#32 の一部。`c1`=`c0+1`、`c2`=`c1+1`、… と5000個つなぐと発生していた。再計算を Kahn の順と自分で持つスタックにして、セルの間の再帰をなくした。DESIGN.md 3.10）
- 別シートのグループを参照すると例外になる不具合（旧 #3。原因は `Resolver.getCellsFromGroup` ではなく `Resolver.registGroupReferences` で、式のあるセルのシートからグループを探していた）
- 別シートのテーブルを参照できない不具合（旧 #9。`FormulaParser` のパターンの順番に加え、`Calculator.getReferencesCell` と `Resolver.registTableReferences` も別シートのテーブルに対応させた）
- `true` や `false` で始まる名前のセルを参照できない不具合（旧 #10。あわせて、真偽値のリテラルが大文字と小文字を区別していたのを Excel と同じく区別しないようにした）
- テストが `AllTests` のスイート経由でしか実行されず、登録されていないテストクラスが実行されていなかった問題（旧 #24。名前が `Test` で終わるクラスをすべて実行するように変更し、`AllTests` を削除）
- `SimpleWriterTest.testRead` が `testWrite` の出力したファイルに依存していた問題（旧 #25。それぞれのテストが一時ファイルに書き出してから読むように変更）
- ソースのヘッダーが「JPicosheet」の名前と LGPL 2.1 のままだった問題（旧 #26。全ソースを Apache License 2.0 のヘッダーに変更し、`pom.xml` にライセンスを記載）
- ライブラリ本体が JUnit を `import` していて、JUnit がないとコンパイルできない不具合（旧 #19、Maven への移行時に修正）
- XML保存で、テーブルの最後の行と列が欠ける不具合（dfa5a47）
- `AVERAGE` にグループやテーブルを渡すと例外になる不具合（0.1.4）
- 真偽値のセルで `getValueString()` が `""` を返す不具合（0.1.4）
- グループやテーブルの中のエラーが、集計の結果に反映されない不具合（0.1.4）
- エラーの種類の名前の綴り間違い（`CIRCULER_REFERENCE` を `CIRCULAR_REFERENCE` に修正、0.1.4）

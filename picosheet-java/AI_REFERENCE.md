# Picosheet リファレンス（AI向け）

JavaのコードからPicosheetを使う計算処理を書くときの資料です。
式の書き方や計算のルールは、できるだけ Excel と同じにしています（[DESIGN.md](DESIGN.md) の 1.2）。この資料では、**Excel と違う点**と、**まだ残っている不具合**を中心にまとめています。
各項目は、このリポジトリのソース（0.2.0-SNAPSHOT、ブランチ `rewrite-value-expr` の作り直しのあと）を実際に動かして確かめています（2026-12-06、JDK 25）。

不具合の詳しい内容と再現例は [TODO.md](TODO.md) にあります。本文の「(#1)」などは TODO.md の番号です。不具合が直ったら、この資料も合わせて直してください。

使うパッケージは `com.nissy_ki_chi.picosheet`（ブック・シート・セル・値・関数）と `com.nissy_ki_chi.picosheet.io`（読み書き）だけです。`com.nissy_ki_chi.picosheet.internal` は公開 API ではないので、`public` なクラスがあっても使わないでください（DESIGN.md 3.15）。モジュールとして使う場合は、`module-info.java` に `requires com.nissy_ki_chi.picosheet;` と書きます（`internal` はモジュールの外から使えません。DESIGN.md 3.16）。

---

## 1. 最小の例

```java
import com.nissy_ki_chi.picosheet.*;

Book book = new Book("quote");            // ブック名は英字か _ で始まる英数字と _
Sheet s = book.addSheet("main");          // 最初に追加したシートが「デフォルトシート」になる

s.addCell("price").setNumberValue(1200);   // 中身は BigDecimal。BigDecimal・long・double を渡せる
s.addCell("qty").setNumberValue(3);
Cell total = s.addCell("total").setFormula("price * qty");   // 先頭の "=" はあってもなくてもよい

total.getValue().asNumber();              // BigDecimal 3600
s.getCell("qty").setNumberValue(5);       // 参照しているセルは自動で再計算される
total.getValue().asNumber();              // BigDecimal 6000
```

- Mavenで使う場合の座標は `com.nissy-ki-chi:picosheet:0.2.0-SNAPSHOT` です（まだ公開していないので、`mvnw.cmd install` でローカルに入れて使います）。Java 21 以降で動きます。
- `addCell` は、同じ名前のセルがすでにあればそのセルを返します（新しく作り直しません）。
- 値は、型ごとのメソッドで入れます：`setNumberValue`（`BigDecimal`・`long`・`double`）、`setTextValue`、`setBooleanValue`、`setDateValue`、`setDateTimeValue`、`setFormula`、`setEmptyValue`。
  - `double` は `BigDecimal.valueOf` で変換します（`0.1` は `0.1` になる）。`NaN` と無限大は `IllegalArgumentException` です。
  - `setValue(String)` は文字列から型を推測します。空なら空、数値として読めれば数値、`=` で始まれば式、`TRUE`・`FALSE`（大文字と小文字は区別しない）なら論理値、7章の形なら日時、それ以外は文字列です。型が分かっているときは、型ごとのメソッドを使ってください。
- セルを定義する順番は自由です。まだ存在しないセルを参照すると、その式はいったん `INVALID_REFERENCE` のエラーになりますが、参照先のセルを作って値を入れた時点で再計算されます。

---

## 2. 名前の付け方

| 種類 | 書き方 | 例 | 備考 |
|---|---|---|---|
| セル | `[a-zA-Z_][a-zA-Z0-9_]*` | `unitPrice` | **大文字と小文字は区別される**（`Abc` と `abc` は別のセル） |
| グループ | 名前の最後に `@` | `east@` | 作るとき・参照するとき、どちらも `@` を付ける |
| テーブル | 名前の最後に `#` | `sales#` | 作るとき・参照するとき、どちらも `#` を付ける |
| テーブル内のセル | `テーブル名#R行C列` | `sales#R1C2` | **番号は1から始まる**（Excelと同じく `R1C1` が左上）。`R`/`C` は**大文字のみ** |
| 別シートのもの | `シート名!名前` | `other!x`、`other!t#R1C1`、`SUM(other!g@)` | セル・グループ・テーブルのどれでも参照できる |

### テーブルの中の相対参照
テーブルの中のセルの式では、**行を相対的に指せます**（Excel の R1C1 形式と同じ）。同じ式を、どの行にもそのまま書けます。
- `RC3` は同じ行の3列目、`R[-1]C3` は1つ上の行、`R[2]C3` は2つ下の行。`t#RC3` のようにテーブル名を付けても、ほかのテーブル（`u#RC3`）を指しても使えます。
- 範囲の端にも書けます。1行目からこの行までの累計は `SUM(R1C3:RC3)`、ほかのテーブルの同じ行の全列は `u#RCx`。名前のない `R1C3:RC3` のような範囲は、そのテーブルを指します（`RCx` や `RxC3` だけのものは、テーブル名が要ります）。
- 列は相対的に指せません（`RC[-1]` は使えない）。
- テーブルの外（1行目の `R[-1]C3` など）は `INVALID_REFERENCE` です。`TextReader` では読み込みの誤りになります。
- テーブルの外のセルには行がないので、`t#RC3` や `R[-1]C3` は `INVALID_FORMULA` です。名前だけの `RC3` は、テーブルの外では `RC3` という名前のセルを指します。

### やってはいけないこと
- **テーブルの番号は1から**。`t#R0C1`・`SUM(t#RxC0)` や、範囲より大きい番号（3行のテーブルで `t#R4C1`）は `INVALID_REFERENCE` のエラー値になります。
- Excel風の `A1` や `B2:B10` は使えません。`A1` は「A1という名前のセル」として扱われます。

---

## 3. 式の書き方

### 値（リテラル）
| 種類 | 書き方 | 注意 |
|---|---|---|
| 数値 | `12`、`3.5`、`.5` | 指数表記（`1e3`）や桁区切り（`1,000`）は使えない（`INVALID_FORMULA`）。テキスト形式で値だけを書く場所では、カンマを使える（9章）。負の数は単項の `-` で書く |
| 文字列 | `"abc"` | 中の `"` は `""` と書く（`"a""b"` → `a"b`） |
| 論理値 | `TRUE`、`false` など | 大文字と小文字は区別しない |

日時は `DATE "2026-05-10"` か `DATETIME "2026-05-10T03:14"` と書きます（大文字と小文字は区別しない）。中身は7章の形です。`DATE` に時刻を書いたものと、存在しない日時は `INVALID_FORMULA` になります。

### 演算子と優先順位（Excel と同じ）

| 優先順位（高い順） | 演算子 |
|---|---|
| 1 | 単項の `-` `+` |
| 2 | `%`（`50%` は 0.5） |
| 3 | `^` |
| 4 | `*` `/` |
| 5 | `+` `-` |
| 6 | `&`（文字列の連結） |
| 7 | `=` `<>` `<` `<=` `>` `>=` |

```
2*3^2     → 18
2^3^2     → 64   （左から順に計算。Excel と同じ）
-2^2      → 4    （単項の - が先。Excel と同じ）
"a" & 1+2 → "a3"
1<2<3     → FALSE（左から順に計算する。(1<2) は TRUE で、TRUE<3 は FALSE。下の「型の違う値の比較」を参照）
```

- 比較演算子は、Excel と同じく二項演算子として左から順に計算します。`1<x<9` は `1<x AND x<9` の意味になりません。`AND(1<x, x<9)` と書いてください。
- `^` は、指数が整数でなくても、シートの有効桁数で計算します（34桁のシートの `2^0.5` は `SQRT(2)` と同じ値）。
  - `1/3` のように割り切れない指数は、丸めた値になっていても元の分数として計算します（`64^(1/3)` → 4、`1000^(1/3)` → 10）。分母が1000以下で、有効桁数に対して小さい分数だけです。
  - 負の数は、指数が整数か「1/奇数」（`1/3`、`-1/3`、`0.2` など）のときだけ計算できます（`(-8)^(1/3)` → -2）。`(-8)^(2/3)`、`(-8)^0.5`、`0^0` は `INVALID_NUMBER`、`0^-1` は `DIVIDE_BY_ZERO` です。どれも Excel と同じです。
  - **Excel と違う点**：10の308乗を超える結果も値になります（`10^400.5`）。上限は「値の大きさの上限」を見てください。

### 型の変換（Excel と同じ）
- 空のセルは、計算では `0`、文字列の連結では `""` として扱います。比較でも `empty=0` と `empty=""` は `TRUE` です。
- 論理値は計算では `1` か `0` です（`TRUE+1` → 2、`-TRUE` → -1）。
- 数値として読める文字列は数値にします（`"1"+1` → 2）。前後の空白は無視します。読めなければ `WRONG_VALUE`（Excel の `#VALUE!`）です（`"abc"+1`、`""+1`）。
- **Excel と違う点**：数値として読むのは `BigDecimal` で読める形だけです。`"1,000"`、`"50%"`、`"$1"`、日付の文字列は読みません（`WRONG_VALUE`）。
- 数値を文字列にすると、指数表記を使わず、末尾の0を付けません（`1.50&""` → `"1.5"`、`10^20&""` → `"100000000000000000000"`）。**Excel と違う点**：Excel は有効数字15桁で、大きい数は指数表記にします。
- 論理値を文字列にすると `"TRUE"` / `"FALSE"` です（`TRUE&""` → `"TRUE"`）。

### 型の違う値の比較（Excel と同じ）
- 種類が違う値は、**数値 < 文字列 < 論理値** の順に比べます（`TRUE<9` → `FALSE`、`1<"0"` → `TRUE`）。
- 文字列どうしは大小比較ができ、大文字と小文字を区別しません（`"a"="A"` → `TRUE`、`"a"<"B"` → `TRUE`）。
- エラーを比べると、結果もそのエラーになります（`1/0=1` → `DIVIDE_BY_ZERO`）。

### グループとテーブルの範囲は、関数の引数にしか書けない
`SUM(g@)+1` は書けますが、`g@+1` や `g@` だけの式は `INVALID_FORMULA` になります。テーブルの1つのセル（`t#R2C1*2`）は普通のセルと同じように式に書けます。

### テーブルの範囲の書き方
`x` は「その行（列）の全部」という意味です。

| 書き方 | 意味 |
|---|---|
| `t#` | テーブル全体 |
| `t#RxC2` | 2列目の全行 |
| `t#R1Cx` | 1行目の全列 |
| `t#R1C1:R4C2` | 四角形の範囲（`t#R1C1:RxC2` のように終点に `x` を使ってもよい） |

---

## 4. 関数

関数名は大文字と小文字を区別しません（`sum(1,2)` も使えます）。

| 関数 | 動作と注意点 |
|---|---|
| `SUM(...)` | 引数に直接書いた値は数値に変換して足す（`SUM("1",TRUE)` → 2。変換できなければ `WRONG_VALUE`）。**範囲（グループ・テーブル・セルの参照）の中は数値だけを足し、文字列・論理値・空・日時は無視する**（日時のほかは Excel と同じ。Excel は日時を数値として足す）。直接書いた日時は `WRONG_VALUE` |
| `AVERAGE(...)` | 数える値は `SUM` と同じ。数えた値が1つもなければ `DIVIDE_BY_ZERO` |
| `MAX(...)`, `MIN(...)` | 直接書いた値は `SUM` と同じく数値に変換する。範囲の中は数値と日時だけを比べ、ほかは無視する。**日時だけなら日時を返し**（Excel はシリアル値）、**数値と日時が混ざると `WRONG_VALUE`**。比べる値がなければ 0 |
| `COUNT(...)` | 数値と日時の個数。直接書いた `"1"` や `TRUE` も数える。範囲の中の文字列・論理値・空は数えない。エラーは無視する（`COUNT(1/0,5)` → 1） |
| `COUNTA(...)` | 空でない値の個数。エラーと長さ0の文字列も数える |
| `SUMIF(範囲, 条件[, 合計する範囲])`, `COUNTIF(範囲, 条件)` | 条件の書き方は下の表。条件に合わないエラーは無視し、足す値がエラーならそれを返す。合計する範囲は、範囲と**同じ大きさ**でなければ `WRONG_VALUE`（Excel は自動で広げる）。グループは、`COUNTIF` と、合計する範囲を省いた `SUMIF` で使える |
| `VLOOKUP(値, 表, 列番号[, 近似一致])` | 表の1列目を探し、同じ行の値を返す。**4つめを省くと近似一致**（Excel と同じ）。ふつうの検索では `FALSE` を書く。見つからなければ `NOT_AVAILABLE`、列番号が表の外なら `INVALID_REFERENCE` |
| `MATCH(値, 範囲[, 方法])` | 1行か1列の範囲での位置（1から）。方法は 0 が完全一致、1（省いたとき）が昇順の近似一致、-1 が降順の近似一致 |
| `INDEX(表, 行番号[, 列番号])` | 位置の値。1行か1列の表なら番号は1つでよい。行や列の全体を表す 0 は `WRONG_VALUE`（`t#RxC2` と書く） |
| `DATE(年, 月, 日)` | 日時を返す。月と日は繰り越す（`DATE(2026,14,1)` は翌年2月1日、日の 0 は前月末）。**年が 0〜1899 なら 1900 を足す**（Excel と同じ） |
| `YEAR(d)`, `MONTH(d)`, `DAY(d)` | 日時だけを受け取る。空・数値・文字列は `WRONG_VALUE`（Excel は空を1900年とする） |
| `EDATE(d, 月数)`, `EOMONTH(d, 月数)` | 何か月か後の同じ日（なければ月末）と、その月の末日。結果は0時。翌月末は `EOMONTH(d,1)` |
| `ISBLANK(x)`, `ISERROR(x)`, `ISNUMBER(x)`, `ISDATE(x)` | 空、エラー、数値、日時なら `TRUE`。`ISBLANK("")` は `FALSE`。**`ISNUMBER` は日時でも `TRUE`**（Excel と同じ）。`ISDATE` は Excel にない関数で、日付の形の文字列は `FALSE` |
| `ERROR(説明)` | 引数を文字列にして、それを説明（`message()`）に持つ `USER_ERROR` のエラーを返す。**Excel にない関数**。入力の誤りを知らせるのに使う（`IF(end < start, ERROR("end is before start"), TRUE)`）。引数がエラーなら、そのエラーを返す |
| `ROUND(x, 桁数)`, `ROUNDUP(x, 桁数)`, `ROUNDDOWN(x, 桁数)` | 四捨五入（`ROUND(-2.5,0)` → -3）、0から遠いほうへの切り上げ、0に近いほうへの切り捨て。シートの丸め方の設定は使わない。桁数は省略できず、負なら整数の部分を丸める（`ROUND(1234,-2)` → 1200） |
| `IF(条件, 真のとき[, 偽のとき])` | 条件は論理値か数値（0以外は `TRUE`）か `"TRUE"`/`"FALSE"` の文字列。使わない側は計算しない（`IF(TRUE,1,1/0)` → 1）。偽のときを省くと `FALSE` |
| `IFERROR(値, エラーのとき)`、`IFNA(値, N/Aのとき)` | Excel と同じ。`IFNA` は `NOT_AVAILABLE` だけを置き換える |
| `CHOOSE(番号, 値1, 値2, ...)` | 番号が範囲の外なら `WRONG_VALUE` |
| `AND(...)`, `OR(...)`, `NOT(x)` | 数値は0以外が `TRUE`。結果が決まっても後ろの引数を計算する（`AND(FALSE,1/0)` → `DIVIDE_BY_ZERO`。Excel と同じ） |
| `ABS(x)`, `SQRT(x)`, `MOD(a,b)` | `MOD(-7,3)` → 2（結果の符号は割る数に合わせる）。`SQRT(-1)` は `INVALID_NUMBER`、`MOD(1,0)` は `DIVIDE_BY_ZERO` |
| `INT(x)` | 小さいほうの整数にする（`INT(-1.5)` → -2） |
| `SIN`, `COS`, `TAN` | `double` で計算するので、シートの有効桁数を増やしても、有効数字は16桁ほど |
| `RADIANS`, `DEGREES`, `PI()` | シートの有効桁数で計算する（初期値の16桁なら `PI()` → `3.141592653589793`）。円周率は102桁まで |

- 引数の個数が合わなければ `WRONG_VALUE` です（`SUM()` も）。
- 引数にエラーがあれば、エラーを受け取る関数（`COUNT`、`COUNTA`、`SUMIF`、`COUNTIF`、`VLOOKUP`、`MATCH`、`INDEX`、`IS` で始まる関数、`IFERROR` など）を除いて、左から見て最初のエラーが結果になります（`SUM(1/0, 2)` → `DIVIDE_BY_ZERO`）。範囲の中は、テーブルなら行ごとの順（左から右、上から下）で見ます。
- **`COUNT` と `COUNTA` は、範囲の名前を間違えてもエラーになりません**（Excel と同じ）。見つからない範囲はエラーの値1つとして扱うので、`COUNT` は 0、`COUNTA` は 1 になります。
- 日時が混ざった範囲では、`COUNT` は日時を数え、`AVERAGE` は数えません。`SUM/COUNT` と `AVERAGE` は一致しません。
- **上の表にない関数（`SUMIFS`、`XLOOKUP`、`LEFT`、`LEN`、`TODAY` など）はまだありません**（#20）。書くと `UNRECOGNIZED_NAME`（Excel の `#NAME?`）になります。下の方法で自分で登録できます。
- 関数を Excel とどこまで同じにするかの方針と、`OFFSET`・`FILTER`・`TODAY` など当面作らない関数は、[EXCEL_COMPATIBILITY.md](EXCEL_COMPATIBILITY.md) にあります。

### 条件と検索
`SUMIF` と `COUNTIF` の条件は、次のように書きます。

| 条件 | 合うもの |
|---|---|
| `10`、`"10"`、`"=10"` | 数値の 10 と、10 と読める文字列 |
| `"<>10"` | 数値の 10 以外のすべて（空、エラー、文字列の `"10"` も合う） |
| `">=10"`、`"<10"` など | 数値だけ。条件が文字列なら文字列だけ、日時なら日時だけを比べる |
| `"東京"`、`"東*"`、`"東?"`、`"~*"` | 文字列の全体。大文字と小文字は区別しない。`*` は0文字以上、`?` は1文字、`~` を付けると記号そのもの |
| `"="`、`"<>"`、`""` | 空のセル、空でないセル、空のセルと長さ0の文字列 |
| `">="&d` | `d` 以降の日時（`d` は日時のセル） |

- 条件がエラーなら、そのエラーが結果になります。条件が空のセルなら 0 と同じです。
- `VLOOKUP` と `MATCH` は、同じ型の値だけを比べます（`"1"` と `1`、日時と数値は合いません）。完全一致で文字列を探すときは、ワイルドカードも使えます。空のセルを探すと 0 を探します。
- **近似一致では、探す列が並んでいなければ `WRONG_VALUE` です**（Excel は誤った値を返すことがある）。違う型の値（見出しなど）は飛ばして確かめます。
- 近似一致は、税率や送料の区分のような数値と日時に使ってください。文字列の順番は文字コードの順で、読み仮名などで並べる Excel とは違うため、文字列は完全一致で探してください。
- 空のセルを参照するだけの式（`=a`）の値は空のままです（Excel では 0）。`ISBLANK` は `TRUE` になります。

### 関数を追加する方法
ブックの関数の一覧（`book.getFunctions()`）に、名前・引数の種類・中身を登録します。登録したあとで再計算されたセルから使えます。

```java
import java.math.BigDecimal;
import com.nissy_ki_chi.picosheet.*;

book.getFunctions().register("DOUBLE",
        FunctionSpec.of(ParameterKind.VALUE),            // 引数は値1つ
        (args, context) -> {
            if (args.get(0) instanceof Argument.Single(Value.Numeric(BigDecimal n))) {
                return new Value.Numeric(n.multiply(BigDecimal.TWO, context.mathContext()));
            }
            return new Value.Error(Value.ErrorKind.WRONG_VALUE);
        });
// =DOUBLE(21) → 42
```

- 関数は、計算済みの引数（`List<Argument>`）と `FunctionContext`（`mathContext()` を持つ）を受け取り、`Value` を返します。`null` や例外は返さないでください。もし関数が例外を投げたり `null` を返したりしたら、そのセルは `WRONG_VALUE` になり、理由（`message()`）に例外の種類とメッセージが入ります。呼び出し側まで例外は届きません。
- エラーを返すときは `new Value.Error(kind)` か `new Value.Error(kind, "理由")` で作ります。元のセルと式の中の位置は、Picosheet が補います。
- 引数（`Argument`）は次の3種類です。
  - `Argument.Single(Value value)`：値1つ
  - `Argument.Area`：テーブルの範囲（`rows()`、`columns()`、`get(行, 列)`。番号は1から）。セル1つの参照も、1行1列の `Area` として渡ります
  - `Argument.Bag`：グループ（`size()`、`values()`。順序は決まっていない）
- 引数の種類（`ParameterKind`）を位置ごとに指定します。合わない引数が渡されたり、個数が合わなかったりすると、関数は呼ばれずに `WRONG_VALUE` になります。

| `ParameterKind` | 受け付けるもの |
|---|---|
| `VALUE` | `Single` だけ |
| `AREA` | `Area` だけ（テーブルの範囲とセルの参照） |
| `RANGE` | `Area` か `Bag` |
| `ANY` | どれでも |

- `FunctionSpec.of(...)` は必ず書く引数です。`.withOptional(...)` で省略できる引数を、`.withRepeated(ParameterKind.ANY)` で最後にいくつでも書ける引数を足します（`SUM` は `FunctionSpec.of(ParameterKind.ANY).withRepeated(ParameterKind.ANY)`）。
- 引数にエラーがあると、ふつうは関数は呼ばれません。エラーを受け取りたいときは `.acceptingErrors()` を付けます。
- 組み込みの関数は `BuiltinFunctions` クラスにあり、参考になります。

---

## 5. 値を取り出す

`cell.getValue()` は `Value` を返します。`Value` は sealed interface で、種類は次の6つです。

```java
switch (cell.getValue()) {
    case Value.Empty e -> { }
    case Value.Numeric(BigDecimal n) -> { }          // 数値
    case Value.Text(String t) -> { }                 // 文字列
    case Value.Bool(Boolean b) -> { }                // 論理値
    case Value.DateTime(LocalDateTime dt) -> { }     // 日時（7章）
    case Value.Error error -> { }                    // エラー（6章）
}
```

- 種類が分かっているときは `asNumber()`・`asText()`・`asBoolean()`・`asDateTime()`・`asErrorKind()` で取り出せます。**種類が違えば `IllegalStateException` になり、変換はしません**（空を `asNumber()` で読んでも 0 にはなりません）。空やエラーがあり得るときは `switch` を使ってください。
- `getValueString()` は次の形で返します。
  - 論理値は `"true"` / `"false"`（小文字。`&` で文字列にしたときの `"TRUE"` とは違う）
  - エラーは `"#DIVIDE_BY_ZERO!"` のように、`ErrorKind` の名前を `#` と `!` で囲んだ形
  - 日時は `"2026-05-10T00:00:00.000"`
  - **数値は、桁が大きいと `"1.234567890123457E+18"` のような指数表記になり、末尾の0も残ります（`50%` → `"0.50"`）**（#23）。表示するときは `getValue().asNumber().toPlainString()` などを使ってください。

### エラーの種類（`Value.ErrorKind`）

| `ErrorKind` | Excel | 起きる場面 |
|---|---|---|
| `DIVIDE_BY_ZERO` | `#DIV/0!` | 0で割った |
| `WRONG_VALUE` | `#VALUE!` | 演算子や関数に合わない種類の値、引数の個数の誤り |
| `INVALID_REFERENCE` | `#REF!` | 存在しないセルの参照、テーブルの範囲の外、削除した行や列への参照（式の中の `#REF!`） |
| `UNRECOGNIZED_NAME` | `#NAME?` | 登録されていない関数 |
| `INVALID_NUMBER` | `#NUM!` | `0^0`、`SQRT(-1)`、日時の範囲の外など |
| `NOT_AVAILABLE` | `#N/A` | |
| `CIRCULAR_REFERENCE` | （ない） | 循環参照。Excel は警告を出して前の値を残すが、Picosheet はエラーにする |
| `INVALID_FORMULA` | （ない） | 式を解析できなかった（`1+`、`1e3`、`g@+1` など） |
| `USER_ERROR` | （ない） | 式が関数 `ERROR` で出した。定義を書いた人が想定した誤りなので、ふつうは入力を直す |

エラーはそのまま伝わり、最初に起きたエラーの種類が保たれます（`1/0+1` → `DIVIDE_BY_ZERO`）。
エラー値の `equals` は**種類だけ**を比べます（`new Value.Error(Value.ErrorKind.DIVIDE_BY_ZERO)` と比べられる）。

### 計算の精度
- 数値は `BigDecimal` で計算します（`0.1+0.2` → `0.3`）。**Excel と違う点**：Excel は浮動小数点です。
- シートごとの精度は初期値が `MathContext.DECIMAL64`（有効数字16桁）です（`1/3` → `0.3333333333333333`）。`setNumberValue` で入れた値も、この桁数に丸められます（`1234567890123456789` → `1234567890123457000`）。
- `sheet.setMathContext(new MathContext(34, RoundingMode.HALF_UP))` のように変更できます。変更するとシート全体が再計算されます。
- 有効桁数を0（無制限）にすると、割り切れない計算は `INVALID_NUMBER` になります（`1/3`、`3^-1`、`SQRT(2)`、`2^0.5`）。割り切れるものは計算できます（`4^0.5` → 2）。
- 整数でない指数の `^` は、有効桁数を大きくすると遅くなります（1回の計算の目安は、34桁までなら0.1ミリ秒以下、1000桁で数十ミリ秒）。

### 値の大きさの上限
1つの式で時間やメモリを使い切らないように、上限があります。変えることはできません。

| 対象 | 上限 | 超えたとき |
|---|---|---|
| 計算した数値 | 整数の部分も小数点以下も1万桁 | 大きすぎれば `INVALID_NUMBER`（`10^10000`）、小さすぎれば0（`10^-10001`）。有効桁数が0なら、小数点以下が1万桁を超えても `INVALID_NUMBER` |
| 計算で作る文字列 | 32,767文字（Excel のセルと同じ） | `WRONG_VALUE`。セルに入れた長い文字列を `=t` のように参照するだけなら制限しない |
| セルに入れる数値 | 計算した数値と同じ | `setNumberValue` は `IllegalArgumentException`、`setValues` は `InvalidValuesException`、テキストと XML は読み込みの誤り。`setValue(String)` では文字列になる |
| シートの有効桁数 | 1000（0は無制限として使える） | `setMathContext` は `IllegalArgumentException`、テキストと XML は読み込みの誤り |

### 式とブックの大きさの上限
式は8,192文字、括弧や関数の入れ子は100段、`1+1+1` のような演算子のつながりは500個までです。超えると `INVALID_FORMULA` になります（変えることはできません）。長い足し算は `SUM` で書きます。

ブックの大きさと計算の量の上限は、ブックごとに変えられます。

| `BookLimits` | 既定値 | 数えるもの |
|---|---|---|
| `maxCells` | 100万 | ブックの中のセル（テーブルの空のセルも） |
| `maxCellReads` | 5億 | 1回の再計算で、式が読むセルの延べ数。1000行5列の表を引く `VLOOKUP` 1つで5,000 |
| `maxTextLength` | 1億 | 1回の再計算で、式の結果になる文字列の長さの合計。100文字を超えるエラーの説明と、100桁を超える数値も数える |

```java
BookLimits limits = BookLimits.DEFAULT.withMaxCells(5_000_000);
Book book = new Book("b", limits);
Book loaded = new TextReader().limits(limits).read(text);   // XMLReader も同じ
```

- 超えると、エラー値ではなく `LimitExceededException` が投げられます。`getKind()` が `CELLS` なら、ブックは変わっていません。`CELL_READS` と `TEXT_LENGTH` なら、入れた値は残り、計算していないセルは前の値のまま `getStatus()` が `REQUIRE_CALCULATION` になります。原因を直して `book.recalcEnable()` を呼ぶと、計算し直します。
- 信頼できない定義を読み込むときは、上限を既定値より下げ、受け取るファイルの大きさも呼び出し側で制限してください。

---

## 6. エラーの見つけ方（**重要**）

式の中で起きたことは、すべてエラー値（`Value.Error`）になります。例外が投げられるのは、ない名前のセルを `getCell` に渡すなど API の使い方を誤ったときと、ブックの上限を超えたとき（5章の `LimitExceededException`）だけです（DESIGN.md の 3.14、3.28）。
エラーかどうかは**値**で分かります。`getStatus()` は計算の進み具合（`REQUIRE_CALCULATION`・`UNDER_CALCULATION`・`CALCULATED`）だけを表し、エラーのセルも `CALCULATED` です。

### エラー値が持つ情報
| メソッド | 中身 | 例（セル `s!a` が `1+1/0`） |
|---|---|---|
| `kind()` | エラーの種類（5章の表） | `DIVIDE_BY_ZERO` |
| `origin()` | **最初にエラーが起きたセル**の完全な名前 | `"s!a"` |
| `message()` | 理由（英語の短い文。文言は変わることがある） | `"Division by zero"` |
| `position()` | 元のセルの式の中で、エラーが起きた部分の先頭の位置（0始まり）。分からなければ -1 | `2`（`1/0` の先頭） |

- エラーが伝わっても、この情報は変わりません。`s!b` が `a*10` なら、`s!b` の値も `origin()` は `"s!a"`、`position()` は `2` です。**直すべきなのは `origin()` のセル**です。
- 式を解析できなかったとき（`INVALID_FORMULA`）は、`position()` が誤りの位置、`message()` が誤りの説明です。
- 循環参照は、循環しているセルのそれぞれが自分を `origin()` とするエラーになり、`message()` に循環の順（`s!a -> s!b -> s!a`）が入ります。

### 一覧で取り出す
`Book` と `Sheet` に、呼ばれたときに全セルを調べるメソッドがあります。**テーブルの中のセルも含みます**。並びは完全な名前の順です。

| メソッド | 返すもの |
|---|---|
| `containsErrorCell()` | 値がエラーのセルがあるか |
| `getErrorCells()` | 値がエラーのセルすべて（`List<Cell>`） |
| `getErrorOriginCells()` | そのうち、そのセルでエラーが起きたもの（伝わってきただけのセルを除く） |

```java
for (Cell c : book.getErrorOriginCells()) {
    Value.Error e = (Value.Error) c.getValue();
    System.err.println(c.getFullyQualifiedName() + " " + c.getFormula()
            + " -> " + e.kind() + " at " + e.position() + ": " + e.message());
}
```

- 再計算を止めている間（`recalcDisable()`）は、計算し直す前の値で調べます。

### 値の由来をたどる（`Cell.getReferences()`）
式に書かれた参照を、書かれた順に返します（DESIGN.md の 3.26）。値がどのセルから計算されたか、エラーがどこを通って伝わったかを調べるときに使います。**JSON でよければ、10章の `writeTrace` のほうが簡単です。**

| `Reference` のメソッド | 中身 | 例（テーブル `t#` の2行目の式 `SUM(R1C2:RC2)`） |
|---|---|---|
| `kind()` | `CELL`、`GROUP`、`TABLE`（テーブル全体か範囲）、`DELETED`（`#REF!`） | `TABLE` |
| `text()` | 式に書かれたままの参照 | `"R1C2:RC2"` |
| `position()` | 式の中の位置（エラー値の `position()` と同じ数え方） | `4` |
| `target()` | 実際に指すものの完全な名前。参照先がなければ、探した名前。`DELETED` では `null` | `"main!t#R1C2:R2C2"` |
| `found()` | 参照先があるか | `true` |
| `used()` | 今の値を計算したときに読んだか。`IF` で選ばれなかった側などは `false` | `true` |
| `cells()` | 参照先のセル（`List<Cell>`）。範囲とグループでは中のセルすべて。参照先がなければ空 | `t#R1C2`、`t#R2C2` |

```java
// 元の入力までたどる
Map<Cell, List<Reference>> seen = new LinkedHashMap<>();
Deque<Cell> queue = new ArrayDeque<>(List.of(book.getCell("main!total")));
while (!queue.isEmpty()) {
    Cell cell = queue.poll();
    if (seen.containsKey(cell)) continue;      // 循環参照があるので、調べたセルは飛ばす
    seen.put(cell, cell.getReferences());
    for (Reference r : seen.get(cell)) {
        if (r.used()) queue.addAll(r.cells());
    }
}
```

- 返すのは直接の参照だけです。式のないセルと、読めない式（`INVALID_FORMULA`）のセルでは空のリストです。
- 演算子の左がエラーなら右は計算しないので、`err + a` の `a` は `used()` が `false` です。
- `VLOOKUP` などは範囲全体を読むので、どの行が選ばれたかは分かりません。
- 再計算を止めている間の `used()` は、計算し直す前の値のものです。まだ計算していない式では、すべて `false` です。

### シートのすべてのセル
`Sheet.getCells()` と `getCellNames()` は、**テーブルの中のセルも含めて**、名前の順の `List` で返します。テーブルの外のセルだけが要るときは、`!(cell instanceof TableCell)` で絞ります。`cellExists("t#R1C1")` でも、テーブルの中のセルを調べられます。

---

## 7. 日時

日時は `Value.DateTime`（中身は `LocalDateTime`）で表します。**Excel と違い、日時は数値ではありません**（DESIGN.md の 3.12）。

- 精度はミリ秒、範囲は 0000年〜9999年です。タイムゾーンは持ちません。
- 日付だけの値も、0時の日時として持ちます。

### 入れ方
```java
cell.setDateValue(LocalDate.of(2026, 5, 10));                 // 0時の日時になる
cell.setDateTimeValue(LocalDateTime.of(2026, 5, 10, 3, 14));  // ミリ秒より細かい部分は切り捨てる
cell.setValue("2026-05-10 03:14");                            // 文字列から読む
```

`setValue(String)`（と `XMLReader`、式の `DATE "..."`・`DATETIME "..."`）が日時として読むのは、**ISO 8601 の次の形だけ**です。省略した部分は月初・0時・0分・0秒で補います。

- `2026-05`、`2026-05-10`
- `2026-05-10T03`、`2026-05-10T03:14`、`2026-05-10T03:14:04`、`2026-05-10T03:14:04.5`（秒の小数は1〜3桁）
- `T` の代わりに半角の空白1個も使えます（`2026-05-10 03:14`）。

次のものは日時ではなく**文字列**として入ります：`2026/05/10`、`05-10`（月日だけ）、`12:34`（時刻だけ）、`2026-1-5`、`2026-02-30`（存在しない日付）、タイムゾーン付き（`Z`、`+09:00`）、秒の小数が4桁以上、タブや全角の空白や2個以上の空白で区切ったもの、前後に空白があるもの。

### 計算
| 式 | 結果 |
|---|---|
| 日時 + 数値、数値 + 日時、日時 − 数値 | 日時。数値は日数で、小数の部分は時刻（`d+1.5/24` は1時間30分後） |
| 日時 − 日時 | 数値（日数。時刻が違えば小数も付く）。**正確ではない**ので、分を数えたり比べたりする前に `ROUND((b - a) * 24 * 60, 0)` のように丸める（ちょうど150分でも `150.0000000000001` になる） |
| 日時 + 日時、数値 − 日時、`*` `/` `^`、単項の `-` | `WRONG_VALUE` |
| 結果が 0000年〜9999年の外 | `INVALID_NUMBER` |

- 日時どうしは時間の順で比べます。**日時と数値の比較は `WRONG_VALUE`** です。日時と文字列・論理値は、日時を数値の位置に入れて比べます（`d=""` は `FALSE`）。
- `IF(d, ...)` のように日時を論理値として使うと `WRONG_VALUE` です。`SUM` と `AVERAGE` に範囲で渡した日時は無視されます。`MAX`・`MIN` は、日時だけなら日時を返します。`d` を Excel のシリアル値にしたいときは `d - DATE "1899-12-30"` と書きます（1900年3月1日以降で Excel と一致）。
- 文字列にすると、いつも `2026-05-10T00:00:00.000` の形です（`d&""`、`getValueString()`）。
- 日時の関数は `DATE`、`YEAR`、`MONTH`、`DAY`、`EDATE`、`EOMONTH`、`ISDATE` です（4章）。`TODAY` と `NOW` はありません。今日の日付は入力値としてセルに入れてください。式の中のただの文字列（`"2026-05-10"+1`）は日時として読みません（`WRONG_VALUE`）。`DATE "2026-05-10"+1` と書いてください。

---

## 8. まとめて値を入れる（`setValues`・テーブル・グループ・再計算の停止）

すでにあるセルの**入力値を入れ替える**ときは `setValues` を使います。全部入れてから、依存するセルだけを1回で再計算します。

```java
book.setValues(Map.of("main!price", 1200, "main!qty", 3, "main!rates#R2C1", 0.12));   // Book では「シート名!セル名」だけ
book.getSheet("main").setValues(Map.of("price", 1200, "qty", 3));                      // Sheet ではシート名を付けない
```

- 渡せる値は、整数・`BigInteger`・`BigDecimal`・`double`・`float`・`String`・`Boolean`・`LocalDate`・`LocalDateTime`・`Value` です。**文字列から型を推測しません**（`"1200"` は文字列のまま）。
- 空にするには `new Value.Empty()` か `null` を渡します。`Map.of` に `null` は渡せません（`HashMap` なら渡せます）。
- ないセル、式の入ったセル、使えない値などの誤りが1つでもあれば、**何も変えずに** `InvalidValuesException` を投げます。`getProblems()` で、すべての誤りの名前と理由を得られます。
- 新しいセルや式は入れられません。

テーブルに式も含めて大量に入れるときは、再計算を止めます。

```java
Table t = s.addTable("sales#", rowCount, 3);    // 作った時点で sales#R1C1 などのセルができている
book.recalcDisable();                           // 大量に入れる間は再計算を止める
for (int i = 1; i <= rowCount; i++) {           // getCell(行, 列) も1から数える
    t.getCell(i, 1).setNumberValue(qty[i - 1]);
    t.getCell(i, 2).setNumberValue(price[i - 1]);
    t.getCell(i, 3).setFormula("sales#R" + i + "C1 * sales#R" + i + "C2");
}
book.recalcEnable();                            // ここでまとめて再計算される
s.addCell("total").setFormula("SUM(sales#RxC3)");

Group g = s.addGroup("east@");                  // 並びが決まっていないセルの集まり
g.addCell("tokyo").addCell("chiba");            // 先にセルを作っておく必要がある
s.addCell("eastTotal").setFormula("SUM(east@)");
```

- `recalcDisable()` の間に式を入れたセルは、値が空のまま `getStatus()` が `REQUIRE_CALCULATION` になります。`recalcEnable()` を呼ぶまで値を読まないでください。
- `t.getCell(0, 0)` のように0を渡すと例外になります。
- `Group.addCell(String)` は、グループのあるシートからセルを探します。別のシートのセルはグループに入れられません（`IllegalArgumentException`）。
- テーブルには `addRow(行数)` と `addColumn(列数)` で行と列を足せます。`SUM(t#)` のようにテーブルを参照している式は、足したセルも入れて再計算されます。たくさん足すときは、1行ずつではなくまとめて足してください。
- 途中に行や列を入れるには `insertRow(位置, 行数)` と `insertColumn(位置, 列数)`、消すには `deleteRow(位置, 行数)` と `deleteColumn(位置, 列数)` を使います（行数と列数を省くと1つ）。
  - **式の中の参照は、Excel と同じように書き換わります**。3行目に1行挿入すると、`t#R3C1` は `t#R4C1` に、`t#R1C1:R5C1` は `t#R1C1:R6C1` になります。消えたセルへの参照は `#REF!` になり、値は `INVALID_REFERENCE` です。`getFormula()` は書き換えたあとの式を返します。
  - 相対参照も同じセルを指し続けます。間に1行入ると、`R[-1]C3` は `R[-2]C3` になります。
  - Java のコードや入力値のファイルに書いた名前（`setValues` の `"t#R3C1"` など）は書き換わりません。挿入や削除のあとは、新しい番号で指定してください。
  - 行や列をすべて消すことはできません（`IllegalArgumentException`）。テーブルごと `Sheet.deleteTable` で消してください。
- セルを消すには `Sheet.deleteCell` を使います。グループからも消え、そのセルを参照していた式は `INVALID_REFERENCE` になります。グループから外すだけなら `Group.deleteCell` を使います（セルはシートに残る）。
- `Sheet.renameCell` でセルの名前を、`Book.renameSheet` でシートの名前を変えると、**前の名前を使っている式も、Excel と同じように新しい名前に書き換わります**。ほかのシートの式も書き換わり、`getFormula()` は書き換えたあとの式を返します。グループには入ったままです。
  - Java のコードや入力値のファイルに書いた名前は書き換わりません。改名のあとは、新しい名前で指定してください。
  - 変更後の名前のセルやシートがすでにあると、それは消えます。
- `Book.deleteSheet` でシートを消しても、式は書き換わりません。消したシートを使う式（`main!price`）は `INVALID_REFERENCE` になり、同じ名前のシートとセルを作ると直ります。
- 循環参照は、実際に計算で読んだ参照で判断します。`IF` の使わない側を通る循環は、循環になりません（Excel と同じ）。

---

## 9. テキストで定義する（`io.TextReader`）

シート・セル・式は、テキストで定義して読み込むのが基本です。ファイルにするときは UTF-8 で、拡張子は `.psheet` にします。

```
# 見積もりの計算（# から行の終わりまではコメント）
book quote                                  # 省略できる（ブック名は Book1 になる）
sheet main [precision = 10, rounding = HALF_UP]

  price    = 1200              [label = "単価"]
  qty      = 3
  memo     = "1行目の ""注意"""
  due      = DATE "2026-12-13"
  discount =                                # 空のセル
  total    = price * qty
           - discount                       # 行頭が演算子なので、前の行の続き

  items@   = price, total                   # グループ
  rates#   =                                # テーブル（2行2列）
    | 0.08 | "食品"   |
    | 0.10 | "その他" |
    [label = "税率"]

sheet sub
  x = main!total * main!rates#R1C1
```

```java
import com.nissy_ki_chi.picosheet.io.TextReader;

Book book = new TextReader().read(text);                        // 文字列か Reader を渡す
Book book2 = new TextReader(functions).read(text);              // 自分の関数も使うとき（FunctionRegistry を渡す）
book.getCell("main!qty").setNumberValue(5);                     // 入力を変えると再計算される（複数なら setValues。8章）
Value total = book.getCell("main!total").getValue();            // 「シート名!セル名」で取り出す
```

- **値と式**：`=` の右がリテラル1つ（数値・`"文字列"`・`TRUE`/`FALSE`・`DATE "..."`・`DATETIME "..."`）か、`-5`・`8%` のように `-` や `%` の付いた数値なら値、それ以外は式です（`8%` は 0.08。`(8%)` や `8%+1` は式）。式の前にもう1つ `=` は書きません。文字列は必ず `"` で囲みます。
- **数値の中のカンマ**：右辺が数値1つだけのときと、テーブルの中の値では、見やすさのためのカンマを入れられます（`38,000,000`）。読むときに捨てます。
  - 位置は自由です（`3,80,00,000` も `3800,0000` も 38000000）。ただし、カンマの前後はどちらも数字でなければなりません。`1,,000`、`100,`、`1,.5` は誤りです。
  - **小数点はいつも `.` です。`1,5` は 1.5 ではなく 15 になります。**
  - **式の中では使えません。** `price * 1,200` は誤りで、`MAX(1,200)` は引数2つ（1 と 200）です。大きな数は、セルに値として入れて名前で参照してください。
- **行の接続**：行頭が二項演算子・`,`・`|`・`[` の行と、括弧が閉じていない間の行は、前の行の続きです。それ以外は新しい文です。字下げは自由です。**行末の演算子では続きません。**
- **書く順番は自由**です。あとで定義するセルも参照できます。同じ名前を2回定義すると誤りです。
- `sheet` の見出しより前に書いたセルは、`Sheet1` に入ります。左辺にシート名は付けられません（`s2!x = 1` は誤り）。
- **テーブル**は1行を `| 値か式 | ... |` と書きます。列の数はそろえます。`rates#R1C1 = 0.05` と書くと、そのセルだけを置き換えます。
- **グループ**には、同じシートのセルだけを書けます。
- **属性**は文の最後に `[名前 = 値, ...]` で書きます。`label`（文字列。テーブルの中のセルには付けられない）、`sheet` の `precision`（有効桁数。0 は無制限）と `rounding`（`RoundingMode` の名前）、`book` の `uses`（使う関数の名前。`"TAX, DISCOUNT"`。登録されていなければ誤り）があります。
- **誤り**は `TextReadException` になります。`getProblems()` で、見つかった誤りを行・桁（1始まり）・説明としてすべて得られます。形式の誤りがなければ、ない名前の参照と登録されていない関数もまとめて報告します。`new TextReader().keepFormulaErrors(true)` なら、式の誤りは例外にせずエラー値としてセルに残します。0除算や循環参照は読み込みの誤りではなく、エラー値になります。

### 入力値だけを読み込む（`readValues`）

読み込み済みのブックに、同じ書き方で**入力値だけ**を入れられます。条件ごとの入力値を別のファイルに分けて、切り替えて使えます。

```
# 楽観.psheet
sheet main
  price      = 1500
  discount   =              # 空にする
  rates#R2C1 = 0.12
```

```java
TextReader reader = new TextReader();
Book book = reader.read(definition);
reader.readValues(book, optimistic);        // 文字列か Reader を渡す。戻り値はない
```

- **テーブルの値は丸ごと書けます。** 行の数は自由です。

  ```
  # 定義：式の列は相対参照（RC3 など）で書く
  items# =
    | | | | RC2 * RC3 |
  total = SUM(items#RxC4)

  # 入力：1〜3列目だけを書く
  items#R1C1:RxC3 =
    | "Laptop" |  2 | 64,500 |
    | "Chair"  | 40 |  8,250 |
  ```

  - 左辺は `items#R1C1:RxC3` のように、必ず `R1` から `Rx` までです。`items# =` と `items#R1C1:RxCx =` は、すべての列を書きます。
  - 行が足りなければ末尾に足します。書かなかった列には、最後の行の**式だけ**を文字を変えずに写します（値は写さず、空になります）。合計は、テーブルの外のセルに `t#RxC4` の形で書いてください。
  - 写す式に、番号だけで自分の行を指す参照（1行しかない表の `R1C2` など）があれば誤りです。`RC2` と書いてください。
  - 入力の行のほうが少なければ、残りの行の、書いた列だけを空にします。行は消しません。
  - 同じテーブルを、列を分けて2回以上書けます。同じ列を2回書くと誤りです（`items#R5C1 = 1` のような1セルの書き方と重なったときも）。
- 書けるのは、すでにあるセル（テーブルの中のセルも含む）に入れる**値**と、すでにあるシートの `sheet` の見出しだけです。見出しより前の値は `Sheet1` に入ります。
- 誤りになるもの：式、グループ、属性、`book` の見出し、ないシートやセル、式の入ったセル、同じセルやシートを2回書くこと。
- 誤りが1つでもあれば、**何も変えずに** `TextReadException` を投げます。先に形式の誤りとないシートをまとめて知らせ、それがなければ、ないセルと式の入ったセルをまとめて知らせます。`keepFormulaErrors` は影響しません。
- 全部入れてから1回だけ再計算します（`setValues` と同じ。8章）。
- **書かなかったセルは前の値のままです。** 条件を切り替えて使うなら、どのファイルにも同じセルをそろえて書いてください。

### 定義を書き出す（`io.TextWriter`）

API で作ったブックや、値を入れ替えたブックを、同じ形式の文字列にできます。

```java
import com.nissy_ki_chi.picosheet.io.TextWriter;

String text = new TextWriter().write(book);         // ファイルには UTF-8 で書く
Book copy = new TextReader().read(text);
```

- 式は元の文字列のまま、式でないセルは**今の値**を書きます。属性は、既定値と違うものだけです。
- シートは名前の順、シートの中はセル、グループ、テーブルの順で、それぞれ名前の順です。**元の定義の順番とコメントは残りません。** 残したい説明は `label` に書いてください。
- 値だけの式（`=5`）は `(5)` と書きます。`book` の `uses` は書きません。
- 書けないものがあれば `TextWriteException`（検査例外）を投げます。`getProblems()` で、すべての名前と理由を得られます。書けないもの：改行を含む文字列とラベル、組になっていないサロゲートを含む文字列とラベル、読めない式、`TRUE`・`FALSE` という名前のセル、丸め方の `UNNECESSARY`、シートの有効桁数より桁の多い数値。
- ない名前の参照や登録されていない関数を使う式も書きます。読み直すときは `keepFormulaErrors(true)` にしてください。

### ブックを保存して元に戻す（`io.XMLWriter`、`io.XMLReader`）

人が書いて見直すならテキスト形式、プログラムがブックを保存してそのまま元に戻すなら XML を使います。テキスト形式では書けないもの（改行を含む文字列、読めない式など）も保存できます。

```java
import com.nissy_ki_chi.picosheet.io.XMLReader;
import com.nissy_ki_chi.picosheet.io.XMLWriter;

Files.writeString(path, new XMLWriter().write(book));   // UTF-8 で書く
try (InputStream is = Files.newInputStream(path)) {
    Book copy = new XMLReader().read(is);               // read(String) もある
}
```

- **保存しないもの**：登録した関数、計算結果（読むときに計算し直す）、シートを追加した順。独自の関数を使うブックは、`new XMLReader(functions)` に `FunctionRegistry` を渡して読みます。
- **式の誤りでは例外になりません。** 読めない式、ない名前の参照、登録されていない関数は、エラー値としてセルに残ります（`TextReader` の既定とは逆）。読んだあとで `book.getErrorOriginCells()` を確認してください。
- それ以外の誤りは `XMLReadException`（検査例外）です。`getProblems()` で、すべての行・桁・説明を得られます。知らない要素や属性、型に合わない値、名前の重複、DOCTYPE も誤りです。
- XML を手で書くときの `type` は `num`・`str`・`bool`・`date`・`formula`・`empty` です。省略すると `setValue(String)` と同じ決まりで推測します。テーブルの行と列の番号は1からです。

---

## 10. 結果を JSON で受け取る（`io.JsonWriter`）

返したい結果だけを並べた**出力用のシート**を定義に作り、そのシートを指定するのが基本です。返すものを増やすときは、定義を変えるだけで済みます。

```
sheet main
  price = 1200
  qty   = 3

sheet result
  total = main!price * main!qty
  count = main!qty
```

```java
import com.nissy_ki_chi.picosheet.io.JsonWriter;

JsonWriter writer = new JsonWriter();
String json = writer.write(book, List.of("result"));                    // {"result":{"count":3,"total":3600}}
String some = writer.write(book, List.of("result", "main!price"));      // セルなどは「シート名!名前」で指定する
String all  = writer.write(book);                                       // すべてのシート
```

- **指定できる名前**：シート（`result`）、セル（`main!price`）、グループ（`main!items@`）、テーブル（`main!rates#`）、テーブルの中のセル（`main!rates#R2C1`）。`!` のない名前は、いつもシートの名前です。テーブルの範囲（`rates#RxC1`）は指定できません。
- ない名前があれば `ReferenceNotFoundException` を投げます。説明に、ない名前がすべて入ります。
- **並び**：指定した順です。シートの中はセル、グループ、テーブルの順で、それぞれ名前の順です。定義に書いた順ではありません。指定が重なっても、同じ名前は1回だけ書きます。
- 結果は1行で、空白と改行は入りません。

| Picosheet | JSON |
|---|---|
| 数値 | 数値。指数表記にせず、末尾の0も残す（`0.10`） |
| 文字列、論理値、空 | 文字列、`true`/`false`、`null` |
| 日時 | `{"datetime":"2026-12-13T00:00:00.000"}` |
| エラー | `{"error":"DIVIDE_BY_ZERO","origin":"main!a","message":"Division by zero","position":0}`（中身は6章と同じ。位置が分からなければ `null`） |
| グループ `items@` | セルの名前と値のオブジェクト（`{"price":1200,"qty":3}`） |
| テーブル `rates#` | 行ごとの配列（`[[0.08,"食品"],[0.10,"その他"]]`） |

- 計算のエラーは例外にならず、上の形で入ります。
- 数値は `BigDecimal` のすべての桁を書きます。JavaScript のように数値を `double` で読むものでは、17桁以上の数値などの**精度が落ちることがあります**。
- `recalcDisable()` の間は、計算し直す前の値を書きます。`recalcEnable()` のあとで書き出してください。
- JSON の読み込みはありません。

### 値の由来を受け取る（`writeTrace`）
指定したセルから、計算で読んだ参照を元の入力までたどり、見つかったセルを1回ずつ書きます。計算を確かめるときに使います。

```java
String json = new JsonWriter().writeTrace(book, List.of("main!total"));
```

```json
{"main!total":{"formula":"=price*2","value":2400,"references":[
   {"text":"price","position":0,"target":"main!price","found":true,"used":true}]},
 "main!price":{"value":1200}}
```

（見やすいように改行しています。実際は1行です）

- 指定できる名前と、値の形は `write` と同じです。キーは、シートごとに分けず、完全な名前です。
- 式のないセルには、`formula` と `references` がありません。**これが元の入力です**。
- `references` の中身は、6章の `Reference` と同じです。`used` が `false` の参照は書きますが、その先はたどりません。
- グループの参照には、中のセルの名前を `cells` に書きます。範囲の中のセルは、`target` の名前から分かるので書きません。

---

## 11. コマンドで計算する（`psheet`）

Java のコードを書かずに、9章の定義を計算して、10章の JSON を受け取れます（DESIGN.md の 6）。起動用のスクリプトはまだないので、`java -jar` で動かします。

```bash
java -jar target/picosheet-0.2.0-SNAPSHOT.jar check quote.psheet
java -jar target/picosheet-0.2.0-SNAPSHOT.jar calc quote.psheet --values input.psheet --get result
```

- `guide` は、定義と入力の書き方、使える関数を、1回で読める長さ（英語、約140行）で出します。この資料を渡せないときに使ってください。
- `check` は、定義に誤りがないかを確かめます。なければ何も出しません。エラー値は誤りにせず、循環参照だけを警告します。
- `calc` の指定：
  - `--values ファイル`：`readValues` と同じ形の入力値を入れてから計算します。
  - `--get 名前`：出すもの。10章の `write` と同じ名前で、何回でも書けます。なければすべてのシートです。`!` を含む名前は `'main!total'` のように `'` で囲みます（bash では `"` でも誤りになります）。
  - `--trace`：値の代わりに、由来（`writeTrace`）を出します。
  - `--output ファイル`：標準出力の代わりにファイルへ書きます。Windows PowerShell では、`>` を使うと文字コードが変わるので、こちらを使ってください。
- 定義か `--values` のどちらか一方に `-` を書くと、標準入力から読みます。ファイルも JSON も UTF-8 です。
- 誤りは標準エラーに `ファイル:行:桁: 説明` の形ですべて出ます。そのときは、標準出力には何も出ません。

| 終了コード | 意味 |
|---|---|
| 0 | 成功 |
| 1 | 予期しない失敗（メモリ不足など） |
| 2 | 使い方の誤り、読めないファイル、書けない出力先 |
| 3 | 定義・入力・`--get` の名前の誤り、ブックの上限を超えた |
| 4 | 計算できたが、**出したものの中にエラー値がある**。JSON は出ている（`calc` だけ） |

- 自分で登録した関数は使えません。

---

## 12. 書く前に確認すること

1. セル名の大文字と小文字を、定義と参照でそろえたか
2. 表にない関数（ROUND / MAX / MIN など）を使っていないか。使うなら `book.getFunctions().register(...)` で登録したか
3. 比較を続けて書いていないか（`1<x<9` ではなく `AND(1<x, x<9)`）
4. テーブルの番号は1から数えたか（式でも `getCell(行, 列)` でも）、`R`/`C` は大文字か
5. グループ・テーブルを、関数の引数以外（演算子など）に書いていないか
6. 2つ目以降のシートのグループに、セル名で `addCell` していないか
7. 日時を文字列で入れるなら、ISO 8601 の形（`2026-05-10`、`2026-05-10 03:14`）にしたか。日時と数値を比べていないか
8. 数値を表示するときに `getValueString()` ではなく `asNumber().toPlainString()` を使ったか
9. 計算が終わったら、`book.getErrorOriginCells()` が空かを確認したか。空でなければ、そのセルの式の `position()` の部分を直す

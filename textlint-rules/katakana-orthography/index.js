// Checks how loanwords are written in katakana (see templates/style-guide.md).
// - "ヴ" is not used; write the バ row instead (公用文作成の考え方).
// - Small kana appear only in the combinations of the tables of 外来語の表記
//   (1991 Cabinet notice), plus the ordinary ャュョ after the イ column.
// - A word of three or more morae drops its final long vowel mark: サーバ, ワーカ,
//   メモリ, not サーバー, ワーカー, メモリー. Shorter words keep it: キー, エラー.
//   Only the end of a katakana run is checked; long marks inside compounds
//   (ワーカースレッド) are left to prh.
// Options: { "allow": ["<word that keeps its final long vowel mark>", ...] }.
"use strict";

const SMALL = "ァィゥェォャュョヮ";
// Combinations with a small vowel in table 1 and table 2 of 外来語の表記, without ヴ.
const VOWEL_PAIRS = new Set([
  "シェ", "チェ", "ツァ", "ツェ", "ツォ", "ティ", "ファ", "フィ", "フェ", "フォ", "ジェ", "ディ",
  "イェ", "ウィ", "ウェ", "ウォ", "クァ", "クィ", "クェ", "クォ", "ツィ", "グァ",
]);
const YOON_BASE = "キシチニヒミリギジビピ";
const YOON_EXTRA = new Set(["デュ", "テュ", "フュ"]);
const RUN = /[ァ-ヶー]+/g;

function morae(word) {
  let n = 0;
  for (const ch of word) if (!SMALL.includes(ch)) n++;
  return n;
}

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, locator } = context;
  const allow = new Set(options.allow ?? []);
  const err = (node, index, length, message) =>
    report(node, new RuleError(message, { padding: locator.range([index, index + length]) }));
  return {
    [Syntax.Str](node) {
      const text = getSource(node);
      for (const m of text.matchAll(RUN)) {
        const word = m[0];
        [...word].forEach((ch, i) => {
          const at = m.index + i;
          if (ch === "ヴ") {
            err(node, at, 1, `"${word}": 「ヴ」は使わず、バ行で書いてください (公用文作成の考え方)。`);
          } else if ("ヵヶヮ".includes(ch)) {
            err(node, at, 1, `"${word}": 小書きの「${ch}」は外来語の表記にありません。`);
          } else if ("ァィゥェォ".includes(ch)) {
            const pair = word[i - 1] + ch;
            if (!VOWEL_PAIRS.has(pair)) err(node, at - 1, 2, `"${word}": 「${pair}」は外来語の表記の第1表・第2表にありません。`);
          } else if ("ャュョ".includes(ch)) {
            const pair = word[i - 1] + ch;
            if (!YOON_BASE.includes(word[i - 1]) && !YOON_EXTRA.has(pair)) err(node, at - 1, 2, `"${word}": 「${pair}」は外来語の表記の第1表・第2表にありません。`);
          }
        });
        if (word.endsWith("ー") && !allow.has(word) && morae(word.replace(/ー+$/, "")) >= 3) {
          err(node, m.index, word.length, `"${word}": 3音以上の語は語末の長音符号を省いてください (${word.replace(/ー+$/, "")})。`);
        }
      }
    },
  };
};

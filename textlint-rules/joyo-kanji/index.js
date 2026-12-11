// Reports kanji outside the jōyō kanji list (常用漢字表, 2010 Cabinet notice), which
// 公用文作成の考え方 asks documents to keep to; jinmeiyō kanji are not allowed either.
// The list is the one bundled with textlint-rule-ja-joyo-or-jinmeiyo-kanji, read at run time.
// Options: { "allow": ["<kanji>", ...] }.
"use strict";

const fs = require("fs");

const source = fs.readFileSync(require.resolve("textlint-rule-ja-joyo-or-jinmeiyo-kanji"), "utf8");
const JOYO = new Set(source.match(/var joyoKanjis = \[(.*?)\];/s)[1].match(/'(.)'/gu).map((q) => q[1]));
const KANJI = /[㐀-鿿豈-﫿\u{20000}-\u{3ffff}]/gu;

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, locator } = context;
  const allow = new Set(options.allow ?? []);
  return {
    [Syntax.Str](node) {
      const text = getSource(node);
      for (const m of text.matchAll(KANJI)) {
        if (JOYO.has(m[0]) || allow.has(m[0])) continue;
        report(node, new RuleError(`「${m[0]}」は常用漢字表にありません。仮名で書くか、常用漢字の語に言い換えてください (公用文作成の考え方)。`, {
          padding: locator.range([m.index, m.index + m[0].length]),
        }));
      }
    },
  };
};

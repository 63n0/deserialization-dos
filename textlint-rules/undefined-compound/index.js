// Warns about a run of three or more nouns (a compound such as 循環経路上ノード数) that the page
// doesn't define and that isn't a known term. A page defines a term with *term* と呼びます (or
// *term* と呼ぶ). Known terms come from the `allow` option and from the expected terms in prh.ja.yml.
// The warning is a prompt for review, not a verdict: an ordinary compound such as ハッシュ計算
// can be added to `allow` once it is checked. Code, headings, tables, and links are skipped.
"use strict";
const fs = require("fs");
const path = require("path");
const { tokenize } = require("kuromojin");

function prhTerms(file) {
  try {
    const text = fs.readFileSync(file, "utf8");
    return [...text.matchAll(/^\s*-?\s*expected:\s*["']?([^"'\n]+)["']?\s*$/gm)].map((m) => m[1].trim());
  } catch {
    return [];
  }
}

function isNoun(t) {
  return (
    t.pos === "名詞" &&
    !["数", "非自立", "代名詞", "接尾"].includes(t.pos_detail_1) &&
    /^[\p{L}ー]+$/u.test(t.surface_form)
  );
}

function inside(node, types) {
  for (let n = node.parent; n; n = n.parent) if (types.includes(n.type)) return true;
  return false;
}

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, getFilePath } = context;
  const filePath = (getFilePath() || "").split(path.sep).join("/");
  const paths = options.paths || [];
  if (paths.length && !paths.some((p) => filePath.includes(p))) return {};
  const allow = new Set([...(options.allow || []), ...prhTerms(path.resolve(options.prh || "prh.ja.yml"))]);
  const seen = new Set();
  let defined = null;
  return {
    [Syntax.Document](node) {
      const source = getSource(node);
      defined = [...source.matchAll(/\*([^*\n]+)\*\s*と呼(?:びます|ぶ)/g)].map((m) => m[1]);
    },
    async [Syntax.Str](node) {
      if (inside(node, [Syntax.Header, Syntax.Table, Syntax.TableCell, Syntax.Link])) return;
      const tokens = await tokenize(node.value);
      let run = [];
      const flush = () => {
        if (run.length >= 3) {
          const word = run.map((t) => t.surface_form).join("");
          const known =
            [...allow].some((a) => word.includes(a) && a.length >= word.length - 1) ||
            defined.some((d) => d.includes(word) || word.includes(d));
          if (!known && !seen.has(word) && /[぀-ヿ一-鿿]/.test(word)) {
            seen.add(word);
            report(node, new RuleError(`「${word}」: 名詞が3つ以上続く語です。用語表にない語なら、使う前に定義してください (スタイルガイドの Define a page-specific term before its first use を参照)。`, { index: node.value.indexOf(word) }));
          }
        }
        run = [];
      };
      for (const t of tokens) {
        if (isNoun(t)) run.push(t);
        else flush();
      }
      flush();
    },
  };
};

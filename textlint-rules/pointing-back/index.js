// Reports a sentence that points back with 上述, 前述, 上記, or と変わりません but has no link.
// The link, in the same sentence, tells the reader what is meant: [前述](#増幅)の測定結果, or
// SerialDOS の場合と変わりません ([時間を制限する](…)を参照). Without one, name the thing instead.
// Code, headings, and tables are skipped.
//
// Options: { "paths": ["<path prefix>", ...] } limits the rule to files under those prefixes.
"use strict";
const path = require("path");

const POINTER = /上述|前述|上記|と変わりません/;
const LINK = "\u0001";

function textOf(node) {
  if (node.type === "Str") return node.value;
  if (node.type === "Code" || node.type === "InlineCode") return "コード";
  if (node.type === "Link") return LINK + node.children.map(textOf).join("");
  if (!node.children) return "";
  return node.children.map(textOf).join("");
}

function inside(node, types) {
  for (let n = node.parent; n; n = n.parent) if (types.includes(n.type)) return true;
  return false;
}

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getFilePath } = context;
  const file = path.relative(process.cwd(), getFilePath() || "").replace(/\\/g, "/");
  const paths = options.paths || [];
  if (paths.length && !paths.some((p) => file.startsWith(p))) return {};
  return {
    [Syntax.Paragraph](node) {
      if (inside(node, [Syntax.Table, Syntax.TableCell, Syntax.Header])) return;
      for (const sentence of textOf(node).split(/(?<=。)/)) {
        const m = sentence.match(POINTER);
        if (!m || sentence.includes(LINK)) continue;
        report(node, new RuleError(
          `"${m[0]}": 前の内容を指すときは、同じ文に指す節へのリンクを付けてください。リンクできない場合は、指す内容を名前で書いてください (スタイルガイドの Japanese writing を参照)。`));
      }
    },
  };
};

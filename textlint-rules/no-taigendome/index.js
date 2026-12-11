// Reports sentences of the body text that end with a noun (体言止め). Headings, list items and
// table cells are not checked. Citations such as [[1]](#参考文献) are ignored, and inline code
// counts as a noun. A parenthetical at the end of a sentence, such as a cross-reference, is skipped.
"use strict";
const { tokenize } = require("kuromojin");

const CITATION = /^\[\d+\]$/;

function textOf(node) {
  if (node.type === "Str") return node.value;
  if (node.type === "Code" || node.type === "InlineCode") return "コード";
  if (node.type === "Link" && CITATION.test(node.children.map(textOf).join(""))) return "";
  if (!node.children) return "";
  return node.children.map(textOf).join("");
}

function inside(node, types) {
  for (let n = node.parent; n; n = n.parent) if (types.includes(n.type)) return true;
  return false;
}

module.exports = function (context) {
  const { Syntax, RuleError, report } = context;
  return {
    async [Syntax.Paragraph](node) {
      if (inside(node, [Syntax.ListItem, Syntax.Table, Syntax.TableCell, Syntax.Header])) return;
      const text = textOf(node);
      const sentences = text.split("。").slice(0, -1);
      for (const sentence of sentences) {
        let body = sentence.trim();
        // Drop a trailing parenthetical, such as a cross-reference, and closing brackets.
        for (let prev = ""; prev !== body; ) {
          prev = body;
          body = body.replace(/[（(][^（）()]*[）)]$/u, "").replace(/[」』\]\s]+$/u, "").trim();
        }
        const tokens = (await tokenize(body)).filter((t) => t.pos !== "記号");
        const last = tokens[tokens.length - 1];
        if (last && last.pos === "名詞") {
          report(node, new RuleError(`Do not end a sentence with a noun (体言止め): "…${sentence.slice(-15)}。"`));
        }
      }
    },
  };
};

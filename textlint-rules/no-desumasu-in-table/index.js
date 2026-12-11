// Reports the polite style (です・ます) in table cells. Cells hold short facts, written in the
// plain style like list items; the preset checks list items with "preferInList".
"use strict";
const { analyzeDesumasu } = require("analyze-desumasu-dearu");

function textOf(node) {
  if (node.type === "Str") return node.value;
  if (node.type === "Code" || node.type === "InlineCode") return "X";
  if (!node.children) return "";
  return node.children.map(textOf).join("");
}

module.exports = function (context) {
  const { Syntax, RuleError, report } = context;
  return {
    async [Syntax.TableCell](node) {
      const found = await analyzeDesumasu(textOf(node));
      if (found.length > 0) {
        report(node, new RuleError(`Write table cells in the plain style, not with "${found[0].value}".`));
      }
    },
  };
};

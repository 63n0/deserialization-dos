// Reports a period at the end of a list item. An item is a point, not a sentence of the text,
// so it does not end with a period even if it holds several sentences.
// Options: { "period": "。", "ignoreUnder": [<heading>, ...] }.
// Nested lists are checked on their own. Lists under a heading named in "ignoreUnder"
// (by default the reference sections) are not checked.
"use strict";

function textOf(node) {
  if (node.type === "List") return "";
  if (node.type === "Str" || node.type === "Code" || node.type === "InlineCode") return node.value;
  if (!node.children) return "";
  return node.children.map(textOf).join("");
}

function headingBefore(node) {
  const parent = node.parent;
  if (!parent || !parent.children) return "";
  for (let i = parent.children.indexOf(node) - 1; i >= 0; i--) {
    const sibling = parent.children[i];
    if (sibling.type === "Header") return textOf(sibling).trim();
  }
  return "";
}

function underIgnoredHeading(node, ignored) {
  for (let n = node; n; n = n.parent) {
    if (n.type === "List" && ignored.includes(headingBefore(n))) return true;
  }
  return false;
}

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report } = context;
  const period = options.period ?? "。";
  const ignoreUnder = options.ignoreUnder ?? ["References", "参考文献"];
  return {
    [Syntax.ListItem](node) {
      if (underIgnoredHeading(node, ignoreUnder)) return;
      if (textOf(node).trim().endsWith(period)) {
        report(node, new RuleError(`A list item does not end with "${period}".`));
      }
    },
  };
};

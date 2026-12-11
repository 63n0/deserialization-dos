// Reports the period at the end of list items in a list whose items are all single sentences:
// such an item is a short point, not a sentence of the text. Lists with an item of several
// sentences are left alone.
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
    [Syntax.List](node) {
      if (underIgnoredHeading(node, ignoreUnder)) return;
      const items = node.children
        .filter((c) => c.type === Syntax.ListItem)
        .map((item) => ({ item, text: textOf(item).trim() }));
      const sentences = ({ text }) => text.replace(new RegExp(`${period}$`), "").split(period).length;
      const multi = items.some((i) => sentences(i) > 1);
      for (const i of items) {
        const ends = i.text.endsWith(period);
        if (!multi && ends) {
          report(i.item, new RuleError(
            `A list of single sentences does not end its items with "${period}".`));
        }
      }
    },
  };
};

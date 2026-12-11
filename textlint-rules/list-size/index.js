// Reports lists with too many items and list items whose own text is too long. A list
// should be a few short points; a longer discussion belongs in paragraphs or subsections.
// Options: { "maxItems": <items>, "maxItemLength": <characters> }.
// Nested lists, URLs and markup are not counted in an item's length. Lists under a heading
// named in "ignoreUnder" (by default the reference sections) are not checked.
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
  const ignoreUnder = options.ignoreUnder ?? ["References", "参考文献"];
  const maxItems = options.maxItems ?? 8;
  const max = options.maxItemLength ?? 250;
  return {
    [Syntax.List](node) {
      if (underIgnoredHeading(node, ignoreUnder)) return;
      const items = node.children.filter((c) => c.type === Syntax.ListItem).length;
      if (items > maxItems) {
        report(node, new RuleError(
          `List has ${items} items; keep it within ${maxItems}, or split it or write prose instead.`));
      }
    },
    [Syntax.ListItem](node) {
      if (underIgnoredHeading(node, ignoreUnder)) return;
      const length = [...textOf(node).replace(/\s+/g, " ").trim()].length;
      if (length > max) {
        report(node, new RuleError(
          `List item has ${length} characters; keep it within ${max}, or write a paragraph or a subsection instead.`));
      }
    },
  };
};

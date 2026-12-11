// Reports a code block, a table or a paragraph that holds only images directly after a heading.
// A section opens with text that says what the block shows; the block follows from the text.
"use strict";

function onlyImages(node) {
  const children = (node.children || []).filter((c) => !(c.type === "Str" && c.value.trim() === ""));
  return children.length > 0 && children.every((c) => c.type === "Image");
}

module.exports = function (context) {
  const { Syntax, RuleError, report } = context;
  return {
    [Syntax.Header](node) {
      const siblings = node.parent && node.parent.children;
      if (!siblings) return;
      const next = siblings[siblings.indexOf(node) + 1];
      if (!next) return;
      const block = next.type === Syntax.CodeBlock || next.type === "Table" ||
        (next.type === Syntax.Paragraph && onlyImages(next));
      if (block) {
        report(next, new RuleError(
          "A heading is followed by text, not directly by a code block, a table or a figure. Introduce the block in a sentence."));
      }
    },
  };
};

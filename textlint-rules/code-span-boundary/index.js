// Reports inline code that touches a letter, a digit, a hyphen, or a dash, such as `try`–`catch`
// or `HashSet`s. Inline code is for an identifier or a command shown as typed, so it stands
// apart from the words around it: before and after it there is a space, the start or end of a
// line, or punctuation. Kana and kanji count as letters.
"use strict";

const TOUCHING = /[\p{L}\p{N}\-‐‑‒–—―]/u;

module.exports = function (context) {
  const { Syntax, RuleError, report, getSource } = context;
  let source = null;
  return {
    [Syntax.Document](node) {
      source = getSource(node);
    },
    [Syntax.Code](node) {
      const [start, end] = node.range;
      const before = source[start - 1] ?? "";
      const after = source[end] ?? "";
      if (TOUCHING.test(before) || TOUCHING.test(after)) {
        const word = `${before}${source.slice(start, end)}${after}`;
        report(node, new RuleError(
          `Separate inline code from the words around it, or write an ordinary word without code format: "${word}" (style guide: Don't put part of an ordinary word in code format)`));
      }
    },
  };
};

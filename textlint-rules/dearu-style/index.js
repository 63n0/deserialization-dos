// The plain style (常体) uses the である form, not the だ form (公用文作成の考え方).
// Reports だ, だった and だろう at the end of a sentence, a list item or a table cell.
// The past tense of verbs (読んだ, 泳いだ) is left alone: a だ after ん or い is not reported.
"use strict";

const DA = /(?<![んい])(だった|だろう|だ)(?=[。」）)]|$)/g;
const DEARU = { "だ": "である", "だった": "であった", "だろう": "であろう" };

module.exports = function (context) {
  const { Syntax, RuleError, report, getSource, locator } = context;
  return {
    [Syntax.Str](node) {
      const text = getSource(node);
      for (const m of text.matchAll(DA)) {
        report(node, new RuleError(`「${m[1]}」: 常体は「${DEARU[m[1]]}」の形で書いてください (公用文作成の考え方)。`, {
          padding: locator.range([m.index, m.index + m[1].length]),
        }));
      }
    },
  };
};

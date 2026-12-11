// Reports words and phrases that the documents do not use.
// Options: { "words": [{ "pattern": "<regular expression>", "message": "<why and what instead>" }] }.
"use strict";

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, locator } = context;
  const words = (options.words ?? []).map((w) => ({ re: new RegExp(w.pattern, "g"), message: w.message }));
  return {
    [Syntax.Str](node) {
      const text = getSource(node);
      for (const { re, message } of words) {
        for (const m of text.matchAll(re)) {
          report(node, new RuleError(`"${m[0]}": ${message}`, {
            padding: locator.range([m.index, m.index + m[0].length]),
          }));
        }
      }
    },
  };
};

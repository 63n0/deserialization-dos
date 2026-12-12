// Reports words and phrases that the documents do not use.
// Options: { "words": [{ "pattern": "<regular expression>", "message": "<why and what instead>",
//   "paths": ["<path prefix>", ...] }] }.
// A word with "paths" applies only to files under one of those prefixes (relative to the
// repository root). It lets a stricter rule cover the documents that already follow it while
// the others are revised; add a prefix when a document has been revised.
"use strict";

const path = require("path");

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, locator, getFilePath } = context;
  const file = path.relative(process.cwd(), getFilePath() || "").replace(/\\/g, "/");
  const words = (options.words ?? [])
    .filter((w) => !w.paths || w.paths.some((p) => file.startsWith(p)))
    .map((w) => ({ re: new RegExp(w.pattern, "g"), message: w.message }));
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

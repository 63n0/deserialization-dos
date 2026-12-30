// Reports words and phrases that the documents do not use.
// Options: {
//   "scopes": { "<name>": ["<path prefix>", ...] },
//   "words": [{ "rule": "<style rule ID>", "pattern": "<regular expression>",
//               "message": "<why and what instead>", "scope": "<name>" | "paths": ["<path prefix>", ...] }]
// }
// "rule" names the rule in style/ that the word serves, such as S-1; it is appended to the message.
// A word with "scope" or "paths" applies only to files under one of those prefixes (relative to
// the repository root). A scope lets many words share one list of documents, such as the
// documents already revised under the Japanese writing rules; add a prefix there when a document
// has been revised (see style/README.md).
"use strict";

const path = require("path");

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, locator, getFilePath } = context;
  const file = path.relative(process.cwd(), getFilePath() || "").replace(/\\/g, "/");
  const scopes = options.scopes ?? {};
  const prefixes = (w) => (w.scope ? scopes[w.scope] ?? [] : w.paths);
  const words = (options.words ?? [])
    .filter((w) => {
      const p = prefixes(w);
      return !p || p.some((prefix) => file.startsWith(prefix));
    })
    .map((w) => ({
      re: new RegExp(w.pattern, "g"),
      message: w.rule ? `${w.message} (${w.rule})` : w.message,
    }));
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

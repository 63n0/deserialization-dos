// Reports a sentence that only gives the reason for the previous one and ends in ためです,
// unless it opens with これは or なぜなら. Checked only under options.paths.
"use strict";

const path = require("path");

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, getFilePath } = context;
  const file = path.relative(process.cwd(), getFilePath() || "").replace(/\\/g, "/");
  if (!(options.paths ?? []).some((p) => file.startsWith(p))) return {};
  return {
    [Syntax.Paragraph](node) {
      for (const sentence of getSource(node).split("。")) {
        const body = sentence.trim().replace(/\s*\([^()]*(?:\([^()]*\)[^()]*)*\)$/u, "");
        if (/ためです$/u.test(body) && !/^(?:これは|なぜなら)/u.test(body)) {
          report(node, new RuleError(`理由は「〜ため、〜です」のように結論より前に書くか、「これは」「なぜなら」で始めてください (スタイルガイドの Give the reason before the claim を参照): "…${body.slice(-20)}"`));
        }
      }
    },
  };
};

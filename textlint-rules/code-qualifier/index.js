// Reports a method name in inline code, such as `toString()`, without メソッド before it.
// In an enumeration the first name carries the noun. Checked only under options.paths.
"use strict";

const path = require("path");

const QUALIFIED = /(?:メソッド|コンストラクタ|関数)\s?$/u;
const ENUMERATED = /`(?:\s?\[[^\]]*\]\([^)]*\))?(?:、|\s?(?:と|や|又は|及び)(?:メソッド)?\s?)$/u;

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, getFilePath } = context;
  const file = path.relative(process.cwd(), getFilePath() || "").replace(/\\/g, "/");
  if (!(options.paths ?? []).some((p) => file.startsWith(p))) return {};
  return {
    [Syntax.Code](node) {
      if (!/\(\)$/.test(node.value)) return;
      let block = node.parent;
      while (block.parent && block.type !== Syntax.Paragraph && block.type !== Syntax.TableCell) block = block.parent;
      const before = getSource(block).slice(0, node.range[0] - block.range[0]);
      if (QUALIFIED.test(before) || ENUMERATED.test(before)) return;
      report(node, new RuleError(`\`${node.value}\` の前に「メソッド」を付けてください (スタイルガイドの Say what a code name is を参照)。`));
    },
  };
};

// Reports tables that are too large or have cells that are too long. A table should hold
// short, genuinely tabular facts; conditions and discussion belong in prose.
// Options: { "maxRows": <body rows>, "maxColumns": <columns>, "maxCellLength": <characters> }.
"use strict";

function textOf(node) {
  if (node.type === "Str" || node.type === "Code" || node.type === "InlineCode") return node.value;
  if (!node.children) return "";
  return node.children.map(textOf).join("");
}

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report } = context;
  const maxRows = options.maxRows ?? 12;
  const maxColumns = options.maxColumns ?? 6;
  const maxCellLength = options.maxCellLength ?? 100;
  return {
    [Syntax.Table](node) {
      const rows = node.children.filter((r) => r.type === Syntax.TableRow);
      const bodyRows = rows.length - 1;
      const columns = Math.max(...rows.map((r) => r.children.length));
      if (bodyRows > maxRows) {
        report(node, new RuleError(`Table has ${bodyRows} rows; keep it within ${maxRows}, or split it.`));
      }
      if (columns > maxColumns) {
        report(node, new RuleError(`Table has ${columns} columns; keep it within ${maxColumns}.`));
      }
      for (const row of rows) {
        for (const cell of row.children) {
          const length = [...textOf(cell).trim()].length;
          if (length > maxCellLength) {
            report(cell, new RuleError(
              `Table cell has ${length} characters; keep it within ${maxCellLength}, and explain the rest in prose.`));
          }
        }
      }
    },
  };
};

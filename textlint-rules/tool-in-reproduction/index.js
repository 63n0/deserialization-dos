// Reports the syntax of dsdos outside the Reproduction section of a document under docs/: a
// --param option, a parameter assignment such as `depth=26` or `cycle=self`, a chain of
// `method:gadget` links, and a code span directly followed by "parameter" (パラメータ).
// The documents explain a technique by its concepts (the classes, the graph, the methods it
// reaches); how dsdos spells them belongs to Reproduction, which links to the tool's README.
// Options: { "params": ["depth", ...], "sections": ["Reproduction", "再現"] }.
"use strict";

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getSource, getFilePath } = context;
  const params = options.params ?? [];
  const sections = options.sections ?? ["Reproduction", "再現"];
  const file = (getFilePath() || "").replace(/\\/g, "/");
  if (!/(^|\/)docs\//.test(file)) return {};

  const escape = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const assignment = new RegExp(`(?:^|\\s)(?:${params.map(escape).join("|")})=\\S`);
  const chain = /^[a-z]+:[a-z]+(?:,[a-z]+:[a-z]+)*$/;
  const message = "Explain the technique by its concepts, not by the syntax of dsdos. " +
    "Name the classes, the graph, or the method instead; parameter names and values belong in Reproduction " +
    "(see Concepts before the tool in templates/style-guide.md).";

  let inReproduction = false;
  const headingText = (node) => getSource(node).replace(/^#+\s*/, "").trim();

  return {
    [Syntax.Header](node) {
      if (node.depth <= 2) inReproduction = sections.includes(headingText(node));
    },
    [Syntax.Code](node) {
      if (inReproduction) return;
      const value = node.value;
      const flagged = /(?:^|\s)--param\b/.test(value) ||
        (params.length > 0 && assignment.test(value)) || chain.test(value);
      const siblings = node.parent && node.parent.children;
      const next = siblings && siblings[siblings.indexOf(node) + 1];
      const named = next && next.type === Syntax.Str && /^\s*(?:parameters?\b|パラメータ)/.test(next.value);
      if (flagged || named) report(node, new RuleError(`"${value}": ${message}`));
    },
  };
};

// Checks that the lint configuration and the style rules in style/ agree (see style/README.md):
// - every banned-words entry names a rule ID that is a heading in style/*.md,
// - every rule ID quoted in a message of a local rule exists,
// - every banned-words scope that an entry uses is defined,
// - the list of revised documents is the same in every rule that has one.
"use strict";
const fs = require("fs");
const path = require("path");

const root = path.join(__dirname, "..");
const read = (f) => fs.readFileSync(path.join(root, f), "utf8");
const errors = [];

const ids = new Set();
for (const f of fs.readdirSync(path.join(root, "style"))) {
  if (!f.endsWith(".md")) continue;
  for (const m of read(`style/${f}`).matchAll(/^### ([A-Z]-\d+) /gm)) {
    if (ids.has(m[1])) errors.push(`style/${f}: rule ${m[1]} is defined twice`);
    ids.add(m[1]);
  }
}

for (const config of [".textlintrc.ja.json", ".textlintrc.en.json"]) {
  const rules = JSON.parse(read(config)).rules;
  const bw = rules["banned-words"];
  const scopes = bw.scopes ?? {};
  bw.words.forEach((w, i) => {
    const where = `${config}: banned-words entry ${i} (${w.pattern.slice(0, 30)})`;
    if (!w.rule) errors.push(`${where} has no rule ID`);
    else if (!ids.has(w.rule)) errors.push(`${where} names ${w.rule}, which is not in style/`);
    if (w.scope && !scopes[w.scope]) errors.push(`${where} uses the undefined scope ${w.scope}`);
  });
  if (scopes.revised) {
    const revised = JSON.stringify([...scopes.revised].sort());
    for (const name of ["sentence-hints", "pointing-back", "undefined-compound"]) {
      const paths = rules[name] && rules[name].paths;
      if (JSON.stringify([...(paths ?? [])].sort()) !== revised) {
        errors.push(`${config}: the paths of ${name} differ from banned-words.scopes.revised`);
      }
    }
  }
}

for (const dir of fs.readdirSync(path.join(root, "textlint-rules"))) {
  const file = `textlint-rules/${dir}/index.js`;
  if (!fs.existsSync(path.join(root, file))) continue;
  for (const m of read(file).matchAll(/\(([A-Z]-\d+)\)/g)) {
    if (!ids.has(m[1])) errors.push(`${file}: a message names ${m[1]}, which is not in style/`);
  }
}

if (errors.length) {
  console.error(errors.join("\n"));
  process.exit(1);
}
console.log(`Lint configuration matches ${ids.size} rules in style/.`);

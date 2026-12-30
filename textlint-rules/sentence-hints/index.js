// Warns about sentence patterns that the Japanese writing rules of the style guide ask a reviewer
// to look at. Each check finds candidates only; whether to rewrite is decided in review, so run
// the rule with "severity": "warning". Code, headings, and tables are skipped.
//
// Checks (each can be turned off with `"<name>": false`):
// - topic-wa:      a sentence with two or more topic markers は (には, とは, からは, までは, and ではない don't count),
//                  unless it contrasts with 一方 or が、
// - ika:           以下 that isn't followed by の図, の表, のとおり, or の各, or used for a number
// - double-cond:   a sentence with both たら and れば (a condition inside a condition)
// - short-comma:   a comma after は, が, or も followed by a predicate of up to six characters
// - many-commas:   three or more commas in a sentence
// - bai:           倍 after something other than a number (再帰の深さ倍)
// - teido:         程度 after something other than a number or a unit (増幅の程度)
// - root:          ルートノード, or ルート not followed by オブジェクト
// - dsdos:         dsdos outside a link and outside code
// - same-start:    a sentence that starts with 同じ
// - stop:          止まる or 止める in a sentence that names a payload or a technique
// - section-intro: など or 例えば in the opening paragraphs of a section that has subsections
//                  (an example that belongs in a subsection)
// - repeated-noun: the same standalone noun twice within 12 characters of a sentence (要素を追加するときに要素の)
// - two-contrasts: a paragraph with two しかし
// - list-label:    a list item whose bold label is followed by a colon and the explanation on the same line
//
// Options: { "paths": ["<path prefix>", ...] } limits the rule to files under those prefixes.
"use strict";
const path = require("path");
const { tokenize } = require("kuromojin");

const CITATION = /^\[\d+\]$/;

function textOf(node) {
  if (node.type === "Str") return node.value;
  if (node.type === "Code" || node.type === "InlineCode") return "コード";
  if (node.type === "Link" && CITATION.test(node.children.map(textOf).join(""))) return "";
  if (!node.children) return "";
  return node.children.map(textOf).join("");
}

function inside(node, types) {
  for (let n = node.parent; n; n = n.parent) if (types.includes(n.type)) return true;
  return false;
}

function excerpt(sentence) {
  const s = sentence.trim();
  return s.length > 30 ? `${s.slice(0, 30)}…` : s;
}

async function repeatedNoun(sentence) {
  const tokens = await tokenize(sentence);
  let pos = 0;
  const seen = new Map();
  const isNoun = (t) => t && t.pos === "名詞";
  for (const [i, t] of tokens.entries()) {
    const start = pos;
    pos += t.surface_form.length;
    if (t.pos !== "名詞" || ["数", "非自立", "代名詞", "接尾"].includes(t.pos_detail_1)) continue;
    // Only a noun on its own, not a part of a compound such as ハッシュ値 or ハッシュ計算.
    if (isNoun(tokens[i - 1]) || isNoun(tokens[i + 1])) continue;
    if (t.surface_form.length < 2 || !/^[\p{L}ー]+$/u.test(t.surface_form) || t.surface_form === "コード") continue;
    const prev = seen.get(t.surface_form);
    if (prev !== undefined && start - prev <= 12) return t.surface_form;
    seen.set(t.surface_form, start);
  }
  return null;
}

async function topicCount(sentence) {
  const tokens = await tokenize(sentence);
  let count = 0;
  tokens.forEach((t, i) => {
    if (t.surface_form !== "は" || t.pos !== "助詞") return;
    const prev = tokens[i - 1];
    if (prev && prev.pos === "助詞" && ["に", "と", "から", "まで"].includes(prev.surface_form)) return;
    const next = tokens[i + 1];
    if (prev && prev.surface_form === "で" && next && /^な/.test(next.surface_form)) return; // ではない
    count++;
  });
  return count;
}

const IKA = /以下(?!の(?:図|表|とおり|各))/g;
const IKA_NUMBER = /[0-9A-Za-z)`/]\s?$/;
const SHORT_COMMA = /[はがも]、[^、。]{1,6}。/g;
const BAI = /(?<![0-9０-９一二三四五六七八九十百千万億数何]\s?)倍/g;
const TEIDO = /(?<![0-9０-９一二三四五六七八九十百千万億数]\s?(?:[A-Za-zµ%]+|[段個回件倍秒分桁行]|バイト|ミリ秒)?\s?)程度/g;
const STOP = /止[まめ]/;
const STOP_OBJECT = /ペイロード|SerialDOS|Turtles|Pufferfish|手法/;
const ROOT = /ルート(?:ノード|(?!オブジェクト))/g;

module.exports = function (context, options = {}) {
  const { Syntax, RuleError, report, getFilePath } = context;
  const file = path.relative(process.cwd(), getFilePath() || "").replace(/\\/g, "/");
  const paths = options.paths || [];
  if (paths.length && !paths.some((p) => file.startsWith(p))) return {};
  const on = (name) => options[name] !== false;
  return {
    [Syntax.Document](node) {
      if (!on("section-intro")) return;
      let depth = 0;
      let intro = [];
      for (const child of node.children) {
        if (child.type === Syntax.Header) {
          if (child.depth > depth) {
            for (const p of intro) {
              const text = textOf(p);
              if (/など|例えば/.test(text)) {
                report(p, new RuleError(
                  `小節を持つ節の冒頭では、小節が何を扱うかだけを述べ、小節で述べる具体例や条件を先取りしないでください (スタイルガイドの Structure を参照): "${excerpt(text)}"`));
              }
            }
          }
          depth = child.depth;
          intro = [];
        } else if (child.type === Syntax.Paragraph) {
          intro.push(child);
        }
      }
    },
    [Syntax.Str](node) {
      if (!on("dsdos") || inside(node, [Syntax.Link, Syntax.Table, Syntax.TableCell, Syntax.Header])) return;
      if (/dsdos/.test(node.value)) {
        report(node, new RuleError(
          "本文で dsdos に触れるときは、毎回 tools/ の README へのリンクにしてください (スタイルガイドの Japanese writing を参照)。"));
      }
    },
    [Syntax.ListItem](node) {
      if (!on("list-label")) return;
      const first = context.getSource(node).split("\n")[0];
      if (/^\s*[-*]\s+\*\*.+?\*\*[^。：:]*[：:]\s*\S/.test(first)) {
        report(node, new RuleError(
          `リスト項目のラベルと説明は行を分けてください (スタイルガイドの Break the line before a list item's explanation を参照): "${excerpt(first)}"`));
      }
    },
    async [Syntax.Paragraph](node) {
      if (inside(node, [Syntax.Table, Syntax.TableCell, Syntax.Header])) return;
      const text = textOf(node);
      if (on("two-contrasts") && (text.match(/しかし/g) || []).length >= 2) {
        report(node, new RuleError(
          "1つの段落で「しかし」を2回使っています。段落を分けるか、論の順序を変えてください (スタイルガイドの Test every sentence with a conjunction を参照)。"));
      }
      const sentences = text.split(/(?<=。)/);
      for (const sentence of sentences) {
        if (on("topic-wa") && !/一方|が、/.test(sentence) && (await topicCount(sentence)) >= 2) {
          report(node, new RuleError(
            `「は」が1文に2回あります。対比でなければ文を分けるか「が」に変えてください。対比なら述語を同じ動詞か対義語にしてください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
        }
        if (on("ika")) {
          for (const m of sentence.matchAll(IKA)) {
            if (IKA_NUMBER.test(sentence.slice(0, m.index))) continue;
            report(node, new RuleError(
              `「以下」は直後の図、表、リストを指すときだけ使ってください。節の内容を予告せず、説明を始めてください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
          }
        }
        if (on("double-cond") && /たら/.test(sentence) && /れば/.test(sentence)) {
          report(node, new RuleError(
            `「たら」と「れば」が1文にあります。仮定の中に仮定を入れず、前提を前の文に分けるか「…した時点で」と書いてください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
        }
        if (on("bai")) {
          for (const m of sentence.matchAll(BAI)) {
            report(node, new RuleError(
              `「倍」は数値にだけ付け、「再帰の深さを掛けた量」のように書いてください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
          }
        }
        if (on("teido")) {
          for (const m of sentence.matchAll(TEIDO)) {
            report(node, new RuleError(
              `「程度」は数値や単位の後 (100 B 程度) にだけ付け、「何がどれだけ増幅されるか」のように中身で書いてください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
          }
        }
        if (on("root")) {
          for (const m of sentence.matchAll(ROOT)) {
            report(node, new RuleError(
              `"${m[0]}": 「ルート」を単独で使わず、「ルートオブジェクト」と書くか役割 (トランポリンなど) で呼んでください (スタイルガイドの Japanese writing を参照)。`));
          }
        }
        if (on("same-start")) {
          if (/^[\s「(]*同じ/.test(sentence)) {
            report(node, new RuleError(
              `文頭の「同じ」で前の文を指さず、「この」「同」「当該」を使ってください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
          }
        }
        if (on("stop") && STOP.test(sentence) && STOP_OBJECT.test(sentence)) {
          report(node, new RuleError(
            `「止まる」「止める」は処理にだけ使い、ペイロードや手法には「失敗する」「拒否する」「防ぐ」のように何が起きるかを書いてください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
        }
        if (on("repeated-noun")) {
          const noun = await repeatedNoun(sentence);
          if (noun) {
            report(node, new RuleError(
              `"${noun}": 1文の中で同じ名詞を繰り返さず、「追加する要素のハッシュ値」のように修飾でまとめてください (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
          }
        }
        if (on("many-commas") && (sentence.match(/、/g) || []).length >= 3) {
          report(node, new RuleError(
            `読点が1文に3つ以上あります。係る先が近い語の後の読点を省くか、文を分けてください。並列の区切りならこのままで構いません (スタイルガイドの Japanese writing を参照): "${excerpt(sentence)}"`));
        }
        if (on("short-comma")) {
          for (const m of sentence.matchAll(SHORT_COMMA)) {
            report(node, new RuleError(
              `短い述語の前に読点を打たないでください (スタイルガイドの Japanese writing を参照): "…${m[0]}"`));
          }
        }
      }
    },
  };
};

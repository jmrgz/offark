// Small Markdown -> HTML renderer for the printable packs (no dependencies).
// Covers what the OffArk guides use: headings, paragraphs, nested ordered/unordered
// lists, task lists, tables, blockquotes, fences, images, links, **bold**, *italic*, `code`.
// Everything that depends on the document (images, links, fenced blocks) goes through ctx.

export const esc = (s) => String(s ?? "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

const LIST_RE = /^(\s*)([-*+]|\d+[.)])\s+(.*)$/;
const FENCE_RE = /^\s*```\s*([\w-]*)\s*$/;
const HEAD_RE = /^(#{1,6})\s+(.*?)\s*#*\s*$/;
const HR_RE = /^\s*((\*\s*){3,}|(-\s*){3,}|(_\s*){3,})$/;
const indentOf = (l) => l.match(/^\s*/)[0].length;
const isTableStart = (lines, i) => /^\s*\|/.test(lines[i]) && i + 1 < lines.length && /^\s*\|?\s*:?-{2,}/.test(lines[i + 1]);
const isBlockStart = (lines, i) => {
  const l = lines[i];
  return FENCE_RE.test(l) || HEAD_RE.test(l) || LIST_RE.test(l) || HR_RE.test(l) || /^\s*>/.test(l) || isTableStart(lines, i);
};

export function inline(src, ctx) {
  const codes = [];
  let s = String(src).replace(/`([^`]+)`/g, (_m, c) => { codes.push(c); return `\u0000${codes.length - 1}\u0000`; });
  s = esc(s);
  s = s.replace(/!\[([^\]]*)\]\(([^)\s]+)\)/g, (_m, alt, href) => ctx.image ? ctx.image(href, alt, { inline: true }) : "");
  s = s.replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, (_m, text, href) => ctx.link ? ctx.link(text, href) : text);
  s = s.replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>").replace(/__(.+?)__/g, "<strong>$1</strong>");
  s = s.replace(/(^|[^*\w])\*(?!\s)([^*]+?)\*(?!\w)/g, "$1<em>$2</em>").replace(/(^|[^\w])_(?!\s)([^_]+?)_(?!\w)/g, "$1<em>$2</em>");
  s = s.replace(/\u0000(\d+)\u0000/g, (_m, n) => `<code>${esc(codes[+n])}</code>`);
  return s;
}

export function renderMarkdown(md, ctx) {
  const text = String(md).replace(/\r\n?/g, "\n").replace(/<!--[\s\S]*?-->/g, "");
  return renderBlocks(text.split("\n"), ctx).map((b) => b.html).join("\n");
}

// Returns [{ type, html, items? }] with headings glued to the block that follows them.
export function renderBlocks(lines, ctx) {
  const out = [];
  let i = 0;
  while (i < lines.length) {
    const line = lines[i];
    if (!line.trim()) { i++; continue; }
    let m;
    if ((m = line.match(FENCE_RE))) {
      const buf = [];
      i++;
      while (i < lines.length && !/^\s*```\s*$/.test(lines[i])) buf.push(lines[i++]);
      i++;
      out.push({ type: "block", html: ctx.fence ? ctx.fence(m[1], buf.join("\n")) : `<pre>${esc(buf.join("\n"))}</pre>` });
      continue;
    }
    if ((m = line.match(HEAD_RE))) {
      const lvl = m[1].length;
      out.push({ type: "h", html: ctx.heading ? ctx.heading(lvl, m[2]) : `<h${lvl}>${inline(m[2], ctx)}</h${lvl}>` });
      i++;
      continue;
    }
    if (HR_RE.test(line)) { out.push({ type: "hr", html: "<hr>" }); i++; continue; }
    if (isTableStart(lines, i)) {
      const rows = [];
      while (i < lines.length && /^\s*\|/.test(lines[i])) rows.push(lines[i++]);
      out.push({ type: "table", html: renderTable(rows, ctx), items: rows.length });
      continue;
    }
    if (/^\s*>/.test(line)) {
      const buf = [];
      while (i < lines.length && /^\s*>/.test(lines[i])) buf.push(lines[i++].replace(/^\s*>\s?/, ""));
      out.push({ type: "quote", html: `<blockquote>${renderBlocks(buf, ctx).map((b) => b.html).join("\n")}</blockquote>` });
      continue;
    }
    if (LIST_RE.test(line)) {
      const r = parseList(lines, i, ctx);
      out.push({ type: "list", html: r.html, items: r.count });
      i = r.next;
      continue;
    }
    if ((m = line.trim().match(/^!\[([^\]]*)\]\(([^)\s]+)\)$/))) {
      out.push({ type: "figure", html: ctx.image ? ctx.image(m[2], m[1], { inline: false }) : "" });
      i++;
      continue;
    }
    const buf = [line];
    i++;
    while (i < lines.length && lines[i].trim() && !isBlockStart(lines, i)) buf.push(lines[i++]);
    const joined = buf.map((l, k) => (k < buf.length - 1 && /( {2}|\\)$/.test(l) ? l.replace(/\\$/, "").trimEnd() + "\u0001" : l.trim())).join(" ");
    out.push({ type: "p", html: `<p>${inline(joined, ctx).replace(/\u0001 ?/g, "<br>")}</p>` });
  }
  return glue(out);
}

// Keep a heading on the same page as the start of what follows it.
function glue(blocks) {
  const res = [];
  for (let k = 0; k < blocks.length; k++) {
    const b = blocks[k], n = blocks[k + 1];
    if (b.type === "h" && n && n.type !== "h") {
      const small = n.type === "p" || n.type === "figure" || n.type === "quote" || n.type === "hr" ||
        (n.type === "table" && n.items <= 10) || (n.type === "list" && n.items <= 6);
      if (small) { res.push({ type: "keep", html: `<div class="keep">${b.html}\n${n.html}</div>` }); k++; continue; }
    }
    res.push(b);
  }
  return res;
}

function splitRow(row) {
  let r = row.trim();
  if (r.startsWith("|")) r = r.slice(1);
  if (r.endsWith("|") && !r.endsWith("\\|")) r = r.slice(0, -1);
  return r.split(/(?<!\\)\|/).map((c) => c.trim().replace(/\\\|/g, "|"));
}

function renderTable(rows, ctx) {
  const head = splitRow(rows[0]);
  const aligns = splitRow(rows[1]).map((c) => (/^:-+:$/.test(c) ? "center" : /-+:$/.test(c) ? "right" : ""));
  const cell = (tag, c, k) => `<${tag}${aligns[k] ? ` style="text-align:${aligns[k]}"` : ""}>${inline(c, ctx)}</${tag}>`;
  const body = rows.slice(2).map((r) => `<tr>${splitRow(r).map((c, k) => cell("td", c, k)).join("")}</tr>`).join("\n");
  const hasHead = head.some((h) => h);
  return `<table class="md${rows.length - 2 > 12 ? " long" : ""}">${hasHead ? `<thead><tr>${head.map((c, k) => cell("th", c, k)).join("")}</tr></thead>` : ""}<tbody>${body}</tbody></table>`;
}

function dedent(line, n) {
  let k = 0;
  while (k < n && k < line.length && line[k] === " ") k++;
  return line.slice(k);
}

function parseList(lines, i, ctx) {
  const first = lines[i].match(LIST_RE);
  const base = first[1].length;
  const ordered = /\d/.test(first[2]);
  const items = [];
  let cur = null;
  while (i < lines.length) {
    const line = lines[i];
    if (!line.trim()) {
      let j = i + 1;
      while (j < lines.length && !lines[j].trim()) j++;
      if (j >= lines.length) { i = j; break; }
      const lm = lines[j].match(LIST_RE);
      if (lm && lm[1].length <= base + 1 && /\d/.test(lm[2]) === ordered) { cur.lines.push(""); i = j; continue; }
      if (indentOf(lines[j]) > base && cur) { cur.lines.push(""); i = j; continue; }
      i = j;
      break;
    }
    const lm = line.match(LIST_RE);
    if (lm && lm[1].length <= base + 1) {
      if (/\d/.test(lm[2]) !== ordered) break;
      cur = { lines: [lm[3]], indent: lm[1].length + lm[2].length + 1, start: ordered ? parseInt(lm[2], 10) : null };
      items.push(cur);
      i++;
      continue;
    }
    if (!cur) break;
    if (indentOf(line) <= base && !lm && isBlockStart(lines, i)) break;
    cur.lines.push(dedent(line, cur.indent));
    i++;
  }
  const sub = { ...ctx, inList: true };
  const lis = items.map((it) => {
    let cls = "";
    const tm = it.lines[0].match(/^\[( |x|X)\]\s+(.*)$/);
    if (tm) { cls = ' class="task"'; it.lines[0] = tm[2]; }
    const inner = renderBlocks(it.lines, sub).map((b) => b.html).join("\n");
    return `<li${cls}>${tm ? '<span class="box"></span>' : ""}${inner}</li>`;
  });
  const isTask = lis.some((l) => l.startsWith('<li class="task"'));
  const tag = ordered ? "ol" : "ul";
  const start = ordered && items[0].start !== 1 ? ` start="${items[0].start}"` : "";
  return { html: `<${tag}${start}${isTask ? ' class="tasks"' : ""}>\n${lis.join("\n")}\n</${tag}>`, next: i, count: items.length };
}

// ---------------------------------------------------------------------------
// Helpers for pocket cards: the top-level items of the first ordered list (raw Markdown).
export function firstOrderedList(md) {
  const lines = String(md).replace(/\r\n?/g, "\n").replace(/<!--[\s\S]*?-->/g, "").split("\n");
  let inFence = false;
  for (let i = 0; i < lines.length; i++) {
    if (FENCE_RE.test(lines[i])) { inFence = !inFence; continue; }
    if (inFence) continue;
    const m = lines[i].match(LIST_RE);
    if (!m || !/\d/.test(m[2]) || m[1].length > 0) continue;
    const items = [];
    let cur = null;
    for (; i < lines.length; i++) {
      const l = lines[i];
      const lm = l.match(LIST_RE);
      if (lm && lm[1].length === 0) {
        if (!/\d/.test(lm[2])) break;
        cur = { text: lm[3], done: false };
        items.push(cur);
        continue;
      }
      if (!l.trim()) {
        if (cur) cur.done = true;
        const nx = lines.slice(i + 1).find((x) => x.trim());
        if (nx && (/^\d+[.)]\s/.test(nx) || /^\s+/.test(nx))) continue;
        break;
      }
      if (indentOf(l) > 0 && cur) {
        const t = l.trim();
        if (!cur.done && !LIST_RE.test(l) && !t.startsWith("![")) cur.text += " " + t;
        else cur.done = true;
        continue;
      }
      break;
    }
    return items.map((x) => x.text.replace(/!\[[^\]]*\]\([^)]*\)/g, "").trim());
  }
  return [];
}

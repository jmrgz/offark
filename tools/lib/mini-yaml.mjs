// Minimal YAML subset parser shared by tools/build-content.mjs and builder/make-manifest.mjs:
// block maps, block lists (of scalars or maps), flow lists [a, b], flow maps { a: b },
// quoted/plain scalars, # comments. No external dependencies.
// ---------------------------------------------------------------------------
function stripComment(s) {
  let q = null;
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (q) { if (c === q && s[i - 1] !== "\\") q = null; continue; }
    if (c === '"' || c === "'") { q = c; continue; }
    if (c === "#" && (i === 0 || /\s/.test(s[i - 1]))) return s.slice(0, i);
  }
  return s;
}

function splitTopLevel(s, sep) {
  const parts = [];
  let depth = 0, q = null, cur = "";
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (q) { cur += c; if (c === q && s[i - 1] !== "\\") q = null; continue; }
    if (c === '"' || c === "'") { q = c; cur += c; continue; }
    if (c === "[" || c === "{") depth++;
    if (c === "]" || c === "}") depth--;
    if (c === sep && depth === 0) { parts.push(cur); cur = ""; continue; }
    cur += c;
  }
  if (cur.trim() !== "") parts.push(cur);
  return parts;
}

function findColon(s) {
  let q = null, depth = 0;
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (q) { if (c === q) q = null; continue; }
    if (c === '"' || c === "'") { q = c; continue; }
    if (c === "[" || c === "{") depth++;
    if (c === "]" || c === "}") depth--;
    if (c === ":" && depth === 0 && (i === s.length - 1 || s[i + 1] === " ")) return i;
  }
  return -1;
}

function scalar(raw) {
  const s = raw.trim();
  if (s === "") return null;
  if (s.startsWith("[") && s.endsWith("]")) return splitTopLevel(s.slice(1, -1), ",").map(scalar);
  if (s.startsWith("{") && s.endsWith("}")) {
    const o = {};
    for (const p of splitTopLevel(s.slice(1, -1), ",")) {
      const ci = findColon(p);
      if (ci < 0) continue;
      o[unquote(p.slice(0, ci).trim())] = scalar(p.slice(ci + 1));
    }
    return o;
  }
  if (s.startsWith('"') && s.endsWith('"')) {
    try { return JSON.parse(s); } catch { return s.slice(1, -1); }
  }
  if (s.startsWith("'") && s.endsWith("'")) return s.slice(1, -1).replace(/''/g, "'");
  if (/^-?\d+(\.\d+)?$/.test(s)) return Number(s);
  if (s === "true") return true;
  if (s === "false") return false;
  if (s === "null" || s === "~") return null;
  return s;
}
const unquote = (k) => { const v = scalar(k); return v == null ? "" : String(v); };

export function parseYaml(text) {
  const lines = [];
  for (const raw of text.replace(/\r\n?/g, "\n").split("\n")) {
    const noC = stripComment(raw).replace(/\s+$/, "");
    if (noC.trim() === "") continue;
    lines.push({ indent: noC.length - noC.trimStart().length, text: noC.trim() });
  }
  let i = 0;
  function parseBlock(indent) {
    if (i >= lines.length) return null;
    return lines[i].text.startsWith("- ") || lines[i].text === "-" ? parseList(lines[i].indent) : parseMap(lines[i].indent);
  }
  function parseMap(indent, into = {}) {
    while (i < lines.length && lines[i].indent === indent && !lines[i].text.startsWith("- ")) {
      const t = lines[i].text;
      const ci = findColon(t);
      if (ci < 0) { i++; continue; }
      const key = unquote(t.slice(0, ci));
      const rest = t.slice(ci + 1).trim();
      i++;
      if (rest === "" || rest === "|" || rest === ">") {
        if (rest === "|" || rest === ">") {
          const buf = [];
          while (i < lines.length && lines[i].indent > indent) buf.push(lines[i++].text);
          into[key] = buf.join(rest === "|" ? "\n" : " ");
        } else if (i < lines.length && (lines[i].indent > indent || (lines[i].indent === indent && lines[i].text.startsWith("- ")))) {
          into[key] = parseBlock(lines[i].indent);
        } else into[key] = null;
      } else into[key] = scalar(rest);
    }
    return into;
  }
  function parseList(indent) {
    const arr = [];
    while (i < lines.length && lines[i].indent === indent && (lines[i].text.startsWith("- ") || lines[i].text === "-")) {
      const t = lines[i].text.slice(1).trim();
      if (t === "") { i++; arr.push(parseBlock(lines[i]?.indent ?? 0)); continue; }
      const ci = findColon(t);
      if (ci > 0 && !t.startsWith("[") && !t.startsWith("{") && !t.startsWith('"')) {
        // "- key: value" possibly followed by more keys at deeper indent
        const itemIndent = indent + 2;
        lines[i] = { indent: itemIndent, text: t };
        arr.push(parseMap(itemIndent));
        // parseMap consumed keys at itemIndent; also accept keys indented differently
        while (i < lines.length && lines[i].indent > indent && !lines[i].text.startsWith("- ")) {
          Object.assign(arr[arr.length - 1], parseMap(lines[i].indent));
        }
      } else { arr.push(scalar(t)); i++; }
    }
    return arr;
  }
  const r = parseBlock(0);
  return r ?? {};
}

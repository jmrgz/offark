// Headless Edge/Chrome helpers: print an HTML file to PDF, dump the DOM after scripts ran.
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFile } from "node:child_process";
import { pathToFileURL } from "node:url";

export function findBrowser() {
  const env = process.env.OFFARK_BROWSER || process.env.CHROME_PATH;
  const pf = process.env["ProgramFiles"] || "C:\\Program Files";
  const pf86 = process.env["ProgramFiles(x86)"] || "C:\\Program Files (x86)";
  const local = process.env.LOCALAPPDATA || "";
  const candidates = [
    env,
    path.join(pf86, "Microsoft/Edge/Application/msedge.exe"),
    path.join(pf, "Microsoft/Edge/Application/msedge.exe"),
    path.join(pf, "Google/Chrome/Application/chrome.exe"),
    path.join(pf86, "Google/Chrome/Application/chrome.exe"),
    local && path.join(local, "Google/Chrome/Application/chrome.exe"),
    "/usr/bin/google-chrome", "/usr/bin/chromium", "/usr/bin/chromium-browser", "/usr/bin/microsoft-edge",
    "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
    "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
  ].filter(Boolean);
  return candidates.find((c) => fs.existsSync(c)) || null;
}

const run = (exe, args, timeout = 180000) => new Promise((resolve, reject) => {
  execFile(exe, args, { timeout, maxBuffer: 64 * 1024 * 1024, windowsHide: true }, (err, stdout, stderr) => {
    if (err) reject(Object.assign(err, { stderr })); else resolve(stdout);
  });
});

const baseArgs = (profile) => [
  "--headless", "--disable-gpu", "--no-first-run", "--no-default-browser-check", "--disable-extensions",
  "--allow-file-access-from-files", "--hide-scrollbars", `--user-data-dir=${profile}`,
];

// Each concurrent browser needs its own profile directory.
let slot = 0;
const profileDir = () => {
  const p = path.join(os.tmpdir(), `offark-print-${process.pid}-${slot++ % 64}`);
  fs.mkdirSync(p, { recursive: true });
  return p;
};

export async function printPdf(exe, htmlFile, pdfFile) {
  fs.rmSync(pdfFile, { force: true });
  const args = [...baseArgs(profileDir()), "--no-pdf-header-footer", "--print-to-pdf-no-header",
    `--print-to-pdf=${pdfFile}`, "--virtual-time-budget=8000", pathToFileURL(htmlFile).href];
  for (let attempt = 0; attempt < 3; attempt++) {
    try { await run(exe, args); } catch (e) { if (attempt === 2) throw e; }
    if (fs.existsSync(pdfFile) && fs.statSync(pdfFile).size > 0) return pdfFile;
  }
  throw new Error(`no PDF produced for ${htmlFile}`);
}

export async function dumpDom(exe, htmlFile) {
  return run(exe, [...baseArgs(profileDir()), "--virtual-time-budget=8000", "--dump-dom", pathToFileURL(htmlFile).href]);
}

export function pdfPageCount(pdfFile) {
  const s = fs.readFileSync(pdfFile, "latin1");
  let max = 0;
  for (const m of s.matchAll(/\/Type\s*\/Pages\b[^>]*?\/Count\s+(\d+)/g)) max = Math.max(max, +m[1]);
  for (const m of s.matchAll(/\/Count\s+(\d+)[^>]*?\/Type\s*\/Pages\b/g)) max = Math.max(max, +m[1]);
  if (max) return max;
  return (s.match(/\/Type\s*\/Page(?![s\w])/g) || []).length;
}

export async function pool(items, n, fn) {
  const res = new Array(items.length);
  let next = 0;
  await Promise.all(Array.from({ length: Math.min(n, items.length) }, async () => {
    while (next < items.length) { const k = next++; res[k] = await fn(items[k], k); }
  }));
  return res;
}

export function cleanupProfiles() {
  for (let k = 0; k < 64; k++) fs.rmSync(path.join(os.tmpdir(), `offark-print-${process.pid}-${k}`), { recursive: true, force: true });
}

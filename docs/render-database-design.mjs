import fs from "node:fs";
import path from "node:path";

const sourcePath = path.resolve(process.argv[2] || "docs/COURTLY-DATABASE-DESIGN.md");
const outputPath = path.resolve(process.argv[3] || "docs/COURTLY-DATABASE-DESIGN.html");
const lines = fs.readFileSync(sourcePath, "utf8").split(/\r?\n/);

const escapeHtml = (value) => value
  .replaceAll("&", "&amp;")
  .replaceAll("<", "&lt;")
  .replaceAll(">", "&gt;");

const inline = (value) => escapeHtml(value)
  .replace(/`([^`]+)`/g, "<code>$1</code>")
  .replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")
  .replace(/\*([^*]+)\*/g, "<em>$1</em>");

const slugify = (value) => value
  .replace(/`/g, "")
  .toLowerCase()
  .normalize("NFD")
  .replace(/[\u0300-\u036f]/g, "")
  .replace(/[^a-z0-9]+/g, "-")
  .replace(/^-|-$/g, "");

const body = [];
let index = 0;
let inCover = true;

while (index < lines.length) {
  const line = lines[index];

  if (line.startsWith("```")) {
    const language = line.slice(3).trim();
    const content = [];
    index += 1;
    while (index < lines.length && !lines[index].startsWith("```")) {
      content.push(lines[index]);
      index += 1;
    }
    const cssClass = language === "mermaid" ? "mermaid" : `language-${language}`;
    body.push(`<pre class="${cssClass}">${escapeHtml(content.join("\n"))}</pre>`);
    index += 1;
    continue;
  }

  const heading = line.match(/^(#{1,6})\s+(.+)$/);
  if (heading) {
    const level = heading[1].length;
    const title = heading[2];
    if (level === 1 && title === "1. Introduction") inCover = false;
    const className = inCover ? " class=\"cover-heading\"" : "";
    body.push(`<h${level}${className} id="${slugify(title)}">${inline(title)}</h${level}>`);
    index += 1;
    continue;
  }

  if (/^---\s*$/.test(line)) {
    body.push("<hr>");
    index += 1;
    continue;
  }

  if (/^\|/.test(line) && index + 1 < lines.length && /^\|(?:\s*:?-+:?\s*\|)+\s*$/.test(lines[index + 1])) {
    const tableLines = [line];
    index += 2;
    while (index < lines.length && /^\|/.test(lines[index])) {
      tableLines.push(lines[index]);
      index += 1;
    }
    const rows = tableLines.map((row) => row.slice(1, -1).split("|").map((cell) => cell.trim()));
    body.push("<table><thead><tr>" + rows[0].map((cell) => `<th>${inline(cell)}</th>`).join("") + "</tr></thead><tbody>");
    for (const row of rows.slice(1)) {
      body.push("<tr>" + row.map((cell) => `<td>${inline(cell)}</td>`).join("") + "</tr>");
    }
    body.push("</tbody></table>");
    continue;
  }

  if (/^- /.test(line)) {
    body.push("<ul>");
    while (index < lines.length && /^- /.test(lines[index])) {
      body.push(`<li>${inline(lines[index].slice(2))}</li>`);
      index += 1;
    }
    body.push("</ul>");
    continue;
  }

  if (/^\d+\. /.test(line)) {
    body.push("<ol>");
    while (index < lines.length && /^\d+\. /.test(lines[index])) {
      body.push(`<li>${inline(lines[index].replace(/^\d+\. /, ""))}</li>`);
      index += 1;
    }
    body.push("</ol>");
    continue;
  }

  if (!line.trim()) {
    index += 1;
    continue;
  }

  const paragraph = [line.trim()];
  index += 1;
  while (
    index < lines.length
    && lines[index].trim()
    && !/^(#{1,6})\s/.test(lines[index])
    && !/^(- |\d+\. |\||```|---\s*$)/.test(lines[index])
  ) {
    paragraph.push(lines[index].trim());
    index += 1;
  }
  body.push(`<p>${inline(paragraph.join(" ")).replace(/  /g, "<br>")}</p>`);
}

const html = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Courtly Database Design Document</title>
<style>
  :root { --ink:#17212b; --muted:#637181; --brand:#087f5b; --brand-dark:#075b43; --wash:#edf8f3; --line:#cbd5df; --paper:#fff; }
  @page { size:A4; margin:18mm 16mm 18mm; }
  * { box-sizing:border-box; }
  html { background:#e8edf0; }
  body { max-width:210mm; margin:24px auto; padding:20mm 17mm; background:var(--paper); color:var(--ink); font:10.5pt/1.55 Georgia, "Times New Roman", serif; box-shadow:0 12px 40px #17212b22; }
  h1,h2,h3,h4 { font-family:Helvetica, Arial, sans-serif; color:var(--brand-dark); page-break-after:avoid; }
  h1 { margin:1.1em 0 .55em; padding-bottom:.22em; border-bottom:2px solid var(--brand); font-size:22pt; page-break-before:always; }
  h1:first-child { page-break-before:avoid; border:0; margin-top:54mm; color:var(--ink); font-size:28pt; letter-spacing:.04em; text-align:center; }
  h2 { margin:1.2em 0 .45em; font-size:16pt; }
  h3 { margin:1em 0 .35em; font-size:12.5pt; }
  h4 { font-size:11pt; }
  .cover-heading { text-align:center; border:0; }
  h2.cover-heading { color:var(--brand); font-size:24pt; margin:.25em; }
  h3.cover-heading { color:var(--muted); font-size:14pt; font-weight:normal; margin:.25em 0 2em; }
  p { margin:.35em 0 .8em; text-align:justify; }
  body > p:nth-of-type(-n+6) { text-align:center; }
  hr { border:0; border-top:1px solid var(--line); margin:2em 0; page-break-after:always; }
  table { width:100%; border-collapse:collapse; margin:.6em 0 1.25em; font-size:9pt; page-break-inside:auto; }
  tr { page-break-inside:avoid; }
  th { background:var(--brand-dark); color:white; font-family:Helvetica, Arial, sans-serif; font-weight:600; text-align:left; }
  th,td { border:1px solid var(--line); padding:6px 7px; vertical-align:top; }
  tbody tr:nth-child(even) td { background:#f6faf8; }
  ul,ol { margin:.35em 0 1em; padding-left:1.55em; }
  li { margin:.18em 0; }
  code { background:var(--wash); color:#075b43; padding:.08em .25em; border-radius:3px; font:9pt Menlo, Consolas, monospace; }
  pre { white-space:pre-wrap; background:#f2f5f4; border-left:4px solid var(--brand); padding:10px 12px; font:8.5pt/1.4 Menlo, Consolas, monospace; page-break-inside:avoid; }
  strong { color:#263746; }
  @media print { html { background:white; } body { margin:0; padding:0; max-width:none; box-shadow:none; } }
</style>
</head>
<body>
${body.join("\n")}
</body>
</html>`;

fs.writeFileSync(outputPath, html);
console.log(`Rendered ${path.relative(process.cwd(), sourcePath)} -> ${path.relative(process.cwd(), outputPath)}`);

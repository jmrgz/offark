"""Add regions to existing species: python -I extend.py id:reg[,reg] ...  (edits the top-level entry only)."""
import glob, re, sys
files = ["especies.yaml"] + sorted(glob.glob("lote-*.yaml"))
for arg in sys.argv[1:]:
    sid, regs = arg.split(":"); regs = regs.split(",")
    for f in files:
        s = open(f, encoding="utf-8").read()
        m = re.search(rf"(?m)^- id: {re.escape(sid)}\n(?:  .*\n)*?  regions: \[([^\]]*)\]", s)
        if not m: continue
        cur = [x.strip().strip('"') for x in m.group(1).split(",") if x.strip()]
        new = cur + [r for r in regs if r not in cur]
        s = s[:m.start(1)] + ", ".join(new) + s[m.end(1):]
        open(f, "w", encoding="utf-8", newline="\n").write(s)
        print(f, sid, cur, "->", new); break
    else:
        print("NO ENCONTRADA", sid)

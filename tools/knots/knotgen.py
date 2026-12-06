"""Knot step-diagram generator for OffArk (nudos).

Ropes are Catmull-Rom curves through control points. Each segment is drawn as
gap (background) + outline + core, in rope order, so by default the strand
that comes LATER along the rope (or a later rope) passes OVER. Crossings where
the earlier strand must be over are listed explicitly ("early" rules) and get a
short re-drawn patch of the over strand. Every crossing is reported so the
over/under pattern can be checked against the reference.
"""
import math, os, sys

# content/_assets/nudos of this repo, wherever it is checked out
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "content", "_assets", "nudos")
BG = "#ffffff"
COL = {
    "sp": ("#2f6db5", "#123a66"),   # standing part: blue
    "we": ("#f0892a", "#8a4708"),   # working end: orange
    "gr": ("#a9a9a9", "#555555"),   # main rope (prusik)
}
STYLE = {  # core, outline, gap
    "single": (8, 12.5, 19),
    "band": (17, 21.5, 28),
    "thick": (13, 17.5, 24),
}

def f(v):
    s = f"{v:.1f}"
    return s[:-2] if s.endswith(".0") else s

class Rope:
    def __init__(self, name, pts, style="single", split=None, c1="sp", c2="we",
                 behind=(), cap_start=True, cap_end=True, closed=False):
        self.name, self.pts, self.style = name, pts, style
        self.split = split  # first segment index using c2
        self.c1, self.c2 = c1, c2
        self.behind = set(behind)
        self.cap_start, self.cap_end = cap_start, cap_end
        n = len(pts)
        self.segs = []
        for i in range(n - 1):
            p0 = pts[i - 1] if i > 0 else (pts[-2] if closed else pts[i])
            p1, p2 = pts[i], pts[i + 1]
            p3 = pts[i + 2] if i + 2 < n else (pts[1] if closed else pts[i + 1])
            a = (p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6)
            b = (p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6)
            self.segs.append((p1, a, b, p2))

    def col(self, i):
        return COL[self.c2] if (self.split is not None and i >= self.split) else COL[self.c1]

def bez(s, t):
    (x0, y0), (x1, y1), (x2, y2), (x3, y3) = s
    u = 1 - t
    return (u*u*u*x0 + 3*u*u*t*x1 + 3*u*t*t*x2 + t*t*t*x3,
            u*u*u*y0 + 3*u*u*t*y1 + 3*u*t*t*y2 + t*t*t*y3)

def sub(s, t0, t1):
    """Sub-curve of cubic s between t0 and t1."""
    def split(s, t):
        p0, p1, p2, p3 = s
        L = lambda a, b: (a[0] + (b[0]-a[0])*t, a[1] + (b[1]-a[1])*t)
        a, b, c = L(p0, p1), L(p1, p2), L(p2, p3)
        d, e = L(a, b), L(b, c)
        g = L(d, e)
        return (p0, a, d, g), (g, e, c, p3)
    _, right = split(s, t0)
    t1n = (t1 - t0) / (1 - t0) if t0 < 1 else 1
    left, _ = split(right, t1n)
    return left

def dpath(s):
    p0, a, b, p1 = s
    return f"M{f(p0[0])} {f(p0[1])}C{f(a[0])} {f(a[1])} {f(b[0])} {f(b[1])} {f(p1[0])} {f(p1[1])}"

def seg_svg(rope, i, s, caps=()):
    core, outl, gap = STYLE[rope.style]
    cc, oc = rope.col(i)
    d = dpath(s)
    out = [f'<path d="{d}" stroke="{BG}" stroke-width="{gap}"/>',
           f'<path d="{d}" stroke="{oc}" stroke-width="{outl}"/>',
           f'<path d="{d}" stroke="{cc}" stroke-width="{core}" stroke-linecap="round"/>']
    if rope.style == "band":
        out.append(f'<path d="{d}" stroke="{oc}" stroke-width="1.6"/>')
    for p in caps:
        out.append(f'<circle cx="{f(p[0])}" cy="{f(p[1])}" r="{f(outl/2)}" fill="{oc}"/>'
                   f'<circle cx="{f(p[0])}" cy="{f(p[1])}" r="{f(core/2)}" fill="{cc}"/>')
    return "".join(out)

def sample(s, n=40):
    return [bez(s, k / n) for k in range(n + 1)]

def seg_inter(a, b, c, d):
    r = (b[0]-a[0], b[1]-a[1]); q = (d[0]-c[0], d[1]-c[1])
    den = r[0]*q[1] - r[1]*q[0]
    if abs(den) < 1e-9: return None
    t = ((c[0]-a[0])*q[1] - (c[1]-a[1])*q[0]) / den
    u = ((c[0]-a[0])*r[1] - (c[1]-a[1])*r[0]) / den
    if 0 <= t <= 1 and 0 <= u <= 1:
        return t, u
    return None

def crossings(items):
    """items: list of (order, rope, i, seg). returns list of crossings."""
    res = []
    samp = {(r.name, i): sample(s) for (_, r, i, s) in items}
    for x in range(len(items)):
        for y in range(x + 1, len(items)):
            oa, ra, ia, sa = items[x]; ob, rb, ib, sb = items[y]
            if ra is rb and abs(ia - ib) <= 1: continue
            A, B = samp[(ra.name, ia)], samp[(rb.name, ib)]
            for k in range(len(A) - 1):
                for m in range(len(B) - 1):
                    h = seg_inter(A[k], A[k+1], B[m], B[m+1])
                    if h:
                        ta = (k + h[0]) / (len(A) - 1); tb = (m + h[1]) / (len(B) - 1)
                        pt = bez(sa, ta)
                        res.append(dict(a=items[x], b=items[y], ta=ta, tb=tb, pt=pt))
    return res

def arc_t(s, t, dist):
    """t-range around t covering +-dist px along the curve."""
    pts = sample(s, 200)
    L = [0]
    for k in range(1, len(pts)):
        L.append(L[-1] + math.dist(pts[k-1], pts[k]))
    pos = L[round(t * 200)]
    def find(target):
        target = max(0, min(L[-1], target))
        for k in range(1, len(L)):
            if L[k] >= target: return k / 200
        return 1.0
    return find(pos - dist), find(pos + dist)

def render(name, ropes, steps, size=(240, 220), objects=None, report=True):
    """steps: list of dict(limits={rope: nseg}, arrows=[d,...], early=[(x,y)], extra_front='', extra_back='')"""
    W, H = size
    os.makedirs(OUT, exist_ok=True)
    files = []
    for si, st in enumerate(steps, 1):
        lim = st.get("limits", {})
        items = []
        order = 0
        for r in ropes:
            n = lim.get(r.name, len(r.segs))
            for i in range(min(n, len(r.segs))):
                items.append((order, r, i, r.segs[i])); order += 1
        last = {r.name: min(lim.get(r.name, len(r.segs)), len(r.segs)) for r in ropes}
        def caps(r, i):
            c = []
            if i == 0 and r.cap_start: c.append(r.segs[0][0])
            if i == last[r.name] - 1 and (r.cap_end or last[r.name] < len(r.segs)): c.append(r.segs[i][3])
            return c
        back = [it for it in items if it[2] in it[1].behind]
        front = [it for it in items if it[2] not in it[1].behind]
        body = []
        xs = crossings(front)
        xb = crossings(back)
        def runs(lst, xl):
            pairs = set()
            for c in xl:
                pairs.add(((c["a"][1].name, c["a"][2]), (c["b"][1].name, c["b"][2])))
                pairs.add(((c["b"][1].name, c["b"][2]), (c["a"][1].name, c["a"][2])))
            out, cur = [], []
            for it in lst:
                _, r, i, s = it
                if cur:
                    pr = cur[-1]
                    ok = (pr[1] is r and pr[2] == i - 1 and r.col(i) == r.col(pr[2])
                          and not any(((r.name, i), (q[1].name, q[2])) in pairs for q in cur))
                    if not ok:
                        out.append(cur); cur = []
                cur.append(it)
            if cur: out.append(cur)
            return out
        def run_svg(run):
            r = run[0][1]
            i0 = run[0][2]
            core, outl, gap = STYLE[r.style]
            cc, oc = r.col(i0)
            segs = [s for (_, _, _, s) in run]
            d = dpath(segs[0]) + "".join(dpath(s)[dpath(s).index("C"):] for s in segs[1:])
            lead = ""
            if i0 > 0:
                ps = r.segs[i0 - 1]
                t0, _ = arc_t(ps, 1.0, 2.5)
                lead = dpath(sub(ps, t0, 1.0)) + " "
            o = [f'<path d="{d}" stroke="{BG}" stroke-width="{gap}"/>',
                 f'<path d="{lead}{d}" stroke="{oc}" stroke-width="{outl}"/>',
                 f'<path d="{lead}{d}" stroke="{cc}" stroke-width="{core}" stroke-linejoin="round"/>']
            if r.style == "band":
                o.append(f'<path d="{lead}{d}" stroke="{oc}" stroke-width="1.6"/>')
            for (_, rr, i, s) in run:
                for p in caps(rr, i):
                    o.append(f'<circle cx="{f(p[0])}" cy="{f(p[1])}" r="{f(outl/2)}" fill="{oc}"/>'
                             f'<circle cx="{f(p[0])}" cy="{f(p[1])}" r="{f(core/2)}" fill="{cc}"/>')
            return "".join(o)
        for run in runs(back, xb): body.append(run_svg(run))
        body.append(st.get("objects", objects or ""))
        for run in runs(front, xs): body.append(run_svg(run))
        early = st.get("early", [])
        used = set()
        patches = []
        rep = []
        for c in xs:
            (oa, ra, ia, sa), (ob, rb, ib, sb) = c["a"], c["b"]
            want_early = None
            for k, e in enumerate(early):
                if math.dist(e, c["pt"]) < 9:
                    want_early = k; break
            over = (ra.name, ia) if want_early is not None else (rb.name, ib)
            under = (rb.name, ib) if want_early is not None else (ra.name, ia)
            if want_early is not None:
                used.add(want_early)
                core, outl, gap = STYLE[ra.style]
                cc, oc = ra.col(ia)
                g0, g1 = arc_t(sa, c["ta"], gap / 2 + 4)
                t0, t1 = arc_t(sa, c["ta"], gap / 2 + 9)
                dg, dd = dpath(sub(sa, g0, g1)), dpath(sub(sa, t0, t1))
                p = [f'<path d="{dg}" stroke="{BG}" stroke-width="{gap}"/>',
                     f'<path d="{dd}" stroke="{oc}" stroke-width="{outl}"/>',
                     f'<path d="{dd}" stroke="{cc}" stroke-width="{core}"/>']
                if ra.style == "band":
                    p.append(f'<path d="{dd}" stroke="{oc}" stroke-width="1.6"/>')
                patches.append("".join(p))
            rep.append(f"  ({f(c['pt'][0])},{f(c['pt'][1])}) OVER {over[0]}#{over[1]}  under {under[0]}#{under[1]}")
        unused = [e for k, e in enumerate(early) if k not in used]
        body.extend(patches)
        body.append(st.get("over", ""))
        for d in st.get("arrows", []):
            body.append(f'<path class="ar" d="{d}"/>')
        badge = (f'<circle cx="17" cy="17" r="12" fill="#1f4e79"/>'
                 f'<text x="17" y="22" text-anchor="middle" font-size="14" font-weight="bold" fill="#fff">{st.get("num", si)}</text>')
        if st.get("badge", True): body.append(badge)
        svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" font-family="sans-serif">'
               f'<style>.ar{{fill:none;stroke:#c62828;stroke-width:2.5;stroke-dasharray:6 4;marker-end:url(#a)}}</style>'
               f'<defs><marker id="a" viewBox="0 0 10 10" refX="7" refY="5" markerWidth="5" markerHeight="5" orient="auto">'
               f'<path d="M0 0L10 5L0 10z" fill="#c62828"/></marker></defs>'
               f'<rect width="{W}" height="{H}" rx="10" fill="{BG}"/>'
               + '<g fill="none">' + "".join(body) + "</g></svg>")
        fn = f"{name}-{si}.svg" if len(steps) > 1 or st.get("force_num") else f"{name}.svg"
        fn = st.get("file", fn)
        with open(os.path.join(OUT, fn), "w", encoding="utf-8") as fh:
            fh.write(svg + "\n")
        files.append(fn)
        if report:
            print(f"{fn}: {len(svg)} bytes, {len(rep)} crossings")
            for line in rep: print(line)
            if unused: print("  !! unused early rules:", unused)
    return files


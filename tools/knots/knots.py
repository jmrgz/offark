import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))  # knotgen.py, next to this file
from knotgen import OUT, Rope, render

WOOD = 'fill="#c99a62" stroke="#7a5228" stroke-width="2"'
which = sys.argv[1:] or ["all"]
def want(n): return "all" in which or n in which

# ---------------------------------------------------------------- ocho
OCHO = [(-10,140),(40,140),(80,140),(120,140),(150,128),(165,100),(155,68),(125,55),
        (95,65),(85,95),(92,140),(98,175),(85,197),(60,197),(45,170),(47,140),(55,112),
        (80,100),(115,100),(150,104),(185,112),(220,118),(252,120)]
if want("ocho"):
    r = Rope("r", OCHO, split=4)
    EARLY = [(47,140), (163,107)]
    render("ocho", [r], [
        dict(limits={"r": 11}, arrows=["M100 200 Q 70 214 45 196"], early=EARLY),
        dict(limits={"r": 16}, arrows=["M58 100 Q 90 82 125 92"], early=EARLY),
        dict(arrows=["M30 160 L5 160", "M205 132 L232 136"], early=EARLY),
    ])

# ---------------------------------------------------------------- as de guia (bowline)
BOW = [(120,-10),(120,25),(120,55),(121,80),                         # 0-3 standing part
       (131,102),(128,128),(108,140),(84,128),(80,100),(98,82),        # 4-9 small loop
       (140,77),(168,90),(180,140),(165,200),(125,222),(82,210),(68,170),  # 10-16 eye
       (90,150),(100,112),(100,70),(102,40),                           # 17-20 end goes up
       (118,22),(138,26),(150,48),                                     # 21-23 round the back of SP
       (140,78),(124,108),(118,140),(119,168)]                         # 24-27 back down, tail
if want("as-de-guia"):
    r = Rope("r", BOW, split=9)
    EARLY = [(96,136), (122,133), (120,22)]
    render("as-de-guia", [r], [
        dict(limits={"r": 17}, arrows=["M78 160 Q 92 130 98 100"], early=EARLY),
        dict(limits={"r": 20}, arrows=["M96 50 Q 105 6 150 25"], early=EARLY),
        dict(limits={"r": 23}, arrows=["M156 58 Q 145 95 128 118"], early=EARLY),
        dict(arrows=["M150 30 L150 4", "M125 228 L125 238"], early=EARLY),
    ], size=(240, 240))

# ---------------------------------------------------------------- dos cotes (two half hitches)
POST_C = '<circle cx="40" cy="100" r="17" ' + WOOD + '/><circle cx="40" cy="100" r="8" fill="none" stroke="#7a5228" stroke-width="1.5"/>'
DOS = [(252,75),(200,75),(165,75),(140,75),(122,75),(105,75),(80,75),(58,76),   # 0-7 SP
       (40,76),(17,100),(40,124),(70,124),(98,121),(111,106),(116,75),         # 8-14 round post, rise over SP
       (112,50),(99,40),(88,52),(89,75),(97,93),(118,99),                      # 15-20 1st half hitch
       (140,100),(152,91),(156,75),(152,50),(139,40),(128,52),(129,75),(137,93),(158,99),  # 21-29 2nd
       (185,103),(214,106)]
if want("dos-cotes"):
    r = Rope("r", DOS, split=8)
    EARLY = [(89,75), (113,98), (129,75), (147,96)]
    render("dos-cotes", [r], [
        dict(limits={"r": 12}, objects=POST_C, arrows=["M104 112 Q 125 70 108 40"], early=EARLY),
        dict(limits={"r": 21}, objects=POST_C, arrows=["M145 98 Q 165 65 150 38"], early=EARLY),
        dict(objects=POST_C, arrows=["M200 60 L235 60"], early=EARLY),
    ], size=(240, 180))

# ---------------------------------------------------------------- ballestrinque (clove hitch)
POST_V = '<rect x="100" y="6" width="40" height="198" rx="4" ' + WOOD + '/>'
CLOVE = [(-10,150),(40,146),(84,136),(102,128),        # 0-3 SP (front, left of post)
         (120,121),(140,112),(150,104),               # 3-5 behind post
         (140,94),(120,80),(102,66),(92,58),           # 6-9 front diagonal 1
         (102,50),(120,46),(140,42),(150,48),          # 10-13 behind
         (140,62),(120,82),(102,102),(80,110),(40,114),(4,116)]  # 14-19 front diagonal 2 + end
if want("ballestrinque"):
    r = Rope("r", CLOVE, split=4, behind={3,4,10,11,12})
    EARLY = [(120,81)]
    render("ballestrinque", [r], [
        dict(limits={"r": 10}, objects=POST_V, arrows=["M88 52 Q 110 25 150 35"], early=EARLY),
        dict(limits={"r": 14}, objects=POST_V, arrows=["M135 70 L104 104"], early=EARLY),
        dict(objects=POST_V, arrows=["M30 166 L6 170", "M30 102 L6 100"], early=EARLY),
    ], size=(240, 210))

# ---------------------------------------------------------------- tensor (taut-line hitch, ABOK 1856)
PEG = '<circle cx="28" cy="100" r="13" ' + WOOD + '/>'
SPX = [252,215,200,186,178,164,157,143,136,120,113,99,92,76]
TENS = [(x,60) for x in SPX] + [(60,63),(42,70),(26,79),(7,100),(28,121),(58,127),(100,130),(135,126)]
I_T1 = len(TENS)
TENS += [(145,104),(150,60),(147,35),(138,26),(129,36),(128,60),(130,86),(122,100),(110,90)]
I_T2 = len(TENS)
TENS += [(106,60),(103,35),(94,26),(85,36),(84,60),(87,86)]
I_DG = len(TENS)
TENS += [(96,106),(130,114),(170,112),(188,98)]
I_H = len(TENS)
TENS += [(194,60),(190,35),(181,26),(172,36),(172,60),(180,82),(198,92),(220,96),(245,98)]
if want("tensor"):
    r = Rope("r", TENS, split=len(SPX)+2)
    EARLY = [(128,60), (84,60), (172,60), (189,88)]
    render("tensor", [r], [
        dict(limits={"r": I_T2}, objects=PEG, arrows=["M118 104 Q 100 70 104 30"], early=EARLY),
        dict(limits={"r": I_DG}, objects=PEG, arrows=["M100 112 Q 160 132 190 80"], early=EARLY),
        dict(objects=PEG, early=EARLY),
        dict(objects=PEG, early=EARLY, arrows=["M150 148 L205 148", "M205 164 L150 164"]),
    ], size=(240, 175))

# ---------------------------------------------------------------- nudo llano (reef) + granny
LA = [(30,262),(70,225),(120,200),(165,180),(120,155),(75,130),(120,105),(165,80),(120,55),(80,35),(60,8)]
LB = [(210,262),(170,225),(120,200),(75,180),(120,155),(165,130),(120,105),(75,80),(120,55),(160,35),(180,8)]
if want("nudo-llano"):
    a = Rope("a", LA, c1="sp"); b = Rope("b", LB, c1="we")
    X1, X2, X3, X4 = (120,200), (120,155), (120,105), (120,55)
    CROSS = ('<path d="M196 20L228 52M228 20L196 52" stroke="#c62828" stroke-width="7" stroke-linecap="round"/>')
    render("nudo-llano", [a, b], [
        dict(limits={"a": 5, "b": 5}, early=[X1], arrows=["M168 120 Q 140 95 90 88"]),
        dict(early=[X1, X4], arrows=["M50 20 L28 4", "M190 20 L212 4", "M40 245 L20 258", "M200 245 L220 258"]),
        dict(early=[X1, X3], over=CROSS, badge=False),
    ], size=(240, 270))

# ---------------------------------------------------------------- vuelta de escota (sheet bend)
SB_BLUE = [(-10,120),(60,120),(120,120),(160,118),(180,100),(160,82),(120,80),(70,80),(42,80)]
SB_OR = [(252,100),(212,100),(178,100),(150,100),(132,90),(124,72),(118,55),(100,46),(84,56),
         (80,80),(80,120),(84,145),(100,152),(110,136),(116,116),(126,100),(136,86),(146,70)]
if want("vuelta-de-escota"):
    V = lambda L: [(x, round(100 + (y-100)*1.4, 1)) for (x, y) in L]
    SB_BLUE, SB_OR = V(SB_BLUE), V(SB_OR)
    bl = Rope("b", SB_BLUE, c1="sp"); orr = Rope("o", SB_OR, c1="we")
    EARLY = V([(180,100), (80,80), (80,120), (131,89)])
    render("vuelta-de-escota", [bl, orr], [
        dict(limits={"o": 6}, early=EARLY, arrows=["M112 34 Q 70 20 72 90"]),
        dict(limits={"o": 12}, early=EARLY, arrows=["M100 178 Q 125 150 130 98"]),
        dict(early=EARLY, arrows=["M30 145 L6 145", "M220 115 L236 115"]),
    ], size=(240, 200))

# ---------------------------------------------------------------- cote de lenador (timber hitch)
LOG = ('<rect x="10" y="100" width="240" height="50" rx="8" ' + WOOD + '/>'
       '<path d="M30 116H90M150 134H230M40 138H70" stroke="#7a5228" stroke-width="1.5"/>')
TIM = [(100,-10),(100,40),(100,90),(100,118),(100,150),(106,166),     # 0-5 SP down the front
       (160,140),(232,104),(246,94),                                   # 5-8 behind the log
       (238,114),(210,118),(170,118),(130,118),(100,118),(82,120),     # 9-14 working part
       (74,132),(84,142),(100,141),(113,132),                           # 15-18 round the SP
       (131,104),(149,132),(167,104),(185,132),(203,104),(221,132),(232,128)]  # 19-25 twists
if want("cote-de-lenador"):
    r = Rope("r", TIM, split=5, behind={5,6,7})
    EARLY = [(100,118), (140,118), (176,118), (212,118)]
    render("cote-de-lenador", [r], [
        dict(limits={"r": 11}, objects=LOG, early=EARLY, arrows=["M160 112 Q 110 100 90 108"]),
        dict(limits={"r": 18}, objects=LOG, early=EARLY, arrows=["M118 140 Q 160 160 200 140"]),
        dict(objects=LOG, early=EARLY, arrows=["M112 40 L112 6"]),
    ], size=(260, 180))

# ---------------------------------------------------------------- prusik
MAIN = [(110,-10),(110,60),(110,120),(110,180),(110,250)]
LOOP1 = [(185,120),(165,105),(110,101),(60,105),(42,120),(60,135),(110,139),(165,135),(185,120)]
GIRTH = [(224,100),(208,88),(184,85),(150,84),(110,84),(80,76),(88,63),(110,61),(130,60),(170,58),(192,74),
         (198,100),(192,126),(170,142),(130,140),(110,139),(88,137),(80,124),(110,116),(150,116),
         (184,115),(208,112),(224,100)]
if want("prusik"):
    m = Rope("m", MAIN, style="thick", c1="gr", cap_start=False, cap_end=False)
    l1 = Rope("l", LOOP1, c1="we", cap_start=False, cap_end=False, closed=True)
    l2 = Rope("l", GIRTH, c1="we", cap_start=False, cap_end=False, closed=True)
    render("prusik", [m, l1], [dict(early=[(110,101), (110,139)], arrows=["M40 140 Q 70 175 112 160"])],
           size=(240, 220))
    import os
    os.replace(os.path.join(OUT, "prusik.svg"), os.path.join(OUT, "prusik-1.svg"))
    render("prusik", [m, l2], [dict(num=2, file="prusik-2.svg", early=[(110,61), (110,139), (196,115)])], size=(240, 220))

# ---------------------------------------------------------------- ocho doble (figure-eight loop)
S = 1.25
OD = [(x*S, y*S) for (x, y) in OCHO[:21]]
if want("ocho-doble"):
    band = Rope("r", OD, style="band", c1="sp")
    loop = Rope("q", [(228,140),(255,125),(285,140),(286,165),(262,178),(238,165),(228,140)],
                c1="sp", cap_start=False, cap_end=False, closed=True)
    E = [(47*S,140*S), (163*S,107*S)]
    render("ocho-doble", [band], [
        dict(limits={"r": 11}, early=E, arrows=["M125 252 Q 88 268 56 246"]),
        dict(limits={"r": 16}, early=E, arrows=["M72 125 Q 112 102 156 115"]),
    ], size=(300, 275))
    render("ocho-doble", [loop, band], [
        dict(num=3, file="ocho-doble-3.svg", early=E, arrows=["M36 200 L6 200", "M268 195 L268 228"]),
    ], size=(300, 275))
    # follow-through variant: single 8, end round an anchor, then retrace
    POST2 = '<circle cx="203" cy="168" r="12" ' + WOOD + '/>'
    rt = Rope("r", OCHO[:21] + [(212,133),(228,160),(222,186),(200,193),(182,178),(178,155)], split=4)
    render("ocho-doble", [rt], [dict(file="ocho-doble-repaso.svg", badge=False, objects=POST2,
           early=[(47,140), (163,107)], arrows=["M174 150 Q 160 120 130 112"])], size=(240, 220))

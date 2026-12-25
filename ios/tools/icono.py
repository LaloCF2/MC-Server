"""Dibuja el icono de la app de iPhone: un cubo de vidrio con un botón de encendido."""
import cairocffi as c, math, os, sys
S = 1024; sf = c.ImageSurface(c.FORMAT_RGB24, S, S); g = c.Context(sf)
def lin(x0, y0, x1, y1, *st):
    p = c.LinearGradient(x0, y0, x1, y1)
    for o, col in st: p.add_color_stop_rgba(o, *col)
    return p
g.set_source(lin(0, 0, S, S, (0, (.05, .12, .22, 1)), (.55, (.04, .32, .33, 1)), (1, (.07, .62, .42, 1)))); g.paint()
r = c.RadialGradient(300, 200, 20, 300, 200, 760); r.add_color_stop_rgba(0, .55, 1, .85, .38); r.add_color_stop_rgba(1, 0, 0, 0, 0); g.set_source(r); g.paint()
cx, cy, a = 512, 520, 318; h = a * math.sqrt(3) / 2
top, ur, lr, bot, ll, ul, mid = (cx, cy - a), (cx + h, cy - a / 2), (cx + h, cy + a / 2), (cx, cy + a), (cx - h, cy + a / 2), (cx - h, cy - a / 2), (cx, cy)
def poly(pts, src, line=None):
    # esquinas suaves
    g.new_path(); n = len(pts); R = 34
    for i in range(n):
        p0, p1, p2 = pts[i - 1], pts[i], pts[(i + 1) % n]
        def to(q): d = math.dist(p1, q); return (p1[0] + (q[0] - p1[0]) * R / d, p1[1] + (q[1] - p1[1]) * R / d)
        s, e = to(p0), to(p2)
        (g.move_to if i == 0 else g.line_to)(*s); g.curve_to(*[(s[0] + 2 * p1[0]) / 3, (s[1] + 2 * p1[1]) / 3, (e[0] + 2 * p1[0]) / 3, (e[1] + 2 * p1[1]) / 3], *e)
    g.close_path(); g.set_source(src); g.fill_preserve(); g.set_source_rgba(1, 1, 1, .5); g.set_line_width(5); g.stroke()
def inset(pts, k=.965):
    mx = sum(p[0] for p in pts) / len(pts); my = sum(p[1] for p in pts) / len(pts); return [(mx + (x - mx) * k, my + (y - my) * k) for x, y in pts]
for i in range(26):
    g.save(); g.translate(cx, cy + a + 48); g.scale(1, .2); g.arc(0, 0, 330 - i * 9, 0, 7); g.restore(); g.set_source_rgba(0, .05, .08, .022); g.fill()
poly(inset([top, ur, mid, ul]), lin(cx, cy - a, cx, cy, (0, (.80, 1, .90, .98)), (1, (.33, .93, .62, .96))))
poly(inset([ul, mid, bot, ll]), lin(cx - h, cy - a / 2, cx, cy + a, (0, (.16, .78, .55, .97)), (1, (.03, .42, .40, .97))))
poly(inset([mid, ur, lr, bot]), lin(cx + h, cy - a / 2, cx, cy + a, (0, (.10, .60, .72, .97)), (1, (.03, .22, .44, .97))))
# encendido, acostado sobre la cara de arriba
g.save(); g.translate(cx, cy - a / 2); g.scale(1, .577); g.set_source_rgba(1, 1, 1, .97); g.set_line_width(30); g.set_line_cap(c.LINE_CAP_ROUND)
g.arc(0, 6, 92, -math.pi / 2 + .62, -math.pi / 2 - .62 + 2 * math.pi); g.stroke(); g.move_to(0, -112); g.line_to(0, -14); g.stroke(); g.restore()
sf.write_to_png(os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "CubeHost/Assets.xcassets/AppIcon.appiconset/icono.png"))

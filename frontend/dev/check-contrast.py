"""Checks text/background pairs from tokens.css against WCAG AA, for light and dark themes.

   python3 dev/check-contrast.py src/styles/tokens.css
"""
import re, sys
css = open(sys.argv[1]).read()

def block(selector_regex):
    m = re.search(selector_regex + r'\s*\{(.*?)\n\}', css, re.S | re.M)
    return dict(re.findall(r'--([\w-]+):\s*([^;]+);', m.group(1)))

light = block(r'^:root')
dark = {**light, **block(r":root\[data-theme='dark'\]")}

def rgb(value, under):
    value = value.strip()
    if value.startswith('#'):
        h = value[1:]
        return tuple(int(h[i:i+2], 16) for i in (0, 2, 4))
    m = re.match(r'rgb\((\d+) (\d+) (\d+) / ([\d.]+)\)', value)
    if m:  # blend a translucent colour over what sits under it
        r, g, b, a = (*map(int, m.groups()[:3]), float(m.group(4)))
        return tuple(round(c * a + u * (1 - a)) for c, u in zip((r, g, b), under))
    raise ValueError(value)

def lum(c):
    def ch(v):
        v /= 255
        return v / 12.92 if v <= 0.03928 else ((v + 0.055) / 1.055) ** 2.4
    r, g, b = map(ch, c)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b

def ratio(a, b):
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)

# (text token, background token, minimum): body text 4.5, UI parts and large text 3.0
pairs = [
    ('ink', 'canvas', 4.5), ('ink', 'surface', 4.5), ('ink-soft', 'surface', 4.5), ('ink-soft', 'canvas', 4.5),
    ('ink-soft', 'surface-sunk', 4.5), ('ink-faint', 'surface', 4.5), ('ink-faint', 'surface-sunk', 4.5),
    ('thread', 'surface', 4.5), ('thread', 'canvas', 4.5), ('on-thread', 'thread', 4.5), ('on-thread', 'thread-hi', 4.5),
    ('ok', 'ok-soft', 4.5), ('gap-ink', 'gap-soft', 4.5), ('bad', 'bad-soft', 4.5), ('bad', 'surface', 4.5),
    ('ink', 'thread-soft', 4.5), ('thread', 'thread-soft', 4.5), ('ok', 'surface', 4.5), ('gap-ink', 'surface', 4.5), ('control-edge', 'surface', 3.0), ('control-edge', 'surface-sunk', 3.0), ('gap', 'surface', 3.0), ('focus', 'canvas', 3.0),
]
failed = 0
for name, tokens in (('light', light), ('dark', dark)):
    base = rgb(tokens['surface'], (255, 255, 255))
    for fg, bg, need in pairs:
        under = rgb(tokens['canvas'], base) if bg != 'canvas' else base
        b = rgb(tokens[bg], base)
        f = rgb(tokens[fg], b)
        r = ratio(f, b)
        if r < need:
            failed += 1
            print(f'FAIL {name:5} {fg:12} on {bg:13} {r:4.2f} (needs {need})')
print(f'{failed} failing pairs of {2 * len(pairs)}')

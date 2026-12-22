"""合成安卓双端对比图（用户端 App vs 独立配送端 App）。

五种风格：
  light  浅色卡片风（默认，白底 + 橙/绿胶囊）
  dark   深色科技风（GitHub Dark：网格、顶部光晕、等宽标注、霓虹描边；橙/绿）
  cyber  深色科技风 · 赛博霓虹配色（黑紫底 + 紫罗兰/青）
  gold   深色科技风 · 暗夜鎏金配色（暖黑底 + 鎏金/冰蓝）
  poster 品牌分屏海报风（左橙右绿大色块 + 白色胶囊 + 大圆环装饰）

用法：
  python scripts/compose-app-comparison.py            # 生成全部
  python scripts/compose-app-comparison.py dark poster cyber gold
依赖：pillow（pip install pillow）
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
SHOTS = ROOT / 'docs' / 'screenshots'
LEFT_PNG = SHOTS / 'android-user-app-home-20261222.png'
RIGHT_PNG = SHOTS / 'android-rider-app-home-20261222.png'

FONT_CN = r'C:\Windows\Fonts\msyh.ttc'
FONT_CN_B = r'C:\Windows\Fonts\msyhbd.ttc'
FONT_MONO = r'C:\Windows\Fonts\consola.ttf'
FONT_MONO_B = r'C:\Windows\Fonts\consolab.ttf'

S = 2  # 2x 超采样后下采样，圆角与文字边缘更干净


def sc(v):
    return int(round(v * S))


def font(size, bold=False, mono=False):
    if mono:
        path = FONT_MONO_B if bold else FONT_MONO
    else:
        path = FONT_CN_B if bold else FONT_CN
    return ImageFont.truetype(path, size * S)


def paste_phone(canvas, path, x, y, radius=18):
    """把 900x1600 截图缩到 720x1280，以圆角贴到画布。"""
    pw, ph = 720, 1280
    img = Image.open(path).convert('RGB').resize((sc(pw), sc(ph)), Image.LANCZOS)
    mask = Image.new('L', (sc(pw), sc(ph)), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, sc(pw) - 1, sc(ph) - 1], radius=sc(radius), fill=255)
    canvas.paste(img, (sc(x), sc(y)), mask)


# --------------------------------------------------------------------------- #
# light：浅色卡片风
# --------------------------------------------------------------------------- #
def make_light(out_file):
    W, H = 1700, 1560
    BASE, DARK, GRAY = '#F4F6F9', '#1B2028', '#6B7280'
    ORANGE, TEAL = '#FF6A2B', '#0E9F7A'
    canvas = Image.new('RGB', (W * S, H * S), BASE)
    d = ImageDraw.Draw(canvas)
    d.text((sc(90), sc(40)), '数创星光外卖 · 安卓双端对比', font=font(42, True), fill=DARK)
    d.text((sc(92), sc(106)), 'MuMu 模拟器实机截图 · 2026-12-22 · 原图 900×1600 等比缩放',
           font=font(19), fill=GRAY)

    def header(x, pill_text, pill_color, meta_text):
        pw = int(d.textlength(pill_text, font=font(24, True))) + sc(28)
        d.rounded_rectangle([sc(x), sc(146), sc(x) + pw, sc(146) + sc(44)], radius=sc(22), fill=pill_color)
        d.text((sc(x) + sc(14), sc(152)), pill_text, font=font(24, True), fill='white')
        d.text((sc(x) + pw + sc(16), sc(158)), meta_text, font=font(19), fill=GRAY)

    header(90, '用户端 App', ORANGE, 'com.xingguang.delivery · 首页')
    header(890, '独立配送端 App', TEAL, 'com.xingguang.delivery.rider · 骑手工作台')

    shadow = Image.new('RGBA', canvas.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    for x in (90, 890):
        sd.rounded_rectangle([sc(x - 6), sc(218), sc(x - 6 + 732), sc(218 + 1294)], radius=sc(28), fill=(0, 0, 0, 48))
    shadow = shadow.filter(ImageFilter.GaussianBlur(sc(9)))
    canvas = Image.alpha_composite(canvas.convert('RGBA'), shadow).convert('RGB')
    d = ImageDraw.Draw(canvas)

    for path, x in ((LEFT_PNG, 90), (RIGHT_PNG, 890)):
        d.rounded_rectangle([sc(x - 10), sc(210), sc(x - 10) + sc(740), sc(210) + sc(1300)],
                            radius=sc(30), fill='white', outline='#DCE1E8', width=sc(2))
        paste_phone(canvas, path, x, 220)

    out = canvas.resize((W, H), Image.LANCZOS)
    out.save(out_file, optimize=True)
    print('saved', out_file.name, out.size)


# --------------------------------------------------------------------------- #
# dark：深色科技风（GitHub Dark 默认；cyber / gold 两套配色复用同一版式）
# --------------------------------------------------------------------------- #
DARK_BASE = {
    'bg': '#0D1117', 'grid': '#111820', 'chip': '#121A24', 'frame': '#161B22',
    'border': '#30363D', 'text': '#E6EDF3', 'muted': '#8B949E',
    'left': '#FF7B3A', 'right': '#2BD8A0',
}
DARK_CYBER = {
    'bg': '#090A16', 'grid': '#12132B', 'chip': '#0E1026', 'frame': '#0D0F22',
    'border': '#2B2E63', 'text': '#ECEAFF', 'muted': '#8C90C4',
    'left': '#B18CFF', 'right': '#2DE2E6',
}
DARK_GOLD = {
    'bg': '#0B0B0F', 'grid': '#14131A', 'chip': '#121118', 'frame': '#121117',
    'border': '#38333F', 'text': '#F3EEE3', 'muted': '#9A9487',
    'left': '#F4C453', 'right': '#6CB8FF',
}


def hex_rgb(h):
    h = h.lstrip('#')
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def make_dark(out_file, palette=None):
    P = dict(DARK_BASE)
    if palette:
        P.update(palette)
    BG, GRID, CHIP, FRAME = P['bg'], P['grid'], P['chip'], P['frame']
    BORDER, TEXT, MUTED = P['border'], P['text'], P['muted']
    LEFT_C, RIGHT_C = P['left'], P['right']
    L_RGB, R_RGB = hex_rgb(LEFT_C), hex_rgb(RIGHT_C)
    W, H = 1700, 1600
    canvas = Image.new('RGB', (W * S, H * S), BG)
    d = ImageDraw.Draw(canvas)

    # 细网格
    for gx in range(0, W + 1, 64):
        d.line([(gx * S, 0), (gx * S, H * S)], fill=GRID, width=1)
    for gy in range(0, H + 1, 64):
        d.line([(0, gy * S), (W * S, gy * S)], fill=GRID, width=1)

    # 顶部两处彩色光晕
    glow = Image.new('RGBA', canvas.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([sc(140 - 330), sc(-190), sc(140 + 330), sc(470)], fill=L_RGB + (52,))
    gd.ellipse([sc(1560 - 330), sc(-190), sc(1560 + 330), sc(470)], fill=R_RGB + (40,))
    glow = glow.filter(ImageFilter.GaussianBlur(sc(110)))
    canvas = Image.alpha_composite(canvas.convert('RGBA'), glow).convert('RGB')
    d = ImageDraw.Draw(canvas)

    # 头部
    d.text((sc(90), sc(44)), '// ANDROID BUILD · 2026-12-22', font=font(18, True, mono=True), fill=LEFT_C)
    d.text((sc(90), sc(74)), '数创星光外卖 · 安卓双端对比', font=font(44, True), fill=TEXT)
    d.text((sc(92), sc(152)), 'MuMu 模拟器实机截图 · 900×1600 · 两个独立安装包', font=font(19), fill=MUTED)

    def chip(x, color, label, pkg):
        f_l, f_m = font(23, True), font(18, mono=True)
        lw = d.textlength(label, font=f_l)
        mw = d.textlength(pkg, font=f_m)
        w = sc(18) + sc(10) + sc(10) + lw + sc(16) + mw + sc(20)
        y, h = sc(198), sc(48)
        d.rounded_rectangle([sc(x), y, sc(x) + w, y + h], radius=sc(24), fill=CHIP, outline=color, width=sc(2))
        d.ellipse([sc(x) + sc(18), y + sc(19), sc(x) + sc(18) + sc(10), y + sc(19) + sc(10)], fill=color)
        d.text((sc(x) + sc(38), y + sc(9)), label, font=f_l, fill=TEXT)
        d.text((sc(x) + sc(38) + lw + sc(16), y + sc(13)), pkg, font=f_m, fill=MUTED)
        return w

    chip(90, LEFT_C, '用户端 App · 首页', 'com.xingguang.delivery')
    chip(890, RIGHT_C, '独立配送端 · 骑手工作台', 'com.xingguang.delivery.rider')

    # 手机外发光（左色 / 右色）
    halo = Image.new('RGBA', canvas.size, (0, 0, 0, 0))
    hd = ImageDraw.Draw(halo)
    for x, c in ((90, L_RGB + (130,)), (890, R_RGB + (110,))):
        hd.rounded_rectangle([sc(x - 16), sc(272), sc(x - 16) + sc(752), sc(272) + sc(1312)],
                             radius=sc(42), outline=c, width=sc(8))
    halo = halo.filter(ImageFilter.GaussianBlur(sc(16)))
    canvas = Image.alpha_composite(canvas.convert('RGBA'), halo).convert('RGB')
    d = ImageDraw.Draw(canvas)

    # 手机暗色机身边框 + 截图
    for path, x in ((LEFT_PNG, 90), (RIGHT_PNG, 890)):
        d.rounded_rectangle([sc(x - 12), sc(286 - 12), sc(x - 12) + sc(744), sc(286 - 12) + sc(1304)],
                            radius=sc(36), fill=FRAME, outline=BORDER, width=sc(2))
        paste_phone(canvas, path, x, 286, radius=20)

    out = canvas.resize((W, H), Image.LANCZOS)
    out.save(out_file, optimize=True)
    print('saved', out_file.name, out.size)


# --------------------------------------------------------------------------- #
# poster：品牌分屏海报风
# --------------------------------------------------------------------------- #
def vgrad(w, h, top, bottom):
    """生成垂直线性渐变 RGB 图。"""
    c1 = tuple(int(top[i:i + 2], 16) for i in (1, 3, 5))
    c2 = tuple(int(bottom[i:i + 2], 16) for i in (1, 3, 5))
    col = Image.new('RGB', (1, h))
    px = col.load()
    for y in range(h):
        t = y / max(1, h - 1)
        px[0, y] = tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3))
    return col.resize((w, h))


def make_poster(out_file):
    W, H = 1700, 1620
    half = W // 2
    canvas = Image.new('RGB', (W * S, H * S))
    canvas.paste(vgrad(half * S, H * S, '#FF8B3D', '#EE4708'), (0, 0))
    canvas.paste(vgrad((W - half) * S, H * S, '#15B88E', '#04765B'), (half * S, 0))

    # 装饰圆环与高光
    deco = Image.new('RGBA', canvas.size, (0, 0, 0, 0))
    dd = ImageDraw.Draw(deco)
    dd.ellipse([sc(-260), sc(-340), sc(620), sc(540)], outline=(255, 255, 255, 34), width=sc(3))
    dd.ellipse([sc(-180), sc(-260), sc(540), sc(460)], outline=(255, 255, 255, 20), width=sc(2))
    dd.ellipse([sc(1160), sc(1120), sc(2020), sc(1980)], outline=(255, 255, 255, 30), width=sc(3))
    dd.ellipse([sc(1240), sc(1200), sc(1940), sc(1900)], outline=(255, 255, 255, 18), width=sc(2))
    dd.ellipse([sc(-380), sc(1180), sc(320), sc(1880)], fill=(255, 255, 255, 18))
    dd.ellipse([sc(1420), sc(-320), sc(2120), sc(380)], fill=(255, 255, 255, 16))
    canvas = Image.alpha_composite(canvas.convert('RGBA'), deco).convert('RGB')
    d = ImageDraw.Draw(canvas)

    d.text((sc(90), sc(44)), 'A N D R O I D   ·   I N D E P E N D E N T   A P P S',
           font=font(17, True, mono=True), fill=(255, 255, 255, 200))
    d.text((sc(90), sc(74)), '数创星光外卖 · 安卓双端对比', font=font(50, True), fill='white')
    d.text((sc(92), sc(152)), 'MuMu 模拟器实机截图 · 2026-12-22 · 原图 900×1600 等比缩放',
           font=font(19), fill=(255, 255, 255, 225))

    def pill(x, label, pkg, color):
        f_l, f_m = font(23, True), font(17, mono=True)
        lw = d.textlength(label, font=f_l)
        mw = d.textlength(pkg, font=f_m)
        w = sc(20) + lw + sc(14) + mw + sc(20)
        y, h = sc(196), sc(48)
        d.rounded_rectangle([sc(x), y, sc(x) + w, y + h], radius=sc(24), fill=(255, 255, 255, 242))
        d.text((sc(x) + sc(20), y + sc(9)), label, font=f_l, fill=color)
        # 包名用中文字体渲染（混排不出豆腐块），颜色弱化
        d.text((sc(x) + sc(20) + lw + sc(14), y + sc(14)), pkg, font=font(17), fill='#6B7280')

    pill(90, '01  用户端 App · 首页', 'com.xingguang.delivery', '#D94E0A')
    pill(890, '02  独立配送端 · 骑手工作台', 'com.xingguang.delivery.rider', '#04765B')

    # 背景投影
    shadow = Image.new('RGBA', canvas.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    for x in (90, 890):
        sd.rounded_rectangle([sc(x - 18), sc(276 + 10), sc(x - 18 + 756), sc(276 + 10 + 1316)], radius=sc(52),
                             fill=(0, 0, 0, 80))
    shadow = shadow.filter(ImageFilter.GaussianBlur(sc(18)))
    canvas = Image.alpha_composite(canvas.convert('RGBA'), shadow).convert('RGB')
    d = ImageDraw.Draw(canvas)

    # 白色机身 + 截图
    for path, x in ((LEFT_PNG, 90), (RIGHT_PNG, 890)):
        d.rounded_rectangle([sc(x - 14), sc(276 - 14), sc(x - 14) + sc(748), sc(276 - 14) + sc(1308)],
                            radius=sc(40), fill='white')
        paste_phone(canvas, path, x, 276, radius=24)

    foot = '同一套前端代码 · 按构建模式拆分为两个独立应用包（com.xingguang.delivery / com.xingguang.delivery.rider）'
    d.text((sc(850), sc(1592)), foot, font=font(18), fill=(255, 255, 255, 215), anchor='mm')

    out = canvas.resize((W, H), Image.LANCZOS)
    out.save(out_file, optimize=True)
    print('saved', out_file.name, out.size)


if __name__ == '__main__':
    styles = sys.argv[1:] or ['light', 'dark', 'cyber', 'gold', 'poster']
    outputs = {
        'light': SHOTS / 'app-comparison-20261222.png',
        'dark': SHOTS / 'app-comparison-dark-20261222.png',
        'cyber': SHOTS / 'app-comparison-dark-cyber-20261222.png',
        'gold': SHOTS / 'app-comparison-dark-gold-20261222.png',
        'poster': SHOTS / 'app-comparison-poster-20261222.png',
    }
    makers = {
        'light': make_light,
        'dark': make_dark,
        'poster': make_poster,
        'cyber': lambda p: make_dark(p, DARK_CYBER),
        'gold': lambda p: make_dark(p, DARK_GOLD),
    }
    for st in styles:
        if st not in makers:
            raise SystemExit(f'unknown style: {st}')
        makers[st](outputs[st])

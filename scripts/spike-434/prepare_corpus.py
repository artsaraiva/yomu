"""Spike #434: prepare phone-viewport webtoon slices and controlled stress crops.

Real pages (Pepper&Carrot kr/cn CC-BY 4.0, WARD-Webtoon-SFX MIT, manhwa-archive strips)
live under $SPIKE_WORK/pages/. This script:
  1. Slices 8 dialogue-rich 800x1760 (1:2.2 phone viewport) crops from vertical-scroll webtoon strips
     for RT-DETR recall testing on webtoon layouts.
  2. Builds a clearly labelled controlled stress set ($SPIKE_WORK/pages/stress/) covering:
     - zh_hant_horiz (10 horizontal Traditional Chinese bubbles, white + colored)
     - zh_hant_vert (10 vertical R->L multi-column Traditional Chinese print-manhua bubbles)
     - zh_hans_long (6 long 45-80 char Simplified Chinese narration boxes to test MAX_LENGTH=128)
     - ko_colored (6 dark/colored/gradient Korean webtoon bubbles to test ink-projection vs line-det)
"""
import json
import os
from PIL import Image, ImageDraw, ImageFont

WORK = os.environ['SPIKE_WORK']
PAGES = os.path.join(WORK, 'pages')

FONT_KO = '/System/Library/Fonts/AppleSDGothicNeo.ttc'
FONT_ZH_HEI = '/System/Library/Fonts/STHeiti Medium.ttc'
FONT_ZH_SONG = '/System/Library/Fonts/Supplemental/Songti.ttc'


def slice_webtoons():
    out = os.path.join(PAGES, 'webtoon_viewports')
    os.makedirs(out, exist_ok=True)
    # Pick 8 phone-aspect 800x1760 windows from manhwa_00..05 (skipping title/credits at y=0)
    picks = [
        ('manhwa_00.png', 2200),
        ('manhwa_00.png', 5200),
        ('manhwa_01.png', 1000),
        ('manhwa_01.png', 4800),
        ('manhwa_02.png', 1600),
        ('manhwa_03.png', 2400),
        ('manhwa_04.png', 3000),
        ('manhwa_05.png', 2000),
    ]
    for idx, (fname, y0) in enumerate(picks):
        src = os.path.join(PAGES, 'ko_manhwa_hf', fname)
        if not os.path.exists(src):
            continue
        im = Image.open(src).convert('RGB')
        w, h = im.size
        y1 = min(h, y0 + 1760)
        y0 = max(0, y1 - 1760)
        im.crop((0, y0, w, y1)).save(os.path.join(out, f'wt_{idx:02d}_{fname[:-4]}_y{y0}.jpg'), quality=92)


def render_horiz(lines, font_spec, size, bg, fg, pad=24, line_gap=10, gradient=False):
    font_path, font_idx = font_spec if isinstance(font_spec, tuple) else (font_spec, 0)
    font = ImageFont.truetype(font_path, size, index=font_idx)
    dummy = ImageDraw.Draw(Image.new('RGB', (10, 10)))
    boxes = [dummy.textbbox((0, 0), ln, font=font) for ln in lines]
    w = max(b[2] - b[0] for b in boxes) + pad * 2
    h = sum(b[3] - b[1] for b in boxes) + line_gap * (len(lines) - 1) + pad * 2
    img = Image.new('RGB', (w, h), bg)
    draw = ImageDraw.Draw(img)
    if gradient:
        for y in range(h):
            t = y / max(1, h - 1)
            c = tuple(int(bg[i] * (1 - t) + gradient[i] * t) for i in range(3))
            draw.line([(0, y), (w, y)], fill=c)
    y = pad
    for ln, b in zip(lines, boxes):
        lw = b[2] - b[0]
        lh = b[3] - b[1]
        x = (w - lw) // 2 - b[0]
        draw.text((x, y - b[1]), ln, font=font, fill=fg)
        y += lh + line_gap
    return img


def render_vert_rtl(cols, font_spec, size, bg=(255, 255, 255), fg=(15, 15, 15), pad=22, col_gap=14, char_gap=3):
    """Render vertical right-to-left Traditional Chinese print-manhua columns."""
    font_path, font_idx = font_spec if isinstance(font_spec, tuple) else (font_spec, 0)
    font = ImageFont.truetype(font_path, size, index=font_idx)
    dummy = ImageDraw.Draw(Image.new('RGB', (10, 10)))
    col_ws, col_hs = [], []
    for col in cols:
        cw, ch = 0, 0
        for ch_s in col:
            b = dummy.textbbox((0, 0), ch_s, font=font)
            cw = max(cw, b[2] - b[0])
            ch += (b[3] - b[1]) + char_gap
        col_ws.append(max(cw, size))
        col_hs.append(ch)
    w = sum(col_ws) + col_gap * (len(cols) - 1) + pad * 2
    h = max(col_hs) + pad * 2
    img = Image.new('RGB', (w, h), bg)
    draw = ImageDraw.Draw(img)
    # Right-to-left: cols[0] is rightmost column
    x = w - pad
    for col, cw in zip(cols, col_ws):
        x -= cw
        y = pad
        for ch_s in col:
            b = dummy.textbbox((0, 0), ch_s, font=font)
            gw, gh = b[2] - b[0], b[3] - b[1]
            draw.text((x + (cw - gw) // 2 - b[0], y - b[1]), ch_s, font=font, fill=fg)
            y += gh + char_gap
        x -= col_gap
    return img


def build_stress():
    out = os.path.join(PAGES, 'stress')
    os.makedirs(out, exist_ok=True)
    manifest = []

    zh_hant_horiz = [
        (['這到底是怎麼回事？', '他們全都不見了！'], (FONT_ZH_HEI, 0), 30, (255, 255, 255), (15, 15, 15), False),
        (['別開玩笑了，', '我絕對不會原諒你的！'], (FONT_ZH_SONG, 2), 28, (255, 255, 255), (10, 10, 10), False),
        (['師父說過，這把劍', '絕不能落入魔教手中。'], (FONT_ZH_HEI, 0), 28, (250, 245, 235), (20, 20, 20), False),
        (['你還想逃到哪裡去？', '乖乖把秘笈交出來吧！'], (FONT_ZH_SONG, 7), 30, (255, 255, 255), (10, 10, 10), False),
        (['奇怪…剛剛明明聽到', '有人在門外說話的聲音。'], (FONT_ZH_HEI, 0), 26, (235, 242, 255), (15, 20, 40), False),
        (['我們已經沒有退路了，', '只能相信這個計畫。'], (FONT_ZH_HEI, 0), 28, (25, 28, 40), (245, 245, 245), False),
        (['沒想到連護山大陣', '都被他一擊擊碎了…'], (FONT_ZH_SONG, 2), 28, (255, 238, 242), (30, 15, 20), (255, 215, 225)),
        (['請等一下！', '這件事情並不是你想的那樣！'], (FONT_ZH_HEI, 0), 28, (255, 255, 255), (10, 10, 10), False),
        (['只要突破築基期，', '就能感應到天地靈氣。'], (FONT_ZH_SONG, 7), 28, (245, 248, 240), (15, 25, 15), False),
        (['糟糕，時間快來不及了，', '我們得馬上出發才行！'], (FONT_ZH_HEI, 0), 26, (255, 255, 255), (10, 10, 10), False),
    ]
    for i, (lines, fp, sz, bg, fg, grad) in enumerate(zh_hant_horiz):
        fname = f'zh_hant_horiz_{i:02d}.png'
        render_horiz(lines, fp, sz, bg, fg, gradient=grad).save(os.path.join(out, fname))
        manifest.append({'key': fname[:-4], 'subset': 'zh_hant_horiz', 'lang': 'zh', 'file': fname, 'gt': ''.join(lines)})

    zh_hant_vert = [
        (['這到底是', '怎麼回事？'], (FONT_ZH_SONG, 2), 30),
        (['師父說過，', '這把劍絕不能', '落入魔教手中。'], (FONT_ZH_HEI, 0), 28),
        (['別開玩笑了！', '我絕對不會', '原諒你的！'], (FONT_ZH_SONG, 7), 28),
        (['奇怪，剛剛', '明明聽到有人', '在門外說話。'], (FONT_ZH_HEI, 0), 28),
        (['他們全都不見了，', '只留下一封信。'], (FONT_ZH_SONG, 2), 28),
        (['沒想到連護山', '大陣都被他', '一擊擊碎了！'], (FONT_ZH_HEI, 0), 28),
        (['請等一下，', '這件事並不是', '你想的那樣！'], (FONT_ZH_SONG, 7), 28),
        (['只要突破境界，', '就能感應到', '天地間的靈氣。'], (FONT_ZH_HEI, 0), 28),
        (['我們已經沒有', '任何退路了，', '只能往前衝！'], (FONT_ZH_SONG, 2), 28),
        (['糟糕，時間快', '來不及了，', '得馬上出發！'], (FONT_ZH_HEI, 0), 28),
    ]
    for i, (cols, fp, sz) in enumerate(zh_hant_vert):
        fname = f'zh_hant_vert_{i:02d}.png'
        render_vert_rtl(cols, fp, sz).save(os.path.join(out, fname))
        manifest.append({'key': fname[:-4], 'subset': 'zh_hant_vert', 'lang': 'zh', 'file': fname, 'gt': ''.join(cols)})

    zh_hans_long = [
        ['这件事我们早就说过很多次了，', '可是他们根本没有把你的话放在心上，', '现在出事了还想把责任全都推给我们！'],
        ['十年前那场大战之后，整个宗门', '几乎彻底毁灭，只剩下这本残缺的', '秘籍还藏在后山禁地的石碑下面，', '等待着有缘人重新开启传承。'],
        ['你以为凭你一个人就能拦住我们吗？', '别太天真了，今天不管你说什么，', '都绝对不可能从这里活着离开！'],
        ['我本来以为这次任务会非常简单，', '没想到刚进城就遇到了埋伏，', '连队长都受了重伤，我们必须立刻', '想办法把消息传回总部才行。'],
        ['那个奇怪的老人把一块黑色的玉佩', '塞进我手里，叮嘱我千万不要让', '任何人看见，说它将来一定会救我一命。'],
        ['系统提示：检测到宿主当前灵力不足，', '是否立刻消耗全部积分兑换初级护盾？', '警告：若在十秒内未做出选择，', '任务将自动判定失败并扣除双倍奖励。'],
    ]
    for i, lines in enumerate(zh_hans_long):
        fname = f'zh_hans_long_{i:02d}.png'
        render_horiz(lines, FONT_ZH_HEI, 26, (255, 255, 255), (15, 15, 15)).save(os.path.join(out, fname))
        manifest.append({'key': fname[:-4], 'subset': 'zh_hans_long', 'lang': 'zh', 'file': fname, 'gt': ''.join(lines)})

    ko_colored = [
        (['이건 말도 안 돼...', '분명히 어제까지만 해도', '여기 있었는데!'], (20, 22, 34), (245, 245, 250), False),
        (['철수가 정말 혼자서', '그 던전을 클리어했다고?'], (255, 232, 238), (35, 15, 25), (255, 205, 220)),
        (['잠깐만요, 선배!', '지금 가면 너무 위험해요!'], (225, 238, 255), (18, 28, 52), (195, 218, 250)),
        (['그날 이후로 내 인생은', '완전히 달라져 버렸다.'], (35, 30, 48), (240, 235, 220), (15, 12, 22)),
        (['[시스템 알림]', '새로운 퀘스트가 도착했습니다.', '수락하시겠습니까?'], (15, 42, 72), (140, 235, 255), (10, 24, 48)),
        (['도대체 무슨 생각을', '하고 있는 거야, 넌?!'], (250, 242, 210), (45, 25, 10), (245, 220, 175)),
    ]
    for i, (lines, bg, fg, grad) in enumerate(ko_colored):
        fname = f'ko_colored_{i:02d}.png'
        render_horiz(lines, FONT_KO, 28, bg, fg, gradient=grad).save(os.path.join(out, fname))
        manifest.append({'key': fname[:-4], 'subset': 'ko_colored', 'lang': 'ko', 'file': fname, 'gt': ' '.join(lines)})

    with open(os.path.join(out, 'manifest.json'), 'w', encoding='utf-8') as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    print(f'Wrote {len(manifest)} stress crops to {out}')


if __name__ == '__main__':
    slice_webtoons()
    build_stress()

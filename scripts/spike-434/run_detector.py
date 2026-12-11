"""Spike #434: RT-DETR v4-s detector recall check on Korean, Chinese, and webtoon pages.

Replicates Yomu's exact OnnxRuntime.kt + BubbleDetector.kt detection path:
- Bilinear stretch to 640x640, RGB / 255.0
- text_bubble (class 1) >= 0.25, text_free (class 2) >= 0.50
- Also records borderline text_free in [0.35, 0.50) for webtoon narration analysis
- IoU > 0.80 and containment >= 0.90 NMS (with #370 swallow swap)
Saves crops and annotated visual overlays under $SPIKE_WORK/out/.
"""
import glob
import json
import os
import time
import numpy as np
import onnxruntime as ort
from PIL import Image, ImageDraw

REPO = os.environ.get('YOMU_REPO', '/Users/ctw04928/Documents/Projects/personal-projects/yomu-manga-translation-app')
WORK = os.environ['SPIKE_WORK']
VISION = os.path.join(REPO, 'scripts/speed-fixtures/models/vision')
OUT = os.path.join(WORK, 'out')
THREADS = int(os.environ.get('SPIKE_THREADS', '4'))
CLASSES = {1: 'text_bubble', 2: 'text_free'}


def session(path):
    so = ort.SessionOptions()
    so.intra_op_num_threads = THREADS
    so.inter_op_num_threads = 1
    return ort.InferenceSession(path, so, providers=['CPUExecutionProvider'])


def android_bilinear(arr, out_w, out_h):
    h, w = arr.shape[:2]
    xs = np.clip((np.arange(out_w) + 0.5) * w / out_w - 0.5, 0, w - 1)
    ys = np.clip((np.arange(out_h) + 0.5) * h / out_h - 0.5, 0, h - 1)
    x0 = np.floor(xs).astype(int); x1 = np.minimum(x0 + 1, w - 1); fx = (xs - x0)[None, :, None]
    y0 = np.floor(ys).astype(int); y1 = np.minimum(y0 + 1, h - 1); fy = (ys - y0)[:, None, None]
    a = arr.astype(np.float32)
    top = a[y0][:, x0] * (1 - fx) + a[y0][:, x1] * fx
    bot = a[y1][:, x0] * (1 - fx) + a[y1][:, x1] * fx
    return np.round(top * (1 - fy) + bot * fy)


def area(b):
    return max(0.0, b[2] - b[0]) * max(0.0, b[3] - b[1])


def iou(a, b):
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    return inter / (area(a) + area(b) - inter + 1e-9)


def contained(a, b):
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    return (ix * iy) / (min(area(a), area(b)) + 1e-9)


def nms(dets):
    kept = []
    for d in sorted(dets, key=lambda x: x['score'], reverse=True):
        skip = False
        for i, k in enumerate(kept):
            if iou(d['box'], k['box']) > 0.80:
                skip = True
                break
            if contained(d['box'], k['box']) >= 0.90:
                # #370 swallow step: if larger box has >= 0.90 containment of smaller, keep the larger box
                if area(d['box']) > area(k['box']):
                    kept[i] = d
                skip = True
                break
        if not skip:
            kept.append(d)
    return kept


class Detector:
    def __init__(self):
        self.sess = session(os.path.join(VISION, 'rtdetr_v4s_int8.onnx'))

    def detect(self, img):
        w, h = img.size
        t0 = time.perf_counter()
        x = (android_bilinear(np.asarray(img), 640, 640) / 255.0).transpose(2, 0, 1)[None].astype(np.float32)
        labels, boxes, scores = self.sess.run(None, {'images': x, 'orig_target_sizes': np.array([[w, h]], np.int64)})
        ms = (time.perf_counter() - t0) * 1000.0
        kept_raw, border_free = [], []
        for l, b, s in zip(labels[0], boxes[0], scores[0]):
            li, sf = int(l), float(s)
            box = [float(v) for v in b]
            if li == 1 and sf >= 0.25:
                kept_raw.append({'cls': 'text_bubble', 'score': round(sf, 3), 'box': box})
            elif li == 2 and sf >= 0.50:
                kept_raw.append({'cls': 'text_free', 'score': round(sf, 3), 'box': box})
            elif li == 2 and 0.35 <= sf < 0.50:
                border_free.append({'cls': 'text_free_35_50', 'score': round(sf, 3), 'box': box})
        return nms(kept_raw), nms(border_free), round(ms, 1)


def app_crop(img, box):
    w, h = img.size
    x = min(max(int(box[0]), 0), w - 1); y = min(max(int(box[1]), 0), h - 1)
    cw = max(min(int(box[2] - box[0]), w - x), 1); ch = max(min(int(box[3] - box[1]), h - y), 1)
    return img.crop((x, y, x + cw, y + ch))


def draw_overlay(img, kept, border_free):
    vis = img.copy()
    draw = ImageDraw.Draw(vis)
    for i, d in enumerate(kept):
        color = (0, 180, 0) if d['cls'] == 'text_bubble' else (0, 120, 255)
        b = d['box']
        draw.rectangle(b, outline=color, width=3)
        draw.text((b[0] + 2, max(0, b[1] - 14)), f"{i}:{d['cls'][5:]} {d['score']:.2f}", fill=color)
    for j, d in enumerate(border_free):
        b = d['box']
        draw.rectangle(b, outline=(255, 140, 0), width=2)
        draw.text((b[0] + 2, max(0, b[1] - 14)), f"b{j}:free {d['score']:.2f}", fill=(255, 140, 0))
    return vis


def main():
    os.makedirs(os.path.join(OUT, 'det_vis'), exist_ok=True)
    os.makedirs(os.path.join(OUT, 'crops'), exist_ok=True)
    det = Detector()
    det.detect(Image.new('RGB', (800, 1200), 'white'))  # warm-up

    groups = [
        ('ko_pc', 'ko', sorted(glob.glob(os.path.join(WORK, 'pages/ko_pc/*.jpg')))),
        ('zh_hans_pc', 'zh', sorted(glob.glob(os.path.join(WORK, 'pages/zh_hans_pc/*.jpg')))),
        ('webtoon_viewports', 'webtoon', sorted(glob.glob(os.path.join(WORK, 'pages/webtoon_viewports/*.jpg')))),
        ('ko_ward_sfx', 'ko_sfx', sorted(glob.glob(os.path.join(WORK, 'pages/ko_webtoon/*.jpg')))),
    ]
    rows = []
    for group, lang, paths in groups:
        tb_tot, tf_tot, bf_tot, ms_list = 0, 0, 0, []
        for path in paths:
            name = os.path.basename(path)[:-4]
            img = Image.open(path).convert('RGB')
            kept, border_free, ms = det.detect(img)
            ms_list.append(ms)
            tb = sum(1 for d in kept if d['cls'] == 'text_bubble')
            tf = sum(1 for d in kept if d['cls'] == 'text_free')
            tb_tot += tb; tf_tot += tf; bf_tot += len(border_free)
            draw_overlay(img, kept, border_free).save(os.path.join(OUT, 'det_vis', f'{group}_{name}.jpg'), quality=85)
            for i, d in enumerate(kept):
                crop_key = f'{group}_{name}_{i:02d}'
                crop = app_crop(img, d['box'])
                crop.save(os.path.join(OUT, 'crops', f'{crop_key}.png'))
                rows.append({
                    'key': crop_key, 'group': group, 'lang': lang, 'page': name,
                    'cls': d['cls'], 'score': d['score'], 'box': [round(v, 1) for v in d['box']],
                    'size': list(crop.size),
                })
            print(f'{group}/{name}: {img.size} -> {tb} bubble, {tf} free, {len(border_free)} free[0.35-0.50) ({ms} ms)')
        print(f'==> {group}: {len(paths)} pages, {tb_tot} text_bubble, {tf_tot} text_free, {bf_tot} free[0.35-0.50), median {np.median(ms_list):.1f} ms\n')

    with open(os.path.join(OUT, 'detections.jsonl'), 'w', encoding='utf-8') as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + '\n')


if __name__ == '__main__':
    main()

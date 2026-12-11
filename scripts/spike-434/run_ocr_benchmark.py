"""Spike #434: Head-to-head OCR benchmark on Korean and Mandarin Chinese crops.

Arms:
  1. hayai       : Shipped Hayai OCR v2.7 (artsaraiva/hayai-ocr-v2.7-onnx@faa0433, 192-patch cap, exact Yomu replica)
  2. ppv5_db     : PP-OCRv6_tiny_det (1.7 MB) + korean_PP-OCRv5_mobile_rec (13 MB) / PP-OCRv5_mobile_rec (16 MB)
  3. ppv5_ink    : Heuristic ink-row projection + PP-OCRv5 mobile rec (baseline to test colored bubbles & vertical text)
  4. ppv6_db     : PP-OCRv6_tiny_det (1.7 MB) + PP-OCRv6_small_rec (20 MB)  [Chinese subsets only; no Hangul in PP-OCRv6]

Evaluates:
  - Real Korean comic crops (Pepper&Carrot kr, RT-DETR detected, matched to SVG ground truth)
  - Real Simplified Chinese comic crops (Pepper&Carrot cn, RT-DETR detected, matched to SVG ground truth)
  - Controlled stress set (zh_hant_horiz, zh_hant_vert, zh_hans_long, ko_colored)
"""
import json
import math
import os
import re
import time
import unicodedata
import xml.etree.ElementTree as ET

import cv2
import numpy as np
import onnxruntime as ort
import pyclipper
import yaml
from PIL import Image
from shapely.geometry import Polygon
from tokenizers import Tokenizer

REPO = os.environ.get('YOMU_REPO', '/Users/ctw04928/Documents/Projects/personal-projects/yomu-manga-translation-app')
WORK = os.environ['SPIKE_WORK']
VISION = os.path.join(REPO, 'scripts/speed-fixtures/models/vision')
OUT = os.path.join(WORK, 'out')
THREADS = int(os.environ.get('SPIKE_THREADS', '4'))


def ort_session(path):
    so = ort.SessionOptions()
    so.intra_op_num_threads = THREADS
    so.inter_op_num_threads = 1
    so.log_severity_level = 3
    return ort.InferenceSession(path, so, providers=['CPUExecutionProvider'])


def softmax_prob(logits, idx):
    z = logits.astype(np.float64)
    z -= z.max()
    e = np.exp(z)
    return float(e[idx] / e.sum())


# -------------------- Arm 1: Shipped Hayai v2.7 (exact Yomu replica) --------------------

def patch_fit(height, width, max_patches):
    patch = 16
    def grid(scale):
        return max(1, math.ceil(height * scale / patch)), max(1, math.ceil(width * scale / patch))
    def largest(lo, hi, limit):
        while hi - lo >= 1e-5:
            mid = (lo + hi) / 2.0
            r, c = grid(mid)
            if r * c <= limit:
                lo = mid
            else:
                hi = mid
        return lo
    s = largest(1e-5, 4.0, max_patches)
    r, c = grid(s)
    if r * c >= 64:
        return r, c
    return grid(largest(s, 100.0, min(64, max_patches)))


def patch_grid_of(height, width, max_tier=192):
    tiers = {t: patch_fit(height, width, t) for t in (128, 192, 256, 384)}
    def cnt(t): return tiers[t][0] * tiers[t][1]
    def sc(t): return min(tiers[t][0] * 16 / max(1, height), tiers[t][1] * 16 / max(1, width))
    def auto_tier():
        if cnt(128) == cnt(384): return 128
        h, w = float(max(1, height)), float(max(1, width))
        aspect = max(h, w) / min(h, w)
        square = 0.77 <= w / h <= 1.30
        horiz = w / h > 1.30
        if not square:
            if not horiz and sc(128) >= 1.65 and aspect < 3.8: return 128
            if horiz and sc(128) >= 2.35 and aspect < 3.2: return 128
        s256 = sc(256)
        if cnt(384) > cnt(256) and (
            s256 < 1.28 or (square and s256 < 2.20) or (horiz and s256 < 1.45)
            or (aspect >= 3.8 and s256 < 1.75) or (aspect >= 5.0 and s256 < 2.20)
        ):
            return 384
        if cnt(192) == cnt(128): return 128
        if cnt(256) == cnt(192): return 192
        if not square:
            if not horiz and sc(192) >= 1.55 and aspect < 3.6: return 192
            if horiz and sc(192) >= 1.85 and aspect < 3.0: return 192
        return 256
    return patch_fit(height, width, min(auto_tier(), max_tier))


class HayaiReader:
    name = 'hayai'
    BOS, EOS, PAD, SLOT_MULT = 16001, 16002, 16000, 8

    def __init__(self, max_tier=192):
        self.max_tier = max_tier
        self.tok = Tokenizer.from_file(os.path.join(VISION, 'hayai_tokenizer.json'))
        pos = np.load(os.path.join(VISION, 'hayai_pos_embedding.npy'), allow_pickle=False)
        side = int(round(pos.shape[0] ** 0.5))
        self.side, self.grid = side, pos.reshape(side, side, -1).astype(np.float32)
        self.prefill = ort_session(os.path.join(VISION, 'hayai_prefill_int4.onnx'))
        self.decode = ort_session(os.path.join(VISION, 'hayai_decode_int8.onnx'))
        self.pos_cache = {}

    def pos_embed(self, nh, nw):
        if (nh, nw) not in self.pos_cache:
            def weights(out, src):
                scale = src / out
                inv = 1.0 / scale if scale > 1.0 else 1.0
                centres = scale * (np.arange(out, dtype=np.float32) + 0.5)
                j = np.arange(src, dtype=np.float32) + 0.5
                w = np.maximum(0.0, 1.0 - np.abs(j[None] - centres[:, None]) * inv)
                return w / np.maximum(w.sum(axis=1, keepdims=True), 1e-12)
            self.pos_cache[(nh, nw)] = np.einsum(
                'ih,jw,hwd->ijd', weights(nh, self.side), weights(nw, self.side), self.grid
            ).reshape(nh * nw, -1)
        return self.pos_cache[(nh, nw)]

    def read(self, image, max_tokens=128):
        t0 = time.perf_counter()
        rgb = image.convert('RGB')
        w, h = rgb.size
        nh, nw = patch_grid_of(h, w, self.max_tier)
        th, tw = nh * 16, nw * 16
        if (tw, th) != (w, h):
            rgb = rgb.resize((tw, th), Image.BILINEAR)
        patches = np.asarray(rgb, np.uint8).reshape(nh, 16, nw, 16, 3).transpose(0, 2, 1, 3, 4).reshape(nh * nw, -1)
        n = nh * nw
        keep = max(self.SLOT_MULT, (n + self.SLOT_MULT - 1) // self.SLOT_MULT * self.SLOT_MULT)
        pv = np.zeros((1, keep, 16 * 16 * 3), np.float32)
        pe = np.zeros((1, keep, self.grid.shape[-1]), np.float32)
        pv[0, :n] = patches.astype(np.float32) * (2.0 / 255.0) - 1.0
        pe[0, :n] = self.pos_embed(nh, nw)
        l_vis = ((nh + 1) // 2) * ((nw + 1) // 2)
        logits, k, v, valid = self.prefill.run(None, {
            'pixel_values': pv, 'pos_embeds': pe,
            'spatial_shapes': np.array([[nh, nw]], np.int64),
            'bos_ids': np.array([[self.BOS]], np.int64),
            'l_vis_arange': np.arange(l_vis, dtype=np.int64),
        })
        mask = np.concatenate([valid, np.ones((1, 1), np.int64)], axis=1)
        toks, probs = [], []
        hit_cap = False
        for step in range(1, max_tokens + 1):
            nxt = int(np.argmax(logits[0]))
            probs.append(softmax_prob(logits[0], nxt))
            if nxt in (self.EOS, self.PAD):
                break
            toks.append(nxt)
            if step == max_tokens:
                hit_cap = True
                break
            logits, k, v = self.decode.run(None, {
                'input_ids': np.array([[nxt]], np.int64),
                'past_attention_mask': mask,
                'position_id': np.array([step], np.int64),
                'k_cache_in': k, 'v_cache_in': v,
            })
            mask = np.concatenate([mask, np.ones((1, 1), np.int64)], axis=1)
        text = self.tok.decode(toks, skip_special_tokens=True).strip()
        ms = (time.perf_counter() - t0) * 1000.0
        return {'text': text, 'conf': round(float(np.mean(probs)), 4), 'tokens': len(toks), 'hit_cap': hit_cap, 'ms': round(ms, 1)}


# -------------------- Line Detectors: PP-OCRv6_tiny_det & Ink-Row Projection --------------------

class DbLineDetector:
    """PP-OCRv6_tiny_det_onnx with official inference.yml thresholds."""

    def __init__(self, path):
        self.sess = ort_session(path)
        self.in_name = self.sess.get_inputs()[0].name
        self.mean = np.array([0.485, 0.456, 0.406], dtype=np.float32)
        self.std = np.array([0.229, 0.224, 0.225], dtype=np.float32)

    def detect_lines(self, image):
        rgb = np.asarray(image.convert('RGB'))
        bgr = rgb[:, :, ::-1]
        oh, ow = bgr.shape[:2]
        # Pad tiny crops slightly and upscale so DBNet stride-32 has room to separate lines
        pad = 12
        bgr_p = cv2.copyMakeBorder(bgr, pad, pad, pad, pad, cv2.BORDER_REPLICATE)
        ph, pw = bgr_p.shape[:2]
        scale = 1.0
        if min(ph, pw) < 128:
            scale = 128.0 / min(ph, pw)
        if max(ph * scale, pw * scale) > 960:
            scale = 960.0 / max(ph, pw)
        rh = max(32, int(round(ph * scale / 32.0)) * 32)
        rw = max(32, int(round(pw * scale / 32.0)) * 32)
        resized = cv2.resize(bgr_p, (rw, rh), interpolation=cv2.INTER_LINEAR)
        x = (resized.astype(np.float32) / 255.0 - self.mean) / self.std
        x = x.transpose(2, 0, 1)[None]
        prob = self.sess.run(None, {self.in_name: x})[0][0, 0]
        bitmap = (prob > 0.2).astype(np.uint8)
        contours, _ = cv2.findContours(bitmap, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
        boxes = []
        for cnt in contours[:100]:
            if len(cnt) < 3:
                continue
            pts = cnt.reshape(-1, 2)
            # Box mean score on prob map
            mask = np.zeros((rh, rw), dtype=np.uint8)
            cv2.fillPoly(mask, [pts.astype(np.int32)], 1)
            score = float(prob[mask == 1].mean()) if mask.any() else 0.0
            if score < 0.4:
                continue
            poly = Polygon(pts)
            if poly.area < 4 or poly.length <= 0:
                continue
            dist = poly.area * 1.4 / poly.length
            pco = pyclipper.PyclipperOffset()
            pco.AddPath(pts.tolist(), pyclipper.JT_ROUND, pyclipper.ET_CLOSEDPOLYGON)
            expanded = pco.Execute(dist)
            if not expanded:
                continue
            exp = np.array(expanded[0], dtype=np.float32)
            x0, y0 = exp[:, 0].min(), exp[:, 1].min()
            x1, y1 = exp[:, 0].max(), exp[:, 1].max()
            # Map back to original crop coordinates
            ox0 = max(0, int(round(x0 * pw / rw - pad)))
            oy0 = max(0, int(round(y0 * ph / rh - pad)))
            ox1 = min(ow, int(round(x1 * pw / rw - pad)))
            oy1 = min(oh, int(round(y1 * ph / rh - pad)))
            if ox1 - ox0 >= 4 and oy1 - oy0 >= 4:
                boxes.append((ox0, oy0, ox1, oy1))
        if not boxes:
            return [(0, 0, ow, oh)]
        # Detect vertical vs horizontal orientation across detected boxes
        vert_votes = sum(1 for (x0, y0, x1, y1) in boxes if (y1 - y0) > 1.5 * (x1 - x0))
        if vert_votes > len(boxes) / 2:
            # Vertical columns: right-to-left!
            boxes.sort(key=lambda b: -(b[0] + b[2]) / 2.0)
        else:
            # Horizontal lines: top-to-bottom, left-to-right within same row
            boxes.sort(key=lambda b: ((b[1] + b[3]) / 2.0))
            merged_rows = []
            for b in boxes:
                bh = b[3] - b[1]
                cy = (b[1] + b[3]) / 2.0
                if merged_rows and abs(cy - merged_rows[-1][0]) < 0.55 * max(bh, merged_rows[-1][1]):
                    merged_rows[-1][2].append(b)
                else:
                    merged_rows.append([cy, bh, [b]])
            boxes = []
            for _, _, row in merged_rows:
                row.sort(key=lambda b: b[0])
                boxes.extend(row)
        return boxes


def ink_row_split(image):
    """Heuristic horizontal ink-row projection (dark ink on light background, like fork #446)."""
    gray = np.asarray(image.convert('L'))
    h, w = gray.shape
    ink = (gray < 160).astype(np.uint8)
    row_density = ink.mean(axis=1)
    # Trim top/bottom blank margin and split on low-ink bands
    thresh = max(0.015, float(row_density.max()) * 0.08)
    active = row_density > thresh
    bands = []
    in_band, start = False, 0
    for y in range(h):
        if active[y] and not in_band:
            start, in_band = y, True
        elif not active[y] and in_band:
            if y - start >= 6:
                bands.append((0, max(0, start - 2), w, min(h, y + 2)))
            in_band = False
    if in_band and h - start >= 6:
        bands.append((0, max(0, start - 2), w, h))
    return bands if bands else [(0, 0, w, h)]


# -------------------- CTC Recognizer (PP-OCRv5 / PP-OCRv6) --------------------

class CtcRecognizer:
    def __init__(self, onnx_path, vocab_list):
        self.sess = ort_session(onnx_path)
        self.in_name = self.sess.get_inputs()[0].name
        # PaddleOCR CTC convention: index 0 = blank, 1..N = vocab, N+1 = space
        self.vocab = [''] + list(vocab_list) + [' ']

    def rec_line(self, crop_pil):
        w, h = crop_pil.size
        # Rotate tall vertical column 90 deg CCW so text runs left-to-right horizontally
        if h > 1.5 * w:
            crop_pil = crop_pil.transpose(Image.ROTATE_90)
            w, h = crop_pil.size
        rgb = np.asarray(crop_pil.convert('RGB'))
        bgr = rgb[:, :, ::-1]
        nh = 48
        nw = max(16, int(round(w * (nh / max(1, h)))))
        nw = min(nw, 1600)
        resized = cv2.resize(bgr, (nw, nh), interpolation=cv2.INTER_LINEAR)
        x = (resized.astype(np.float32) / 255.0 - 0.5) / 0.5
        x = x.transpose(2, 0, 1)[None]
        probs_mat = self.sess.run(None, {self.in_name: x})[0][0]  # (T, C) already softmaxed in PP-OCR ONNX
        # Check if output is logits vs probabilities
        if probs_mat.max() > 1.05 or probs_mat.min() < -0.05:
            z = probs_mat.astype(np.float64)
            z -= z.max(axis=-1, keepdims=True)
            e = np.exp(z)
            probs_mat = (e / e.sum(axis=-1, keepdims=True)).astype(np.float32)
        idxs = np.argmax(probs_mat, axis=-1)
        pvals = probs_mat[np.arange(len(idxs)), idxs]
        chars, char_probs = [], []
        prev = -1
        for idx, p in zip(idxs, pvals):
            idx = int(idx)
            if idx != 0 and idx != prev:
                if idx < len(self.vocab):
                    chars.append(self.vocab[idx])
                    char_probs.append(float(p))
            prev = idx
        return ''.join(chars).strip(), (float(np.mean(char_probs)) if char_probs else 0.0)


class PpOcrPipeline:
    def __init__(self, name, line_finder, rec_ko, rec_zh):
        self.name = name
        self.line_finder = line_finder
        self.rec_ko = rec_ko
        self.rec_zh = rec_zh

    def read(self, image, lang):
        t0 = time.perf_counter()
        boxes = self.line_finder(image)
        rec = self.rec_ko if lang == 'ko' else self.rec_zh
        parts, confs = [], []
        for b in boxes:
            sub = image.crop(b)
            txt, c = rec.rec_line(sub)
            if txt:
                parts.append(txt)
                confs.append(c)
        joiner = ' ' if lang == 'ko' else ''
        text = joiner.join(parts).strip()
        ms = (time.perf_counter() - t0) * 1000.0
        return {'text': text, 'conf': round(float(np.mean(confs)) if confs else 0.0, 4), 'lines': len(boxes), 'ms': round(ms, 1)}


# -------------------- Scoring & SVG GT matching --------------------

def norm_text(s, lang):
    s = unicodedata.normalize('NFKC', s)
    s = s.replace('…', '...').replace('⋯', '...').replace('—', '-').replace('–', '-')
    s = s.replace('“', '"').replace('”', '"').replace('‘', "'").replace('’', "'")
    s = re.sub(r'\s+', ' ' if lang == 'ko' else '', s).strip()
    return s


def norm_nospace(s):
    s = norm_text(s, 'zh')
    return re.sub(r'[\s.,!?;:\'"~*·•\-…()\[\]]+', '', s)


def edit_dist(a, b):
    if a == b: return 0
    la, lb = len(a), len(b)
    dp = list(range(lb + 1))
    for i in range(1, la + 1):
        prev, dp[0] = dp[0], i
        for j in range(1, lb + 1):
            cur = dp[j]
            dp[j] = prev if a[i - 1] == b[j - 1] else 1 + min(prev, dp[j], dp[j - 1])
            prev = cur
    return dp[lb]


def cer(pred, gt, lang, ignore_punct=False):
    p = norm_nospace(pred) if ignore_punct else norm_text(pred, lang)
    g = norm_nospace(gt) if ignore_punct else norm_text(gt, lang)
    if not g:
        return 0.0 if not p else 1.0
    return edit_dist(p, g) / len(g)


def load_svg_texts(svg_path, lang):
    root = ET.parse(svg_path).getroot()
    joiner = ' ' if lang == 'ko' else ''
    out = []
    for el in root.iter():
        if el.tag.endswith('flowRoot') or el.tag.endswith('text'):
            # Join flowPara / tspan cleanly
            chunks = []
            for sub in el.iter():
                if sub.tag.endswith(('flowPara', 'tspan')) and sub.text:
                    t = sub.text.strip()
                    if t:
                        chunks.append(t)
            if not chunks:
                t = ''.join(el.itertext()).strip()
                if t:
                    chunks = [t]
            s = joiner.join(chunks)
            s = re.sub(r'\s+', ' ', s).strip()
            if s:
                out.append(s)
    return out


def match_svg_gt(preds_list, svg_texts, lang):
    """Best-match an SVG bubble transcript using the consensus of all arms (to pair RT-DETR boxes to SVG text)."""
    best_gt, best_c = None, 999.0
    for gt in svg_texts:
        g_clean = norm_nospace(gt)
        if not g_clean:
            continue
        c = min(cer(p, gt, lang, ignore_punct=True) for p in preds_list if p)
        if c < best_c:
            best_c, best_gt = c, gt
    return best_gt if best_c <= 0.65 else None


def main():
    print('Loading models...', flush=True)
    hayai = HayaiReader(max_tier=192)
    db_det = DbLineDetector(os.path.join(WORK, 'dl/ppocrv6_tiny_det/inference.onnx'))
    ko_vocab = open(os.path.join(WORK, 'dl/ppocrv5_ko_rec/dict.txt'), encoding='utf-8').read().splitlines()
    zh_v5_vocab = yaml.safe_load(open(os.path.join(WORK, 'dl/ppocrv5_zh_rec/inference.yml')))['PostProcess']['character_dict']
    zh_v6_vocab = yaml.safe_load(open(os.path.join(WORK, 'dl/ppocrv6_small_rec/inference.yml')))['PostProcess']['character_dict']

    rec_ko_v5 = CtcRecognizer(os.path.join(WORK, 'dl/ppocrv5_ko_rec/rec.onnx'), ko_vocab)
    rec_zh_v5 = CtcRecognizer(os.path.join(WORK, 'dl/ppocrv5_zh_rec/inference.onnx'), zh_v5_vocab)
    rec_zh_v6 = CtcRecognizer(os.path.join(WORK, 'dl/ppocrv6_small_rec/inference.onnx'), zh_v6_vocab)

    ppv5_db = PpOcrPipeline('ppv5_db', db_det.detect_lines, rec_ko_v5, rec_zh_v5)
    ppv5_ink = PpOcrPipeline('ppv5_ink', ink_row_split, rec_ko_v5, rec_zh_v5)
    ppv6_db = PpOcrPipeline('ppv6_db', db_det.detect_lines, None, rec_zh_v6)

    # Warm up
    dummy = Image.new('RGB', (160, 80), 'white')
    hayai.read(dummy)
    ppv5_db.read(dummy, 'ko'); ppv5_db.read(dummy, 'zh'); ppv6_db.read(dummy, 'zh')

    # Load SVG texts per page
    svg_cache = {}
    for folder, lang in [('ko_pc', 'ko'), ('zh_hans_pc', 'zh')]:
        for fn in os.listdir(os.path.join(WORK, 'pages', folder)):
            if fn.endswith('.svg'):
                svg_cache[(folder, fn[:-4])] = load_svg_texts(os.path.join(WORK, 'pages', folder, fn), lang)

    results = []

    # 1. Real detected crops from ko_pc and zh_hans_pc
    dets = [json.loads(line) for line in open(os.path.join(OUT, 'detections.jsonl'), encoding='utf-8')]
    for d in dets:
        if d['group'] not in ('ko_pc', 'zh_hans_pc'):
            continue
        crop = Image.open(os.path.join(OUT, 'crops', f"{d['key']}.png")).convert('RGB')
        lang = d['lang']
        r_h = hayai.read(crop)
        r_v5db = ppv5_db.read(crop, lang)
        r_v5ink = ppv5_ink.read(crop, lang)
        r_v6db = ppv6_db.read(crop, lang) if lang == 'zh' else None
        preds = [r_h['text'], r_v5db['text'], r_v5ink['text']] + ([r_v6db['text']] if r_v6db else [])
        gt = match_svg_gt(preds, svg_cache[(d['group'], d['page'])], lang)
        row = {
            'key': d['key'], 'subset': d['group'], 'lang': lang, 'cls': d['cls'], 'size': d['size'],
            'gt': gt, 'hayai': r_h, 'ppv5_db': r_v5db, 'ppv5_ink': r_v5ink,
        }
        if r_v6db:
            row['ppv6_db'] = r_v6db
        results.append(row)

    # 2. Controlled stress crops
    stress = json.load(open(os.path.join(WORK, 'pages/stress/manifest.json'), encoding='utf-8'))
    for item in stress:
        crop = Image.open(os.path.join(WORK, 'pages/stress', item['file'])).convert('RGB')
        lang = item['lang']
        r_h = hayai.read(crop)
        r_v5db = ppv5_db.read(crop, lang)
        r_v5ink = ppv5_ink.read(crop, lang)
        r_v6db = ppv6_db.read(crop, lang) if lang == 'zh' else None
        row = {
            'key': item['key'], 'subset': item['subset'], 'lang': lang, 'cls': 'stress', 'size': list(crop.size),
            'gt': item['gt'], 'hayai': r_h, 'ppv5_db': r_v5db, 'ppv5_ink': r_v5ink,
        }
        if r_v6db:
            row['ppv6_db'] = r_v6db
        results.append(row)

    out_path = os.path.join(OUT, 'ocr_benchmark.jsonl')
    with open(out_path, 'w', encoding='utf-8') as f:
        for r in results:
            f.write(json.dumps(r, ensure_ascii=False) + '\n')

    # Print summary tables
    subsets = ['ko_pc', 'zh_hans_pc', 'ko_colored', 'zh_hans_long', 'zh_hant_horiz', 'zh_hant_vert']
    print('\n=== SUMMARY (CER% / Exact-no-punct% / Mean conf / Median ms) ===\n')
    for sub in subsets:
        sub_rows = [r for r in results if r['subset'] == sub and r['gt']]
        unmatched = sum(1 for r in results if r['subset'] == sub and not r['gt'])
        lang = sub_rows[0]['lang'] if sub_rows else 'zh'
        arms = ['hayai', 'ppv5_db', 'ppv5_ink'] + (['ppv6_db'] if lang == 'zh' else [])
        print(f'## {sub} (n={len(sub_rows)} scored, {unmatched} unmatched/SFX)')
        print(f'| Arm | CER (raw) | CER (no-punct) | Exact (no-punct) | Mean conf | Conf <0.85 | Median ms | Max tok / cap |')
        print(f'|---|---:|---:|---:|---:|---:|---:|---:|')
        for arm in arms:
            tot_ed_raw = sum(edit_dist(norm_text(r[arm]['text'], lang), norm_text(r['gt'], lang)) for r in sub_rows)
            tot_ch_raw = sum(len(norm_text(r['gt'], lang)) for r in sub_rows)
            tot_ed_np = sum(edit_dist(norm_nospace(r[arm]['text']), norm_nospace(r['gt'])) for r in sub_rows)
            tot_ch_np = sum(len(norm_nospace(r['gt'])) for r in sub_rows)
            exact_np = sum(1 for r in sub_rows if norm_nospace(r[arm]['text']) == norm_nospace(r['gt']))
            confs = [r[arm]['conf'] for r in sub_rows]
            below85 = sum(1 for c in confs if c < 0.85)
            med_ms = float(np.median([r[arm]['ms'] for r in sub_rows]))
            if arm == 'hayai':
                max_tok = max(r[arm]['tokens'] for r in sub_rows)
                caps = sum(1 for r in sub_rows if r[arm]['hit_cap'])
                extra = f'{max_tok} ({caps} capped)'
            else:
                extra = f"{np.mean([r[arm]['lines'] for r in sub_rows]):.1f} lines"
            print(f'| {arm} | {100*tot_ed_raw/max(1,tot_ch_raw):.2f}% | {100*tot_ed_np/max(1,tot_ch_np):.2f}% | {exact_np}/{len(sub_rows)} ({100*exact_np/len(sub_rows):.0f}%) | {np.mean(confs):.3f} | {below85}/{len(sub_rows)} | {med_ms:.1f} | {extra} |')
        print()


if __name__ == '__main__':
    main()

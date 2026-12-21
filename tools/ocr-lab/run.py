#!/usr/bin/env python3
"""Run BScan's own OCR models on a page, outside Android.

The models in this folder were extracted from the shipped 0.6.5 APK, so they are byte for byte the ones his phone runs.
This script reproduces PaddleOCR's detection and recognition stages around them with numpy, onnxruntime and OpenCV, and
prints one line per recognised line of text with the confidence the recogniser gave it - the two things BScan's junk
filter looks at.

It is not BScan's code path: the app calls its own preprocessing. What it produces is real engine output on a real
page, which is what the filter needs to be measured against, and it is labelled as such wherever the numbers are used.

    python3 run.py PAGE.jpg --models /tmp/ppocr/assets/ppocr --lang latin
"""
import argparse
import json
import math
import sys

import cv2
import numpy as np
import onnxruntime as ort

MODELS = "/tmp/ppocr/assets/ppocr"  # set with --models


def paths(models):
    return {
        "det": models + "/ppocr_det_v5_mobile.onnx",
        "rec": {
            "latin": models + "/ppocr_rec_latin_v5_mobile.onnx",
            "arabic": models + "/ppocr_rec_arabic_v5_mobile.onnx",
        },
        "dict": {
            "latin": models + "/ppocr_latin_dict.txt",
            "arabic": models + "/ppocr_arabic_dict.txt",
        },
    }

MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32)
STD = np.array([0.229, 0.224, 0.225], dtype=np.float32)


def load_dict(path):
    with open(path, encoding="utf-8") as handle:
        chars = [line.rstrip("\n") for line in handle]
    # PaddleOCR appends the space character to every dictionary unless it already ends with one.
    if chars and chars[-1] != " ":
        chars.append(" ")
    return chars


def round_to_32(value):
    return max(32, int(round(value / 32.0)) * 32)


def detect(image, session, limit_side=960, thresh=0.3, box_thresh=0.5, unclip=1.5, min_size=3):
    """DB detection: probability map, then boxes grown by the unclip ratio."""
    h, w = image.shape[:2]
    ratio = min(1.0, limit_side / max(h, w))
    resize_h, resize_w = round_to_32(h * ratio), round_to_32(w * ratio)
    resized = cv2.resize(image, (resize_w, resize_h))
    scale_h, scale_w = h / resize_h, w / resize_w

    x = resized.astype(np.float32)[:, :, ::-1] / 255.0  # BGR to RGB
    x = (x - MEAN) / STD
    x = x.transpose(2, 0, 1)[None]

    pred = session.run(None, {session.get_inputs()[0].name: x})[0][0, 0]
    bitmap = (pred > thresh).astype(np.uint8)
    contours, _ = cv2.findContours(bitmap, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)

    boxes = []
    for contour in contours[:1000]:
        points, min_side = cv2.minAreaRect(contour)[:2], min(cv2.minAreaRect(contour)[1])
        if min_side < min_size:
            continue
        box = cv2.boxPoints(cv2.minAreaRect(contour))
        # How sure the detector is of this box, from the probability map inside it.
        mask = np.zeros(bitmap.shape, dtype=np.uint8)
        cv2.fillPoly(mask, [box.astype(np.int32)], 1)
        score = float((pred * mask).sum() / max(1, mask.sum()))
        if score < box_thresh:
            continue
        # Grow the box: DB shrinks each text region by a fixed ratio, so it has to be given back.
        rect = cv2.minAreaRect(contour)
        width, height = rect[1]
        area = width * height
        perimeter = 2 * (width + height)
        if perimeter <= 0:
            continue
        distance = area * unclip / perimeter
        grown = cv2.boxPoints((rect[0], (width + 2 * distance, height + 2 * distance), rect[2]))
        grown[:, 0] = np.clip(grown[:, 0] * scale_w, 0, w - 1)
        grown[:, 1] = np.clip(grown[:, 1] * scale_h, 0, h - 1)
        boxes.append(grown)
    return boxes


def order_boxes(boxes):
    """Top to bottom, then left to right - the order a person reads a page in."""
    def key(box):
        ys, xs = box[:, 1], box[:, 0]
        return (round(float(ys.mean()) / 12.0), float(xs.mean()))
    return sorted(boxes, key=key)


def crop(image, box):
    width = int(max(np.linalg.norm(box[0] - box[1]), np.linalg.norm(box[2] - box[3])))
    height = int(max(np.linalg.norm(box[0] - box[3]), np.linalg.norm(box[1] - box[2])))
    if width < 2 or height < 2:
        return None
    target = np.float32([[0, 0], [width, 0], [width, height], [0, height]])
    matrix = cv2.getPerspectiveTransform(box.astype(np.float32), target)
    piece = cv2.warpPerspective(image, matrix, (width, height))
    # A line running up the page (a photo taken sideways, or a margin note) has to be turned before it is read.
    if piece.shape[0] > piece.shape[1] * 1.5:
        piece = cv2.rotate(piece, cv2.ROTATE_90_COUNTERCLOCKWISE)
    return piece


def recognise(crop_img, session, chars):
    """One line: resize to height 48, CTC decode, and the mean confidence of the characters kept."""
    h, w = crop_img.shape[:2]
    if h == 0 or w == 0:
        return "", 0.0
    target_h = 48
    target_w = max(16, int(math.ceil(target_h * w / h)))
    resized = cv2.resize(crop_img, (target_w, target_h)).astype(np.float32)
    x = resized[:, :, ::-1] / 255.0  # BGR to RGB
    x = (x - 0.5) / 0.5
    x = x.transpose(2, 0, 1)[None]

    output = session.run(None, {session.get_inputs()[0].name: x})[0][0]
    # The exported graph already ends in a softmax, so its output is a probability per class. Softmaxing it again
    # flattens every confidence to about 1/classes, which is how a correct reading first came out at 0.002.
    if output.max() <= 1.0001 and output.min() >= -0.0001:
        probs = output
    else:
        probs = np.exp(output - output.max(axis=1, keepdims=True))
        probs /= probs.sum(axis=1, keepdims=True)
    best = probs.argmax(axis=1)

    text, kept = [], []
    previous = -1
    for step, index in enumerate(best):
        if index != 0 and index != previous:
            if index - 1 < len(chars):
                text.append(chars[index - 1])
                kept.append(float(probs[step, index]))
        previous = index
    confidence = float(np.mean(kept)) if kept else 0.0
    return "".join(text), confidence


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("image")
    parser.add_argument("--lang", choices=["latin", "arabic"], default="latin")
    parser.add_argument("--models", default=MODELS)
    parser.add_argument("--json", action="store_true")
    args = parser.parse_args()

    image = cv2.imread(args.image)
    if image is None:
        print("could not read " + args.image)
        return 2

    files = paths(args.models)
    det = ort.InferenceSession(files["det"], providers=["CPUExecutionProvider"])
    rec = ort.InferenceSession(files["rec"][args.lang], providers=["CPUExecutionProvider"])
    chars = load_dict(files["dict"][args.lang])

    lines = []
    for box in order_boxes(detect(image, det)):
        piece = crop(image, box)
        if piece is None:
            continue
        text, confidence = recognise(piece, rec, chars)
        if text.strip():
            lines.append({"text": text, "confidence": round(confidence, 4)})

    if args.json:
        print(json.dumps(lines, ensure_ascii=False, indent=2))
    else:
        for line in lines:
            print("%.3f  %s" % (line["confidence"], line["text"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())

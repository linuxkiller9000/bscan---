#!/usr/bin/env python3
"""Does leaving bin 0 out of the Otsu histogram help BScan? Measured, not argued.

The idea comes from a student repo (zero-bin-edge): when the image is a sparse edge map, most pixels have no gradient
at all, so histogram bin 0 holds a spike that drags Otsu's threshold towards the noise. Dropping bin 0 fixes that.

BScan does not build an edge map. Its one Otsu runs on a box-blurred photograph, inside the page detector, and its
ink/paper split is a local-mean adaptive threshold rather than Otsu. So this script measures both inputs:

    python3 tools/ocr-lab/zero-otsu.py PAGE.jpg ...

For each page it prints the Otsu threshold with and without bin 0, how many pixels change side, and the share of the
histogram sitting in bin 0 - once for the blurred photograph the detector actually sees, and once for a Sobel edge
map, the case the technique was designed for.

The detector-level answer (identical quads on every one of his photos) comes from
`ZeroExcludedOtsuHarnessTest`, which runs the real QuadDetector at both thresholds.
"""
import sys

import cv2
import numpy as np


def otsu(hist):
    total = hist.sum()
    if total == 0:
        return 0
    sum_all = float((np.arange(256) * hist).sum())
    w_b = sum_b = 0.0
    best, threshold = -1.0, 128
    for t in range(256):
        w_b += hist[t]
        if w_b == 0:
            continue
        w_f = total - w_b
        if w_f == 0:
            break
        sum_b += t * hist[t]
        between = w_b * w_f * ((sum_b / w_b) - ((sum_all - sum_b) / w_f)) ** 2
        if between > best:
            best, threshold = between, t
    return threshold


def histogram(gray):
    return np.bincount(gray.ravel(), minlength=256).astype(np.float64)


def report(label, gray, extra=""):
    hist = histogram(gray)
    zero_excluded = hist.copy()
    zero_excluded[0] = 0
    current, without_zero = otsu(hist), otsu(zero_excluded)
    mask_a, mask_b = gray > current, gray > without_zero
    flipped = 100.0 * np.count_nonzero(mask_a != mask_b) / mask_a.size
    print("  %-22s otsu=%3d withoutZero=%3d shift=%2d pixelsChanged=%5.2f%% bin0=%5.2f%% %s" % (
        label, current, without_zero, without_zero - current, flipped,
        100.0 * hist[0] / hist.sum(), extra))


def main(paths):
    if not paths:
        print(__doc__)
        return 2
    print("the detector's own input - a box-blurred photograph:")
    for path in paths:
        gray = cv2.imread(path, cv2.IMREAD_GRAYSCALE)
        if gray is None:
            print("  could not read " + path)
            continue
        kernel = max(1, int(round(0.008 * max(gray.shape)))) | 1
        report(path.split("/")[-1], cv2.blur(gray, (kernel, kernel)))

    print("\nan edge map - the case the technique is designed for:")
    for path in paths:
        gray = cv2.imread(path, cv2.IMREAD_GRAYSCALE)
        if gray is None:
            continue
        sx = cv2.Sobel(gray, cv2.CV_32F, 1, 0, ksize=3)
        sy = cv2.Sobel(gray, cv2.CV_32F, 0, 1, ksize=3)
        magnitude = np.clip(np.sqrt(sx * sx + sy * sy), 0, 255).astype(np.uint8)
        report(path.split("/")[-1], magnitude)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

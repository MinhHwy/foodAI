import cv2
import numpy as np


def find_plates(image):
    w, h = image.size
    scale = 560 / max(w, h)
    if min(w, h) * scale < 160:
        return []
    a = cv2.resize(np.asarray(image), None, fx=scale, fy=scale)
    gray = cv2.GaussianBlur(cv2.cvtColor(a, cv2.COLOR_RGB2GRAY), (5, 5), 1)
    H, W = gray.shape
    side = min(H, W)

    edges = cv2.Canny(gray, 50, 105)
    gx = cv2.Sobel(gray, cv2.CV_32F, 1, 0)
    gy = cv2.Sobel(gray, cv2.CV_32F, 0, 1)
    dist = cv2.distanceTransform(255 - edges, cv2.DIST_L2, 3)
    angle = np.linspace(0, 2 * np.pi, 96, endpoint=False)
    cos, sin = np.cos(angle), np.sin(angle)
    candidates = []
    for stretch in (1.0, 1.15, 1.28):
        circles = cv2.HoughCircles(
            cv2.resize(gray, None, fx=1, fy=stretch),
            cv2.HOUGH_GRADIENT,
            1.1,
            side * 0.075,
            param1=105,
            param2=65,
            minRadius=int(side * 0.132),
            maxRadius=int(side * 0.295),
        )
        if circles is None:
            continue
        for x, y, r in circles[0][:60]:
            y = y / stretch
            xx = np.rint(x + cos * r).astype(int)
            yy = np.rint(y + sin * r / stretch).astype(int)
            ok = (xx >= 0) & (xx < W) & (yy >= 0) & (yy < H)
            if ok.mean() < 0.83:
                continue
            xx, yy = xx[ok], yy[ok]
            support = np.mean(dist[yy, xx] < 2.2)
            rim = a[yy, xx].astype(float)
            white = np.mean((rim.min(1) > 134) & (np.ptp(rim, axis=1) < 50))
            dx, dy = gx[yy, xx], gy[yy, xx]
            aligned = np.mean(
                (np.abs(dx * cos[ok] + dy * sin[ok]) > 0.89 * np.hypot(dx, dy))
                & (np.hypot(dx, dy) > 45)
            )
            score = 0.4 * support + 0.6 * aligned + 0.25 * white
            if score < 0.65:
                continue
            candidates.append(
                (float(score), float(x), float(y), float(r), float(r / stretch))
            )
    found = []
    for c in sorted(candidates, reverse=True):
        _, x, y, r, ry, *_ = c
        if all(np.hypot(x - a, y - b) > 0.83 * (r + t) for _, a, b, t, *_ in found):
            found.append(c)
    boxes = []
    for score, x, y, r, ry in found[:8]:
        if r < 0.67 * max(c[3] for c in found):
            continue
        box = [
            max(0, round((x - r) / scale)),
            max(0, round((y - ry) / scale)),
            min(w, round((x + r) / scale)),
            min(h, round((y + ry) / scale)),
        ]
        boxes.append((box, score))
    return sorted(
        boxes, key=lambda b: (round((b[0][1] + b[0][3]) / (0.35 * h)), b[0][0])
    )


def is_tray(plates):
    # Rim scores are geometric support, never food probabilities.
    scores = sorted((s for _, s in plates), reverse=True)
    return (len(scores) >= 3 and scores[1] >= 0.82 and scores[2] >= 0.68) or (
        len(scores) == 2 and scores[1] >= 0.90
    )


def small_bowls(image, plates):
    """Optional small dishes outside the main plates, never counted by default."""
    w, h = image.size
    scale = min(1, 520 / max(w, h))
    gray = cv2.resize(np.asarray(image.convert("L")), None, fx=scale, fy=scale)
    side = min(gray.shape)
    circles = cv2.HoughCircles(
        cv2.resize(cv2.GaussianBlur(gray, (5, 5), 1), None, fx=1, fy=1.2),
        cv2.HOUGH_GRADIENT,
        1.1,
        side * 0.12,
        param1=105,
        param2=34,
        minRadius=int(0.055 * side),
        maxRadius=round(0.1 * side),
    )
    if circles is None:
        return []
    boxes = []
    for x, y, r in circles[0] / scale:
        y /= 1.2
        if min(x, w - x, y, h - y) < r:
            continue
        if any(
            np.hypot(x - (a + c) / 2, y - (b + d) / 2) < 0.44 * min(c - a, d - b) + r
            for (a, b, c, d), _ in plates
        ):
            continue
        boxes.append(
            [round(x - r), round(y - r / 1.2), round(x + r), round(y + r / 1.2)]
        )
    return boxes[:4]

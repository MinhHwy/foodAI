import cv2
import numpy as np


def inclined_plates(image):
    """Find textured elliptical dishes with tilted or interrupted rims."""
    w, h = image.size
    scale = 340 / max(w, h)
    if min(w, h) * scale < 135:
        return []
    rgb = cv2.resize(
        np.asarray(image), None, fx=scale, fy=scale, interpolation=cv2.INTER_AREA
    )
    gray = cv2.cvtColor(rgb, cv2.COLOR_RGB2GRAY)
    H, W = gray.shape
    side = min(W, H)
    blur = cv2.GaussianBlur(gray, (5, 5), 1)
    edges = cv2.Canny(blur, 30, 70)
    gx = cv2.Sobel(blur, cv2.CV_32F, 1, 0)
    gy = cv2.Sobel(blur, cv2.CV_32F, 0, 1)
    candidates = []
    for stretch in (1.0, 1.23, 1.48, 1.78):
        circles = cv2.HoughCircles(
            cv2.resize(blur, None, fx=1, fy=stretch),
            cv2.HOUGH_GRADIENT,
            1.1,
            side * 0.085,
            param1=70,
            param2=42,
            minRadius=int(side * 0.116),
            maxRadius=int(side * 0.305),
        )
        if circles is None:
            continue
        for x, y, r in circles[0][:48]:
            y = y / stretch
            if min(x, W - x) < r * 0.58 or min(y, H - y) < r / stretch * 0.52:
                continue
            candidates.append((float(x), float(y), float(r), float(r / stretch)))
    if not candidates:
        return []
    x, y, a, b = np.asarray(candidates, dtype=np.float32).T[:, :, None]
    angles = np.linspace(0, 2 * np.pi, 96, endpoint=False, dtype=np.float32)
    s, c = np.sin(angles), np.cos(angles)
    xx = x + a * c
    yy = y + b * s
    ux = b * c
    uy = a * s
    m = np.hypot(ux, uy)
    ux /= m
    uy /= m
    valid = (xx >= 0) & (xx < W) & (yy >= 0) & (yy < H)
    support = np.zeros_like(xx)
    for off in (-2, -1, 0, 1, 2):
        ix = np.rint(xx + ux * off).astype(int).clip(0, W - 1)
        iy = np.rint(yy + uy * off).astype(int).clip(0, H - 1)
        dx, dy = gx[iy, ix], gy[iy, ix]
        strength = np.hypot(dx, dy)
        normal = np.abs(dx * ux + dy * uy)
        support = np.maximum(
            support,
            ((normal > 0.94 * strength) & (strength > 45) & (edges[iy, ix] > 0))
            * valid,
        )
    scores = support.sum(1) / np.maximum(75, valid.sum(1))
    found = []
    for i in np.argsort(-scores):
        x, y, r, q = candidates[i]
        if scores[i] < 0.42:
            break
        if any(
            np.hypot((x - u) / (r + a), (y - v) / (q + b)) < 0.79
            for u, v, a, b, _ in found
        ):
            continue
        inner = rgb[
            round(y - 0.48 * q) : round(y + 0.48 * q),
            round(x - 0.48 * r) : round(x + 0.48 * r),
        ]
        texture = (
            edges[
                round(y - 0.48 * q) : round(y + 0.48 * q),
                round(x - 0.48 * r) : round(x + 0.48 * r),
            ].mean()
            / 255
        )
        # Low detail on the inside is more typical of an empty vessel.
        if texture < 0.10 or inner.std() < 18:
            continue
        if np.percentile(np.ptp(inner, axis=2), 75) < 27:
            continue
        # Reduce rim-shaped responses to saturated repeating table decorations.
        if (
            np.mean(
                (inner[:, :, 0] > inner[:, :, 1] * 1.5)
                & (inner[:, :, 2] > inner[:, :, 1] * 0.9)
            )
            > 0.20
        ):
            continue
        if texture < 0.20 and scores[i] > 0.55:
            continue
        if min(x, W - x) < 0.78 * r or min(y, H - y) < q * 0.83:
            continue
        found.append((x, y, r, q, round(float(scores[i]), 2)))
    return [
        (
            [
                max(0, round((x - r) / scale)),
                max(0, round((y - q) / scale)),
                min(w, round((x + r) / scale)),
                min(h, round((y + q) / scale)),
            ],
            score,
        )
        for x, y, r, q, score in found
    ]

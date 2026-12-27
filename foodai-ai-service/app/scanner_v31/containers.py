"""Fast CPU-only plate and bowl proposals for tilted food photographs."""

import cv2
import numpy as np
from PIL import Image


def candidate_ellipses(edges, minimum):
    """Fit arcs at different lengths. Coordinates are for a 520 px thumbnail."""
    h, w = edges.shape
    candidates = []
    contours = cv2.findContours(edges, cv2.RETR_LIST, cv2.CHAIN_APPROX_NONE)[0]
    for cnt in contours:
        n = len(cnt)
        if n < minimum:
            continue
        p = cnt[:, 0, :]
        for length in (minimum, minimum * 2, minimum * 4, minimum * 8):
            if length > n:
                break
            for k in range(0, n - length + 1, length // 3):
                sub = p[k : k + length : 2]
                if np.linalg.norm(sub[0] - sub[-1]) < length * 0.44:
                    continue
                (x, y), (a, b), t = cv2.fitEllipse(sub.copy())
                if (
                    min(x, w - x, y, h - y) < 0
                    or a < minimum * 0.6
                    or b < minimum
                    or b > min(w, h) * 0.84
                    or a < 0.33 * b
                ):
                    continue
                if not np.isfinite(x + y + a + b + t):
                    continue
                candidates.append((x, y, a * 0.5, b * 0.5, np.deg2rad(t)))
    return candidates


def color_regions(rgb):
    h, w = rgb.shape[:2]
    hsv = cv2.cvtColor(rgb, cv2.COLOR_RGB2HSV)
    hue, sat, val = cv2.split(hsv)
    # Hue masks cover greens, pale food and denser golden-brown foods.
    masks = [
        ((hue >= 30) & (hue < 90) & (sat > 66) & (val > 35)),
        ((hue < 27) & (hue > 1) & (sat > 74) & (val > 30)),
        ((hue < 32) & (hue > 4) & (sat > 33) & (val > 57)),
    ]
    masks.append(
        cv2.morphologyEx(
            ((hue <= 22) & (hue >= 4) & (sat > 80) & (val > 50)).astype("uint8"),
            cv2.MORPH_OPEN,
            np.ones((3, 3), "uint8"),
        ).astype(bool)
    )
    for mask in masks:
        z = cv2.morphologyEx(
            mask.astype("uint8"), cv2.MORPH_CLOSE, np.ones((9, 9), "uint8")
        )
        z = cv2.morphologyEx(z, cv2.MORPH_OPEN, np.ones((7, 7), "uint8"))
        stats = cv2.connectedComponentsWithStats(z)[2]
        for x, y, a, b, n in stats[1:]:
            if n < 0.012 * h * w or n > 0.33 * h * w or b > a * 1.5 or a > b * 3:
                continue
            fill = n / (a * b)
            alpha = mask[y : y + b, x : x + a].mean()
            if fill < 0.49 or alpha < 0.30:
                continue
            yield x, y, a, b, float(fill), float(alpha)


def find_containers(image):
    """Return (absolute box, geometric support) sorted by support, not label confidence."""
    w, h = image.size
    scale = 520 / max(w, h)
    if min(w, h) * scale < 160:
        return []
    rgb = cv2.resize(
        np.asarray(image), None, fx=scale, fy=scale, interpolation=cv2.INTER_AREA
    )
    gray = cv2.cvtColor(rgb, cv2.COLOR_RGB2GRAY)
    H, W = gray.shape
    side = min(W, H)
    blur = cv2.GaussianBlur(gray, (5, 5), 1)
    edges = cv2.Canny(blur, 26, 73)
    gx = cv2.Sobel(blur, cv2.CV_32F, 1, 0)
    gy = cv2.Sobel(blur, cv2.CV_32F, 0, 1)
    minimum = int(side * 0.175)
    candidates = candidate_ellipses(edges, minimum)
    candidates += candidate_ellipses(cv2.Canny(blur, 70, 175), minimum)
    hsv = cv2.cvtColor(rgb, cv2.COLOR_RGB2HSV)
    hue, S, _V = cv2.split(hsv)
    chroma = np.ptp(rgb, axis=2)
    candidates += candidate_ellipses(
        cv2.Canny(cv2.GaussianBlur(chroma, (5, 5), 1), 35, 92), minimum
    )
    # Check gradient alignment along the whole hypothesized rim, including
    # weak edges that did not generate the contour used to fit the ellipse.
    proposals = validated_arcs(candidates, gx, gy, edges)
    outputs = []
    # A connected food-colored region may survive even when a utensil or a
    # neighboring plate occludes most of the rim.

    alt = np.asarray(image.resize((W, H), Image.Resampling.BICUBIC, reducing_gap=2.0))
    for x, y, a, b, fill, alpha in color_regions(alt):
        if a > 0.73 * W or b > 0.57 * H:
            continue
        if a < 0.18 * side or b < 0.12 * side or a < 0.84 * b:
            continue
        proposals.append(
            (
                x + a / 2,
                y + b / 2,
                a * 0.54,
                b * 0.54,
                0.5 * fill + 0.4 * alpha + 0.10,
                "c",
            )
        )
    ranked = []
    for X, Y, rx, ry, score, kind in proposals:
        site = (
            slice(round(Y - 0.48 * ry), round(Y + 0.48 * ry)),
            slice(round(X - 0.48 * rx), round(X + 0.48 * rx)),
        )
        edge = edges[site].mean() / 255
        sat = chroma[site].mean()
        var = gray[site].std()
        center_hue = hue[site]
        # Reject empty bowls, clipped plates and decorative high-chroma tray rims.
        red = np.mean(((center_hue > 155) | (center_hue < 3)) & (S[site] > 85))
        if red > 0.22 or var < 12 or edge < 0.09:
            continue
        if edge < 0.20 and rx < side * 0.26 and (kind == "e" or sat > 70):
            continue
        if score < 0.49 and min(rx, ry) < side * 0.12:
            continue
        score = score + 0.32 * rx / side
        if score < 0.58 and not (kind == "c" and edge > 0.18):
            continue
        if score < 0.65 and var > 48 and kind == "e":
            continue
        if kind == "e" and edge < 0.22 and var > 50:
            continue
        if min(Y, H - Y) < ry:
            continue
        if min(X, W - X) < 0.80 * rx:
            continue
        ranked.append((score, X, Y, rx, ry))
    found = []
    for score, X, Y, rx, ry in sorted(ranked, reverse=True):
        if any(
            np.hypot((X - j) / (rx + p), (Y - k) / (ry + q)) < 0.70
            for j, k, p, q in found
        ):
            continue
        found.append((X, Y, rx, ry))
        box = [
            max(0, round((X - rx) / scale)),
            max(0, round((Y - ry) / scale)),
            min(w, round((X + rx) / scale)),
            min(h, round((Y + ry) / scale)),
        ]
        outputs.append((box, round(float(score) / 1.14, 4)))
        if len(outputs) == 8:
            break
    return outputs


def validated_arcs(candidates, gx, gy, edges):
    if not candidates:
        return []
    H, W = edges.shape
    side = min(W, H)
    x, y, a, b, t = np.asarray(candidates, dtype=np.float32).T[:, :, None]
    angles = np.linspace(0, 2 * np.pi, 96, endpoint=False, dtype=np.float32)
    s, c = np.sin(angles), np.cos(angles)
    st, ct = np.sin(t), np.cos(t)
    xx = x + ct * a * c - st * b * s
    yy = y + st * a * c + ct * b * s
    ux = ct * b * c - st * a * s
    uy = st * b * c + ct * a * s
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
    R = np.hypot(a * ct, b * st).ravel()
    Q = np.hypot(a * st, b * ct).ravel()
    size = np.sqrt(R * Q) / side
    rank = scores + 0.34 * size
    proposals = []
    for i in np.argsort(-rank)[:150]:
        X, Y, _A, _B, _T = candidates[i]
        if scores[i] < 0.46:
            continue
        rx, ry = R[i], Q[i]
        if min(X, W - X) < 0.62 * rx or min(Y, H - Y) < 0.62 * ry:
            continue
        if rx < 0.123 * side or ry < 0.062 * side or rx < ry * 0.76:
            continue
        if size[i] < 0.117:
            continue
        proposals.append((X, Y, rx, ry, float(scores[i]), "e"))
    return proposals

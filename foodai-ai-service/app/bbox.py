"""Quantize center-format boxes to the MySQL DECIMAL(7,6) contract together."""
from decimal import Decimal, ROUND_HALF_UP
import math

SCALE = 1_000_000

def normalized_bbox(box, image_width, image_height):
    if not all(math.isfinite(v) and v > 0 for v in (image_width, image_height)):
        raise ValueError("Invalid image dimensions")
    values = [box[k] for k in ("x1", "y1", "x2", "y2")]
    if not all(math.isfinite(v) for v in values):
        raise ValueError("Non-finite detection bbox")
    x1, y1, x2, y2 = values
    if not (0 <= x1 < x2 <= image_width and 0 <= y1 < y2 <= image_height):
        raise ValueError("Detection bbox outside image")

    def axis(start, end, dimension):
        def tick(value):
            return int((Decimal(str(value)) / Decimal(str(dimension)) * SCALE)
                       .to_integral_value(rounding=ROUND_HALF_UP))
        left, right = tick(start), tick(end)
        center = min(SCALE - 1, max(1, (left + right + 1) // 2))
        # Coupled rounding: an odd width at the right/bottom edge must not
        # produce center + width/2 == 1.0000005 in Java BigDecimal/MySQL.
        size = min(max(1, right - left), 2 * center, 2 * (SCALE - center))
        return center / SCALE, size / SCALE

    x, width = axis(x1, x2, image_width)
    y, height = axis(y1, y2, image_height)
    return {"bboxX": x, "bboxY": y, "bboxWidth": width, "bboxHeight": height}

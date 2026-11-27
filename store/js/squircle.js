/**
 * Adds a squircle, a rectangle with smoothed corners, to a canvas or a Path2D.
 * Works like `roundRect`, plus `smoothing`. Pass `smoothing` 0 to get exactly what `roundRect` draws.
 *
 * ```js
 * ctx.beginPath();
 * squircle(ctx, 10, 10, 200, 120, 24);
 * ctx.fill();
 * ```
 *
 * @param {CanvasRenderingContext2D | Path2D} path
 * @param {number} x
 * @param {number} y
 * @param {number} width
 * @param {number} height
 * @param {number | DOMPointInit | (number | DOMPointInit)[]} [radii] 1–4 radii in the same order as `roundRect`. Corners are circular, so `{x, y}` uses `x`.
 * @param {number} [smoothing] Figma's corner smoothing, from 0 to 1. 0 is a plain rounded rectangle, 0.6 is close to iOS.
 * Smoothing needs room along the edges, so each side of a corner gets as much as fits: a pill is smoothed along its long sides, where Figma keeps it plain.
 */
export function squircle(path, x, y, width, height, radii = 0, smoothing = 0.6) {
    if (!(smoothing >= 0 && smoothing <= 1)) throw new RangeError("smoothing must be from 0 to 1");
    let [topLeft, topRight, bottomRight, bottomLeft] = expand(radii);
    if (![x, y, width, height].every(Number.isFinite) || width === 0 || height === 0) return;
    if (width < 0) [x, width, topLeft, topRight, bottomRight, bottomLeft] = [x + width, -width, topRight, topLeft, bottomLeft, bottomRight];
    if (height < 0) [y, height, topLeft, topRight, bottomRight, bottomLeft] = [y + height, -height, bottomLeft, bottomRight, topRight, topLeft];
    const scale = Math.min(1, fit(width, topLeft + topRight), fit(height, topRight + bottomRight), fit(width, bottomRight + bottomLeft), fit(height, bottomLeft + topLeft));
    const [r0, r1, r2, r3] = [topLeft * scale, topRight * scale, bottomRight * scale, bottomLeft * scale];
    corner(path, 0, x, y, r0, share(height, r0, r3), share(width, r0, r1), smoothing);
    corner(path, 1, x + width, y, r1, share(width, r1, r0), share(height, r1, r2), smoothing);
    corner(path, 2, x + width, y + height, r2, share(height, r2, r1), share(width, r2, r3), smoothing);
    corner(path, 3, x, y + height, r3, share(width, r3, r2), share(height, r3, r0), smoothing);
    path.closePath();
}

/**
 * Returns squircle path data for SVG or CSS `clip-path: path()`.
 *
 * ```js
 * pathElement.setAttribute("d", squirclePath(200, 120, 24));
 * ```
 *
 * @param {number} width
 * @param {number} height
 * @param {number | DOMPointInit | (number | DOMPointInit)[]} [radii]
 * @param {number} [smoothing]
 * @returns {string}
 */
export function squirclePath(width, height, radii = 0, smoothing = 0.6) {
    const svg = new SvgPath();
    squircle(svg, 0, 0, width, height, radii, smoothing);
    return svg.d;
}

/**
 * Clips an element to a squircle and keeps the clip in sync with its size.
 * Without `radii`, it reads the element's `border-radius`, so without JavaScript the element keeps its plain rounded corners.
 * Call it again to apply new options or a changed `border-radius`.
 *
 * The clip also cuts off `box-shadow`, `outline`, and the outer edge of a `border` near the corners.
 * Put those on a wrapper element, or draw the shape with `squirclePath` in an SVG.
 *
 * ```js
 * document.querySelectorAll(".card").forEach(card => squircleClip(card));
 * ```
 *
 * @param {Element} element
 * @param {{ radii?: number | DOMPointInit | (number | DOMPointInit)[], smoothing?: number }} [options]
 * @returns {() => void} removes the clip and restores the previous inline `clip-path`
 */
export function squircleClip(element, { radii, smoothing = 0.6 } = {}) {
    if (!(smoothing >= 0 && smoothing <= 1)) throw new RangeError("smoothing must be from 0 to 1");
    if (radii != null) expand(radii);
    if (typeof ResizeObserver === "undefined") return () => {};
    observer ??= new ResizeObserver(entries => {
        const resized = [];
        for (const { target, borderBoxSize: [size] } of entries) {
            const clip = clips.get(target);
            if (!clip) continue;
            clip.width = size.inlineSize;
            clip.height = size.blockSize;
            resized.push([target, clip, clipRadii(target, clip)]);
        }
        for (const [target, clip, radii] of resized) applyClip(target, clip, radii);
    });
    const clip = clips.get(element);
    if (clip) applyClip(element, Object.assign(clip, { radii, smoothing }));
    else {
        clips.set(element, { radii, smoothing, width: 0, height: 0, previous: element.style.clipPath });
        observer.observe(element);
    }
    return () => {
        const clip = clips.get(element);
        if (!clip) return;
        clips.delete(element);
        observer.unobserve(element);
        element.style.clipPath = clip.previous;
    };
}

const clips = new WeakMap();
let observer;

function applyClip(element, clip, radii = clipRadii(element, clip)) {
    if (clip.width > 0 && clip.height > 0) element.style.clipPath = `path("${squirclePath(clip.width, clip.height, radii, clip.smoothing)}")`;
}

function clipRadii(element, { width, height, radii }) {
    if (radii != null) return radii;
    const style = getComputedStyle(element);
    return [style.borderTopLeftRadius, style.borderTopRightRadius, style.borderBottomRightRadius, style.borderBottomLeftRadius]
        .map(value => (value.split(" ")[0].endsWith("%") ? parseFloat(value) * Math.min(width, height) / 100 : parseFloat(value)) || 0);
}

const INWARD = [[0, -1], [1, 0], [0, 1], [-1, 0]];
const MAX_RADIUS = 2 ** 1021;

function corner(path, index, cornerX, cornerY, radius, startBudget, endBudget, smoothing) {
    const r = Math.min(radius, startBudget, endBudget);
    if (r <= 0) return index ? path.lineTo(cornerX, cornerY) : path.moveTo(cornerX, cornerY);
    const [ix, iy] = INWARD[index];
    const s1 = Math.min(smoothing, startBudget / r - 1);
    const s2 = Math.min(smoothing, endBudget / r - 1);
    const t1 = Math.tan(Math.PI / 8 * s1);
    const t2 = s2 === s1 ? t1 : Math.tan(Math.PI / 8 * s2);
    const sin = 2 * t1 / (1 + t1 * t1);
    const b1 = r * (s1 + t1);
    const a1 = b1 * 2 / 3;
    const c = r * (s1 + sin);
    const d = r * t1 * sin;
    const b2 = r * (s2 + t2);
    const a2 = b2 * 2 / 3;
    const startX = cornerX - (r + r * s1) * ix;
    const startY = cornerY - (r + r * s1) * iy;
    const endX = cornerX - (r + r * s2) * iy;
    const endY = cornerY + (r + r * s2) * ix;
    index ? path.lineTo(startX, startY) : path.moveTo(startX, startY);
    if (s1 > 0) path.bezierCurveTo(startX + a1 * ix, startY + a1 * iy, startX + b1 * ix, startY + b1 * iy, startX + c * ix - d * iy, startY + c * iy + d * ix);
    if (s1 + s2 < 2) {
        const start = Math.PI * (1 + index / 2);
        path.arc(cornerX - r * ix - r * iy, cornerY - r * iy + r * ix, r, start + Math.PI / 4 * s1, start + Math.PI / 4 * (2 - s2));
    }
    if (s2 > 0) path.bezierCurveTo(endX + b2 * iy, endY - b2 * ix, endX + a2 * iy, endY - a2 * ix, endX, endY);
}

function expand(radii) {
    const list = Array.isArray(radii) ? radii : [radii];
    const a = radiusAt(list, 0), b = radiusAt(list, 1) ?? a, c = radiusAt(list, 2) ?? a, d = radiusAt(list, 3) ?? b;
    if (list.length < 1 || list.length > 4) {
        for (let i = 4; i < list.length; i++) radiusAt(list, i);
        throw new RangeError("radii must have 1 to 4 values");
    }
    if (invalid(a) || invalid(b) || invalid(c) || invalid(d)) throw new RangeError("radii must be non-negative numbers");
    return [a, b, c, d];
}

function radiusAt(list, index) {
    if (index >= list.length) return undefined;
    const r = list[index] ?? 0;
    return Math.min(Number(typeof r === "object" ? r.x ?? 0 : r), MAX_RADIUS);
}

function invalid(r) {
    return r < 0 || Number.isNaN(r);
}

function fit(side, sum) {
    return sum > 0 ? side / sum : 1;
}

function share(side, radius, other) {
    return radius > 0 ? side * radius / (radius + other) : 0;
}

class SvgPath {
    d = "";
    moveTo(x, y) {
        this.d += `M${n(x)} ${n(y)}`;
    }
    lineTo(x, y) {
        this.d += `L${n(x)} ${n(y)}`;
    }
    bezierCurveTo(x1, y1, x2, y2, x, y) {
        this.d += `C${n(x1)} ${n(y1)} ${n(x2)} ${n(y2)} ${n(x)} ${n(y)}`;
    }
    arc(cx, cy, r, start, end) {
        this.d += `A${n(r)} ${n(r)} 0 0 1 ${n(cx + r * Math.cos(end))} ${n(cy + r * Math.sin(end))}`;
    }
    closePath() {
        this.d += "Z";
    }
}

function n(v) {
    return Math.round(v * 1000) / 1000 || 0;
}

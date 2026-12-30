"""Geometry witnesses for the BASE replay lab. Coordinates are EF mesh-space blocks."""
import math


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b, strict=True))


def cross(a, b):
    x, y, z = a
    i, j, k = b
    return (y*k-z*j, z*i-x*k, x*j-y*i)


def dot(a, b):
    return sum(x*y for x, y in zip(a, b, strict=True))


def normalize(v):
    length = math.hypot(*v)
    if length < 1e-10:
        raise ValueError("singular joint basis")
    return tuple(x/length for x in v)


def basis(m):
    a = normalize((m[0], m[4], m[8]))
    raw = (m[1], m[5], m[9])
    along_a = dot(a, raw)
    b = normalize(tuple(x - along_a*y for x,y in zip(raw, a, strict=True)))
    return (a, b, cross(a, b))


def local_basis(model, parents, joint):
    current = basis(model[joint])
    parent = parents[joint]
    if parent < 0:
        return current
    reference = basis(model[parent])
    return tuple(tuple(dot(x, y) for x in reference) for y in current)


def signed_rotation(a, b):
    relative = tuple(tuple(dot(x, y) for y in b) for x in a)
    x = relative[2][1] - relative[1][2]
    y = relative[0][2] - relative[2][0]
    z = relative[1][0] - relative[0][1]
    magnitude = math.hypot(x, y, z)
    angle = math.atan2(magnitude, min(2, max(-2, sum(relative[i][i] for i in range(3)) - 1)))
    axis = [x/magnitude, y/magnitude, z/magnitude] if magnitude > 1e-8 else None
    return angle, axis


def segment_intersects_triangle(a, b, triangle):
    p, q, r = triangle
    direction, u_edge, v_edge = sub(b, a), sub(q, p), sub(r, p)
    h = cross(direction, v_edge)
    det = dot(u_edge, h)
    if abs(det) < 1e-10:
        return False
    s = sub(a, p)
    u = dot(s, h) / det
    if not 1e-5 < u < 1 - 1e-5:
        return False
    side = cross(s, u_edge)
    v = dot(direction, side) / det
    if v <= 1e-5 or u + v >= 1 - 1e-5:
        return False
    return 1e-5 < dot(v_edge, side) / det < 1 - 1e-5


def crossing(a, b):
    return any(segment_intersects_triangle(t[i-1], t[i], other)
               for t, other in ((a,b), (b,a)) for i in range(3))


def region_crossings(points, triangles, owners, budget=25_000):
    boxes = []
    for i, (a,b,c,area) in enumerate(triangles):
        if area < 1e-8:
            continue
        named = [owners[a], owners[b], owners[c]]
        if not named[0] == named[1] == named[2]:
            continue
        xyz = (points[a], points[b], points[c])
        box = tuple((min(d), max(d)) for d in zip(*xyz, strict=True))
        boxes.append((box, named[0], i, xyz))
    boxes.sort(key=lambda entry: entry[0][0][0])
    checked = 0
    hits = set()
    for n, (a, own_a, i, xyz_a) in enumerate(boxes):
        for j in range(n+1, len(boxes)):
            b, own_b, k, xyz_b = boxes[j]
            if b[0][0] > a[0][1]:
                break
            if own_a == own_b or any(a[axis][1] < b[axis][0] or b[axis][1] < a[axis][0] for axis in (1,2)):
                continue
            if checked == budget:
                return hits, True
            checked += 1
            if crossing(xyz_a, xyz_b):
                hits.add(tuple(sorted((i,k))))
    return hits, False

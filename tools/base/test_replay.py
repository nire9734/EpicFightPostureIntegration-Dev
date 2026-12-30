import math
import unittest

from geometry import crossing, region_crossings, signed_rotation
from replay import skin, verify_draw


class ReplayTests(unittest.TestCase):
    def test_affine_skin_and_cpu_draw_witness(self):
        identity = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0]
        translation = [1, 0, 0, 2, 0, 1, 0, -1, 0, 0, 1, 3]
        points = [(0, 1, 2), (1, 0, 2)]
        weights = [[(0, 0.75), (1, 0.25)], [(1, 1.0)]]
        self.assertEqual(list(skin(points, weights, [identity, translation])),
                         [(0.5, 0.75, 2.75), (3, -1, 5)])
        mesh = {"parts": {"on": {"hidden": False, "corners": [[0, 0, 0]], "partTransform": translation},
                          "off": {"hidden": True, "corners": [[1, 0, 0]]}},
                "uv": [0.25, 0.5]}
        frame = {"skin": [identity, translation], "nativeDraw": [[2.5, -0.25, 5.75, 0.25, 0.5]]}
        self.assertEqual(verify_draw(points, weights, mesh, frame),
                         {"corners": 1, "positionError": 0, "uvError": 0})

    def test_signed_axis_and_crossing(self):
        a = ((1, 0, 0), (0, 1, 0), (0, 0, 1))
        b = ((0, 1, 0), (-1, 0, 0), (0, 0, 1))
        angle, axis = signed_rotation(a, b)
        self.assertAlmostEqual(angle, math.pi / 2)
        self.assertEqual(axis, [0, 0, 1])
        ground = ((0, 0, 0), (4, 0, 0), (0, 4, 0))
        ear = ((1, 1, -1), (1, 1, 1), (3, 1, 1))
        self.assertTrue(crossing(ground, ear))
        self.assertFalse(crossing(ground, ground))
        points = ground + ear
        triangles = [(0, 1, 2, 8), (3, 4, 5, 2)]
        owners = [0, 0, 0, 1, 1, 1]
        self.assertEqual(region_crossings(points, triangles, owners), ({(0, 1)}, False))
        self.assertEqual(region_crossings(points, triangles, owners, budget=0), (set(), True))


if __name__ == "__main__":
    unittest.main()

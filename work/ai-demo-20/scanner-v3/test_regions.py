import unittest

from scanner import separate_objects, supports_multiple, vessel_card


def food(box, label="rau", score=0.9):
    return {"box": box, "label": label, "score": score}


class RegionTests(unittest.TestCase):
    def test_sides_do_not_trigger_a_tray(self):
        large = food([0, 0, 52, 50])
        garnish = food([60, 50, 80, 68])
        self.assertFalse(supports_multiple([large, garnish], 10000))
        self.assertTrue(supports_multiple([large, food([65, 60, 99, 92])], 10000))

    def test_repeated_dishes_without_round_rims(self):
        a = food([1, 1, 43, 40])
        b = food([54, 51, 98, 95])
        outer = food([0, 0, 98, 95], "com", 0.99)
        child = food([23, 14, 31, 22], "trung", 0.95)
        self.assertEqual(separate_objects([a, b, outer, child], 10000), [a, b])

    def test_do_not_count_two_classes_for_one_region(self):
        a = food([1, 1, 43, 40])
        b = food([1, 1, 43, 40], "salad", 0.8)
        self.assertEqual(separate_objects([b, a], 10000), [a])

    def test_weak_or_tiny_detection_does_not_create_a_region(self):
        self.assertFalse(
            separate_objects(
                [food([0, 0, 3, 5]), food([1, 1, 34, 32], score=0.5)], 10000
            )
        )

    def test_inset_garnish_is_not_the_main_course(self):
        box = [0, 0, 100, 100]
        small = food([0, 0, 10, 10], "com_ga")
        self.assertIsNone(vessel_card(box, [small], [])["label"])

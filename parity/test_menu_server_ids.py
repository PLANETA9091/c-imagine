"""Server-id readout for menu slots and the count-match guard (fake server, no live stack)."""
import unittest

import stacks


def _ours(screen_reply, server_inv, server_screen):
    st = stacks.OursStack.__new__(stacks.OursStack)
    st.player = "p"
    st.ctl = lambda *a, **k: screen_reply
    st._server_inv = lambda: server_inv

    def inspect(kind, *a, **k):
        if kind == "screen":
            return server_screen
        return None
    st.inspect = inspect
    return st


def _item(_label, index, item, count):
    """Client slot entry: the screen reply keys entries by their numeric menu index."""
    return {"slot": index, "item": item, "count": count}


class MenuSlotRemapTests(unittest.TestCase):
    def test_crafting_grid_gets_modded_id_at_ours_index(self):
        # ours crafting grid:0 is index 100; the server lists it as vanilla menu index 1 (truth numbering)
        screen = {"screen": "inventory", "craft_size": 3, "title": "Crafting", "slots": [
            _item("grid", 100, "minecraft:paper", 1), _item("result", 200, None, 0)]}
        server = {"open": True, "slots": [{"index": 1, "item": "create:shaft", "count": 1}]}
        st = _ours(screen, [], server)
        out = st._apply_server_ids(screen)
        self.assertEqual(out["slots"][0]["item"], "create:shaft")

    def test_furnace_input_remapped_from_server_index_zero(self):
        screen = {"screen": "container", "title": "Furnace", "slots": [
            _item("container", 300, "minecraft:paper", 1), _item("container", 302, None, 0)]}
        server = {"open": True, "slots": [{"index": 0, "item": "biomesoplenty:black_sandstone", "count": 1}]}
        st = _ours(screen, [], server)
        out = st._apply_server_ids(screen)
        self.assertEqual(out["slots"][0]["item"], "biomesoplenty:black_sandstone")

    def test_count_mismatch_keeps_client_id(self):
        screen = {"screen": "inventory", "craft_size": 3, "title": "Crafting", "slots": [_item("grid", 100, "minecraft:paper", 2)]}
        server = {"open": True, "slots": [{"index": 1, "item": "create:shaft", "count": 1}]}
        out = _ours(screen, [], server)._apply_server_ids(screen)
        self.assertEqual(out["slots"][0]["item"], "minecraft:paper")

    def test_unmapped_server_index_is_ignored(self):
        screen = {"screen": "inventory", "craft_size": 3, "title": "Crafting", "slots": [_item("grid", 100, "minecraft:paper", 1)]}
        server = {"open": True, "slots": [{"index": 99, "item": "create:shaft", "count": 1}]}
        out = _ours(screen, [], server)._apply_server_ids(screen)
        self.assertEqual(out["slots"][0]["item"], "minecraft:paper")


class CountMatchGuardTests(unittest.TestCase):
    def test_count_match_does_not_write_into_real_vanilla_slot(self):
        # hotbar:1 (ours index 1) holds oak planks x1; the server also holds oak planks x1 elsewhere, so the
        # client slot is a real vanilla stack, not a stand-in. The modded shaft must not land there.
        screen = {"screen": "playing", "title": None, "slots": [
            _item("hotbar", 1, "minecraft:oak_planks", 1), _item("main", 9, "minecraft:oak_planks", 1)]}
        server = [{"slot": "hotbar", "index": 1, "id": "create:shaft", "count": 1},
                  {"slot": "main", "index": 9, "id": "minecraft:oak_planks", "count": 1}]
        out = _ours(screen, server, {"open": False})._apply_server_ids(screen)
        self.assertEqual(out["slots"][0]["item"], "minecraft:oak_planks")

    def test_stand_in_slot_is_remapped_by_slot_identity(self):
        screen = {"screen": "playing", "title": None, "slots": [_item("hotbar", 1, "minecraft:paper", 1)]}
        server = [{"slot": "hotbar", "index": 1, "id": "create:shaft", "count": 1}]
        out = _ours(screen, server, {"open": False})._apply_server_ids(screen)
        self.assertEqual(out["slots"][0]["item"], "create:shaft")

    def test_modded_entry_for_other_slot_does_not_touch_hotbar_1(self):
        screen = {"screen": "playing", "title": None, "slots": [_item("hotbar", 1, "minecraft:paper", 1),
                                                                 _item("hotbar", 2, "minecraft:paper", 1)]}
        server = [{"slot": "hotbar", "index": 2, "id": "create:shaft", "count": 1}]
        out = _ours(screen, server, {"open": False})._apply_server_ids(screen)
        self.assertEqual([s["item"] for s in out["slots"]], ["minecraft:paper", "create:shaft"])


if __name__ == "__main__":
    unittest.main()

"""Exercise the actual bundle transform with synthetic strings only."""
import hashlib
import importlib.util
import sqlite3
import unittest
from pathlib import Path
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location(
    "translation_transform", Path(__file__).parents[1] / "tools/transform_master_bundle.py"
)
assert SPEC and SPEC.loader
tool = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(tool)


class TranslationTokens(unittest.TestCase):
    def transform(self, table, columns, values):
        db = sqlite3.connect(":memory:")
        self.addCleanup(db.close)
        db.execute(f"CREATE TABLE {table}(i_Id INTEGER PRIMARY KEY, {','.join(columns)})")
        row_id, targets = tool._TRANSLATION_FIXES[table]
        insert = f"INSERT INTO {table} VALUES ({','.join('?' for _ in range(len(values)+1))})"
        for key in (row_id, row_id + 1):
            db.execute(insert, (key, *values))
        db.commit()
        raw = db.serialize()
        policy = {"requirements": {"multiplier": 0.1}}
        # Unexpected inputs and already corrected data must not be rewritten.
        self.assertFalse(tool.transform_database(table, raw, policy)[1])
        digests = {k: hashlib.sha256(values[columns.index(k)].encode()).hexdigest() for k in targets}
        with patch.dict(targets, digests):
            result, changes = tool.transform_database(table, raw, policy)
            self.assertEqual(len(changes), len(targets))
            self.assertFalse(tool.transform_database(table, result, policy)[1])
        db.deserialize(result)
        rows = db.execute(f"SELECT * FROM {table} ORDER BY i_Id").fetchall()
        self.assertEqual(rows[1][1:], values)
        return rows[0][1:]

    def test_only_thai_portrait_changes(self):
        values = ("\r\n[#img]ผิด\r\n\r\nข้อความ", "[#img]Test_EN")
        self.assertEqual(
            self.transform("Tutorial", ["s_Description_TH", "s_Description_EN"], values),
            ("\r\n[#img]Joy\r\n\r\nข้อความ", values[1]),
        )

    def test_countdown_in_both_chinese_variants(self):
        columns = ["s_Description_ZH_CHS", "s_Description_ZH_CHT", "s_Description_EN"]
        result = self.transform("SystemNotification", columns, ("测试", "測試", "test {0}"))
        self.assertEqual(result, ("测试 - [{0}]", "測試 - [{0}]", "test {0}"))

    def test_missing_notification_field_keeps_title_and_body(self):
        result = self.transform("LocalPush", ["s_JsonMessage_ZH_CHT"],
                                ('{"type":"game","title":"title","body"}',))
        self.assertEqual(result, ('{"type":"game","title":"title","content":"body"}',))

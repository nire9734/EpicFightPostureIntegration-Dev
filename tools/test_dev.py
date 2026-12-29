"""Host-independent checks for the local CLI; no Gradle downloads."""
import argparse
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import dev


class DevTest(unittest.TestCase):
    def test_flags(self):
        self.assertEqual(dev.gradle_flags(argparse.Namespace(offline=True, daemon=False)),
                         ["--console=plain", "--max-workers=2", "--no-daemon", "--offline"])
        self.assertIn("--daemon", dev.gradle_flags(argparse.Namespace(offline=False, daemon=True)))

    def test_bootstrap_path(self):
        with tempfile.TemporaryDirectory() as t:
            p = Path(t)
            (p/"gradlew").write_text("GRADLE_VERSION=8.8\n", encoding="utf-8")
            self.assertEqual(dev.gradle_binary(p).parent.parent.name, "gradle-8.8")
            (p/"gradlew").write_text("missing version", encoding="utf-8")
            with self.assertRaises(RuntimeError):
                dev.gradle_binary(p)

    def test_windows_quoting_and_rejection(self):
        with patch.object(dev, "WIN", True), patch.object(dev.subprocess, "run") as mocked:
            mocked.return_value.returncode = 0
            dev.launch(Path("C:/work space/gradlew.bat"), ["--tests", "*SegmentGraphTest"],
                       Path("C:/work space"), {"JAVA_HOME": "C:/Java/JDK 17"})
            command = mocked.call_args.args[0]
            self.assertIn(f'"{Path("C:/work space/gradlew.bat")}"', command)
            with self.assertRaises(RuntimeError):
                dev.launch(Path("C:/work&bad/gradlew.bat"), [], Path("C:/work"), {"JAVA_HOME": "C:/Java"})

    def test_manifest_hash(self):
        with tempfile.TemporaryDirectory() as t:
            p = Path(t)/"fixture"
            p.write_bytes(b"abc")
            self.assertEqual(dev.sha256(p), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")

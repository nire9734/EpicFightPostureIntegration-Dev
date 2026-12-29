"""Require actual JUnit XML results for the shared FOUNDATION.1/2/3/4/5/6/7/8/9 tests on both loaders."""
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

PACKAGE = "dev.nire9734.epicfightposture.animation.core."
MINIMUM = {"CoreMathTest": 10, "CoreRigPoseTest": 10, "CoreMeshEvidenceTest": 7, "SnapshotCaptureTest": 7, "ModelPartSnapshotInputTest": 2, "ProviderSnapshotInputTest": 2, "RigMatcherTest": 20, "RigMatchInputTest": 3, "RigAugmenterTest": 13, "RigAugmentInputTest": 2, "PoseRetargeterTest": 22, "PoseRetargetInputTest": 2, "PoseClipTest": 13, "PoseClipInputTest": 2, "EpicFightCoreClipReaderTest": 2, "MeshSkinnerTest": 18, "MeshSkinnerInputTest": 2, "CommonActionPlannerTest": 15, "RegisteredActionInputTest": 9, "FoundationIntegrationTest": 11, "FoundationIntegrationInputTest": 2, "GenericArmatureIntegrationTest": 10, "LocalRigAdmissionTest": 10, "GenericPatchContractTest": 10, "SegmentGraphTest": 18}

def verify(directory):
    reports = list(Path(directory).glob("TEST-*.xml"))
    if not reports:
        raise ValueError("missing Gradle JUnit XML results")
    totals = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
    suites = {}
    for report in sorted(reports):
        root = ET.parse(report).getroot()
        if root.tag != "testsuite":
            raise ValueError(f"unexpected XML root: {report}")
        stats = {key: int(root.attrib[key]) for key in totals}
        for key, value in stats.items():
            totals[key] += value
        name = root.get("name", "")
        if name.startswith(PACKAGE) and name[len(PACKAGE):] in MINIMUM:
            if name in suites:
                raise ValueError(f"duplicate test suite: {name}")
            cases = root.findall("testcase")
            if len(cases) != stats["tests"] or any(
                any(case.find(tag) is not None for tag in ("failure", "error", "skipped"))
                for case in cases
            ):
                raise ValueError(f"unverified test cases: {name}")
            suites[name] = stats
            if name in (PACKAGE + "RigMatchInputTest", PACKAGE + "RigAugmentInputTest", PACKAGE + "PoseRetargeterTest", PACKAGE + "PoseRetargetInputTest", PACKAGE + "PoseClipTest", PACKAGE + "PoseClipInputTest", PACKAGE + "EpicFightCoreClipReaderTest", PACKAGE + "MeshSkinnerTest", PACKAGE + "MeshSkinnerInputTest", PACKAGE + "CommonActionPlannerTest", PACKAGE + "RegisteredActionInputTest", PACKAGE + "FoundationIntegrationTest", PACKAGE + "FoundationIntegrationInputTest", PACKAGE + "GenericArmatureIntegrationTest"):
                for line in (root.findtext("system-out") or "").splitlines():
                    if line.startswith(("F3_ACTUAL ", "F4_ACTUAL ", "F5_ACTUAL ", "F5_NUMERIC ", "F6_NUMERIC ", "F6_ACTUAL ", "F6_EF ", "F7_NUMERIC ", "F7_ACTUAL ", "F8_NUMERIC ", "F8_ACTUAL ", "F8_NATIVE ", "F9_NUMERIC ", "F9_NEGATIVE ", "F9_ACTUAL ", "F9_DIAGNOSTIC ", "I1_ACTUAL ", "I1_PREP ", "I1_PREP_ADMISSION ", "I1_PREP_DETAIL ")):
                        print(line)
    for short, minimum in MINIMUM.items():
        name = PACKAGE + short
        stats = suites.get(name)
        if stats is None or stats["tests"] < minimum or any(stats[k] for k in ("failures","errors","skipped")):
            raise ValueError(f"missing, failed or skipped FOUNDATION tests: {name}: {stats}")
        print(f"FOUNDATION {short}: {stats['tests']} passed, 0 failed/errors/skipped")
    if totals["failures"] or totals["errors"]:
        raise ValueError(f"test failures/errors: {totals}")
    print(f"JUnit all suites ({len(reports)}): {totals}")

if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: verify_foundation_core_tests.py <test-results directory>")
    verify(sys.argv[1])




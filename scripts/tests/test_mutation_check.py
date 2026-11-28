"""The mutation harness's verdicts on real Gradle output, captured by the harness itself (`--save-output`) in a
mutation run on 2026-11-28, worktree paths replaced with /fixture/tree. See fixtures/gradle/README.md.

Run: python3 -m unittest discover -s scripts/tests
"""
import importlib.util
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("mutation_check", HERE.parent / "mutation-check.py")
mc = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mc)


def out(name):
    return (HERE / "fixtures" / "gradle" / name).read_text(encoding="utf-8")


class ClassifyTest(unittest.TestCase):
    def test_a_green_run_is_survived(self):
        self.assertEqual(("survived", None), mc.classify(out("green.txt"), 0))
        self.assertEqual(("survived", None), mc.classify(out("survived.txt"), 0))

    def test_a_failing_test_is_killed_and_named(self):
        verdict, failed = mc.classify(out("killed.txt"), 1)
        self.assertEqual("killed", verdict)
        self.assertEqual(["SkillToolListReleaseContractTest > theListIsReadAsEachReleaseReadsIt()"], failed)

    def test_a_compile_error_is_unproven_not_killed(self):
        self.assertEqual(("unproven", "did not compile"), mc.classify(out("does-not-compile.txt"), 1))

    def test_no_tests_run_is_unproven(self):
        self.assertEqual(("unproven", "no tests ran"), mc.classify(out("no-tests.txt"), 1))

    def test_a_green_looking_output_with_a_failing_exit_is_unproven(self):
        self.assertEqual("unproven", mc.classify(out("green.txt"), 1)[0])


    def test_crlf_output_reads_the_same(self):
        crlf = out("killed.txt").replace("\n", "\r\n")
        self.assertEqual(mc.classify(out("killed.txt"), 1), mc.classify(crlf, 1))

    def test_a_class_that_failed_as_a_whole_is_killed(self):
        text = out("green.txt").replace("BUILD SUCCESSFUL", "SomeContractTest FAILED\nBUILD FAILED")
        self.assertEqual(("killed", ["SomeContractTest"]), mc.classify(text, 1))

    def test_gradles_own_task_failure_line_is_not_a_test(self):
        self.assertNotIn("> Task :compileJava", str(mc.classify(out("does-not-compile.txt"), 1)))


class ExitCodeTest(unittest.TestCase):
    def test_nothing_judged_is_an_error(self):
        self.assertEqual(2, mc.exit_code([]))

    def test_only_all_killed_passes(self):
        self.assertEqual(0, mc.exit_code([("a", "killed", ["T"]), ("b", "killed", ["U"])]))
        self.assertEqual(1, mc.exit_code([("a", "killed", ["T"]), ("b", "survived", None)]))
        self.assertEqual(1, mc.exit_code([("a", "killed", ["T"]), ("b", "unproven", "did not compile")]))

    def test_an_empty_or_escaping_mutation_list_is_refused_before_any_worktree(self):
        import json, tempfile, os
        for mutations in ([], [{"label": "x", "file": "/etc/hosts", "old": "a", "new": "b"}],
                          [{"label": "x", "file": "../outside.txt", "old": "a", "new": "b"}]):
            with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as f:
                json.dump(mutations, f)
            try:
                self.assertEqual(2, mc.main([f.name, "--run", "test=*X*"]), mutations)
            finally:
                os.unlink(f.name)


class ArgsTest(unittest.TestCase):
    def test_each_task_gets_its_own_filters(self):
        runs = [mc.parse_run("test=*A*,*B*"), mc.parse_run("cliFixtureTest=*C*")]
        self.assertEqual(["test", "--tests", "*A*", "--tests", "*B*", "cliFixtureTest", "--tests", "*C*"],
                         mc.gradle_args(runs))

    def test_a_run_without_filters_is_refused(self):
        for value in ("test", "test=", "test=,"):
            with self.assertRaises(Exception):
                mc.parse_run(value)


if __name__ == "__main__":
    unittest.main()

import tempfile
import unittest
from pathlib import Path

from instrumentation_results import class_inventory, inventory, verify


class ExactNativeEvidenceTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.sources = self.root / "sources"
        self.sources.mkdir()
        self.results = self.root / "results"
        self.results.mkdir()

    def source(self, name, content):
        (self.sources / name).write_text(content, encoding="utf-8")

    def test_inventory_contains_java_and_kotlin_methods_and_rejects_unparsed_declarations(self):
        self.source("EditorTest.java", """package example;
class EditorTest {
    @Test public void edit() {}
    @Test(timeout = 5000) public void restore() {}
}""")
        self.source("PaletteTest.kt", """package example
class PaletteTest {
    @Test
    fun live() = Unit
}""")
        self.assertEqual(("example.EditorTest#edit", "example.EditorTest#restore",
                          "example.PaletteTest#live"), inventory(self.sources))
        self.source("UnexpectedTest.kt", """package example
class UnexpectedTest {
    @Test
    fun `unparsed method`() = Unit
}""")
        with self.assertRaisesRegex(ValueError, "Unsupported"):
            inventory(self.sources)

    def test_complete_class_inventory_requires_one_existing_class(self):
        for name in ("EditorTest", "EditorTestExtra"):
            self.source(name + ".java", f"""package example;
class {name} {{
    @Test public void edit() {{}}
    @Test public void restore() {{}}
}}""")
        self.assertEqual(("example.EditorTest#edit", "example.EditorTest#restore"),
                         class_inventory(self.sources, "example.EditorTest"))
        for selector in ("", "example.Missing", "example.EditorTest#edit",
                         "example.EditorTest,example.EditorTestExtra"):
            with self.subTest(selector=selector), self.assertRaises(ValueError):
                class_inventory(self.sources, selector)

    def test_every_method_of_former_upgrade_adapter_is_regular_evidence(self):
        self.source("UpgradePersistenceTest.java", """package de.thonktank.autosecretary;
class UpgradePersistenceTest {
    @Test public void seedPreviousVersion() {}
    @Test public void currentVersionStartsAndReadsPreviousData() {}
    @Test public void newContract() {}
}""")
        prefix = "de.thonktank.autosecretary.UpgradePersistenceTest#"
        methods = tuple(prefix + method for method in (
            "currentVersionStartsAndReadsPreviousData", "newContract", "seedPreviousVersion"))
        self.assertEqual(methods, inventory(self.sources))
        self.assertEqual(methods, class_inventory(
            self.sources, "de.thonktank.autosecretary.UpgradePersistenceTest"))
        cases = [f'<testcase classname="{name.split("#")[0]}" name="{name.split("#")[1]}"/>'
                 for name in methods]
        for body in (cases[:-1], cases + [cases[0]],
                     cases[:1] + [cases[1].replace("/>", "><skipped/></testcase>")] + cases[2:]):
            with self.subTest(body=body):
                (self.results / "TEST.xml").write_text("<testsuite>" + "".join(body) + "</testsuite>")
                with self.assertRaises(ValueError):
                    verify(self.results, ",".join(methods), "37.0", exact=True)
        (self.results / "TEST.xml").write_text("<testsuite>" + "".join(cases) + "</testsuite>")
        self.assertEqual(3, verify(self.results, ",".join(methods), "37.0", exact=True)["executed"])

    def test_exact_junit_rejects_missing_extra_and_skipped_methods(self):
        selection = "example.EditorTest#edit,example.EditorTest#restore"
        edit = '<testcase classname="example.EditorTest" name="edit"/>'
        restore = '<testcase classname="example.EditorTest" name="restore"/>'
        unexpected = '<testcase classname="example.EditorTest" name="other"/>'
        for body in (edit, edit + restore + unexpected,
                     edit + restore.replace("/>", "><skipped/></testcase>")):
            with self.subTest(body=body):
                (self.results / "TEST.xml").write_text(f"<testsuite>{body}</testsuite>")
                with self.assertRaises(ValueError):
                    verify(self.results, selection, "37.0", exact=True)
        (self.results / "TEST.xml").write_text(f"<testsuite>{edit}{restore}</testsuite>")
        self.assertEqual(2, verify(self.results, selection, "37.0", exact=True)["executed"])
        with self.assertRaises(ValueError):
            verify(self.results, "example.EditorTest", "37.0", exact=True)


if __name__ == "__main__":
    unittest.main()

import importlib.util
from pathlib import Path
import tempfile
import tomllib
import unittest


spec = importlib.util.spec_from_file_location(
    "sync_codex_harness", Path(__file__).with_name("sync-codex-harness.py")
)
harness = importlib.util.module_from_spec(spec)
spec.loader.exec_module(harness)


class SyncHarnessTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / "repo"
        self.backup = Path(self.temp.name) / "backup"
        self.skill = self.root / ".claude/skills/example"
        self.skill.mkdir(parents=True)
        (self.skill / "SKILL.md").write_text("source skill")
        (self.skill / "reference.md").write_text("source reference")
        agents = self.root / ".claude/agents"
        agents.mkdir(parents=True)
        (agents / "reviewer.md").write_text(
            '---\nname: reviewer\ndescription: "조건부 리뷰"\nmodel: sonnet\n---\n'
            '\n본문의 "인용"과 \\경로\n'
        )

    def test_check_detects_missing_outputs_without_writing(self):
        self.assertGreater(harness.sync(self.root, check=True), 0)
        self.assertFalse((self.root / ".agents").exists())
        self.assertFalse((self.root / ".codex").exists())

    def test_skill_link_keeps_body_and_resources_live(self):
        harness.sync(self.root, backup=self.backup)
        target = self.root / ".agents/skills/example"
        self.assertTrue(target.is_symlink())
        self.assertEqual(target.readlink(), Path("../../.claude/skills/example"))
        (self.skill / "SKILL.md").write_text("updated skill")
        self.assertEqual((target / "SKILL.md").read_text(), "updated skill")
        self.assertEqual((target / "reference.md").read_text(), "source reference")

    def test_agent_conversion_preserves_text_and_omits_claude_model(self):
        harness.sync(self.root, backup=self.backup)
        result = tomllib.loads((self.root / ".codex/agents/reviewer.toml").read_text())
        self.assertEqual(result["name"], "reviewer")
        self.assertEqual(result["description"], "조건부 리뷰")
        self.assertIn('본문의 "인용"과 \\경로', result["developer_instructions"])
        self.assertNotIn("model", result)
        self.assertNotIn("model_reasoning_effort", result)

    def test_agent_conversion_maps_explicit_effort_without_pinning_model(self):
        source = (
            '---\nname: planner\ndescription: "계획"\nmodel: opus\neffort: high\n---\n'
            '\n계획 본문\n'
        )
        result = tomllib.loads(harness.agent_toml(source))
        self.assertEqual(result["model_reasoning_effort"], "high")
        self.assertNotIn("model", result)
        self.assertNotIn("effort", result)

    def test_existing_copy_is_backed_up_and_unmanaged_files_are_preserved(self):
        old = self.root / ".agents/skills/example"
        old.mkdir(parents=True)
        (old / "SKILL.md").write_text("old copy")
        custom = self.root / ".agents/skills/custom/SKILL.md"
        custom.parent.mkdir()
        custom.write_text("custom skill")
        harness.sync(self.root, backup=self.backup)
        self.assertEqual((self.backup / ".agents/skills/example/SKILL.md").read_text(), "old copy")
        self.assertEqual(custom.read_text(), "custom skill")

    def test_second_sync_is_noop_and_check_detects_agent_drift(self):
        harness.sync(self.root, backup=self.backup)
        self.assertEqual(harness.sync(self.root, check=True), 0)
        self.assertEqual(harness.sync(self.root, backup=self.backup), 0)
        agent = self.root / ".codex/agents/reviewer.toml"
        agent.write_text("stale instructions")
        self.assertGreater(harness.sync(self.root, check=True), 0)
        self.assertEqual(agent.read_text(), "stale instructions")

    def test_invalid_source_is_rejected_before_outputs_change(self):
        (self.root / ".claude/agents/reviewer.md").write_text("missing frontmatter")
        with self.assertRaises(ValueError):
            harness.sync(self.root, backup=self.backup)
        self.assertFalse((self.root / ".agents").exists())


if __name__ == "__main__":
    unittest.main()

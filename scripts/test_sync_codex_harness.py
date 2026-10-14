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

    def test_grounded_roles_get_reuse_contract_without_dropping_body(self):
        body = (
            "## Pattern Grounding\n"
            "| ID | 근거 | 제약 |\n"
            "| E1 | /repo/Navigation.kt:12 | 제품 루트 유지 |\n"
            "## 계획 완료 기준\n"
            "모든 완료 판정을 태스크와 검증에 연결한다.\n"
        )
        for role in ("code-explorer", "planner"):
            with self.subTest(role=role):
                source = f'---\nname: {role}\ndescription: "계획"\n---\n\n' + body
                result = tomllib.loads(harness.agent_toml(source))
                instructions = result["developer_instructions"]
                self.assertIn("입력에 조회 기준·근거·적용 제약이 있는 규율은 재사용", instructions)
                self.assertIn("누락·충돌·대상 파일 변경이 있으면", instructions)
                self.assertTrue(instructions.endswith(body))

    def test_review_role_keeps_direct_read_execution_contract(self):
        source = '---\nname: kotlin-reviewer\ndescription: "리뷰"\n---\n\n독립 리뷰\n'
        result = tomllib.loads(harness.agent_toml(source))
        self.assertEqual(
            result["developer_instructions"],
            "Codex 실행: 경로별 규율의 자동 주입을 가정하지 않고 관련 .claude/rules/와 "
            "모듈 CLAUDE.md를 직접 읽는다. Claude 전용 도구·모델 설정 대신 현재 Codex "
            "런타임 지침을 따른다. 호출 조건의 정본은 untangle-workflow다.\n\n독립 리뷰\n",
        )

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

    def test_deleted_sources_are_reported_without_writes_then_backed_up(self):
        harness.sync(self.root, backup=self.backup)
        skill_output = self.root / ".agents/skills/example"
        agent_output = self.root / ".codex/agents/reviewer.toml"
        agent_text = agent_output.read_text()
        (self.skill / "SKILL.md").unlink()
        (self.skill / "reference.md").unlink()
        self.skill.rmdir()
        (self.root / ".claude/agents/reviewer.md").unlink()

        self.assertEqual(harness.sync(self.root, check=True), 2)
        self.assertTrue(skill_output.is_symlink())
        self.assertEqual(agent_output.read_text(), agent_text)
        self.assertFalse(self.backup.exists())

        self.assertEqual(harness.sync(self.root, backup=self.backup), 2)
        self.assertFalse(skill_output.is_symlink())
        self.assertFalse(agent_output.exists())
        self.assertEqual(
            (self.backup / ".agents/skills/example").readlink(),
            Path("../../.claude/skills/example"),
        )
        self.assertEqual((self.backup / ".codex/agents/reviewer.toml").read_text(), agent_text)
        self.assertEqual(harness.sync(self.root, check=True), 0)

    def test_renamed_sources_replace_old_managed_outputs(self):
        harness.sync(self.root, backup=self.backup)
        self.skill.rename(self.skill.with_name("renamed"))
        agent = self.root / ".claude/agents/reviewer.md"
        agent.rename(agent.with_name("renamed-reviewer.md"))

        self.assertEqual(harness.sync(self.root, check=True), 4)
        harness.sync(self.root, backup=self.backup)

        self.assertFalse((self.root / ".agents/skills/example").is_symlink())
        self.assertFalse((self.root / ".codex/agents/reviewer.toml").exists())
        self.assertEqual((self.root / ".agents/skills/renamed/SKILL.md").read_text(), "source skill")
        self.assertTrue((self.root / ".codex/agents/renamed-reviewer.toml").is_file())
        self.assertEqual(harness.sync(self.root, check=True), 0)

    def test_unmanaged_links_and_agents_are_preserved(self):
        harness.sync(self.root, backup=self.backup)
        custom_skill = self.root / "custom-skill"
        custom_skill.mkdir()
        (custom_skill / "SKILL.md").write_text("custom skill")
        skill_output = self.root / ".agents/skills/custom"
        skill_output.symlink_to(custom_skill, target_is_directory=True)
        custom_agent = self.root / ".codex/agents/custom.toml"
        custom_agent.write_text('name = "custom"\n')
        agent_link = self.root / ".codex/agents/custom-link.toml"
        agent_link.symlink_to(self.root / ".codex/agents/reviewer.toml")

        self.assertEqual(harness.sync(self.root, check=True), 0)
        self.assertEqual(harness.sync(self.root, backup=self.backup), 0)
        self.assertEqual(skill_output.readlink(), custom_skill)
        self.assertEqual(custom_agent.read_text(), 'name = "custom"\n')
        self.assertTrue(agent_link.is_symlink())

    def test_invalid_source_is_rejected_before_outputs_change(self):
        (self.root / ".claude/agents/reviewer.md").write_text("missing frontmatter")
        with self.assertRaises(ValueError):
            harness.sync(self.root, backup=self.backup)
        self.assertFalse((self.root / ".agents").exists())


if __name__ == "__main__":
    unittest.main()

"""Checks on the workflow files themselves."""
import pathlib
import re
import unittest

WORKFLOWS = pathlib.Path(__file__).resolve().parents[2] / ".github" / "workflows"


class CiChecksTest(unittest.TestCase):
    def test_a_fork_cannot_skip_tests_and_lint_with_a_claude_branch_name(self):
        text = (WORKFLOWS / "ci.yml").read_text()
        expression = re.search(r"RUN_CHECKS: \$\{\{(.*?)\}\}", text).group(1)
        self.assertIn("startsWith(github.head_ref, 'claude/')", expression)
        self.assertIn("github.event.pull_request.head.repo.full_name != github.repository", expression)
        self.assertNotIn("&&", expression)
        self.assertEqual(2, expression.count("||"))

    def test_no_workflow_runs_a_pull_request_with_the_repository_secrets(self):
        for workflow in WORKFLOWS.glob("*.yml"):
            self.assertNotIn("pull_request_target", workflow.read_text(), workflow.name)


if __name__ == "__main__":
    unittest.main()

@privacy-gate @script:scripts/privacy-gate-selftest.ps1 @script:scripts/privacy-gate-selftest.sh
Feature: Privacy gate
  Private machine and account data must not leave the clone.

  Scenario: Staged private content is blocked
    Given a staged file contains a synthetic token and a real-shaped local path
    When the pre-commit gate runs
    Then the gate MUST exit non-zero
    And it MUST identify both violations

  Scenario: Clean staged content passes
    Given a staged file contains only public code and stand-in paths
    When the pre-commit gate runs
    Then the gate MUST exit zero

  Scenario: Unknown or upstream push target is blocked
    Given the push target is unknown or points at upstream
    When I attempt to push
    Then the pre-push hook MUST refuse the push

  @script:.githooks/pre-push
  Scenario: Public pushes are limited to release refs
    Given the target repository is verified public
    When I attempt to push a non-release branch, delete a ref, or overwrite a tag
    Then the pre-push hook MUST refuse the push
    And fast-forward main, squash-release and new v* tags MUST be allowed

  Scenario: Upstream is always read-only
    Given a push targets the upstream remote
    When the pre-push hook runs
    Then the hook MUST refuse the push before any network transfer

  Scenario: A non-ASCII filename is checked after decoding
    Given a staged filename is a real local title in a non-ASCII script
    When the pre-commit gate runs
    Then the gate MUST decode the filename before matching
    And the gate MUST exit non-zero when the title is denied

  Scenario: A public URL is allowed only on its listed path
    Given the allow list contains an exact public repository URL for README.md
    When the same URL is staged in another file
    Then the gate MUST exit non-zero
    And the same URL staged in README.md MUST pass

  Scenario: Strict release scan rejects real local file names
    Given a release commit adds a real path, camera filename or local data file
    When the release gate runs with strict mode
    Then the gate MUST exit non-zero
    And stand-in paths and longer identifiers MUST NOT be reported

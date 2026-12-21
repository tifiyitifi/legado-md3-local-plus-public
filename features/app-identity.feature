@app-identity @unit:io.legado.app.localplus.LocalPlusIdentityTest
Feature: Local+ application identity
  Local+ can coexist with upstream while remaining identifiable.

  Scenario: Release and debug have distinct package identities
    Given a release APK and a debug APK are built from the same commit
    When their package names are inspected
    Then release MUST use "io.legato.localplus"
    And debug MUST use "io.legato.localplus.debug"

  Scenario: About shows the build identity
    Given a Local+ APK is installed
    When I open About and tap Build info
    Then I MUST see "legado-md3-local-plus"
    And I MUST see the version, Git SHA, branch and variant
    And I MUST NOT see the raw build host name

  @manual
  Scenario: Legacy and Local+ deep links both import
    Given Local+ and an upstream Legado app are installed
    When I open a "legadolp://" link
    Then Local+ MUST handle the import
    And when I open a "legado://" link
    Then Android MAY show an app chooser
    And choosing Local+ MUST handle the import

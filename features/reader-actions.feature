Feature: Reader landing and book management
  As a reader
  I want random jumps and book deletion to behave predictably
  So that rotation, background read-aloud and double taps do not move or resurrect the wrong book

  @unit:io.legado.app.model.ReadLandingGateTest
  Scenario: A random-jump landing is consumed only once
    Given a reader route carries a landing token and target chapter
    When the same route is recomposed after an Activity recreation
    Then the landing is not applied again
    And the user keeps the position they had reached

  @unit:io.legado.app.model.ReadLandingGateTest
  Scenario: A new random jump still applies to the same book
    Given the previous landing token was already consumed
    When the user starts a new random jump with a new token
    Then the new target chapter and position are applied

  @manual
  Scenario: Process restoration does not replay an old landing
    Given a random jump was applied and the user read further
    When the process is killed and the reader is restored
    Then the saved route no longer contains chapter/position landing fields
    And the reader resumes from the saved reading progress

  @unit:io.legado.app.ui.book.read.ReadBookShelfActionsTest
  Scenario: Deleting the book being read aloud stops playback
    Given read-aloud is playing the current book
    When the user deletes that book or removes it from the shelf
    Then read-aloud is stopped before the book record is cleared
    And deleting another book does not stop the current playback

  @unit:io.legado.app.ui.book.read.ReadMenuActionDefsTest
  Scenario: Random roam keeps the shelf action on non-text books
    Given the reader is showing a manga, PDF, audio or video book
    When the random roam pad is opened
    Then the "this book" action is unavailable
    And the "shelf" action is still available
    And text books keep both actions

  @unit:io.legado.app.ui.main.BookOpenRouteTest
  Scenario: Reader entry carries the random-roam source
    Given a local-library book is opened in the text reader
    Then the reading route carries the local-library source
    And a bookshelf book defaults to the bookshelf source

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Local roam candidates stay text-only
    Given the local library has text, PDF, archive, missing and current books
    When random candidates are requested for the enabled source
    Then only present non-PDF text books from that source remain
    And the current book is excluded

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfRandomRoamGatewayTest
  Scenario: Local roam backfills chapters for unopened books
    Given a local book is materialized but has no persisted chapters
    Then random roam parses and stores its chapters before jumping
    And online books are never parsed

  @unit:io.legado.app.feature.reader.core.random.RandomRoamPadLayoutTest
  Scenario: Random roam pad keeps required actions and default order
    Given a fresh random roam pad layout
    Then the info row stays outside the editable grid
    And the default action order is this-book, shelf, close, previous, next, history, settings, scope, direct-block
    And close, settings and at least one random action cannot be removed

  @unit:io.legado.app.feature.reader.core.random.RandomRoamPadLayoutTest
  Scenario: Random roam pad migrates the direct block action
    Given a legacy saved pad layout with an empty last slot
    When the layout is restored
    Then the last slot contains the direct block action
    And a versioned layout keeps a cleared last slot
    And a legacy layout with an occupied last slot is not changed

  @unit:io.legado.app.feature.reader.core.random.RandomRoamPadAppearanceTest
  Scenario: Random roam applies anti-occlusion when idle
    Given the user configured a delay, a fade action and a collapse action
    When the pad is open and untouched for the delay
    Then both actions start at the same time with their own effect and duration
    And the fade owns the opacity of the remaining surface
    And the collapse owns the pad scale and icon geometry
    And touching the pad restores it immediately
    And the direct anti-occlusion action skips the delay and uses its own preset
    And the pad anti-occlusion ignores the system animation scale by default
    And the delay and durations are clamped to at least one second

  @manual
  Scenario: Random roam collapsed icon leaves reading gestures alone
    Given the pad has collapsed to the random icon
    When the reader taps or scrolls beside the icon
    Then the reading page receives the gesture
    And tapping the icon expands the pad
    And long-pressing the icon drags it

  @unit:io.legado.app.ui.book.read.RandomRoamSessionTest
  Scenario: Random roam anti-occlusion settings persist across restarts
    Given the stored appearance has a custom delay, fade action, collapse action and direct preset
    When the random roam session starts
    Then it restores the same appearance
    And changing the appearance writes it back through the settings source

  @unit:io.legado.app.feature.reader.core.random.RandomRoamScopeCodecTest
  Scenario: Random roam scope survives process restoration
    Given a directory scope with source, path and recursion
    When it is encoded for saved state
    Then the decoded scope keeps the same directory and recursion

  @unit:io.legado.app.ui.main.MainRouteReadBookSerializationTest
  Scenario: Upgrading a saved navigation stack keeps the roam scope
    Given an old saved reading route stores "Bookshelf" or "LocalShelf"
    When the new route serializer decodes it
    Then the reader restores the same scope
    And a directory scope still round-trips as a structured value
    And an unknown scope fails as a serialization error instead of crashing silently

  @unit:io.legado.app.ui.book.read.RandomRoamSessionTest
  Scenario: A stale cross-book handoff does not reopen the pad
    Given a cross-book handoff was requested
    When the destination page does not consume it within 30 seconds
    Then the next reading page ignores the handoff
    And it starts from its own entry scope instead of the stale target scope

  @unit:io.legado.app.feature.reader.core.random.RandomRoamPadLayoutTest
  Scenario: A full pad never silently drops another action
    Given all nine slots are occupied
    When the user tries to replace a required close or settings action
    Then the layout stays unchanged
    And the settings sheet explains that no more actions can be added

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Local roam folder scope follows recursion
    Given the local library has a book in a folder and another in its subfolder
    When a recursive folder scope is requested
    Then both books are candidates
    And a non-recursive folder scope keeps only the direct book

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Local roam candidates exclude books already on the shelf
    Given a book is both materialized locally and present on the bookshelf
    When the combined scope asks for local-only candidates
    Then that bookUrl is excluded from the local pool
    And unmaterialized local rows are not excluded

  @unit:io.legado.app.ui.book.read.ReadRandomDelegateTest
  Scenario: Combined roam weights only deduplicated pools
    Given three books are on the shelf and one exists only in the local library
    When the combined scope picks a pool
    Then shelf and local-only candidates share one weighted draw
    And the same book is never counted in both pools

  @unit:io.legado.app.ui.book.read.RandomRoamScopeOptionsTest
  Scenario: Captured folder scope stays fixed while roaming
    Given the user captured the current book's parent folder
    And the current book later moves into a subfolder
    When the scope picker renders
    Then the captured folder option stays selected
    And the picker shows the captured readable path
    And tapping the option captures the current book's folder once

  @unit:io.legado.app.ui.book.read.RandomRoamSessionTest
  Scenario: Manual roam scope resets after leaving the reader
    Given the reader started from the bookshelf and the user chose the local library
    When the reading page is destroyed and the same book is opened again
    Then the scope returns to the bookshelf entry scope
    And closing only the pad keeps the manual scope

  @unit:io.legado.app.ui.book.read.RandomRoamSessionTest
  Scenario: Cross-book roam handoff keeps the target scope
    Given the user chose the local library scope
    When a random jump crosses to another book
    Then the destination reader keeps the local library scope
    And a later entry change can adopt its own scope

  @unit:io.legado.app.domain.usecase.DeleteBooksUseCaseTest
  Scenario: A failed original-file delete keeps the local shelf entry
    Given a local book is being permanently deleted
    When the original file cannot be removed
    Then the book record is deleted as before
    And the local shelf index row and bookUrl are kept
    And a successful file delete still clears the index row

  @unit:io.legado.app.ui.book.read.ReadSeekPageFallbackTest
  Scenario: The roam pad falls back to controller chapter pages
    Given the pagination snapshot for the current chapter is missing or stale
    When the roam pad reads its page label
    Then it uses the controller chapter page count
    And it never shows the previous chapter's page numbers or 0 / 0

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Large exclusion sets still scan every candidate
    Given the shelf exclusion set exceeds the SQLite binding budget
    When local-only candidates are sampled
    Then every candidate row is visited once by id-ordered pages
    And PDFs, absent rows and shelf URLs are not sampled

  @unit:io.legado.app.feature.reader.core.random.RandomRoamHistoryTest
  Scenario: Random roam traverses its queue in a loop
    Given the user has randomly jumped to three positions
    When the user presses "previous" at the oldest position
    Then the newest position becomes current
    And pressing "next" at the newest position wraps to the oldest
    And a new random appends instead of truncating the queue

  @unit:io.legado.app.ui.book.read.ReadButtonConfigMigrationTest
  Scenario: Legacy random buttons merge into one roam button
    Given an existing install has random-book and random-shelf buttons enabled
    When the reader loads its button configuration
    Then both buttons become a single random-roam button
    And the merged button stays enabled
    And its position is the first legacy slot

  @unit:io.legado.app.ui.book.read.ReadButtonConfigMigrationTest
  Scenario: Legacy bottom-bar settings keep the old layout
    Given an existing install has saved tool_buttons but no chapter_nav or progress_slot
    When the reader loads its button configuration
    Then chapter navigation is inline
    And the progress slot is empty
    And a fresh install still receives the v3 defaults

  @unit:io.legado.app.ui.book.read.ReadBookShelfActionGateTest
  Scenario: Double-tapping a management choice deletes once
    Given the merged book management dialog is showing
    When the user confirms remove-from-shelf or delete twice
    Then only the first confirmation runs

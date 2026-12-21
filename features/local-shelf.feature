Feature: Local Shelf
  As a reader
  I want to save local folders and browse the books inside them
  So that I can read a large local collection without importing every file into my bookshelf

  Background:
    Given the Local Shelf has no saved sources

  @unit:io.legado.app.localplus.localshelf.LocalShelfGroupTest
  Scenario: The local library is a fixed bookshelf tab
    Given the bookshelf groups contain "全部" and two user groups
    When the local library tab is injected
    Then it appears right after "全部"
    And selecting it resolves to its injected index

  @unit:io.legado.app.localplus.localshelf.LocalShelfGroupTest
  Scenario: A persisted local tab falls back to "全部"
    Given a saved tab position points at the local library
    When the local group is not present in the list
    Then the selected index falls back to "全部"

  @unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest
  Scenario: A recursive source indexes the whole tree
    Given a source "Books" is added with scanRecursive enabled
    And the folder contains "SciFi/Three-Body.epub" and "SciFi/Notes.txt"
    When the source is scanned
    Then the index contains the folder "SciFi"
    And the index contains the book "SciFi/Three-Body.epub"

  @unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest
  Scenario: A non-recursive source indexes only direct children
    Given a source "Books" is added with scanRecursive disabled
    And the folder contains "Three-Body.epub" and "SciFi/Three-Body.epub"
    When the source is scanned
    Then the index contains the book "Three-Body.epub"
    And the index does not contain "SciFi/Three-Body.epub"

  @unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest
  Scenario: A missing file becomes absent instead of being deleted
    Given "Three-Body.epub" is indexed and present
    When a scan lists the folder without "Three-Body.epub"
    Then "Three-Body.epub" is marked absent
    And its index row still exists

  @unit:io.legado.app.localplus.localshelf.LocalShelfScanPolicyTest
  Scenario: An emptied folder needs two empty scans before its rows become absent
    Given "Three-Body.epub" is the only indexed file in a folder
    When a scan lists the folder as empty
    Then the folder is marked suspicious and "Three-Body.epub" remains present
    When the next scan still lists the folder as empty
    Then "Three-Body.epub" is marked absent
    And the source permission is still valid

  @unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest
  Scenario: A failed listing preserves the snapshot
    Given "Three-Body.epub" is indexed and present
    When listing the folder fails
    Then "Three-Body.epub" remains present
    And the source is marked errored

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest
  Scenario: Books view lists books and folders
    Given the index has a folder "SciFi" and a book "SciFi/Three-Body.epub"
    When the Books view is queried
    Then both entries are returned
    And the folder sorts before the book

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest
  Scenario: Large results are paged
    Given the index has 500 book entries
    When the Local Shelf requests page 2 with page size 100
    Then the query offsets by 100 and limits 100

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: The index persists and pages stable
    Given 250 indexed books with sort keys
    When page 1 and page 2 are read with page size 100
    Then 100 distinct rows are returned per page
    And no row is duplicated across the two pages

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfRefreshPolicyTest
  Scenario: A scan refresh keeps the loaded page
    Given page 2 is loaded with an unchanged query spec
    When a scan batch updates the source status
    Then the refresh preserves the loaded pages
    And a changed path, sort or filter resets to the first page

  @manual
  Scenario: Switching folders during a scan is silent
    Given a source is scanning in the local shelf tab
    When the user enters and leaves folders several times
    Then no "StandaloneCoroutine was cancelled" toast is shown
    And scan progress alone does not reset the visible page

  @manual
  Scenario: Adding a SAF folder and opening a book
    Given the system folder picker returns a tree URI
    When the user adds it as a source from the local library tab
    Then the source appears in the local library tab
    And the root entries appear before the full scan finishes
    And tapping an EPUB opens the reader
    And the reader's local book is created once
    And no copy of the file appears under app-private storage or cache/book

  @manual
  Scenario: The local library uses the bookshelf layout
    Given the normal bookshelf is in grid mode with a configured cover width
    When the user opens the local library tab
    Then the local books use the same grid mode, column count and cover width
    And the local tab appears in the bookshelf group row without opening a separate screen

  @manual
  Scenario: Local file rows show useful metadata
    Given the local library has a scanned text file with reading progress
    When the user opens the local library in list mode
    Then each file row shows the readable path, file size, modified time and reading progress
    And the progress bar keeps its own row so the percentage is never clipped
    And the path is middle-ellipsized so the deepest folder stays visible
    And the row cover uses the configured list cover width
    When the user switches to grid mode
    Then each file cell is a card with the format badge, the title set inside the cover, a progress bar, a size line and a date line
    And the date stays visible in a narrow grid because it owns a line instead of sharing the size line
    And a file without a cover keeps its title inside the card instead of a bare format icon
    And an unread file shows "unread" instead of an empty progress row, including a file that was materialized but never read
    And a folder cell shows its book and directory counts plus total size
    And no grid style repeats the title below the card

  @manual
  Scenario: The local library more menu offers layout settings
    Given the user is on the local library tab
    When the user opens the more menu
    Then it offers Layout settings and Log like the normal bookshelf
    And Layout settings only show options the local library actually uses

  @manual
  Scenario: The local library explains its mechanics
    Given the local library tab is empty
    When the user opens it
    Then a "how the local library works" section is expanded by default
    And it explains in-place reading and why unopened files stay out of "全部"
    When the user opens the same section from the sources or help sheet
    Then it starts collapsed

  @manual
  Scenario: Revoked permission does not empty the shelf
    Given a scanned source
    When the SAF permission is revoked
    And the user rescans the source
    Then the existing entries remain visible
    And the source is shown as errored

  @manual
  Scenario: Changing a source folder keeps indexed books
    Given a scanned source with books and folders
    When the user changes the source folder to a new root with the same relative layout
    Then the entries keep their relative paths and reading progress
    And entries missing from the new root are marked absent

  @manual
  Scenario: Removing a source never deletes files
    Given a scanned source with files on disk
    When the user removes the source
    Then the Local Shelf no longer lists the source
    And the files still exist on disk

  @unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest
  Scenario: A renamed file keeps its index identity
    Given "Three-Body.epub" is indexed and present
    When a scan lists the folder with "Three-Body-Vol1.epub" of the same size and modified time
    Then the scan reports a rename
    And no missing file or new book is reported
    And the index row keeps its bookUrl

  @unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest
  Scenario: A different file is not mistaken for a rename
    Given "A.epub" is indexed with a known size and modified time
    When a scan lists "B.epub" with a different size
    Then "A.epub" is marked absent
    And "B.epub" is indexed as a new book

  @unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest
  Scenario: Providers without modified time never pair renames
    Given "A.epub" is indexed with modified time 0
    When a scan lists "B.epub" with the same size and modified time 0
    Then "A.epub" is marked absent
    And no rename is reported

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest
  Scenario: Missing rows are opt-in
    Given the index contains one present book and one missing book
    When the Books view is queried with missing entries off
    Then the query filters on isPresent = 1
    When the Books view is queried with missing entries on
    Then the query does not filter on presence

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Missing rows are listed only when requested
    Given the index contains one present book and one missing book
    When the default Books query runs
    Then only the present book is returned
    When the Books query includes missing entries
    Then both books are returned and the missing one is marked absent

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Cleaning missing entries never touches present rows
    Given two missing rows and one present row
    When the user cleans up missing entries
    Then the two missing rows are gone
    And the present row remains

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Removing one index entry leaves the rest
    Given two indexed books
    When the user removes the index entry of the first book
    Then only the first row is gone
    And the second row remains

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest
  Scenario: Renaming a row in place keeps its book link
    Given a book row opened with a bookUrl
    When the scanner rewrites its path for a rename
    Then the row id is unchanged
    And the bookUrl is unchanged
    And the old path no longer exists

  @manual
  Scenario: Relinking a missing book keeps reading progress
    Given a book was opened and its file was moved inside the same source
    And a scan marked the old entry absent
    When the user enables missing entries and chooses "relink file"
    And the user picks the file at its new location
    Then the entry points at the new path
    And opening it resumes the same reading progress

  @manual
  Scenario: Relinking refuses files outside the source
    Given a missing entry of a saved source
    When the user picks a file from another folder
    Then the Local Shelf refuses the relink
    And the entry stays missing

  @manual
  Scenario: Cleaning missing entries does not delete files
    Given a scanned source with one file deleted on disk
    When the user rescans and cleans up missing entries
    Then the missing row is gone
    And the deleted file is still absent from disk
    And every remaining file still exists

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfScanQueueDaoTest
  Scenario: An interrupted scan resumes only unfinished directories
    Given the scan queue contains a done root, a scanning folder and a pending folder
    When the scanner loads resumable directories
    Then only the scanning and pending folders are returned
    And they are ordered shallow first

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfScanQueueDaoTest
  Scenario: Finished directories are never downgraded
    Given a folder is marked done in the scan queue
    When its parent is rescanned and enqueues it again
    Then the folder remains done
    And the scanner does not descend into it twice

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfScanRequestsTest
  Scenario: A source is queued at most once
    Given a source is already queued or scanning
    When the user requests another scan of that source
    Then the duplicate request is ignored
    And it can be queued again after the first scan finishes

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfScanEtaTest
  Scenario: ETA is withheld until there are enough samples
    Given fewer than 20 directories have been scanned
    When the scan banner asks for an estimate
    Then no remaining time is shown
    When at least 20 directories are done and more remain
    Then the banner shows a linear estimate

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfScannerLazySyncTest
  Scenario: Opening a folder never leaves a phantom scan running
    Given a source folder that is already indexed
    When the user enters that folder and the scanner refreshes one level
    Then the folder contents are listed
    And no scan banner or "scanning" subtitle is shown

  @manual
  Scenario: Killing the app mid-scan resumes from the queue
    Given a large source is being scanned
    When the process is killed before the scan finishes
    And the user reopens the Local Shelf
    Then the scan resumes pending directories
    And it does not re-list the source root from scratch

  @manual
  Scenario: Pausing a scan keeps written rows
    Given a source scan is running
    When the user pauses the scan
    Then no new directory is started
    And written index rows stay visible
    When the user resumes
    Then scanning continues from the queue

  @manual
  Scenario: Scan all sources queues each source once
    Given two enabled sources
    When the user chooses "scan all sources"
    Then both sources are scanned sequentially
    And choosing it again while one is running does not duplicate the request

  @manual
  Scenario: Removing from the shelf keeps the local library entry
    Given a materialized local book
    When the user chooses "移出书架"
    Then the book leaves "全部" and the system "本地" group
    And the local library tab still lists the entry as unopened
    And the original file is untouched
    And its reading progress is gone

  @manual
  Scenario: Removing from the local library asks before deleting progress
    Given a materialized local book
    When the user chooses "从本地书库移除"
    Then a confirmation mentions the lost reading progress
    When the user confirms
    Then the index row and the book record are gone
    And the original file is untouched

  @manual
  Scenario: Unopened entries do not offer "移出书架"
    Given an indexed book that has never been opened
    When the user long-presses it
    Then the action sheet offers "从本地书库移除"
    And it does not offer "移出书架"

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfErrorTextTest
  Scenario: Local shelf errors use localized messages
    Given the data layer reports a failure with a stable error code
    When the user sees the toast or the source error text
    Then the message comes from a string resource
    And an unknown code falls back to the original message

  @manual
  Scenario: English locale shows no Chinese local shelf text
    Given the device language is English
    When the user scans a folder, adds a duplicate source and relinks a missing file
    Then every local shelf toast and source error message is in English
    And the mechanism help explains that permanent delete is the only file-deleting action

  @unit:io.legado.app.localplus.localshelf.LocalShelfActionsTest
  Scenario: Add to shelf is only offered for unopened book-like entries
    Given an unopened book entry and an unopened manga-folder entry
    When the long-press action sheet is built
    Then both offer "加入书架"
    And an already opened book, a plain folder and a source do not offer it

  @manual
  Scenario: Adding to the shelf does not open the reader
    Given an unopened local book
    When the user chooses "加入书架"
    Then a "已加入书架" toast is shown
    And the reader is not opened and the local shelf view stays where it was
    And the book now appears in "全部"
    And repeating the action keeps the same reading progress

  @unit:io.legado.app.localplus.localshelf.domain.LocalArchiveEntriesTest
  Scenario: A multi-book archive lists only readable book entries
    Given an archive containing images, a nested "卷一/01.epub" and a duplicate entry
    When the archive candidate list is built
    Then only the book files are returned
    And duplicates are removed and the order is stable

  @manual
  Scenario: Choosing a book inside a multi-book archive
    Given an archive with two readable books
    When the user taps the archive
    Then a chooser lists both book names instead of opening the first one
    And choosing one opens only that book
    And the archive file itself is unchanged

  @manual
  Scenario: A manga archive still opens without a chooser
    Given an image-only CBZ archive
    When the user taps it in the local shelf
    Then it opens directly as a manga
    And no book chooser or "no readable book" error is shown

  @manual
  Scenario: Adding a chosen archive entry without opening the reader
    Given a multi-book archive with an unopened entry
    When the user chooses "加入书架" and picks one book
    Then only that book is added to "全部"
    And the reader is not opened
    And with no books save location configured a localized error is shown

  @unit:io.legado.app.localplus.localshelf.domain.LocalMangaDirDetectorTest
  Scenario: A flat image folder becomes a manga book
    Given a folder with direct images and no book files or subdirectories
    When its parent is not a manga folder
    Then it is marked as a manga directory

  @unit:io.legado.app.localplus.localshelf.domain.LocalMangaDirDetectorTest
  Scenario: Chapter folders are not separate manga books
    Given a manga root whose only children are chapter subfolders
    When each chapter contains images
    Then the chapters are not marked as manga directories
    And a folder that was opened as a normal book is not reclassified

  @unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest
  Scenario: Folders view includes manga folders
    Given the index has a plain folder and a manga folder
    When the Folders view is queried
    Then both entries are returned

  @manual
  Scenario: A manga folder appears as a book and a folder
    Given a scanned flat folder of images
    When the user opens Books and then Folders
    Then it appears as a book in Books
    And it appears as a folder with a manga badge in Folders
    And its accessibility label mentions a manga folder

  @unit:io.legado.app.localplus.localshelf.LocalShelfPickerTargetTest
  Scenario: Cancelling the folder picker drops the pending relink
    Given a source is waiting to be relinked
    When the user cancels the system folder picker
    Then no relink or add-source action runs
    And the next folder pick runs as a normal add

  @unit:io.legado.app.localplus.localshelf.data.LocalShelfMaterializedBookTest
  Scenario: Opening an already materialized book reuses it
    Given a local book is already on the shelf
    When the user opens the same entry again
    Then the existing book record and reading progress are reused
    And the import path is skipped

  @unit:io.legado.app.localplus.localshelf.LocalShelfOpenStateTest
  Scenario: The pending open book survives page disposal
    Given the user taps a local book while the pager is about to leave the tab
    When the tab page is disposed before any effect collector runs
    Then the pending book remains in the UI state
    And the bookshelf host opens it and acknowledges the request

  @unit:io.legado.app.localplus.localshelf.LocalShelfActionGateTest
  Scenario: Repeated add-to-shelf taps run once
    Given an unopened local book
    When the user taps "加入书架" twice before the first import finishes
    Then only one import runs for that source path
    And the second tap is ignored

  @unit:io.legado.app.ui.main.bookshelf.BookshelfSearchHandoffTest
  Scenario: Local tab search does not swallow the bookshelf search
    Given the bookshelf is searching for "三体"
    When the user switches to the local library tab and back
    Then the normal bookshelf search mode and keyword are restored
    And switching between normal groups leaves the search untouched

  @unit:io.legado.app.ui.main.bookshelf.BookshelfCoverPreloadTest
  Scenario: The virtual local tab is not preloaded as a book group
    Given the saved bookshelf tab is the local library
    When first-screen cover preloading runs
    Then no bookshelf group query uses the virtual group id
    And normal groups still preload

  @script:scripts/check-localplus-strings.ps1
  Scenario: Traditional Chinese locales keep every local shelf string
    Given the default resources define the local shelf strings
    When the resources are checked
    Then zh-rTW and zh-rHK contain every key
    And no local shelf key falls back to the default language

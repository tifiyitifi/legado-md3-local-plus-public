# Local Shelf (本地书库) — specification

Status: Phase 2 Slice D1 (bookshelf-level tab, in-place reading, help, refresh/cancellation fix, localized messages, explicit add-to-shelf, archive entry chooser, manga-directory detection)
Owner: Local+ fork (`io.legado.app.localplus.localshelf`)
Upstream merge policy: new code stays in `io.legado.app.localplus`; only narrow entry points edit upstream files (listed in `docs/upstream-divergence.md`).

## 1. Purpose

The Local Shelf lets a user save one or more local folder paths (SAF tree or absolute path) and browse the books found there without importing every file into the normal bookshelf.

It is a first-class tab in the bookshelf group row (`[全部] [本地书库] [分组…]`), not a separate screen buried in the more menu. It defaults to a flat book grid, uses the same grid/list metrics as the normal shelf, and offers folder/path views as secondary modes.

The normal bookshelf (`books` table) remains the curated shelf. The local index is a separate, rebuildable catalog; opening a book lazily creates its `Book` row through the existing `LocalBook` import path. **The app reads the original file in place and never copies or moves it into private storage.** Unopened local files are intentionally absent from the `全部`/`本地` groups; they appear there only after the user opens them and a `Book` row is materialized.

## 2. Terms

- **Source**: a saved folder location plus a scan-recursion flag.
- **Entry**: one indexed directory or book file, identified by `(sourceId, relativePath)`.
- **Books view**: every indexed book/archive entry across enabled sources (default).
- **Folders view**: every indexed directory entry across enabled sources.
- **Path view**: one source directory at a time, with breadcrumbs.
- **Local shelf tab**: the virtual bookshelf group (`LocalShelfGroup.Id`) that hosts the views above.

## 3. Functional requirements (EARS)

### 3.1 Sources

- THE SYSTEM SHALL show a fixed “本地书库” tab in the bookshelf group row at all times; an empty tab SHALL guide the user to add a folder.
- WHEN the user chooses “添加本地文件夹” from the local tab menu or its empty state, THE SYSTEM SHALL present the add-source sheet.
- WHEN the user selects a folder through the system document tree picker, THE SYSTEM SHALL persist the read permission and add a source with a generated id.
- WHEN the user types an absolute directory path, THE SYSTEM SHALL accept it only if the directory exists and is readable.
- WHEN a source is added, THE SYSTEM SHALL persist `scanRecursive` and the display name, and SHALL keep the user on the local tab while it scans.
- WHEN the user removes a source, THE SYSTEM SHALL delete its indexed entries and SHALL NOT delete any file on disk or any materialized `Book` row.
- WHEN a source is disabled, THE SYSTEM SHALL exclude its entries from all views without deleting them.
- WHEN the user changes `scanRecursive`, THE SYSTEM SHALL rescan that source.
- WHEN a source folder is changed to a new location, THE SYSTEM SHALL keep the indexed relative paths and re-resolve documents from the new root; an already-opened book SHALL keep its reading progress when it is next opened.

### 3.2 Scanning

- WHEN a source is added or rescanned, THE SYSTEM SHALL list the source root first so its direct entries become visible before deeper work finishes.
- WHEN `scanRecursive` is true, THE SYSTEM SHALL index the whole subtree.
- WHEN `scanRecursive` is false, THE SYSTEM SHALL index direct children only; lazily opened subdirectories MAY be indexed one level on demand.
- THE SYSTEM SHALL index directories and only files matching the existing book/archive patterns (`AppPattern.bookFileRegex`, `AppPattern.archiveFileRegex`).
- WHEN a directory has at least one direct image, no direct book/archive file and no subdirectory, THE SYSTEM SHALL mark it `MANGA_DIR`; a directory whose children are only subdirectories SHALL be treated as a chapter container and its children SHALL NOT each be marked as manga books.
- THE SYSTEM SHALL NOT reclassify an entry that already has a `bookUrl`, and SHALL revert a stale `MANGA_DIR` when its images are gone.
- THE SYSTEM SHALL diff each directory against the stored children using name, kind, size, modified time and format.
- THE SYSTEM SHALL skip writing a directory whose children did not change.
- THE SYSTEM SHALL write each changed directory in one transaction, in batches of at most 500 rows.
- WHEN a stored entry is absent from a successful listing, THE SYSTEM SHALL mark it `isPresent = false` instead of deleting it. For a directory whose stored children were non-empty but the listing is empty, THE SYSTEM SHALL require two consecutive successful empty listings with valid permission and an existing directory before marking the old rows absent; the first empty listing SHALL only mark the directory suspicious and keep the index.
- WHEN a stored directory is absent, THE SYSTEM SHALL mark its whole subtree `isPresent = false`.
- WHEN a directory listing fails (I/O, permission, provider error), THE SYSTEM SHALL mark only that directory as errored and SHALL NOT mark any child absent.
- WHEN the source root cannot be listed, THE SYSTEM SHALL mark the source as errored and SHALL NOT modify its entries.
- WHEN a scan is cancelled, THE SYSTEM SHALL keep every row written so far.
- THE SYSTEM SHALL report scan progress (current path, scanned directories, discovered books) and allow cancellation.
- THE SYSTEM SHALL persist a per-directory scan queue in the local index and SHALL enqueue every subdirectory before descending into it.
- WHEN a scan starts and the queue still has `pending` or `scanning` directories, THE SYSTEM SHALL resume those directories first instead of re-listing the source root.
- THE SYSTEM SHALL mark a directory `done` only after its children are queued and its aggregates are written, so a process kill leaves an accurate resume point.
- WHEN the user pauses a scan, THE SYSTEM SHALL stop starting new directories and keep the current index rows; resuming SHALL continue from the queue.
- WHEN the user chooses "scan all sources", THE SYSTEM SHALL queue every enabled source once and scan them sequentially; repeating the request for a queued or running source SHALL be a no-op.
- WHEN a scan completes, THE SYSTEM SHALL remember the number of scanned directories and use it, together with the current discovery count, as the progress denominator.
- THE SYSTEM SHALL show an estimated remaining time only after at least 20 directories were scanned, and SHALL NOT show one when the estimate is complete.
- WHEN scanning recursively, THE SYSTEM SHALL prefetch a bounded window of sibling directory listings so provider round trips overlap; database writes SHALL remain serial.
- WHEN exactly one indexed file disappears and one new file appears in the same directory within the same listing, with identical kind, size, non-zero modified time and format, THE SYSTEM SHALL treat it as a rename: update the existing row's path in place, keeping its id, `bookUrl` and aggregates.
- WHEN a rename is detected for an entry that has been opened, THE SYSTEM SHALL migrate the `Book` primary key to the new document location, keeping group and reading progress.
- THE SYSTEM SHALL NOT infer renames from size and format alone when the provider reports no modified time, nor pair directories.

### 3.3 Views and paging

- WHEN the user enters the local shelf tab, THE SYSTEM SHALL show the Books view by default.
- THE SYSTEM SHALL use the same grid/list mode, column count, cover width, title lines, immersive mode and fast-scroll setting as the normal bookshelf.
- WHEN the user switches to Folders, THE SYSTEM SHALL list indexed directory and manga-directory entries from enabled sources; a manga folder SHALL carry a visible badge and an accessible manga label.
- WHEN the user switches to Path, THE SYSTEM SHALL show saved sources at the root and then one directory level at a time, with breadcrumbs; back SHALL go up one directory before leaving the local tab.
- THE SYSTEM SHALL show directories as first-class entries with their direct book/folder counts.
- WHEN the total number of visible entries is at most 300, THE SYSTEM SHALL load the whole result set.
- WHEN the total exceeds 300, THE SYSTEM SHALL fetch pages of 100 entries on demand.
- THE SYSTEM SHALL order rows by folder-first, then the selected sort key, then relative path, so paging is stable.
- WHEN a scan batch or source status update lands and the query spec is unchanged, THE SYSTEM SHALL refresh the visible items without resetting paging; a changed folder, mode, sort, filter, search or enabled-source set SHALL reset to the first page.
- THE SYSTEM SHALL coalesce repeated refreshes with the same query spec instead of cancelling and restarting the in-flight query, and SHALL NOT report coroutine cancellation as an error toast.
- WHEN the user searches from the bookshelf top bar, THE SYSTEM SHALL filter local entries by name with a debounced query; switching away from the local tab SHALL restore the normal bookshelf search state.
- THE SYSTEM SHALL hide `isPresent = false` rows by default and SHALL show them only while "show missing entries" is enabled.
- THE SYSTEM SHALL mark missing rows visually and include the missing state in their accessibility description.
- THE SYSTEM SHALL NOT write unopened local entries into the `books` table; consequently the `全部` and system `本地` groups SHALL show only materialized local books.

### 3.4 Opening and invalid files

- WHEN the user taps a directory, THE SYSTEM SHALL enter it in Path view (or keep the current view and enter Path).
- WHEN the user taps a book/archive, THE SYSTEM SHALL resolve its `FileDoc`, import it through `LocalBook` if needed, persist the resulting `bookUrl` on the entry, and open the reader **from the original file location**; it SHALL NOT copy the file into app-private storage.
- WHEN a file cannot be resolved, THE SYSTEM SHALL mark the entry absent and show an error; it SHALL NOT delete the entry or any `Book` row.
- THE SYSTEM SHALL keep `bookUrl`, reading progress and user flags when an entry's size or modified time changes.
- WHEN the user long-presses an entry, THE SYSTEM SHALL open an action sheet with only the actions a tap cannot perform.
- WHEN the user chooses "relink file" for a missing book, THE SYSTEM SHALL let the user pick the file's new location inside the same source and SHALL update the entry's relative path.
- WHEN relinking a book that has been opened, THE SYSTEM SHALL migrate its `Book` primary key and keep group and reading progress.
- WHEN the picked file is outside the source, or the source is a plain filesystem path, THE SYSTEM SHALL refuse the relink and explain why.
- WHEN the user opens or adds a single-book archive, THE SYSTEM SHALL keep the existing direct-import behavior; WHEN it contains more than one book, THE SYSTEM SHALL present a chooser of the readable entries inside the archive and SHALL use the chosen entry only.
- THE SYSTEM SHALL NOT assume the first archive entry is the wanted book. WHEN the archive has no readable book entries but is a manga (image) archive, THE SYSTEM SHALL keep the direct-import behavior instead of showing a chooser or an error.
- THE SYSTEM SHALL explain that the chosen archive entry is extracted to the configured books save location while the archive itself is never modified; when no save location is configured, THE SYSTEM SHALL show a localized error.
- WHEN the user chooses "加入书架" for an unopened book, manga folder or archive, THE SYSTEM SHALL materialize its `Book` row and keep the user in the local shelf without opening the reader; repeating the action SHALL reuse the same `Book` and reading progress.
- WHEN the user chooses "移出书架" for a materialized book, THE SYSTEM SHALL delete only its `Book` row and reading progress, keep its index row, and keep the original file; the entry SHALL return to the unopened state in the local tab.
- WHEN the user chooses "从本地书库移除", THE SYSTEM SHALL delete the index row and, for a materialized book after confirmation, its `Book` row and reading progress; it SHALL NOT delete the original file.
- THE SYSTEM SHALL show a confirmation before removing a materialized entry so the user knows reading progress is lost.
- WHEN the user chooses "clean up missing", THE SYSTEM SHALL show the number of affected rows and SHALL delete only `isPresent = false` rows after confirmation; it SHALL NOT delete files or `Book` records.
- THE SYSTEM SHALL expose a collapsible “how the local library works” section in the empty state (expanded by default), in the sources management sheet (collapsed by default) and from the help action (opened expanded); the section SHALL state that files are read in place, unopened files stay out of `全部`, and removal never deletes files. It SHALL distinguish “移出书架” (keeps the index) from “从本地书库移除” (also removes the shelf record for materialized books), and SHALL state that “彻底删除文件” is the only action that deletes an original file (single book files only, with a separate confirmation).

### 3.5 Localization

- THE SYSTEM SHALL display every local-shelf toast, scan error and source-panel error from string resources; NO user-facing Chinese literal SHALL remain in `io.legado.app.localplus.localshelf`.
- The scanner and repository SHALL store stable error codes instead of display text; THE SYSTEM SHALL map known codes to resources at the UI boundary and SHALL fall back to the original message for unknown codes.
- THE SYSTEM SHALL provide English and `zh-rCN` resources for every local-shelf message.

## 4. Non-functional requirements

- All database and file I/O SHALL run off the main thread.
- SAF listings SHALL use the existing direct provider query (`treeChildren` via `FileDoc.list()`), not `DocumentFile.listFiles()` loops, where possible.
- The scan SHALL use at most 3 concurrent directory listings for SAF sources and at most 6 for plain filesystem sources.
- The scan queue, pause state and progress counters SHALL be reconstructible from the local index after a process restart; pause itself is session-scoped.
- The local index SHALL live in `local_shelf.db`; it SHALL NOT change the main `legado.db` schema.
- The local index is a rebuildable cache; a schema bump MAY drop and rebuild it.
- The UI SHALL expose accessible labels for every action and SHALL keep folder/book counts readable.

## 5. Out of scope (current phase)

- Automatic import of scanned files into the normal bookshelf, including showing unopened local files in `全部`.
- Copying local files into app-private storage (explicitly not wanted; the app reads originals in place).
- Audio/video formats.
- Aggregating a chaptered manga root into one book (only flat image folders are auto-detected; chaptered roots remain manual via “open as manga”).
- Relinking a file that was moved outside its source, and relinking entries of plain filesystem-path sources (add the new folder as a source, or change the source folder).
- Hiding entries from the shelf without deleting the file.
- Directory renames: a renamed directory is treated as one absent subtree plus a newly indexed subtree, so its books need a per-file relink to keep progress.
- A foreground service for scanning while the app is killed.
- FTS search.

## 6. Acceptance criteria

1. Adding a SAF folder and scanning shows its books and folders in the “本地书库” bookshelf tab without adding rows to `books`.
2. A non-recursive source indexes only direct children; a recursive source indexes the subtree.
3. Removing a file on disk and rescanning marks the entry absent; when an emptied directory is involved, the first rescan only flags it suspicious and the second consecutive empty rescan marks the old rows absent. The entry disappears from the default views but no `Book` progress is lost.
4. A source with 5,000+ entries pages at 100 rows; the UI loads the first page and appends on scroll.
5. Tapping an EPUB/TXT creates or reuses a `Book` and opens the reader; tapping it again reuses the same `bookUrl`; no copy appears under app-private storage or `cache/book`.
6. Removing a source deletes only index rows, never files or materialized `Book` rows.
7. A failed listing (e.g. revoked SAF permission) does not empty the view.
8. Enabling "show missing entries" reveals absent rows, visually marked; disabling it hides them again.
9. Renaming a book file inside a scanned folder keeps its index row, its `bookUrl` and its reading progress after the next scan.
10. Relinking a missing book to its new location inside the source keeps progress; picking a file outside the source is refused.
11. “移出书架” deletes only the `Book` row and progress and keeps the index row and file; “从本地书库移除” deletes the index and (after confirmation) the `Book` row, never the file; “clean up missing” deletes only absent index rows.
12. Killing the app mid-scan and reopening resumes pending directories without re-listing the source root.
13. The scan banner reports scanned/discovered directories, pauses and resumes, and shows an ETA only after enough samples.
14. The “本地书库” tab is always visible in the bookshelf group row and uses the bookshelf grid/list metrics; the empty state and help sheet explain in-place reading and the `全部` behavior.
15. Removing a materialized entry asks for confirmation; unopened entries do not show a nonexistent “移出书架” action.
16. Scrolling to a later page and switching folders repeatedly during a scan does not jump back to page 1 and never shows `StandaloneCoroutine was cancelled` or another coroutine-cancellation error toast.
17. With the device language set to English, scanning, adding a duplicate source, relinking and cleaning missing entries show only English local-shelf messages; the help section names permanent delete as the only action touching the original file.
18. "加入书架" materializes a `Book` without opening the reader; the action is absent once the entry is materialized, and invoking it again reuses the same `Book` and progress.
19. A multi-book archive lists its readable book entries and uses the chosen one for both open and add-to-shelf; a single-book or manga archive keeps the direct-import behavior; no save location produces a localized error.
20. A flat image folder is listed as a book in Books and as a folder with a manga badge in Folders; chapter folders under a chaptered root are not separately marked, and an opened folder keeps its book link.

## 7. Test mapping

| Requirement | Test |
|---|---|
| Relative path normalization, parent/depth, document-id relativization | `LocalShelfPathTest` |
| Natural sort key | `LocalSortKeyTest` |
| Directory diff / absent / type change / rename pairing | `LocalScanPlannerTest` |
| Empty listing requires two confirmations unless permission is gone | `LocalShelfScanPolicyTest` |
| SQL view filters, recursion, search, ordering, paging, include-missing | `LocalShelfSqlBuilderTest` |
| Room queries, paging boundaries, include-missing, cleanup, single-row delete, rename identity | `LocalShelfEntryDaoTest` (Robolectric) |
| Scan queue status transitions, resume selection, no status downgrade, per-source clear | `LocalShelfScanQueueDaoTest` (Robolectric) |
| Scan request de-duplication and cancel clearing | `LocalShelfScanRequestsTest` |
| ETA thresholds and linear extrapolation | `LocalShelfScanEtaTest` |
| Virtual group injection, selected-index fallback, reserved id | `LocalShelfGroupTest` |
| Scan refresh paging preservation, spec-change reset | `LocalShelfRefreshPolicyTest` |
| Stable error codes map to localized resources, unknown fallback | `LocalShelfErrorTextTest` |
| Add-to-shelf action eligibility by kind and materialized state | `LocalShelfActionsTest` |
| Archive entry filtering, nested paths, dedupe and stable order | `LocalArchiveEntriesTest` |
| Flat manga-folder detection, chapter-container exclusion, opened-entry protection | `LocalMangaDirDetectorTest` |
| Folders view includes manga folders | `LocalShelfSqlBuilderTest#dirsViewIncludesMangaDirs` |
| BDD flows | `features/local-shelf.feature` |
| SAF permission, device scan, reader open, relink picker, resume after process kill, no file copy | `@manual` steps in the feature file |

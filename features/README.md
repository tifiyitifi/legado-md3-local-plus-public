# BDD 场景与测试映射

Gherkin 只覆盖 Local+ 自己新增或修改的行为。上游已有功能不重复建场景。

| Feature | Scenario | 覆盖标签 | 测试 / 验证 |
|---|---|---|---|
| `app-identity.feature` | Release and debug have distinct package identities | `@unit:io.legado.app.localplus.LocalPlusIdentityTest` | `LocalPlusIdentityTest#applicationIdIsStable`, `#debugIdIsStable`；CI `check-identity.ps1` |
| `app-identity.feature` | About shows the build identity | `@unit:io.legado.app.localplus.BuildInfoTest` | `BuildInfoTest#parsesGeneratedIdentity`, `#rejectsRawHostName`；`@manual` About 真机 |
| `app-identity.feature` | Legacy and Local+ deep links both import | `@manual` | `LocalPlusIdentityTest#deepLinkSchemesAreCompatible`；Manifest 检查；真机三 scheme |
| `privacy-gate.feature` | Staged private content is blocked | `@script:scripts/privacy-gate-selftest.ps1`, `.sh` | staged fixture，退出码 1 |
| `privacy-gate.feature` | Clean staged content passes | 同上 | clean fixture，退出码 0 |
| `privacy-gate.feature` | Unknown or upstream push target is blocked | `@script:scripts/check-remote-visibility.ps1` | 未知远端/离线/上游 URL 拒绝 |
| `privacy-gate.feature` | Public pushes are limited to release refs | `@script:.githooks/pre-push` | 公开库仅允许 fast-forward `main`/`squash-release` 与新建 `v*` tag；私有 origin 保持原策略 |
| `privacy-gate.feature` | Upstream is always read-only | 同上 | upstream URL fixture，拒绝 |
| `privacy-gate.feature` | A non-ASCII filename is checked after decoding | `@script:scripts/privacy-gate-selftest.ps1`, `.sh` | 中文文件名 fixture，退出码 1 |
| `privacy-gate.feature` | A public URL is allowed only on its listed path | 同上 | allow-list fixture，README 放行、其他路径拒绝 |
| `privacy-gate.feature` | Strict release scan rejects real local file names | 同上 | strict fixture，真实路径/相机名/数据文件退出码 1 |
| `local-shelf.feature` | The local library is a fixed bookshelf tab | `@unit:io.legado.app.localplus.localshelf.LocalShelfGroupTest` | `LocalShelfGroupTest#injectsAfterAllGroup` |
| `local-shelf.feature` | A persisted local tab falls back to "全部" | `@unit:io.legado.app.localplus.localshelf.LocalShelfGroupTest` | `LocalShelfGroupTest#selectedIndexFallsBackToAllWhenPersistedGroupIsGone` |
| `local-shelf.feature` | The local library uses the bookshelf layout | `@manual` | 真机检查标签位置、网格/列表参数与封面宽度 |
| `local-shelf.feature` | Local file rows show useful metadata | `@manual` | 真机检查列表的路径/大小/时间/进度与网格信息卡，封面宽度设置生效 |
| `local-shelf.feature` | The local library more menu offers layout settings | `@manual` | 真机检查 more 菜单的「布局设置」「日志」，布局页只含本地书库用到的项 |
| `local-shelf.feature` | The local library explains its mechanics | `@manual` | 空状态默认展开、帮助弹层默认收起、四条说明可读 |
| `local-shelf.feature` | Removing from the shelf keeps the local library entry | `@manual` | 真机移出书架后检查索引、文件与阅读进度 |
| `local-shelf.feature` | Removing from the local library asks before deleting progress | `@manual` | 真机确认框、索引/书架记录与原文件 |
| `local-shelf.feature` | Unopened entries do not offer "移出书架" | `@manual` | 真机长按未打开条目检查动作面板 |
| `local-shelf.feature` | A recursive source indexes the whole tree | `@unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest` | `LocalScanPlannerTest#recursiveSourceKeepsNestedChildren` |
| `local-shelf.feature` | A non-recursive source indexes only direct children | `@unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest` | `LocalScanPlannerTest#nonRecursiveSourceOnlySeesDirectChildren` |
| `local-shelf.feature` | A missing file becomes absent instead of being deleted | `@unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest` | `LocalScanPlannerTest#missingFileBecomesAbsent` |
| `local-shelf.feature` | An emptied folder needs two empty scans before its rows become absent | `@unit:io.legado.app.localplus.localshelf.LocalShelfScanPolicyTest` | `LocalShelfScanPolicyTest#first empty listing keeps the index as suspicious`, `#second empty listing confirms the deletion`, `#revoked permission always keeps the index` |
| `local-shelf.feature` | A failed listing preserves the snapshot | `@unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest` | `LocalScanPlannerTest#failedListingDoesNotPlanDeletes` |
| `local-shelf.feature` | Books view lists books and folders | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest` | `LocalShelfSqlBuilderTest#booksViewIncludesFoldersFirst` |
| `local-shelf.feature` | Large results are paged | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest` | `LocalShelfSqlBuilderTest#pageTwoOffsetsByPageSize` |
| `local-shelf.feature` | The index persists and pages stable | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#pagesAreStableAndDistinct` |
| `local-shelf.feature` | A scan refresh keeps the loaded page | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfRefreshPolicyTest` | `LocalShelfRefreshPolicyTest#unchangedSpecKeepsLoadedPages`, `#changedPathResetsToTheFirstPage` |
| `local-shelf.feature` | Switching folders during a scan is silent | `@manual` | 真机扫描中来回切目录，确认无协程取消 toast |
| `local-shelf.feature` | Adding a SAF folder and opening a book | `@manual` | 真机 SAF 选择、根目录快速出现、EPUB 打开 |
| `local-shelf.feature` | Revoked permission does not empty the shelf | `@manual` | 真机撤销权限后重扫 |
| `local-shelf.feature` | Changing a source folder keeps indexed books | `@manual` | 真机更换源目录后检查相对路径与阅读进度 |
| `local-shelf.feature` | Removing a source never deletes files | `@manual` | 真机移除源后检查文件仍在 |
| `local-shelf.feature` | A renamed file keeps its index identity | `@unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest` | `LocalScanPlannerTest#renamedFileKeepsIdentityInsteadOfMissingAndNew`, `#renamePairsAreOneToOne` |
| `local-shelf.feature` | A different file is not mistaken for a rename | `@unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest` | `LocalScanPlannerTest#differentSignatureIsNotTreatedAsRename`, `#directoriesAreNeverPairedAsFileRenames` |
| `local-shelf.feature` | Providers without modified time never pair renames | `@unit:io.legado.app.localplus.localshelf.domain.LocalScanPlannerTest` | `LocalScanPlannerTest#missingModifiedTimeDisablesRenamePairing` |
| `local-shelf.feature` | Missing rows are opt-in | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest` | `LocalShelfSqlBuilderTest#missingRowsAreHiddenByDefaultAndVisibleOnDemand` |
| `local-shelf.feature` | Missing rows are listed only when requested | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#includeMissingListsAbsentRows` |
| `local-shelf.feature` | Cleaning missing entries never touches present rows | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#cleanupDeletesOnlyAbsentRows` |
| `local-shelf.feature` | Removing one index entry leaves the rest | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#deleteByPathRemovesOnlyThatRow` |
| `local-shelf.feature` | Renaming a row in place keeps its book link | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#renameKeepsRowIdAndBookUrl` |
| `local-shelf.feature` | Relinking a missing book keeps reading progress | `@manual` | 真机移动文件后重新定位并检查进度 |
| `local-shelf.feature` | Relinking refuses files outside the source | `@manual` | 真机选源外文件被拒绝 |
| `local-shelf.feature` | Cleaning missing entries does not delete files | `@manual` | 真机删除文件后清理索引 |
| `local-shelf.feature` | An interrupted scan resumes only unfinished directories | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfScanQueueDaoTest` | `LocalShelfScanQueueDaoTest#resumableListExcludesFinishedDirsAndOrdersShallowFirst` |
| `local-shelf.feature` | Finished directories are never downgraded | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfScanQueueDaoTest` | `LocalShelfScanQueueDaoTest#enqueueDoesNotDowngradeAnAlreadyDoneDir` |
| `local-shelf.feature` | A source is queued at most once | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfScanRequestsTest` | `LocalShelfScanRequestsTest#duplicateRequestsAreDroppedUntilTheSourceFinishes` |
| `local-shelf.feature` | ETA is withheld until there are enough samples | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfScanEtaTest` | `LocalShelfScanEtaTest#noEstimateBeforeEnoughSamples`, `#extrapolatesLinearlyFromTheAverageDirectoryCost` |
| `local-shelf.feature` | Killing the app mid-scan resumes from the queue | `@manual` | 真机大目录扫描中杀进程后重进 |
| `local-shelf.feature` | Pausing a scan keeps written rows | `@manual` | 真机暂停/继续扫描 |
| `local-shelf.feature` | Scan all sources queues each source once | `@manual` | 真机两个源执行「扫描全部源」 |
| `local-shelf.feature` | Opening a folder never leaves a phantom scan running | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfScannerLazySyncTest` | `LocalShelfScannerLazySyncTest#lazyDirectorySyncNeverPublishesRunningScan` |
| `local-shelf.feature` | Local shelf errors use localized messages | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfErrorTextTest` | `LocalShelfErrorTextTest#everyDeclaredCodeHasALocalizedMessage`, `#unknownValuesFallBackToNull` |
| `local-shelf.feature` | English locale shows no Chinese local shelf text | `@manual` | 英文系统下扫描、重复添加源、重新定位，检查 toast 与源错误文案 |
| `local-shelf.feature` | Add to shelf is only offered for unopened book-like entries | `@unit:io.legado.app.localplus.localshelf.LocalShelfActionsTest` | `LocalShelfActionsTest#addToShelfOnlyForUnopenedBookLikeEntries` |
| `local-shelf.feature` | Adding to the shelf does not open the reader | `@manual` | 真机长按「加入书架」，检查 toast、「全部」出现、不跳阅读器、重复加入进度不变 |
| `local-shelf.feature` | A multi-book archive lists only readable book entries | `@unit:io.legado.app.localplus.localshelf.domain.LocalArchiveEntriesTest` | `LocalArchiveEntriesTest#keepsOnlyBookFilesIncludingNestedPaths`, `#dropsDuplicatesAndKeepsStableOrder` |
| `local-shelf.feature` | Choosing a book inside a multi-book archive | `@manual` | 真机多书 ZIP 点开，检查选择弹层、仅打开选中项、原压缩包不变 |
| `local-shelf.feature` | A manga archive still opens without a chooser | `@manual` | 真机 CBZ 图片压缩包直接打开，确认不弹选择器也不报错 |
| `local-shelf.feature` | Adding a chosen archive entry without opening the reader | `@manual` | 真机多书 ZIP 长按加入书架并选书；未设保存位置时检查错误提示 |
| `local-shelf.feature` | A flat image folder becomes a manga book | `@unit:io.legado.app.localplus.localshelf.domain.LocalMangaDirDetectorTest` | `LocalMangaDirDetectorTest#flatImageFolderIsManga` |
| `local-shelf.feature` | Chapter folders are not separate manga books | `@unit:io.legado.app.localplus.localshelf.domain.LocalMangaDirDetectorTest` | `LocalMangaDirDetectorTest#chapterFoldersAndNestedMangaAreNotManga`, `#anAlreadyOpenedFileIsNotReclassified` |
| `local-shelf.feature` | Folders view includes manga folders | `@unit:io.legado.app.localplus.localshelf.domain.LocalShelfSqlBuilderTest` | `LocalShelfSqlBuilderTest#dirsViewIncludesMangaDirs` |
| `local-shelf.feature` | A manga folder appears as a book and a folder | `@manual` | 真机扫描图片目录，检查书籍视图/文件夹视图角标与无障碍标签 |
| `local-shelf.feature` | Cancelling the folder picker drops the pending relink | `@unit:io.legado.app.localplus.localshelf.LocalShelfPickerTargetTest` | `LocalShelfPickerTargetTest#cancelledRelinkDoesNotBecomeAdd`, `#pendingRelinkWithUriRelinksThatSource` |
| `local-shelf.feature` | Opening an already materialized book reuses it | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfMaterializedBookTest` | `LocalShelfMaterializedBookTest#reusesOnlyWhenBookExistsAndFileIsResolvable` |
| `local-shelf.feature` | The pending open book survives page disposal | `@unit:io.legado.app.localplus.localshelf.LocalShelfOpenStateTest` | `LocalShelfOpenStateTest#pendingOpenSurvivesWithoutACollector`, `#acknowledgeClearsThePendingBook` |
| `local-shelf.feature` | Repeated add-to-shelf taps run once | `@unit:io.legado.app.localplus.localshelf.LocalShelfActionGateTest` | `LocalShelfActionGateTest#sameKeyRunsOnceUntilFinished` |
| `local-shelf.feature` | Local tab search does not swallow the bookshelf search | `@unit:io.legado.app.ui.main.bookshelf.BookshelfSearchHandoffTest` | `BookshelfSearchHandoffTest#enteringLocalShelfKeepsNormalSearchAndClearsIt`, `#leavingLocalShelfRestoresTheSavedNormalSearch` |
| `local-shelf.feature` | The virtual local tab is not preloaded as a book group | `@unit:io.legado.app.ui.main.bookshelf.BookshelfCoverPreloadTest` | `BookshelfCoverPreloadTest#preload_skipsTheVirtualLocalShelfGroup` |
| `local-shelf.feature` | Traditional Chinese locales keep every local shelf string | `@script:scripts/check-localplus-strings.ps1` | 四语言 key 集合校验，缺失时退出 1 |
| `txt-smart-toc.feature` | UTF-16 sampling starts on code unit boundaries | `@unit:io.legado.app.localplus.toc.TxtTocSamplerTest` | `TxtTocSamplerTest#utf16le windows start on code unit boundaries`, `#utf16be windows start on code unit boundaries` |
| `txt-smart-toc.feature` | A modified file does not overwrite the user TOC rule | `@unit:io.legado.app.localplus.toc.TxtTocApplyPolicyTest` | `TxtTocApplyPolicyTest#user rule survives a modified file and a confident detection` |
| `txt-smart-toc.feature` | A blank TOC rule accepts a confident detection | `@unit:io.legado.app.localplus.toc.TxtTocApplyPolicyTest` | `TxtTocApplyPolicyTest#blank rule auto applies a confident detection with its volume rule` |
| `txt-smart-toc.feature` | A BOM cannot disguise binary content | `@unit:io.legado.app.help.book.text.TextFileProbeTest` | `TextFileProbeTest#bom does not rescue random binary data`, `#bom with only control characters is rejected` |
| `txt-smart-toc.feature` | Bytes that no supported encoding can decode are rejected | `@unit:io.legado.app.help.book.text.TextFileProbeTest` | `TextFileProbeTest#undecodable bytes are rejected as unknown`, `#binary and encrypted kinds are rejected as text` |
| `txt-smart-toc.feature` | A short read still detects the UTF-8 BOM | `@unit:io.legado.app.help.book.text.TxtBomTest` | `TxtBomTest#prefix is read fully across short reads` |
| `txt-smart-toc.feature` | Importing two different files with the same name keeps both | `@unit:io.legado.app.ui.association.FileAssociationUniqueNameTest` | `FileAssociationUniqueNameTest#appends a sequence before the extension` |
| `txt-smart-toc.feature` | Reading a content URI does not truncate the file | `@manual` | 真机/Provider 短读验证；代码改为 `InputStream.readBytes()` |
| `reader-actions.feature` | A random-jump landing is consumed only once | `@unit:io.legado.app.model.ReadLandingGateTest` | `ReadLandingGateTest#same route token is applied only once` |
| `reader-actions.feature` | A new random jump still applies to the same book | `@unit:io.legado.app.model.ReadLandingGateTest` | `ReadLandingGateTest#a new random jump applies even to the same book` |
| `reader-actions.feature` | Process restoration does not replay an old landing | `@manual` | 真机随机跳转后杀进程恢复，检查进度不被拉回 |
| `reader-actions.feature` | Deleting the book being read aloud stops playback | `@unit:io.legado.app.ui.book.read.ReadBookShelfActionsTest` | `ReadBookShelfActionsTest#deleting the book being read aloud stops it` |
| `reader-actions.feature` | Random roam keeps the shelf action on non-text books | `@unit:io.legado.app.ui.book.read.ReadMenuActionDefsTest` | `ReadMenuActionDefsTest#random roam stays available for every book type`, `#in-book random is only available for text books` |
| `reader-actions.feature` | Reader entry carries the random-roam source | `@unit:io.legado.app.ui.main.BookOpenRouteTest` | `BookOpenRouteTest#本地书库入口把随机范围带进文本阅读路由`, `#普通书架入口默认使用书架随机范围` |
| `reader-actions.feature` | Local roam candidates stay text-only | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#randomCandidatesOnlyIncludePresentTextBooksFromEnabledSources` |
| `reader-actions.feature` | Local roam backfills chapters for unopened books | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfRandomRoamGatewayTest` | `LocalShelfRandomRoamGatewayTest#localBookWithoutPersistedChaptersNeedsBackfill`, `#onlineBookWithoutPersistedChaptersIsNotParsed` |
| `reader-actions.feature` | Random roam pad keeps required actions and default order | `@unit:io.legado.app.feature.reader.core.random.RandomRoamPadLayoutTest` | `RandomRoamPadLayoutTest#default layout keeps the requested order and fills the last slot`, `#required actions cannot be cleared`, `#the last random action cannot be cleared` |
| `reader-actions.feature` | Random roam pad migrates the manual collapse action | `@unit:io.legado.app.feature.reader.core.random.RandomRoamPadLayoutTest` | `RandomRoamPadLayoutTest#old layout fills an empty last slot with manual collapse`, `#versioned layout keeps a cleared manual collapse slot`, `#old layout with an occupied last slot is not changed` |
| `reader-actions.feature` | Random roam scope survives process restoration | `@unit:io.legado.app.feature.reader.core.random.RandomRoamScopeCodecTest` | `RandomRoamScopeCodecTest#directory scope keeps source path recursion and display path` |
| `reader-actions.feature` | Local roam folder scope follows recursion | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#randomCandidatesRespectDirectoryRecursion` |
| `reader-actions.feature` | Random roam traverses its queue in a loop | `@unit:io.legado.app.feature.reader.core.random.RandomRoamHistoryTest` | `RandomRoamHistoryTest#previous wraps from the oldest to the newest`, `#next wraps from the newest to the oldest`, `#push from an older cursor keeps the newer entries` |
| `reader-actions.feature` | Local roam candidates exclude books already on the shelf | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#randomCandidatesExcludeAlreadyShelfBookUrlsButKeepUnmaterializedRows`, `#countCanSubtractExcludedBookUrlsFromTotal` |
| `reader-actions.feature` | Combined roam weights only deduplicated pools | `@unit:io.legado.app.ui.book.read.ReadRandomDelegateTest` | `ReadRandomDelegateTest#local bucket wins only inside its weighted slice`, `#empty local pool always picks the shelf bucket` |
| `reader-actions.feature` | Captured folder scope stays fixed while roaming | `@unit:io.legado.app.ui.book.read.RandomRoamScopeOptionsTest` | `RandomRoamScopeOptionsTest#captured folder stays selected after the current book moves into a subfolder`, `#recursion must match the active folder scope` |
| `reader-actions.feature` | Manual roam scope resets after leaving the reader | `@unit:io.legado.app.ui.book.read.RandomRoamSessionTest` | `RandomRoamSessionTest#reader exit clears manual scope so the next open reinitializes`, `#closing the panel does not clear the manual scope` |
| `reader-actions.feature` | Cross-book roam handoff keeps the target scope | `@unit:io.legado.app.ui.book.read.RandomRoamSessionTest` | `RandomRoamSessionTest#cross book roam handoff keeps the target scope`, `#open clears a pending handoff scope` |
| `reader-actions.feature` | Upgrading a saved navigation stack keeps the roam scope | `@unit:io.legado.app.ui.main.MainRouteReadBookSerializationTest` | `MainRouteReadBookSerializationTest#legacy enum name in saved route restores the reader scope`, `#directory scope round trips through the route serializer` |
| `reader-actions.feature` | A stale cross-book handoff does not reopen the pad | `@unit:io.legado.app.ui.book.read.RandomRoamSessionTest` | `RandomRoamSessionTest#stale cross book handoff is discarded instead of reopening` |
| `reader-actions.feature` | A full pad never silently drops another action | `@unit:io.legado.app.feature.reader.core.random.RandomRoamPadLayoutTest` | `RandomRoamPadLayoutTest#full pad refuses to replace a required action and drop another action` |
| `reader-actions.feature` | Random roam applies anti-occlusion when idle | `@unit:io.legado.app.feature.reader.core.random.RandomRoamPadAppearanceTest` | `RandomRoamPadAppearanceTest#fade and collapse combine on separate surfaces`, `#fade only dims the whole pad`, `#collapse without fade keeps the icon fully opaque`, `#manual preset is independent from the automatic one`, `#values are clamped to supported ranges` |
| `reader-actions.feature` | Random roam fades when idle | `@unit:io.legado.app.feature.reader.core.random.RandomRoamPadAppearanceTest` | `RandomRoamPadAppearanceTest#custom appearance round trips`, `#values are clamped to supported ranges`, `#malformed fields fall back one by one`, `#old storage without manual fields keeps the automatic collapse mode` |
| `reader-actions.feature` | Random roam fade settings persist across restarts | `@unit:io.legado.app.ui.book.read.RandomRoamSessionTest` | `RandomRoamSessionTest#pad appearance is loaded and persisted through the settings source` |
| `reader-actions.feature` | A failed original-file delete keeps the local shelf entry | `@unit:io.legado.app.domain.usecase.DeleteBooksUseCaseTest` | `DeleteBooksUseCaseTest#original delete failure keeps the local shelf index entry`, `#successful original delete still syncs the local shelf index` |
| `reader-actions.feature` | The roam pad falls back to controller chapter pages | `@unit:io.legado.app.ui.book.read.ReadSeekPageFallbackTest` | `ReadSeekPageFallbackTest#missing snapshot falls back to the controller page count`, `#stale compose position falls through to the current snapshot` |
| `reader-actions.feature` | Large exclusion sets still scan every candidate | `@unit:io.legado.app.localplus.localshelf.data.LocalShelfEntryDaoTest` | `LocalShelfEntryDaoTest#largeExclusionFallbackPagesAllCandidatesWithoutDuplicates` |
| `reader-actions.feature` | Legacy random buttons merge into one roam button | `@unit:io.legado.app.ui.book.read.ReadButtonConfigMigrationTest` | `ReadButtonConfigMigrationTest#legacy random buttons merge into one enabled roam button` |
| `reader-actions.feature` | Legacy bottom-bar settings keep the old layout | `@unit:io.legado.app.ui.book.read.ReadButtonConfigMigrationTest` | `ReadButtonConfigMigrationTest#legacy config gets inline navigation and an empty progress slot` |
| `reader-actions.feature` | Double-tapping a management choice deletes once | `@unit:io.legado.app.ui.book.read.ReadBookShelfActionGateTest` | `ReadBookShelfActionGateTest#double confirm runs only once` |
| `reader-actions.feature` | Random roam pad migrates the direct block action | `@unit:io.legado.app.feature.reader.core.random.RandomRoamPadLayoutTest` | `RandomRoamPadLayoutTest#old layout fills an empty last slot with manual collapse`, `#old layout with an occupied last slot is not changed`, `#versioned layout keeps a cleared manual collapse slot` |
| `reader-actions.feature` | Random roam collapsed icon leaves reading gestures alone | `@manual` | 真机：浮窗收缩成图标后，点击或滚动图标旁边的正文仍由阅读页接收；点图标展开，长按可拖动 |
| `reader-actions.feature` | Random roam anti-occlusion settings persist across restarts | `@unit:io.legado.app.ui.book.read.RandomRoamSessionTest` | `RandomRoamSessionTest#pad appearance is loaded and persisted through the settings source`, `#pad layout is persisted through the settings source` |

## 规则

- 每个 scenario 至少一个 `@unit:`、`@script:` 或 `@manual:` 标签；
- `@unit:` 后写完整类名；
- `@script:` 后写仓库内脚本路径；
- `scripts/check-feature-map.ps1` 校验标签存在、脚本/测试文件存在；
- `@manual` 场景必须在 spec 中写明验证步骤；
- 不允许引用不存在的测试。

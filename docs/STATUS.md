# STATUS

最終更新: 2026-12-11(エージェント。Phase 4q は完了し、人の指示で main にマージ済み。次は Phase 4 の項目から、使ってみて不足を感じたものに着手する)

## 現在地

- フェーズ: Phase 4q(モバイル回線で未キャッシュ時にフィード内容を表示する設定)は完了(2026-12-11)。人の指示によりエージェントが `phase/4q` を `main` に fast-forward マージして `origin/main` へプッシュ済み(`main` と `phase/4q` は `2a2df6b50` で一致)。この STATUS の締めのコミットだけが、マージの後に `phase/4q` に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ `phase/4q` は `phase/4p` 先頭 `01239d86e` から作成。計画は `docs/PLAN.md`「Phase 4q」
  - 実装:
    - `shared/.../contentprefetch/ContentPrefetchGate.kt` / `androidApp/.../datause/DataUsePrefs.kt` / `DataUseSetup.kt` / `DataUseSettingsSection.kt`: 「設定 → 読み方 → 通信量」に「モバイル回線で未キャッシュならフィードの内容を表示」(既定オン)を追加し、`ContentPrefetchGate.preferFeedContentWhenUncached()` が設定オンかつモバイル回線(またはデバッグのモバイル検証スイッチオン)のとき `true` を返すようにした
    - `shared/.../presentation/ReaderModeViewModel.kt`: 記事の開き方が Web リーダー(`ShownContentSource.WEB`)でも、ローカル本文キャッシュ(`.html`)がなく `preferFeedContentWhenUncached() == true` のときは Web 取得せずフィードの内容を表示(`shownContentSource = FEED`、`canToggleContentSource = true`、ログ `ReaderMobileFallback: ...`)。ローカルキャッシュがある記事はキャッシュ済みリーダー本文を表示し、フィード内容が空の記事は白画面を避けて Web 取得へフォールバック。ツールバーの手動切替(`toggleContentSource`)時は明示操作として Web 取得を実行。3スロットスワイプの隣記事先読み(`loadNeighborWebOrFallback`)でも未キャッシュ＋モバイル時は Web 通信ゼロで隣記事のフィード内容を事前準備する
  - テスト・ビルド:
    - `ReaderPagerWindowTest` に 2 件追加(モバイル未キャッシュ時に Web 取得せずフィード内容を表示・キャッシュ済み記事はリーダー本文表示・隣記事も Web 通信ゼロでフィード内容先読み・手動切替時は Web 取得、およびフィード内容が空なら Web 取得へフォールバック)。`:shared:jvmTest`(`ReaderPagerWindowTest` / `ReaderModeViewModelTest`)、`:androidApp:testFdroidDebugUnitTest`、`:androidApp:assembleFdroidDebug` がすべて通過
  - 実機(2026-12-11 18:16、Fold8。adb で導入・起動・crash バッファ確認):
    - デバッグ APK 導入と起動成功、crash バッファは空(画面ロック中のため、設定スイッチの見た目とモバイル回線／検証スイッチでの実動作は人へ確認依頼)
- フェーズ: Phase 4p(同期・先読みの進捗詳細表示＋オフラインコピー削除後の再取得対応)は完了(2026-12-11)。人の指示によりエージェントが `phase/4p` を `main` に fast-forward マージして `origin/main` へプッシュ済み(`main` と `phase/4p` は `be43e3d14` で一致)。この STATUS の締めのコミットだけが、マージの後に `phase/4p` に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ `phase/4p` は `phase/4o` 先頭 `351ccb415` から作成。計画は `docs/PLAN.md`「Phase 4p」
  - 実装:
    - `core/.../FeedUpdateStatus.kt`: `SyncProgressStage` enum(接続中 / フィード一覧 / RSS フィード / FreshRSS 記事 / ブックマーク / 既読・未読同期 / 重複確認 / 本文・画像先読み / 未読画像バックフィル / 自動掃除)を追加し、`InProgressFeedUpdateStatus` へ対象名・取得記事数・新規キャッシュ画像枚数・記事内画像進捗(`currentAssetDone`/`currentAssetTotal`)・画像キャッシュ有無を追加。また `PullToRefreshBox` や `NewArticlesPill` と干渉しないよう、バックグラウンド先読み専用の `BackgroundPrefetchStatus`(`Idle` / `Running`) を分離して定義
    - `feedSync/greader/.../GReaderRepository.kt`: `sync(onProgress)` からフィード一覧取得・記事ページ/チャンク取得・ブックマーク取得・未読/既読同期(未読件数)の各ステップを進捗通知
    - `database/.../FeedItem.sq` / `DatabaseHelper.kt` / `shared/.../contentprefetch/OfflineAssetCache.kt` / `androidApp/.../datause/AndroidOfflineAssetCache.kt`: `PrefetchAssetInfo` に `title` を追加し、`cacheArticleImages` が新規キャッシュ画像枚数を返しつつ 1 枚ごとの進捗コールバック(`processed/total`)を通知するように変更
    - `shared/.../contentprefetch/ContentPrefetcher.kt` / `ContentPrefetchRepository.kt` / `ContentPrefetchRepositoryImpl.kt` / `HomeViewModel.kt` / `Koin.kt`: 同期中の即時先読み(最大 15 件)の件数(`done/total`)・記事タイトル・記事内画像進捗(`画像 m/k`)・累計画像枚数をリアルタイム通知し、バックグラウンド先読み(残りキュー・未読バックフィル)の進捗を `backgroundStatus: StateFlow<BackgroundPrefetchStatus>` で公開(完了・中断時は必ず `Idle` へ復帰)
    - `shared/.../feed/ReadArticleCleaner.kt` / `FeedFetcherRepository.kt`: GReader / Feedbin / RSS の全同期経路で各段階と `n/total` 件数・フィード名・先読み・自動掃除(`cleaned/total`)の進捗を `InProgressFeedUpdateStatus` として発行し、`SyncProgress: ...` ログを出力
    - `shared/.../feed/FeedStateRepository.kt`: 起動時のローカル一覧読み込み(`getFeeds()`)が、裏で進行中の同期ステータスを `FinishedFeedUpdateStatus` で上書きしてしまう既存不具合を修正(実機確認で発見)
    - `androidApp/.../home/FeedRefreshPill.kt` / `AndroidHomeScreenContent.kt` / `HomeScreen.android.kt` / `HomeDisplayState.kt`: 同期ピルの横幅上限を `640.dp`(狭い画面では左右 8dp 余白以外の全幅)に広げ、2行目の補足を最大 2 行まで表示して省略を極力回避。Tailscale 起動中表示、各工程と `n/total` 件数(記事内画像 `画像 m/k`・自動掃除 `n/total` 含む)、分母確定時の確定型 `CircularProgressIndicator`(記事内画像の小刻みな進みも滑らかに反映)、同期完了後のバックグラウンド先読み進捗表示に対応
    - `database/.../FeedItem.sq` / `DatabaseHelper.kt` / `shared/.../SyncAndStorageSettingsViewModel.kt` / `Koin.kt`: 「オフライン用のコピーを削除」時に実行中の先読みをキャンセルし、ファイル・画像キャッシュ削除にあわせて未読・ブックマーク記事の `content_fetched` を `0` にリセットして次の同期でリーダー本文と画像を再取得できるように修正
  - テスト・ビルド:
    - `FeedRefreshPillTest` 6件、`OfflineAssetPrefetchTest` 1件、`FeedStateRepositoryTest` 1件、`SyncAndStorageSettingsViewModelTest` 1件(未読・ブックマーク記事のみ `content_fetched=0` へリセット＋先読みキャンセル)を追加。`:shared:jvmTest`(全件)、`:feedSync:greader:jvmTest`、`:androidApp:testFdroidDebugUnitTest`、`:androidApp:assembleFdroidDebug` がすべて通過
  - 実機(2026-12-11 17:05・17:21、Fold8。adb で導入・起動同期ログ・スクリーンショット):
    - 起動直後の同期中に上部ピルに `Tailscale に接続中...` が表示され、直下の記事カードとも重ならず余白が保たれていることをスクリーンショットで確認
    - 横幅拡張＋画像 `m/k`・掃除 `n/total` 反映版を導入し、起動同期ログで `FETCHING_SOURCES` → `FETCHING_ARTICLES` → `FETCHING_STARRED` → `SYNCING_STATUS (items=896)` → `CHECKING_DUPLICATES` → `CLEANING_UP` → `FINISHED` の一連の遷移を確認。crash バッファは空(画面ロック中のため横幅拡張後の見た目は人へ確認依頼)
- フェーズ: Phase 4o(既読記事と記事キャッシュの自動掃除)は完了(2026-12-01)。人の指示によりエージェントが `phase/4o` を `main` に fast-forward マージして `origin/main` へプッシュ済み(`main` と `phase/4o` は `caa613d02` で一致)。この STATUS の締めのコミットだけが、マージの後に `phase/4o` に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ `phase/4o` は `phase/4n` 先頭 `ccef9bc22` から作成。計画は `docs/PLAN.md`「Phase 4o」
  - 実装:
    - `database/.../migrations/38.sqm` / `FeedItem.sq` / `DatabaseHelper.kt`: `feed_item` に `read_at INTEGER` カラムと複合インデックス `idx_feed_item_read_at(is_read, is_bookmarked, read_at)` を追加。移行時に既存の既読記事へ現在時刻を設定し、移行直後に誤削除されないようにした。手動・一括・同期(`updateReadStatusFromFeedItemStatus`)のすべての既読化で `COALESCE(read_at, now)` により初回既読時刻を保持し、未読へ戻すと `NULL` に戻す。期限切れ既読記事の抽出(`selectExpiredReadItems`: `is_read=1`, `is_bookmarked=0`, `read_at < threshold`, `read_status_pending_action` に無い記事)と tombstone 記録付き削除(`deleteExpiredReadItems`)を追加
    - `androidApp/.../datause/DiskImageLruStore.kt` / `AndroidOfflineAssetCache.kt` / `shared/.../contentprefetch/OfflineAssetCache.kt`: URL 単位でのキャッシュ削除(`delete` / `deleteAll` / `removeArticleAssets`)を追加し、`reader_images/`・Coil ディスクキャッシュ・バックフィル記録を記事単位で削除できるようにした
    - `shared/.../feeditem/FeedItemContentFileHandler.kt` / `JvmFeedItemContentFileHandler.kt`: DB に存在しない記事 ID の `.html` / `.raw.html` を掃除する `deleteOrphanContent(validFeedItemIds)`(ステージング中ファイルは保護)を追加
    - `shared/.../feed/ReadArticleCleaner.kt` / `FeedFetcherRepository.kt` / `Koin.kt`: 同期完了後に自動実行し、期限切れ既読記事の `.html` / `.raw.html` / 記事本文 / `image_url` から画像 URL を抽出して他記事と共有されていない画像を削除、記事ファイル・DB 行(tombstone 記録付き)・`files/articles/` の孤立ファイルをまとめて掃除し、`ReadCleanup: ...` をログ出力。既存の `cleanOldFeeds` からも記事ファイル削除を呼ぶようにした
    - `shared/.../data/SettingsRepository.kt` / `SyncAndStorageSettingsViewModel.kt` / `SyncAndStorageState.kt` / `androidApp/.../settings/syncstorage/SyncAndStorageScreen.kt` / `SyncAndStorageScreenContent.kt`: 「同期とストレージ」に「既読記事とキャッシュの自動削除」(既定 7 日、0 でオフ)を追加。タップするとプリセット(`オフ / 1日 / 3日 / 7日 / 14日 / 30日`)＋任意の日数入力(`0〜365日`)のダイアログが開く。同画面の「画像のキャッシュを消去」でも `reader_images/` をあわせて削除するよう修正
  - テスト・ビルド:
    - `ReadArticleCleanerTest` 3件(`read_at` の記録・同期時保持・未読時クリア、期限切れ既読と `.html`/`.raw.html`/非共有画像/孤立ファイルの削除・未読/ブックマーク/同期待ち保護・再同期 tombstone ブロック、0 日設定時スキップ)、`DiskImageLruStoreTest` 1件(`deleteAll`)、`JvmFeedItemContentFileHandlerTest` 1件(`deleteOrphanContent`)を追加。`:database:verifyCommonMainFeedFlowDBMigration`、`:shared:jvmTest`(全件)、`:androidApp:testFdroidDebugUnitTest`、`:androidApp:assembleFdroidDebug` がすべて通過
  - 実機(2026-12-01 22:21〜22:30、Fold8。adb で導入・DB 確認・同期ログ・設定画面スクリーンショット):
    - 既存 DB からのマイグレーション `37 -> 38` (`PRAGMA user_version = 39`)がエラーなく完了。未読 985 件は `read_at = NULL`、既存の既読 2,093 件＋ブックマーク済み既読 1 件はすべて `read_at` が付与され、移行直後の誤削除なし
    - タイムライン引き下げ同期で `ReadCleanup: retention_days=7 deleted_articles=0 deleted_orphans=193 deleted_images=0` を確認(過去の孤立記事ファイル 193 件が自動掃除された)
    - 「設定 → 同期とストレージ」で「既読記事とキャッシュの自動削除 (`7日`)」の表示、ダイアログ(6 プリセット＋保持日数入力欄)、`14日` への変更保存と `7日` への復元をスクリーンショットで確認。crash バッファは空
- フェーズ: Phase 4n(Wi-Fi 同期時のオフライン画像・Web ページキャッシュ)は完了(2026-12-01)。人の指示によりエージェントが `phase/4n` を `main` に fast-forward マージして `origin/main` へプッシュ済み(`main` と `phase/4n` は `da86e55d4` で一致)。この STATUS の締めのコミットだけが、マージの後に `phase/4n` に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ `phase/4n` は `phase/4m` 先頭 `e42964c14` から作成。計画は `docs/PLAN.md`「Phase 4n」(人が推奨案＋先読み済み未読記事のバックフィルを承認)
  - 実装:
    - `shared/.../feeditem/FeedItemContentFileHandler.kt` / `JvmFeedItemContentFileHandler.kt`: 抽出失敗時の元ページ HTML を `files/articles/<id>.raw.html` として保存・読み込み・削除するメソッドを追加
    - `shared/.../feeditem/ArticleContentParser.kt` / `KleadArticleContentParser.kt` / `ReaderContentFetcher.kt`: 先読み時は HTML を 1 回だけ取得し、Klead 抽出成功時は本文 HTML を、抽出失敗時は元ページ HTML(`.raw.html`)を保存(`parseForPrefetch` / `fetchForPrefetch` / `fetchRawWebHtml`)
    - `shared/.../contentprefetch/OfflineAssetCache.kt` / `ContentPrefetcher.kt` / `database/.../FeedItem.sq` / `DatabaseHelper.kt`: HTML(`<img>` の `src` / `data-src` / `data-original` / `data-lazy-src` / `srcset`)と見出し画像から相対 URL 解決・重複除去付きで画像 URL を抽出し(`extractCacheableImageUrls`、1記事最大20枚)、Wi-Fi 先読み時に画像キャッシュ＋一覧サムネ(Coil)を保存。さらに WorkManager バックグラウンドで先読み済み未読記事(表示順設定 `FeedOrder` に合わせて最大 200 件)の画像と欠損 `.raw.html` を順次バックフィル
    - `androidApp/.../datause/DiskImageLruStore.kt` / `AndroidOfflineAssetCache.kt` / `DataUsePrefs.kt` / `DataUseSetup.kt` / `DataUseSettingsSection.kt` / `FeedFlowApp.kt`: `cacheDir/reader_images/` に SHA-256 キーで画像と MIME を保存する 300MB LRU キャッシュ(1画像最大 5MB、タイムアウト 10 秒)を実装。設定「通信量」に「Wi-Fi 接続時に画像と Web ページもキャッシュする」(既定オン)を追加。既存の「オフライン記事を削除」(`SyncAndStorageSettingsViewModel.clearDownloadedArticleContent`)で画像キャッシュとバックフィル記録も削除
    - `androidApp/.../readermode/ReaderCacheWebViewClient.kt` / `ReaderMedia.kt` / `ReaderModeScreen.android.kt`: リーダーモードと `FallbackWebView` に `shouldInterceptRequest` によるキャッシュ配信・未キャッシュ遮断・閲覧時キャッシュ保存を導入。`FallbackWebView` はオフラインかつ `.raw.html` がある場合にローカル描画し、無い場合も `LOAD_CACHE_ELSE_NETWORK` を設定
  - テスト・ビルド:
    - `OfflineAssetPrefetchTest` 3件(URL 抽出と相対解決・抽出失敗時の `.raw.html` と画像キャッシュ・未読バックフィルとモバイル制限)と `DiskImageLruStoreTest` 3件(保存/MIME・LRU 追い出し・全削除)を追加。`:shared:jvmTest`、`:androidApp:testFdroidDebugUnitTest`、`:androidApp:assembleFdroidDebug` がすべて通過
  - 実機(2026-12-01 21:49〜21:54、Fold8、Wi-Fi + AdGuard VPN(`VPN|WIFI`)。adb で導入・ログ・キャッシュ実ファイル・検証スイッチ確認):
    - 起動直後に `ContentPrefetchWorker` が動き、新規先読み記事(18画像)と未読バックフィル(表示順 `OLDEST_FIRST` に合わせて先頭記事から処理)が実行され、`cache/reader_images` に 1,201 画像(255MB、300MB 上限内に収まる)、`files/articles` に `.raw.html` 5 件が保存された
    - 検証用スイッチ(`debug_treat_as_mobile=true`、`block_media_on_mobile=true`)でモバイル回線扱いにして起動: バックフィルは `prefetch held: wifi_only=true kind=MOBILE` で即座に停止。リーダーモードを開くと `reader media: blocked=true local_page=true` の状態で `OfflineCache: webview served image from disk cache: https://static.zenn.studio/images/drawing/discussion.png` を確認し、未キャッシュ画像(`favicon.ico` 等)は `webview blocked uncached resource` で通信遮断。確認後に `debug_treat_as_mobile=false` へ復元済み。crash バッファは空
  - 未確認(人への確認依頼): 本物の機内モードでの画像付き記事・`.raw.html` 記事のオフライン表示と、「通信量」設定画面の新スイッチの見た目
- フェーズ: Phase 4m(リーダーモードの日時表示と記事位置表示)は完了(2026-12-01)。人の確認と指示によりエージェントが `phase/4m` を `main` に fast-forward マージして `origin/main` へプッシュ済み(`main` と `phase/4m` は `ebc535dde` で一致)。この STATUS の締めのコミットだけが、マージの後に `phase/4m` に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ `phase/4m` は `main`(`91ddf6d06`)から作成。計画は `docs/PLAN.md`「Phase 4m」(人が推奨案を承認)
  - 実装:
    - `database/.../FeedItem.sq` / `DatabaseHelper.kt`: フィルタ条件に一致する全記事数を返す `countFeedsForFilter`(`countFeedItems`)、既読化済みの読み込み済み記事数を補う `countReadInIds`(`countReadFeedItemsIn`)、記事の公開日時を引く `selectPubDate`(`getFeedItemPubDate`) を追加
    - `core/.../DateFormatter.kt` / `shared/.../DateFormatterImpl.kt` / `core/.../ReaderModeData.kt`: リーダー用の `formatDateForReader`(`yyyy/MM/dd HH:mm`、0埋め、24/12時制設定に追従) と `ReaderModeData.pubDateString` を追加
    - `shared/.../ReaderModeHtmlAndCss.kt`: タイトル(`<h1>`)のすぐ上に `<div class="__pub_date" translate="no">...</div>` を出力し、本文と同じ幅・余白で控えめなスタイル(`opacity: 0.65`, `0.85em`)を適用
    - `shared/.../FeedStateRepository.kt` / `ArticleNavigationRepository.kt` / `ReaderModeViewModel.kt` / `Koin.kt`: 読書セッション開始時に現在フィルタの正確な全件数(開いた直後に既読化した記事も含む)をスナップショットし、`articlePositionState` を公開。`ArticlePosition` を public に変更
    - `androidApp/.../ReaderModeToolbar.kt` / `ReaderModeScreen.android.kt`: 戻るボタン右の `TopAppBar` `title` に `${currentPosition}/${totalArticles}` を表示、HTML に `pubDateString` を渡す
  - テスト・ビルド:
    - `DateFormatterTest`(24/12時制・0埋め)、`ReaderModeHtmlAndCssTest`(`.__pub_date` の `translate="no"` と `<h1>` 直前の配置・null 省略)、`ReaderPagerWindowTest`(45件中40件読み込み・1件目既読化済みでも `1/45` → `2/45` かつ `pubDateString` あり)を追加。`:shared:jvmTest`(リーダー・ナビ・日付系)と `:androidApp:testFdroidDebugUnitTest`、`:androidApp:assembleFdroidDebug` がすべて通過
  - 実機(2026-12-01 21:20、Fold8 1248x1972、ダークモード。adb で導入・起動・記事1→記事2→記事1のスワイプ・画面の写し・logcat):
    - 記事1: 戻るボタン右に `1/1000`、タイトル直上に `2026/11/24 07:36`
    - 記事2(英語記事へスワイプ): 戻るボタン右が `2/1000` に更新、タイトル直上に `2026/11/24 14:00`(訳されず、直下のタイトル訳 `エージェントがVercel MCP経由で…` も正常表示)
    - 記事1へ戻るスワイプ: `1/1000` と `2026/11/24 07:36` に復帰。crash バッファは空
- フェーズ: Phase 4l(実ビューによる記事間スワイプ)は完了(2026-12-01)。人の依頼によりエージェントが `phase/4l` を `main` へ fast-forward マージして `origin/main` にプッシュ済み(`91ddf6d06` で一致)。以下は Phase 4l の記録
  - 実装:
    - `shared/.../presentation/ReaderModeViewModel.kt` / `Koin.kt`: 前・現在・次の最大3記事を並列管理する `ReaderPagerWindow` / `ReaderPageSlot` と `beginReadingSession()` / `endReadingSession()` を実装。隣記事は既読化・サイト認証を行わずに先読みし、ローカル未保存の隣記事の Web 取得は `ContentPrefetchGate.allowsPrefetch()` に従う。スワイプ・ボタン移動時はキャッシュ済み `Success` を同期昇格し、失敗状態(`ContentNotAvailable`)はキャッシュ再利用せず再試行する。ブックマーク更新もキャッシュへ反映。不要になった `ReaderNeighbors.kt` を削除
    - `androidApp/.../readermode/ReaderSwipePager.kt` / `ReaderModeScreen.android.kt`: プレビュー専用部品(`ArticlePreviewPage`、`PageText`、`ReaderPreviewText`、`arriving`)を廃止し、`key(articleId)` による最大3つの実 `ReaderMode`(`WebView`) スロット構成へ刷新。`BoxWithConstraints` + フレーム原子的ハンドオフ(`settledTargetId`)で切替時の白画面・1フレーム戻り・再読み込みを防止。各スロット独立の `WebViewNavigator` / `WebViewJsBridge` を持ち、文字サイズ・行間・フォント変更はマウント中の全ページに即時反映、`FallbackWebView` は現在ページのみマウント、`WebView` 背景色をテーマ色に統一、ツールバー開閉・`swipeTouch` は現在ページ限定
    - `androidApp/.../translation/ArticleTranslationViewModel.kt`: ページ単位のコマンドストリームと状態管理に対応。オフスクリーンでマウントされた隣記事にもキャッシュ済み本文訳と一覧のタイトル訳を事前反映(LLM 推論は現在ページ限定)
    - `androidApp/.../datause/ReaderMedia.kt`: 手動で画像読み込みを許可した記事 ID をセットで保持(`ReaderMediaBlockState`)し、全スロットへ独立適用
  - テスト・ビルド:
    - `ReaderPagerWindowTest` 4件(先読みと既読分離・キャッシュ再利用、モバイル制限時のローカル保存済み先読みと未保存記事の遅延、オフスクリーン認証の抑止、スワイプ往復でのブックマーク保持)を追加。`:shared:jvmTest` のリーダー・ナビゲーション系 211 件と `:androidApp:testFdroidDebugUnitTest` が全件通過、`:androidApp:assembleFdroidDebug` が成功
  - 実機(2026-12-01 20:58〜21:03、Fold8 閉じた画面 1248x1972、ダークモード。adb のタップ・スワイプ・画面録画・画面の写し・logcat):
    - 記事1を開いた直後(48ms 後)に記事2が裏で実ビュー描画完了し、キャッシュ済みのタイトル訳(`title shown article=0006616b4fb5edd7 from=cache`)も反映済み
    - 画面録画(`swipe_test.mp4`)のコマ確認: 記事1→記事2→記事3→記事2のドラッグ中に隣の本物の WebView(本文・訳題)が並んで動き、切替時の白画面・再読み込み(`page ready` の再発火なし)・ずれ無し
    - スクロール位置保持: 画像図解のある長文記事(LifeKeeper)を中ほどまでスクロールし、次の記事へスワイプしてすぐ戻ったところ、同じ図解の位置のまま復元された
    - ツールバーの「次の記事」ボタン(`>`)で記事切替、左端からのスワイプで一覧へ戻り `ArticleTranslation: reader closed: active=false`。crash バッファは空
  - 未確認(人への確認依頼): 開いた画面での体感、指でのスワイプとコードブロック・表の横スクロールや文字選択との区別、モバイル回線(または検証スイッチ)でのオフスクリーン画像ブロック
- 方針改定(2026-11-24、ブランチ `docs/detach-upstream`、`phase/4k` 先頭 235d38fc5 から作成)は完了。人が `docs/detach-upstream` を `main` にマージした(`main` と `docs/detach-upstream` は `ce3c5c288` で一致。エージェントが `origin` で確認)。この STATUS の締めのコミットだけが、マージの後に `docs/detach-upstream` に載っている(文書だけ。次のフェーズのブランチはここから切る)。上流とのコンフリクト回避が修正方針を狭めている点を受け、人の承認のうえで上流追従(cherry-pick 前提)の制約を廃止した。`docs/PLAN.md` と `AGENTS.md` を改定し、既存ファイル・ViewModel・UI・DB スキーマも最も素直な設計になるよう直接変更してよい方針にした(`tailnet/`・`translation/` の KMP モジュール分離は iOS 対応と保守性のため維持)。`FORK_CHANGES.md` は Phase 4k までの記録として凍結し、ローカルの `upstream` リモートを削除した。コードの変更はなし
- フェーズ: Phase 4k(Phase 4i の修正)は完了(2026-11-19)。人が phase/4k を main にマージした(main と phase/4k は 2e96c5c09 で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4k に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4k は phase/4j の先頭 12027f5dc から作成。人の指摘(2026-11-19)「プレビューの方が表示領域の横幅が小さい」(開いた画面で)
  - 原因: ページの本文とタイトルは `max-width: 700px` が文字の幅で、左右の 16px の余白はその外にある(content-box)。プレビューは余白を含めて 700dp に収めていたので、文字の幅が 668dp だった。閉じた画面では 700 に届かないので差が出なかった
  - 修正: プレビューの列の最大幅を 732dp(700 と左右の 16)にした(`ReaderSwipePager.kt`)
  - 実機(2026-11-19 23:20、開いた画面。adb のスワイプと画面の録画): 切り替わりの前後で、タイトルの折り返し(3行)と、画像の左右の端が同じ位置。ページによっては、本文の最初が画像より前にある(この記事では、ページは概要の文、画像の順。プレビューは常に画像、概要の順)ので、その下は記事によって違う
- Phase 4j は完了(2026-11-19)。人が phase/4j を main にマージした(main と phase/4j は 29b8ab523 で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4j に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4j は phase/4i の先頭 b9698b2be から作成。人の依頼(2026-11-19)で、一覧(タイムライン)での「戻る」で、すぐに HOME に戻らず、先に左のメニューを開く。もう一度の「戻る」で HOME に戻る。方式は人が選んだ推奨案(フィードやカテゴリの表示中は今のまま、先にタイムラインへ戻る)。計画は docs/PLAN.md「Phase 4j」
  - 実装: `HomeBackHandler` に、タイムラインでメニューが閉じていればメニューを開く段を足した。メニューが開いたタイムラインでは「戻る」をシステムに任せる。重なるメニューは、アプリが隠れたとき(ON_STOP)に閉じる。並ぶメニュー(開いた画面)は、隠れていれば表示し、フィードの表示中はこれまでどおりタイムラインに戻る。ログは `HomeBack: open drawer|close drawer|show timeline|drawer closed on leaving`
  - テスト: `HomeBackHandlerTest` を新しい動きに合わせて書き換えた(7 件が通る)
  - 実機(2026-11-19 23:11〜23:12、閉じた画面。adb の「戻る」キー): タイムラインで「戻る」→ `open drawer` でメニューが開いた(画面の写しで確認)。もう一度で HOME に戻り(アプリが前面から外れた)、`drawer closed on leaving`。開き直すとメニューは閉じていた。カテゴリ「IT」を表示して「戻る」を3回 → `show timeline`、`open drawer`、HOME。crash バッファは空
  - 人の確認(2026-11-19 23:13、開いた画面、指で端から払う「戻る」): 「期待どおり」。logcat は `open drawer` の後に `drawer closed on leaving` が2回の組。開いた画面でも重なるメニューの表示になっていた(並ぶメニューの経路のログは出ていない)。crash バッファは空
  - 未: 並ぶメニュー(画面が十分に広いとき)の経路は、実機では通っていない。ユニットテスト(フィードの表示中にタイムラインへ戻る)だけで確かめた
- Phase 4i は完了(2026-11-19)。人が phase/4i を main にマージした(main と phase/4i は e6cf6c2df で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4i に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4i は phase/4h の先頭 80e6ccea1 から作成。人の依頼(2026-11-19)で、Phase 4f のスワイプ(今のページだけが動く)を、隣の記事が並んで見えながら切り替わる動きに作り直す。方式は人が選んだ B-1(隣の記事はプレビュー)。計画は docs/PLAN.md「Phase 4i」
  - 実装: `androidApp/.../readermode/ReaderSwipePager.kt`(本文の部分を包み、WebView より先に指を見て、横のドラッグと決めたら取り上げる。今のページと前後の記事のプレビューを並べて動かす。離したら 22% 以上か素早く払ったときに隣へ移り、プレビューを中央に置いたまま、本物のページの読み込みが終わったら外す。4 秒で外れる安全策あり)。プレビューは `shared/.../domain/feed/ReaderNeighbors.kt`(タイトル、タイトルの訳、フィード名、日付、見出し画像、概要)。ページの中の JavaScript は、指を置いた場所が横スクロールの要素か、文字を選択中かを `swipeTouch` で知らせるだけにした。Phase 4f の、ページの中で本文を動かす処理と滑り込みの指定は外した
  - 実装中に見つけた上流の問題: 既読の記事を一覧に出さない設定では、同期などで一覧が読み込み直されると、読んだ記事と開いている記事が一覧から消え、ボタンでもスワイプでも前後に移れなくなる(21:55 の確認で、スワイプの直前にバックグラウンドの同期が動き、次の記事に移れなかった)。`ArticleNavigationRepository` で、リーダーを開いた時点の一覧の並び(読む順)を覚え、閉じるまでその並びで前後を決めるように直した。終わりの近くでは一覧の次のページを読み込んで足す。PLAN の Phase 4i に追記した
  - テスト: `ArticleNavigationRepositoryTest` に 3 件(読み込み直しで記事が消えても読む順で移れる、読む順の終わりで続きを読み込む、読む順に無い記事は一覧で決める)。リーダーの上流のテストと合わせて 83 件が通る
  - 実機(2026-11-19 21:59〜22:04、閉じた画面。adb のスワイプ、画面の録画、画面の写し): ドラッグ中、今のページと次の記事のプレビューが並んで指について動く(録画のコマで確認)。離すとプレビューが中央に収まり、約 0.2〜0.9 秒で本物のページに切り替わる。次へ2回、前へ1回で、読んだ記事に戻れた。前の記事が無い方向は、少し動いて戻る。crash バッファは空
  - プレビューの見た目を本物のページに合わせた(721489f0c。人の依頼「文字サイズだけでも本物に寄せたい」、2026-11-19 22:05〜22:13): リーダーの設定(文字の大きさ、行の高さ、タイトルの大きさ)をそのまま使い、ページの CSS px を dp として描く(端末の文字の大きさの設定 0.8 倍はページには効いていなかったので、プレビューも効かせない)。文字の間隔を 0 にした(アプリの標準の文字設定は間隔が広い)。並びと余白をページに合わせた(タイトル、タイトルの訳(左の罫線)、フィード名、画像、概要。上はツールバーの高さから 40dp を引いて 8dp を足した位置、左右は 24dp)。日付は、ページに無いので外した。画像は縦横比のまま幅いっぱい。ページの読み込み完了から 250ms 待ってプレビューを外す(タイトルの訳と、キャッシュ済みの画像がページに出るのを待つ)
    - 録画のコマで、切り替わりの前後を比べた: タイトルの大きさと折り返しの位置、本文の大きさと折り返しが一致。フィード名から下が数 px ずれる程度。画像を通信で取る記事では、切り替わった直後にページの画像が一瞬遅れて出る
  - 日本語の字形が切り替わって見える件(人の指摘、2026-11-19): 端末のフォントファイルで字の幅を測ると、Samsung の日本語フォント(SECCJK)は 0.95 em、Noto Sans CJK は 1.0 em。ページのタイトルの字の幅は約 0.955 em で、ページ(WebView)もアプリ(Compose)も同じ SECCJK で描いていた(最初に疑った「ページは Noto」は誤り)。違いの元は、プレビューだけタイトルの訳を太字にしていたこと(ページの .__ff_tr は普通の太さ)。訳を普通の太さにし、試しに作った専用フォントの指定は外した。英語の記事(Polypane)の録画で、訳の折り返し位置(「インサイト、」の後)と字形が一致。日本語のタイトル(見出しの太字)は未確認
  - 日本語のタイトルで字形が変わる件(人の指摘と依頼「専用の選択肢を追加してそれで統一する」、2026-11-19 22:30〜22:40): 端末のフォントファイルを調べると、SECCJK は普通の太さだけで、太字が無い(Noto Sans CJK は太さ 400〜900 を変えられる書体)。見出し(太さ 800)は、ページとアプリがそれぞれ普通の字を太く加工するので、字形が違って見えていた。リーダーのフォントの選択肢に「Noto Sans CJK JP」を足した(端末の /system/fonts のファイルを使い、APK には入れない。ページは CSS の `local('NotoSansCJKJP-Regular')`、アプリは同じファイルを太さを指定して読む)。プレビューもリーダーで選んだフォントで描く
    - 実機: 人が見出しと本文の両方を Noto Sans CJK JP にした。logcat に `ReaderFont: device font NotoSansCJKJP-Regular: NotoSansCJK-Regular.ttc (listed=false)`(Samsung では SystemFonts の一覧に無く、決まった場所のファイルを使う)と、ページで `ReaderFont: page device font loaded=true`。日本語タイトルの記事(Microsoft Foundry…)への切り替わりを録画し、プレビューと本物のページで、タイトルの字形、太さ、折り返しが一致。crash バッファは空
    - 残る差: 見出し画像の位置が、切り替わりの直後に数 px ずれる
  - 行間と余白(人の指摘「切り替わるタイミングで詰める」、2026-11-19 22:45〜23:00): WebView のデバッグ接続でページの各要素の位置を読み、プレビューの位置を一時的なログで読んで比べた。原因は4つ。(1) Compose は、行の高さ(タイトル 38.4)がフォントの高さ(Noto Sans CJK は 1.45 em)より小さいとき、最初と最後の行をフォントの高さに広げる(タイトルで約 9dp、サイト名で約 4dp 下にずれていた)。(2) サイト名(h4)の行の高さがページは 1.2、プレビューは本文と同じ 1.6 だった。(3) タイトルの訳の下の余白とその書き方(太字、罫線の後の 0.7em)が違った。(4) 画像の無い記事では、本文の前の 16dp がページには無い。プレビューの文字を、行数×行の高さの箱に収めて最初の行の余分を上に詰める部品(`PageText`)で描き、折り返しをブラウザと同じ単純な方式(`LineBreak.Simple`)にした
    - 実機: ページとプレビューの位置(dp)が、タイトル 104/104、サイト名 294.9/295.1、画像 335.3/335.6、タイトルの最初の行のベースライン 32.9/32.8。概要の3行の折り返しがページと同じ。切り替わりの録画で、タイトル、サイト名、本文の各行の位置が録画の1画素(約 2dp)以内で一致。crash バッファは空。タイトルの訳がある記事の切り替わりは録画で未確認(訳の書き方は CSS に合わせた)。人が指で試して「(ずれが)気にならない」(2026-11-19)
  - 人の指での確認(2026-11-19): コードブロックや表の横スクロールでは記事が移らない。文字を選択して範囲を横に広げても移らない。画面の左端から払うと一覧に戻る(Android の「戻る」)
縦のスクロール、コードブロックや表の横スクロール、文字の選択との区別の確認
- Phase 4h は完了(2026-11-19)。- Phase 4h は完了(2026-11-19)。人が phase/4h を main にマージした(main と phase/4h は 0384c8197 で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4h に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4h は phase/4g の先頭 da620d04a から作成。人の依頼(2026-11-19)で、リーダーモードでも記事のタイトルの訳を最初から出す。計画は docs/PLAN.md「Phase 4h」
  - 実装: 記事を開いたときのキャッシュだけの表示の後、タイトルのブロックに本文の訳が無ければ、一覧のタイトルの訳(`TitleTranslator.lookup`)をタイトルの下に出す。無ければその場でタイトルだけ訳す(`request`、表示中の優先度)。フィードはデータベースから引く(フォーク用の `ForkArticleFeed.sq`、`DatabaseHelper.getFeedSourceIdOf`)。設定「外国語のタイトルを日本語に翻訳する」がオフなら出さない。ログは `ArticleTranslation: title shown from=cache|translated`、出さないときは `title: nothing to show …`
  - 実機(2026-11-19 00:35〜00:36、閉じた画面): 一覧で訳題が保存済みの英語の記事(JSer.info Watch List)を検索から開くと、`title shown from=cache` で、タイトルの下に一覧と同じ訳。訳が無かった英語の記事は、開いて約 1.8 秒後に `title shown from=translated` で訳が出た。日本語の記事は `title: nothing to show`。crash バッファは空
  - 気づいた点(上流の動き): アプリの記事へのリンク(`feedflow://feed/<id>`)では、リーダーモードは開かず一覧が出た。検索の結果の一覧では、タイトルの訳は出ない(上流の検索の表示は訳題に対応していない)
- Phase 4g は完了(2026-11-19)。- Phase 4g は完了(2026-11-19)。人が phase/4g を main にマージした(main と phase/4g は eb06686de で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4g に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4g は phase/4f の先頭 f9c5a2b41 から作成。人の依頼(2026-11-19)で、一覧の日付を日本式にする。書き方は人が選んだスラッシュ式。計画は docs/PLAN.md「Phase 4g」
  - 調べたこと: 一覧の日付は上流の「日付表記」の4択(日/月、日.月、月/日、年-月-日)で決まり、どれも日付と時刻の間が「 - 」、去年以前は日/月/年の順。端末は「日/月」だった
  - 実装: `DateFormat.JAPANESE`。今日は「08:05」、今年は「11/16 15:35」、去年以前は「2025/7/8 19:30」(月と日は 0 で埋めない、時刻は既存の 24/12 時制の設定に従う)。設定「フィードのリスト」の「日付表記」に「日本式(11/16)」。アカウントの画面の「最後の同期」は、日付表記に関係なく「2026/11/16 21:33:06」の形にした
  - テスト: `DateFormatterTest` に 2 件(日本式の今日、今年、0 で埋めない日付、去年以前、12 時制。最後の同期の形)。10 件が通る
  - 実機(2026-11-19 00:25〜00:28): エージェントが adb で設定の「日付表記」を「日本式(11/16)」に切り替えた(人の依頼の範囲として)。設定のプレビューは「12/25 14:30」。一覧の日付は「11/17 16:17」「11/18 06:43」の形。FreshRSS のアカウントの画面は「最後の同期: 2026/11/19 00:25:41」。crash バッファは空。確認の後、戻るボタンでアプリを閉じた
- Phase 4f は完了(2026-11-19)。- Phase 4f は完了(2026-11-19)。人が phase/4f を main にマージした(main と phase/4f は aee67d1aa で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4f に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4f は phase/4e の先頭 4616cf28d から作成。人の依頼(2026-11-18)で、リーダーモードで左右のスワイプで前後の記事へ移れるようにする。見た目は、人が選んだ「本文が指についてきて、次のページが滑り込む」方式(A)。計画は docs/PLAN.md「Phase 4f」
  - 実装(fb1a67c1b): `shared/.../domain/ReaderSwipeScript.kt`(ページ内の JavaScript。本文(`body`)を指に合わせて動かし、離したら滑り出させて JS ブリッジ `articleSwipe` でアプリに知らせる。スワイプで開いたページは最初のコマから画面の外に置き、反対側から滑り込ませる)。テンプレートから JavaScript と CSS を1行ずつ読み込む。リーダーの画面に、ハンドラ、前後に移れるかをページへ知らせる処理(`feedflowSwipe.setAvailable`)を足した。移れなかったときは、ページをすぐ元に戻す
  - 実機(2026-11-19 00:03〜00:10、閉じた画面 1248x1972。adb のスワイプ、画面の写し、画面の録画で確認): 左へのスワイプで次の記事、右で前の記事(`ReaderSwipe: swipe next|previous available=…`)。ゆっくりのスワイプの途中で、本文が指の位置までずれている。離すと今のページが滑り出し、次のページが右から滑り込む(録画のコマで確認)。短いドラッグでは元に戻り、移らない。画面の端から始めた動きは Android の「戻る」になり、記事は移らない。一覧の最後の記事では、次へのスワイプは少し動いて戻るだけ。crash バッファは空
  - 滑り出してから次のページが出るまで、0.5 秒ほど何も無い画面になる。大半はアプリが次の記事を読み込む時間(上流の処理)。指を離した瞬間にアプリへ知らせるようにして、0.2 秒縮めた
  - 気づいた点(上流の動き): 既読の記事を一覧に出さない設定のとき、ツールバーが「前の記事がある」と表示していても、実際には前の記事が見つからず移れないことがある。スワイプでは、移れなかったときにページをすぐ元に戻すようにした
  - 人が指で試して、問題なかった(2026-11-19)。PLAN の完了条件 3 個をすべて満たした
- Phase 4e は完了(2026-11-17)。- Phase 4e は完了(2026-11-17)。人が phase/4e を main にマージした(main と phase/4e は 099e66514 で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4e に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4e は phase/4d の先頭 c0626b06f から作成。人の依頼(2026-11-17)で、同じ URL の記事が重複して入ったら、あとから入った方を自動で既読にする。計画は docs/PLAN.md「Phase 4e」(人が承認)
  - 調べたこと: 記事は FreshRSS の記事ごとの ID で保存されるので、同じ URL でもフィードが違えば別の記事になる。同期のたびに FreshRSS の未読の一覧でアプリの既読と未読を上書きするので、既読は FreshRSS にも送る必要がある。2026-11-17 時点の端末には、同じ URL の記事は 0 件(購読 7 件、記事 143 件)
  - 実装(aeb0612bb): `shared/.../domain/feed/DuplicateRead.kt`(URL の正規化と、既読にする記事の選び方。`DuplicateReadMarker` が同期の後に判定し、`FeedActionsRepository.markAsRead` で既読にする。FreshRSS への送信と、失敗したときの送り直しは上流の仕組みのまま)。FreshRSS の同期は成功したときだけ判定する。問い合わせはフォーク用の `ForkDuplicateRead.sq`。挿入の順は `rowid`、前回の判定のときの最大の `rowid` を設定に保存(`fork_duplicate_read_last_row_id`)。設定「読み方」の末尾に「重複した記事」の欄と「同じURLの記事を自動で既読にする」(既定はオン)
  - テスト: `DuplicateReadTest` 8 件(URL の正規化、残す記事の選び方、既読があるとき、同時に入ったとき、既存の記事が勝つとき、初回、重複が無いとき)。上流の同期、既読、先読みのテストを合わせて 92 件が通る
  - 実機(21:33): 起動して、一覧を引っぱって同期すると `DuplicateRead: duplicate check: articles=143 marked_read=0`。前回の最大の `rowid` として 143 が保存された。crash バッファは空
  - 重複を作っての実機の確認(21:41〜21:42、aeb0612bb。人が FreshRSS に、購読B(Engadget)の URL に `?dup=1` を付けた購読を足し、同期を2回した):
    - 1回目の同期(21:41:24): `duplicate check: articles=163 marked_read=19`。新しい購読の記事 20 件のうち、元のフィードと同じ URL の 19 件が既読になった(元の記事が未読だった 13 組は元の記事を残し、元の記事が既読だった 6 組は新しい方も既読)。送信待ち 0 件
    - 2回目の同期(21:42:32): `marked_read=13`。**不具合**: 残したはずの元の記事 13 件まで既読にした。1回目で既読にした新しい方を「どれかが既読の組」とみなしたため。FreshRSS にも既読が送られた(送信待ち 0 件)。重複した新しい方 19 件は、2回目の同期の後も既読のまま(FreshRSS 側でも既読になっていることの確認にはなった)
    - 修正(c3d77346c): 既読にできるのは、前回の判定より後に入った記事だけにした。前回までにあった記事は、既読でも未読でも触らない。全部が新しい組だけ、どれかが既読なら残りを既読、全部未読なら公開日時が古い1件を残す。初回(前回の判定が無いとき)は、すべてを新しい記事とみなす。テストを 2 件足し、10 件が通る。実機に入れて起動し、crash バッファは空
    - 誤って既読にした元の記事 13 件は、人の判断で未読に戻さない(確認用に足した購読の記事のため)
    - 追加の修正(696f0e275): 設定がオフの間も、前回の判定の位置(最大の `rowid`)を記録する。記録しないと、あとでオンにしたときに、オフの間に入った重複まで既読にするため
    - 修正後の実機確認(21:49、696f0e275。人が FreshRSS に購読A(JSer.info)の URL に `?dup=1` を付けた購読を足し、同期を2回した。元の記事 10 件はすべて未読):
      - 1回目(21:49:23): `articles=173 marked_read=10`。新しく入った 10 件だけが既読、元の 10 件は未読のまま。送信待ち 0 件
      - 2回目(21:49:54): `marked_read=0`。元の 10 件は未読、新しい 10 件は既読のまま(FreshRSS の未読の一覧で上書きされた後も同じ)
    - 設定をオフにしたとき(21:51〜21:52。人が設定をオフにし、FreshRSS に「nrsさんのフィード」の URL に `?dup=1` を付けた購読を足して同期し、設定をオンに戻してもう一度同期した):
      - オフ(21:51:40): `duplicate check skipped: disabled`。重複 20 件はすべて未読のまま入った(元の記事のうち既読の 10 件の重複も未読)。判定の位置は 193 まで記録された
      - オンに戻した後(21:52:57): `articles=193 marked_read=0`。オフの間に入った重複は既読にならなかった。crash バッファは空、送信待ち 0 件
    - PLAN の完了条件 4 個をすべて満たした。確認のために FreshRSS に足した購読は3つ(購読B の `?dup=1`、購読A の `?dup=1`、nrsさんのフィードの `?dup=1`)
- Phase 4d は完了(2026-11-17)。- Phase 4d は完了(2026-11-17)。人が phase/4d を main にマージした(main と phase/4d は db39f769d で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4d に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4d は phase/4c の先頭 d4f1b7527 から作成。人の依頼(2026-11-17)で、リーダーモードから1アクションで Notion へ記事を送るボタンを足す。方式は、人が選んだ「Notion アプリへ直接渡す」。計画は docs/PLAN.md「Phase 4d」
  - 調べたこと: 端末の Notion アプリ(パッケージ `notion.id`)は、共有されたリンクを `QuickCaptureActivity` 1つで受け取る。エージェントはこの画面を試しに開いていない(開いただけで Notion にページができる作りかどうかが分からないため)
  - 実装(903f984fc): `androidApp/.../notion/NotionShare.kt`(上流の共有ボタンと同じ内容を、宛先を Notion アプリに指定して送る。見つからないときは「Notionアプリが見つかりません」と表示し、ログは `NotionShare: sent to Notion`)。マニフェストの `queries` に `notion.id` を足した。ツールバーの「共有」の隣に「Notionに保存」(ファイルに＋のアイコン)。Notion アプリが入っていないときは出さない
  - 実機(21:20): 宛先を Notion に指定した共有の要求が `notion.id/…/QuickCaptureActivity` に解決されることを `cmd package query-activities` で確認。リーダーモードのツールバーは、ブラウザで開く、共有、Notionに保存、前の記事、次の記事、ブックマーク、archive.is で開く、文字の設定、フィードの内容の9つで、その他のメニュー(⋮)は出ない(開いた画面の幅で)。crash バッファは空
  - 人がボタンを押して、Notion に保存できた(2026-11-17)。PLAN の完了条件 3 個をすべて満たした
- Phase 4c は完了(2026-11-17)。- Phase 4c は完了(2026-11-17)。人が phase/4c を main にマージした(main と phase/4c は 9c9ed3147 で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4c に載っている(文書だけ。次のフェーズのブランチはここから切る)。ブランチ phase/4c は phase/4b の先頭 9e1aec5ed から作成。人の依頼(2026-11-17)で、リーダーモードのツールバーから「記事を読み上げる」(ヘッドホン)と「壊れた記事を報告」(虫のアイコン)を外した。計画は docs/PLAN.md「Phase 4c」
  - 人の言う「フィードバックアイコン」は、「壊れた記事を報告」(記事のリンク、アプリと OS の版を上流の開発者に送る)と判断した。人には確認していない
  - 実装: `ReaderModeFloatingToolbar.kt` で2つのボタンを並べる行だけを外した。読み上げと報告の処理(上流の ViewModel など)は残っている
  - 実機(21:12): リーダーモードのツールバーは、ブラウザで開く、共有、前の記事、次の記事、ブックマーク、archive.is で開く、文字の設定、フィードの内容の8つ。読み上げと報告は無い。ボタンが減って全部が収まり、その他のメニュー(⋮)は出なくなった。crash バッファは空
- Phase 4b は完了(2026-11-17)。- Phase 4b は完了(2026-11-17)。人が phase/4b を main にマージした(main と phase/4b は 3fb20857d で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4b に載っている(文書だけ。次のフェーズのブランチはここから切る)。以下は Phase 4b の内容と確認の記録。人の依頼(2026-11-17)で、設定などに英語が混じる件を直す。計画は docs/PLAN.md「Phase 4b」(人が承認)
  - 原因: 上流の日本語の言語ファイル(`i18n/src/commonMain/resources/locale/values-ja/strings.xml`)は、英語の 597 件のうち 198 件しか訳されていなかった。無い項目は英語で表示される
  - 実装(25a87547b): デスクトップ版だけの 58 件を除く 341 件を、エージェントが訳し、日本語のファイルの末尾に注釈付きで足した(英語のファイルの順)。用語集(`i18n/glossary/ja.tbx`)には日本語の訳語が入っていなかったので、既存の 198 件の言い回しに合わせた。既存の訳は変えていない。設定画面の名前は「見た目」「フィードとアカウント」「読み方」「同期とストレージ」「情報とサポート」
  - 機械的な確認: 日本語のファイルの未訳(デスクトップ版だけのものを除く)0 件、名前の重複 0 件、差し込み(`%s`、`%%` など)の不一致 0 件(ファイル全体)、改行(`\n`)の有無も英語と一致
  - ビルドの不具合を1つ直した: 文字列を生成する KSP の処理が言語ファイルを入力として見ておらず、言語ファイルを変えても前回の生成物が使われていた。`i18n/build.gradle.kts` で言語ファイルのフォルダを入力に登録した。1件を一時的に書き換えて生成し直されることを確かめ、元に戻した
  - 「通信量」の欄の説明文が引用していた英語の設定名を、訳した名前に直した
  - 実機(2026-11-17 21:03〜21:04): 起動して、crash バッファは空。設定の6画面(見た目、フィードとアカウント、フィードのリスト、読み方、同期とストレージ、情報とサポート)の表示文字列を uiautomator で集め、英語だけの文字列は 0 件。ドロワー(ライブラリ、並べ替えなど)も日本語。「読み方」の画面の写しで、はみ出しは無かった。ウィジェットの設定、リーダーモードのメニュー、通知の画面はまだ見ていない
  - 人が言い回しを見て、直したい点は無かった(2026-11-17)。PLAN の完了条件 5 個をすべて満たした
- Phase 4a は完了(2026-11-17)。完了条件 10 個を実機で確認し、人が phase/4a を main にマージした(main と phase/4a は cc114a42f で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/4a に載っている(文書だけ。次のフェーズのブランチはここから切る)。端末の設定は、先読みオン、「Wi-Fi のときだけ」オン、「画像と動画を読み込まない」オン、検証用のスイッチはオフ(設定ファイルで確認)。以下は Phase 4a の内容と確認の記録。人の依頼(2026-11-17)で、翻訳とは別に、オフライン表示と通信量の制御を足す。計画は docs/PLAN.md「Phase 4a」。人が計画の案を承認した
  - 調べて分かったこと: 本文の先読みは上流にすでにある(設定「読み方」の「Make offline copies when feeds refresh」、既定はオフ)。足すのは、先読みを Wi-Fi のときだけにする設定と、モバイル回線で画像と動画を読み込まない設定(リーダーモードには手動で読み込むボタン)
  - 回線の種類の判定は未確認。2026-11-17 に `dumpsys connectivity` を読んだ時点では、既定のネットワークは Wi-Fi(従量制でない)、VPN のネットワークは無く、モバイル回線のインターネット用のネットワークも無かった(携帯の2つは通話用)。AdGuard の VPN がオンのとき、モバイル回線のときの報告は、手順1で確かめる
  - 手順1(回線の種類の判定)のために、手順2の部品を先に入れた: `androidApp/.../datause/NetworkKindMonitor.kt`(既定のネットワークを監視し、変化のたびに `DataUse: default network: transports=… not_metered=… temporarily_not_metered=… validated=… active_metered=… -> WIFI|MOBILE|NONE` とログに出す)。`FeedFlowApp.kt` に1行足して起動時に始める。いまはログを出すだけで、何もこの結果に依存していない。回線を切り替えてもらう回数を減らすため、`dumpsys` ではなくアプリから見た報告を記録する形にした
    - 実機(2026-11-17 09:24): 起動して、`default network: transports=WIFI not_metered=true temporarily_not_metered=false validated=true active_metered=false -> WIFI`。crash バッファは空。このとき AdGuard がオンかオフかは未確認
    - 手順1の結果(2026-11-17 09:24〜09:30、人が回線と AdGuard を切り替え、アプリのログで記録):

      | 回線 | AdGuard | アプリから見たトランスポート | not_metered | active_metered | 判定 |
      | --- | --- | --- | --- | --- | --- |
      | Wi-Fi | オフ | WIFI | true | false | WIFI |
      | Wi-Fi | オン | VPN\|WIFI | true | false | WIFI |
      | モバイル回線 | オフ | CELLULAR | false | true | MOBILE |
      | モバイル回線 | オン | CELLULAR\|VPN | false | true | MOBILE |

    - AdGuard の VPN は、下の回線のトランスポートと従量制の扱いを引き継いで報告する。PLAN の決定(Wi-Fi か有線で、従量制でない回線を Wi-Fi とする)は、AdGuard がオンでもそのまま使える。見直しは不要
    - Wi-Fi を切った直後に約 0.2 秒「回線なし」になり、そのあと CELLULAR になる。AdGuard がオンのまま Wi-Fi に戻したときは、「回線なし」を挟まずに CELLULAR|VPN から VPN|WIFI に変わる。`temporarily_not_metered` はどの場合も false
    - 09:28:14 から 13 秒間、Wi-Fi の上に VPN が現れた(VPN|WIFI、not_metered=true)。人が AdGuard の状態を確かめたときのものと見ているが、人には確認していない
  - 手順2〜5(先読みを Wi-Fi のときだけにする)を実装した:
    - shared に `ContentPrefetchGate`(`wifiOnly()`、`allowsPrefetch()`)。`ContentPrefetcher` が各記事の取得の直前に確かめ、止められたら取得せず、待ち行列にも「未取得」にも残す(上流は取得に失敗した記事を「取得済み」にして二度と取りに行かないので、回線が無いときも止めるようにした)
    - androidApp の `DataUseSetup` が実装を渡す。設定がオンで、回線が WIFI でないとき(MOBILE と NONE)に止め、`DataUse: prefetch held: wifi_only=true kind=…` とログに出す。`ContentPrefetcher: Prefetch held: not allowed on this connection` も出る
    - 再開: 設定がオンのとき、WorkManager の条件を「従量制でない回線」にした。アプリが動いていなくても、Wi-Fi に戻ると待ち行列の処理が始まる。次の同期でも始まる。自前の回線監視からの再開は入れていない(WorkManager に任せた)
    - 設定: 「読み方」の末尾に「通信量」の欄。「本文の先読みは Wi-Fi のときだけ行う」(既定はオン、`data_use` の設定ファイル)。切り替えると待ち行列の処理を予約し直す
    - テスト: `ContentPrefetchGateTest` 3 件(閉じている間は何も取得せず全部が待ち行列に残る、開くと取得する、途中で閉じるとそこで止まる)と、上流の `ContentPrefetchRepositoryImplTest` 6 件が通る
    - 実機: ビルドを入れて起動し、crash バッファは空。記事 113 件、取得済み 0 件、待ち行列 0 件(上流の先読みの設定はまだオフ)
    - 実機での確認(2026-11-17 09:36〜09:41、c1d80cb71、AdGuard はオフ。人が回線の切替、先読みの設定のオン、同期を行った):
      - 09:36:23 モバイル回線(`-> MOBILE`)。09:37:11 同期の直後に `Found 15 items for immediate prefetch`、`DataUse: prefetch held: wifi_only=true kind=MOBILE`、`Prefetch held: not allowed on this connection`、`Queued 113 items for background prefetch`、`Enqueueing background content prefetch (unmetered only: true)`
      - この時点で、取得済み 0 件、待ち行列 113 件。`Prefetching:` の行は 0 件(記事への通信なし)。JobScheduler に、NOT_METERED を条件にした待機中のジョブが1つ
      - 09:41:05.490 Wi-Fi に戻る(`-> WIFI`)。09:41:05.507 に `ContentPrefetchWorker` が始まり、`Processing 113 queued items`。09:41:45 に `Worker result SUCCESS`
      - 終了後、取得済み 113 件、待ち行列 0 件。`Prefetched successfully` が 113 行、`Parse failed` は 0 行。保存先は `files/articles`(113 ファイル)。約 40 秒
      - 設定「通信量」の欄の見た目は、人からの報告をまだ受けていない(設定ファイルには `prefetch_wifi_only` の書き込みが無く、既定のオンで動いた)
    - 機内モード(09:43〜09:44): 09:43:02 に回線なし(`-> NONE`)。人が、開いたことのない記事を4本リーダーモードで開き、全文が表示された。ログでは、4本とも本文のブロックが収集されている(21、19、54、15 ブロック)。取得の失敗を示すログ行は 0 件、crash バッファは空。この間に翻訳は実行されていない(機内モードでの翻訳は未確認)
    - PLAN の完了条件との対応: 「機内モードで、先読み済みの記事が全文表示される」「モバイル回線での同期では本文を取得しない。待ち行列は残る」「Wi-Fi に戻ると残りが取得される」を確認した。「Wi-Fi のときだけ」がオフのときの動き、AdGuard がオンのときの先読みの動きは未確認(回線の種類の判定は AdGuard がオンでも同じと確認済み)
  - 手順6〜9(モバイル回線で画像と動画を読み込まない)を実装した(b919d3daf)。実機では、導入と起動、crash バッファが空であることまでしか確かめていない:
    - 設定: 「通信量」の欄に「モバイル回線では画像と動画を読み込まない」(既定はオフ、`block_media_on_mobile`)。止めるのは、設定がオンで回線が MOBILE のときだけ(回線なしのときは止めない)。状態が変わると `DataUse: media blocked=…` とログに出す
    - 一覧、アイコン、通知の画像: Coil のインターセプタ(`DataUseSetup.imageInterceptor`)で、止めている間はネットワークから取得しない(キャッシュにあれば表示)
    - リーダーモード: WebView の `blockNetworkLoads` と `blockNetworkImage` を両方オンにする(本文は文字列で渡すので、ネットワークに出るのは画像、動画、埋め込みだけ)。ツールバーの「画像を読み込む」を押すと、その記事だけ解除し、読み込めなかった画像、埋め込み、動画を JavaScript で読み直す。ページの再読み込みはしない。ログは `DataUse: reader media: blocked=… local_page=…` と `reader media: load requested`
    - 元のページを表示する WebView(`FallbackWebView`)では `blockNetworkImage` だけを使う
    - 画像ビューアで開いた画像は、URL を許可の一覧に入れて、どの回線でも読み込む
    - 検証用(debug ビルドだけ): 「いまの回線をモバイル回線として扱う」スイッチ。先読みの制限にも効く
    - 実機での確認(2026-11-17 14:04〜14:06、b919d3daf、Wi-Fi のまま検証用の「モバイル回線として扱う」をオン。人が設定の2つのスイッチをオンにし、エージェントが adb で一覧をスクロールし、記事を開き、ボタンを押して、画面の写しとログで確認):
      - 14:04:49 `DataUse: media blocked=true`。設定ファイルは `block_media_on_mobile=true`、`debug_treat_as_mobile=true`
      - 一覧: 画像のある記事(zenn.dev の記事など)まで進めると、Coil のログは「ディスクキャッシュから成功」4 件、「失敗(HTTP 504)」9 件、「ネットワークから成功」0 件。504 は、キャッシュだけを使う指定で OkHttp が通信せずに返す応答。画面では、取得できなかった画像の場所が空いたまま表示され、崩れは無い
      - リーダーモード: 記事を開くと `reader media: blocked=true local_page=true`。ツールバーの「翻訳」の左に「画像を読み込む」が出る。押すと `reader media: load requested`、`reader media: blocked=false local_page=true` となり、ボタンが消える。crash バッファは空
      - 画像のある記事(14:12〜14:13、人が「阮一峰的网络日志」の記事を開いた): 止めている間は、見出し「封面图」の下に画像が無く、すぐ文章が続く(画面の写し)。エージェントが adb で「画像を読み込む」を押すと、`reader media: load requested`、`blocked=false` となり、数秒後の画面の写しでは同じ場所に画像が表示され、ボタンは消えていた。ページの再読み込みは起きていない(`page ready` の行が増えていない)
      - 次の記事へ進むと(14:13:15)、`reader media: blocked=true local_page=true` が `page ready` より先に出て、また止めた状態に戻った
      - Wi-Fi(14:15、検証用のスイッチをオフ、「画像と動画を読み込まない」はオンのまま): 14:15:00 `media blocked=false`。人の報告は、記事の画像が最初から出ていて、ボタンは出ず、一覧のサムネイルも出る。Coil のログは、スイッチを切った後「ネットワークから成功」8 件、「メモリのキャッシュから成功」14 件、失敗 0 件。リーダーモードで止める指定は出ていない
      - 人も「画像を読み込む」を2回押して試している(14:14:32、14:14:43)。どちらも `blocked=false` になり、次の記事で `blocked=true` に戻っている
      - 本物のモバイル回線(14:17〜14:18、検証用のスイッチはオフ、AdGuard はオフ(トランスポートに VPN なし)。人が Wi-Fi をオフにして操作): 14:17:35 `-> MOBILE` と同時に `media blocked=true`。記事を開くと `reader media: blocked=true`、14:18:05 に人が「画像を読み込む」を押して `blocked=false`。人の報告は、画像は止まり、ボタンで表示された。Coil のログは、切替の後「メモリのキャッシュから成功」13 件だけで、ネットワークからの取得は 0 件(未保存の画像への要求は、この間は出ていない)
      - 同じ回の同期(14:17:44): 新しい記事が無く、`Found 0 items for immediate prefetch`、`Queued 0 items`。先読みの動きは、この回では確かめられていない
      - 訳文との両立(14:20、本物のモバイル回線): 訳文がキャッシュから出ている記事を2本開き(`run cachedOnly=true done=15` と `done=28`)、人が「画像を読み込む」を押した(14:20:27、14:20:51)。どちらもその後に `page ready` が出ておらず、ページは読み込み直されていない。人の報告は、訳文は残った
      - 未確認: 動画と埋め込みが止まること、元のページを表示する WebView(`FallbackWebView`)での動き
  - AdGuard がオンでの先読み(20:44〜20:46、b919d3daf。人の提案で、未取得の記事を作るために FreshRSS に購読A(JSer.info、日本語、記事 10 件)を足した):
    - 20:45:10 Wi-Fi オフ、`CELLULAR|VPN … -> MOBILE`。切替の途中で、トランスポートが `VPN` だけの報告が何度か出た(not_metered=false で MOBILE と判定。止める側に倒れるので問題なし)
    - 20:45:35 同期の直後、`Found 10 items for immediate prefetch`、`prefetch held: wifi_only=true kind=MOBILE`、`Queued 10 items`、`unmetered only: true`。`Prefetching:` は 0 行。未取得 10 件、待ち行列 10 件
    - 20:46:29.825 Wi-Fi に戻る(`VPN|WIFI … -> WIFI`)。17 ミリ秒後に `Processing 10 queued items`、20:46:35 に `Worker result SUCCESS`。10 件とも成功、未取得 0 件、待ち行列 0 件
  - 設定を2つともオフにした先読みと画像(20:49〜20:50、人が FreshRSS に購読B(Engadget、英語、記事 20 件、全件に画像)を足した。人が設定を2つともオフにし、Wi-Fi をオフにして同期した。AdGuard はオン):
    - 20:49:22 `prefetch wifi_only=false`、`unmetered only: false`
    - 20:50:11 `CELLULAR|VPN … -> MOBILE`。`media blocked` の行は出ていない(設定がオフなので止めない)
    - 20:50:21 同期の直後、`Found 15 items for immediate prefetch` で、モバイル回線のまま取得を始めた。`Prefetch held` は 0 行。20:50:26 に残り 5 件を `unmetered only: false` で予約し、すぐに処理された。20 件とも成功(20:50:21〜20:50:32)、未取得 0 件、待ち行列 0 件
    - 20:50:36 人が購読Bの記事をリーダーモードで開き、画像が最初から出て、「画像を読み込む」は出なかった(人)。Coil のログは、モバイル回線になってから「ネットワークから成功」6 件、失敗 0 件。`reader media: blocked=true` の行は出ていない
    - crash バッファは空
  - PLAN の完了条件 10 個の状況(2026-11-17 20:51 時点):
    - 確認済み: 機内モードで全文表示 / モバイル回線の同期では取得せず待ち行列に残る / Wi-Fi に戻ると取得 / モバイル回線で一覧がネットワークから画像を取得せず、キャッシュ済みは表示 / リーダーモードで画像を取得せず、ボタンを押した記事だけ表示(動画と埋め込みは未確認) / Wi-Fi では今までどおりでボタンは出ない / 画像を読み込んだ後も訳文が表示されている
      / AdGuard がオンでも同じ結果(先読みの停止と再開を確認。画像と動画の停止は AdGuard オフでだけ確認したが、判定に使う回線の種類は AdGuard のオンとオフで同じ)
      / 「先読みは Wi-Fi のときだけ」がオフならモバイル回線でも取得する / 設定が2つともオフなら今の動きと変わらない
    - 10 個すべて確認した。確かめていないこと: 動画と埋め込みが止まること(該当する記事が無かった)、元のページを表示する WebView(`FallbackWebView`)での動き(本文の抽出の失敗を狙って起こせない)、画像ビューアで開いた画像がモバイル回線でも読み込まれること
    - PLAN との違い: 手順1の確認のために、手順2の部品を先に入れた。PLAN に無い debug ビルドだけのスイッチ「いまの回線をモバイル回線として扱う」を足した。再開のきっかけ(手順5)は、自前の回線監視ではなく WorkManager の「従量制でない回線」の条件に任せた
    - PLAN の手順7で「実機で確かめて決める」とした点(`blockNetworkImage` と `blockNetworkLoads` のどちらを使うか、解除のときに読み込み直しが要るか)は、両方を使い、解除のときは JavaScript で読み直す形で実装した。実機での確認はこれから
- Phase 3: 完了し main にマージ済み。マージの後に直したタイトルの訳文の表示(8a42cf0bc)も、人が実機で確認し、main にマージした(main は f47ac5ac7。エージェントが origin で確認)
- フェーズ: Phase 3 は完了(2026-11-17)。完了条件 16 個を実機で確認し、人が phase/3 を main にマージした(main と phase/3 は 6bed24e6b で一致。エージェントが origin で確認)。この STATUS の締めのコミットだけが、マージの後に phase/3 に載っている(文書だけ。次のフェーズのブランチはここから切る)。検証用のスイッチは2つともオフ(設定ファイルで確認)。以下は Phase 3 の内容と確認の記録
  - マージの後の修正(2026-11-17、phase/3、main には未マージ): 横長の画面(横向き、開いた状態)で、記事タイトルの訳文だけが余白を無視してページの幅いっぱいに出ていた(人の報告)。タイトルの訳文は `h1` の隣、`#__content` の外に入るので、本文の列(最大 700px、左右 16px の余白)の指定が効いていなかった。`ReaderTranslationScript.kt` の CSS に `body > .__ff_tr` の規則を足し、タイトルの文字と同じ列に収めた
    - ブラウザで確認: 幅 1400 でタイトルの文字、タイトルの訳文、本文の訳文の左端がどれも 350、幅 700。幅 582 では左端がどれも 24、幅 534
    - 実機(8a42cf0bc のビルド): 横長の画面で、タイトルの訳文が本文と同じ幅に収まった(人)。crash バッファは空
  - WebView 側: `shared/.../domain/ReaderTranslationScript.kt` にブロックの収集と訳文の挿入の JavaScript、訳文用の CSS。テンプレート(`ReaderModeHtmlAndCss.kt`)からは2行で読み込む。ブラウザで確認済み: 親の文章と子の段落が混在する `li` が3ブロック、引用の段落は1回ずつ、`div`+`br` は2連以上の改行で分割、表のセル、`pre` の除外、同じコードの2回出現、別のセッションや実行の結果の無視、`textContent` での挿入、再収集で同じ結果(確認用のページは `ReaderTranslationFixtureTest` が `shared/build/reader-fixtures/translation.html` に出力する)
  - 共通コード(`translation/`): `CodeProtection`(出現箇所ごとのプレースホルダ、検証、復元)、`TokenBudget.split` のプレースホルダ保護、`ArticleTranslator`/`ArticleSession`(保持した一覧からの計画、キャッシュ済みの即時表示、未処理だけの投入、全分割片が成功したときだけの保存、コードなし・分割なしだけのストリーム、キャンセル、明示的な再試行)。JVM の単体テスト 100 件が通る
  - Android 側: `ArticleTranslationViewModel`(上流の `ReaderModeViewModel` とは別)、JS ブリッジのハンドラ `translationBlocks`、ツールバーのボタン(翻訳/中止/再試行)。テーマや余白の変更でページが再読み込みされたら、キャッシュから訳文を戻す
  - 記事を開いたとき: 翻訳が有効なら、ページのブロックを収集し、キャッシュにある訳文だけを表示する(`run cachedOnly=true`。投入もモデルの読み込みもしない)。残りは「翻訳」を押したときだけ訳す(人の選択。下の「人からの連絡」)
  - ページと記事の対応: 「ページ読み込み完了」は再読み込みなしでも届く(約50秒で5回、収集と実行が繰り返された)ため、ページが読み込みごとに作る印(page token)で本当の再読み込みだけを区別する(f02514c27)。表示中の記事は `setArticle` で別に伝え、前の記事のページが新しい記事として収集されないようにした。ボタンは、表示中の記事のページが名乗るまで押しても動かない。収集に5秒応答が無ければボタンを戻す(c2b150a48)
  - 実機で確かめたこと(c2b150a48 より前のビルド): 英語の記事1本で「翻訳」を押し、23ブロック成功、失敗0、約18秒。開き直すと、モデルを読み込まずにキャッシュから訳文が出た(PSS 約420MB)
  - 実機で確かめたこと(c2b150a48、2026-11-16 20:45): 翻訳済みの記事を開き直すと、「翻訳」を押さずに訳文が出た(人)。ログは `page ready: active=false` の 22 ミリ秒後に `run cachedOnly=true done=23 failed=0 interrupted=0 skipped=0`。その後の約40秒に同じページでの `page ready` と実行の繰り返しは無かった(直す前は約50秒で5回)。crash バッファは空
    - このとき、モデルは読み込まれた状態だった(開く6秒前の同期と同じ時刻に `libllamabridge.so` が読み込まれている。同期で届いたタイトルの翻訳によるもの。キャッシュに、20:45 のタイトルの訳が 29 行ある。01:30 の同期でも同じで、タイトル 16 行と同時にモデルが読み込まれた)。待機の後は解放され、gguf のマップは 0、PSS は約 370MB。「モデルを読み込まない状態で開き直しても読み込まれない」ことは、このビルドではまだ直接は確かめていない(前のビルドでは確認済み)
  - 実機で確かめたこと(c2b150a48、2026-11-17 01:21〜01:22。ログと、1秒ごとのモデルの読み込み状況の記録による):
    - モデルを読み込んでいない状態で翻訳済みの記事を開き直すと、訳文が出て(`run cachedOnly=true done=23`、34 ミリ秒)、モデルは読み込まれなかった(gguf のマップは開く前から 48 秒後まで 0 のまま)
    - 未翻訳の記事(28 ブロック)を開いただけでは何も訳さず、モデルも読み込まない(`done=0 interrupted=28`)。「翻訳」を押すとモデルが読み込まれ、3 ブロックが保存された(01:22:17〜18)
    - その直後に次の記事(47 ブロック)へ切り替えると、前の記事の訳文は混ざらなかった(人)。切替の後、前の記事の保存は増えず(3 行のまま)、次の記事の保存は 0 行、`llama-worker` の CPU は 0%、失敗の記録は 0 件。crash バッファは空
    - 中止と再試行(01:27〜01:28): 3 ブロックだけ訳した記事(28 ブロック)を開くと、その 3 つがキャッシュから出た(`run cachedOnly=true done=3 interrupted=25`)。「翻訳」を押して 3 ブロック進んだところで「中止」、約 8 秒後に「再試行」を押すと、残りの 22 ブロックだけが訳され、`run cachedOnly=false done=28 failed=0 interrupted=0` で終わった。書きかけの訳文は残らず、出ていた訳文が消えたり二重になったりもしなかった(人)。キャッシュは 28 行で重複なし、失敗の記録は 0 件
    - リストとインラインコード(01:31、記事「FreshRSS 1.30.2」。リスト 32 項目、うち 4 項目にインラインコード、子のリストを持つ項目が 8 つ): 39 ブロックを収集し、`run cachedOnly=false done=39 failed=0 interrupted=0`(約 22 秒)。訳文は各項目に1回ずつ出て、親の文の訳文は親の文のすぐ下に出て、コードは原文のまま残った(人)。キャッシュは 39 行で、同じ訳文の重複は 0。コードを含む 4 行は、どれもプレースホルダ(`[[1]]` など)が1回ずつ入った形で保存されていて、コードの文字列そのものを含む行は 0(コードはモデルに渡っていない)。失敗の記録は 0 件
    - PLAN の完了条件との対応: 「段落ごとに順に表示」「記事の切替で混ざらない」「キャンセルした後に同じ画面で再試行」「アンロードした状態で開き直すとロードせずに出る」は実機で確認した。「リストの中の段落が二重に訳されない」「親の文章と子の段落が混在する HTML で1回ずつ」「インラインコードは原文のまま残る」も、上の記事で確認した(引用は未確認)。「失敗した後の再試行」と、文体を変えての再翻訳は、実機では未確認
  - 日本語の記事(01:34、zenn.dev の記事、c2b150a48): 50 ブロックのうち 45 はスキップされたが、5 つが訳された(人が訳文を確認。`run cachedOnly=false done=5 skipped=45`)。保存された訳文は「nrs」2 つ、「同時実行数」「CodeRabbit対応」「ディスカッション」で、著者名、英語のラベル、かなを含まない日本語の見出しに当たる。コードブロックと、かなを含む段落は訳されていない
    - 原因: ブロックの除外が「文字が2つ未満」だけで、PLAN の手順4「ごく短いブロックを除く」を満たしていなかった。また、かなを含まない日本語を記事の中で見分ける手段が無かった(タイトルではフィードの推定言語で見分けている)
    - 修正(5c3c8469c): `LanguageGate.decideBlock` と `estimateArticleLanguage` を足した。記事の言語は、ブロックの文字量の重みで推定する(かなを含むブロックが 6 割以上なら日本語)。日本語の記事では、漢字を含むブロックは日本語として除き、それ以外は文1つ程度の長さ(30 単位)以上だけを訳す。それ以外の記事では、4 単位未満(「nrs」「FAQ」、漢字1文字)を除く。訳すブロックのキーは変わらないので、保存済みの訳文はそのまま使える
    - 実機での再確認(01:41、5c3c8469c、同じ記事): 開いた時点でも「翻訳」を押した後でも、訳文は出なかった(人)。ログは `run cachedOnly=true done=0 skipped=50` と `run cachedOnly=false done=0 failed=0 interrupted=0 skipped=50`。「翻訳」を押してもモデルは読み込まれなかった(gguf のマップは 0 のまま)。前回保存された 5 行はキャッシュに残っているが、表示には使われない
    - PLAN の完了条件「コードブロックと日本語の段落が翻訳されず」は、この記事で確認した
  - 検証用の仕組み(69382e81d、debug ビルドだけ。「読み方」の設定画面の翻訳の欄の末尾にスイッチが2つ):
    - 「検証用: リーダーモードで確認用の記事を表示する」: どの記事を開いても、アプリに組み込んだ確認用の記事(`TranslationDebug.ARTICLE_HTML`)を表示する。引用、入れ子のリスト、`div`+`br`、表、同じコードが2回出る段落、コードブロック、日本語の段落、3分割になる長文、コードを含む長文、文末の無い長文を含む。キャッシュの記事 ID は `debug-translation-check`
    - 「検証用: 確認用の記事の、印のある段落を失敗させる」: エンジンの手前(`FaultInjectingEngine`)で、印のある3つの段落を失敗させる。3分割の長文の最後の分割片は出力予算で打ち切り(truncated)、1つはプレースホルダを欠いた訳文(code_check)、1つはトークン数が上限超え(over_budget)。キューと失敗の記録と再試行は、通常の経路を通る
    - 上限を超える入力は、実際に上限を超える文章ではなく、トークン数の水増しで再現している(Mac にトークナイザが無く、確実に超える文章を作れなかったため)
  - 確認用の記事での確認(01:48〜01:49、69382e81d、スイッチは2つともオン): 36 ブロックを収集し、`run cachedOnly=false done=32 failed=3 interrupted=0 skipped=1`(約 33 秒)。crash バッファは空
    - 人が見た結果: 引用の中の2つの段落に訳文が1つずつ、段落の無い引用は訳文が引用の中。リストの各文、`div`+`br` の2つの段落、表の4つのセルに訳文が1回ずつ。コードの段落の訳文に `npm install` が2回と `--force` が残る。コードブロックと日本語の段落には訳文なし。コードを含む長文と文末の無い長文には訳文あり。失敗させた3つの段落には訳文なし
    - キャッシュ: この記事の行は 34(成功した 32 ブロック。長文2つは分割片ごとに1行)。同じコードが2回出る段落は、プレースホルダが3つとも1回ずつ入った形で保存されている(訳文では `[[1]]`、`[[3]]`、`[[2]]` の順に並び替わっているが、どれも残っている)。コードを含む長文は、分割片ごとにプレースホルダが入った形で保存されている
    - 失敗の記録は3件で、理由は truncated(3分割の長文)、code_check(プレースホルダを欠いた訳文)、over_budget(上限超え)。3分割の長文は、先に成功した2つの分割片も含めて保存が 0 行。code_check と over_budget の段落も保存が 0 行
    - PLAN の完了条件との対応: 「引用やリストの中の段落が二重に訳されない」「親の文章と子の段落が混在する HTML」「`div` と `br` だけの記事と表」「コードが欠けた訳文は表示も保存もされない」「同じコードが2回出てくる段落で2回とも残る」「上限を超える入力で原文が残る」「3分割の最後だけ失敗させると途中の訳文も表示も保存もされない。コードを含む長文は分割片ごとの検証に通って訳文が出る」を確認した。上限を超える入力はトークン数の水増しによる再現。「自動で繰り返し試されない」と失敗後の再試行は、次の手順で確かめる
  - 失敗済みのブロックだけが残った記事(01:54〜01:55、69382e81d、「失敗させる」だけオフ): 想定と違う動きになった。記事を開き直した時点でボタンが「再試行」になっていて、押すと3つの段落が訳された(人の報告は「再試行にならず、しばらく経ってから翻訳された」)
    - ログ: 開き直しで `page ready: active=true`、続けて `run cachedOnly=false done=32 failed=3`(モデルの読み込みなし)。約 20 秒後の押下でモデルが読み込まれ、`run cachedOnly=false done=35 failed=0`。失敗の記録は 0 件になり、3つの段落の訳文が保存された
    - 確かめられたこと: 失敗済みのブロックは、開き直しても自動では試されない(モデルは読み込まれない)。画面からの再試行で、モデルが読み込まれて訳し直され、成功する
    - 原因: 翻訳用の ViewModel はリーダーの画面より長く生きていて(上流の `ReaderModeViewModel` と同じ取り方)、一度「翻訳」を押した記事は、閉じて開き直しても「翻訳中」の扱い(`active`)のままだった。そのため、開いたときのキャッシュだけの表示ではなく通常の実行になり、ボタンが最初から「再試行」になった。同じ理由で、中止した記事を開き直すと、押していないのに続きが訳されるはずだった(実機では未確認)
    - 修正(a389e935b): リーダーが画面から消えたら ViewModel に知らせ、実行を止めて状態を最初に戻す(`onReaderClosed`。画面の再生成だけのときは除く)。「中止」を押したときも「翻訳中」の扱いをやめる。中止のログ行 `run stopped by the user` を足した
    - 検証用に「確認用の記事の訳文と失敗の記録を消す」ボタンを足した(`TranslationCache.forget`)。端末上の DB を adb で直接書き換える方法は、ファイルの削除を含むコマンドが安全確認で止められたので使っていない
    - 実機での再確認(02:00〜02:04、a389e935b): 人の報告は、手順のとおり(開き直すとボタンは「翻訳」、押すとすぐ「再試行」、「再試行」で3つの段落が訳される、1分以上待って開き直すと全部の訳文がすぐ出る)
      - 02:00:51 `check article forgotten`。ほかの記事の保存(95 行)は減っていない
      - 02:01:53 `run cachedOnly=false done=32 failed=3`(「失敗させる」オン)。02:01:56 `reader closed: active=true`
      - 02:02:14 開き直し: `page ready: active=false`、`run cachedOnly=true done=32 failed=3`
      - 02:02:24 「翻訳」: `run cachedOnly=false done=32 failed=3`。保存は増えていない(失敗済みの3つは試されていない)。このときモデルは、30 秒前の実行で読み込まれたまま残っていたので、「読み込まれない」ことはこの回では直接は見えていない。同じ呼び出し(`startRun(retryFailed = false)`)が、モデルを解放した状態で読み込みを起こさなかったことは、01:54:37 の回で見ている
      - 02:02:40 「再試行」: `run cachedOnly=false done=35 failed=0`。3つの段落の分として 5 行が保存され、失敗の記録は 0 件
      - 02:03:40 モデルを解放。02:04:35 開き直し: `run cachedOnly=true done=35 failed=0`、モデルは読み込まれないまま(gguf のマップは 0)
    - PLAN の完了条件との対応: 「失敗した後に同じ画面で再試行できる」「同じブロックが自動で繰り返し試されない」「失敗したブロックを再試行して成功させた後、開き直すとモデルをロードせずに訳文が出る」「失敗済みのブロックしか残っていない記事で『翻訳』を押してもモデルがロードされず、『再試行』でロードされて訳し直される」を確認した(最後の条件の前半は、上の注のとおり2回の確認の組み合わせ)
  - 翻訳中のスクロールの計測、1回目(02:08、a389e935b、確認用の記事、adb の自動スクロールと `dumpsys gfxinfo`。画面は 1248x1972):
    - 翻訳なし(約 7 秒): frames=867 janky=0.69% p50=7ms p90=9ms p95=12ms p99=15ms
    - 翻訳中(02:08:27〜02:08:35 の約 8 秒): frames=874 janky=0.11% p50=6ms p90=7ms p95=8ms p99=10ms
    - 翻訳は 02:08:25 ごろから 02:09:06 まで(`done=35 failed=0`)。スクロールが重なったのは、モデルの読み込み(02:08:26)と、短い段落 24 個の翻訳と挿入の間だけで、長文(02:08:35 以降の約 30 秒)には重なっていない。2回目で全体に重ねた
  - 翻訳中のスクロールの計測、2回目(02:11、同じ条件で、スクロールを翻訳の全体に重ねた):
    - 翻訳なし(約 8 秒): frames=880 janky=0.45% p50=7ms p90=9ms p95=11ms p99=14ms
    - 翻訳中(02:11:11〜02:11:46 の約 36 秒): frames=4271 janky=0.12% p50=8ms p90=10ms p95=10ms p99=12ms(約 119 フレーム/秒)
    - 翻訳は 02:11:10 から 02:11:52 まで(保存の時刻。`run cachedOnly=false done=35 failed=0`)。スクロールは、最後の約 6 秒を除く全体に重なっている。電池の温度は前 30.5℃、後 31.1℃。crash バッファは空
    - 翻訳中の引っかかりは、翻訳なしと差が無い。人の判定で合格(2026-11-17)。記事の切替の引っかかりは計測しておらず、01:22 の切替の確認で人から指摘は無かった
  - PLAN の完了条件 16 個と確認の方法(詳細は上の各項目):
    - 段落ごとに順に表示: 実機(TechCrunch の記事、23 ブロック)
    - 引用やリストの中の段落が二重に訳されない / 親の文章と子の段落の混在 / `div`+`br` と表: 実機(「FreshRSS 1.30.2」と確認用の記事)
    - 記事を切り替えても混ざらない: 実機(翻訳の途中で切替)
    - キャンセルの後、失敗の後に同じ画面で再試行: 実機(中止→再試行、失敗の注入→再試行)
    - 開いたまま再翻訳しても前回の結果が混ざらない: 実機では、同じ画面での2回目の実行(中止→再試行、失敗→再試行)で、訳文の重複や残りが無いことを確認。文体を変えての再翻訳は単体テストだけ
    - コードを含む段落は検証に通るまで表示されない、欠けた訳文は表示も保存もされない / 同じコードが2回: 実機(確認用の記事。欠落は注入)
    - 上限を超える入力で原文が残り、自動で繰り返されない: 実機(確認用の記事。上限超えはトークン数の水増しによる注入)。区切りの無い長文は2分割で訳された
    - 翻訳中のスクロールと記事の切替: スクロールは計測で人が合格と判定。切替は計測なし
    - アンロードした状態で開き直すとロードせずに即時に出る: 実機
    - コードブロックと日本語の段落は翻訳されない、インラインコードは原文のまま: 実機(zenn.dev の記事、「FreshRSS 1.30.2」、確認用の記事)
    - 3分割の最後だけ失敗 / コードを含む長文の分割: 実機(確認用の記事)
    - 失敗したブロックを再試行で成功させた後の開き直し: 実機
    - 失敗済みのブロックしか残っていない記事での「翻訳」と「再試行」: 実機(「翻訳」でロードされないことは、2回の確認の組み合わせ)
  - 気づいた点: 中止された実行は、終了のログ行が出ない(キャンセルで抜けるため)。確認はキャッシュの行の時刻で行った
  - 実機でまだ確かめていないこと:以降の完了条件(中止と再試行、コードを含む段落、`div`+`br` や表の記事、上限を超える入力、翻訳中のスクロール、部分失敗、失敗だけの記事)
  - 未: 本文の高品質モデル(2B)への切り替えは未実装(PLAN の Phase 3 の手順には無い。0c の判断「通常 0.8B、高品質だけ 2B」の後半)
- Phase 2: 完了し main にマージ済み。完了条件8つのうち7つを実機で確認した。残る1つ(かなを含まない日本語タイトル)は、人の判断により単体テストでの確認で完了とした
  - 済: 新規モジュール `translation/`(KMP)。`PlamoPromptBuilder`、`TokenBudget`、`LanguageGate`、`TranslationPlanner`(キーを作る唯一の関数)、`TranslationCache`(専用の SQLDelight DB、失敗の記録、フィード別設定、300ms でまとめる変更通知)、`TranslationEngine`、`TranslationQueue`、`TitleTranslator`。JVM の単体テスト 73 件がすべて通る(`./gradlew :translation:jvmTest`)
  - 済: 新規モジュール `llama/`(Android ライブラリ)。submodule の llama.cpp を arm64、CPU、Release でビルドする JNI。`:llama:assembleDebug` が通り、`libllamabridge.so` ができる
  - 済: `translation/` の Android 側: `LlamaCppEngine`、`ModelStore`(Range での再開、SHA-256 検証、0.8B と 2B のカタログ)。`:translation:compileAndroidMain` が通る
  - 済(ビルドのみ): アプリへの組み込み。`androidApp/.../translation/` に `TranslationSetup`(組み立てと Koin)、`TimelineTitleTranslationsImpl`、`TitleTranslationWorker`(充電中のバッチ)、`TranslationPrefs`、`TranslationSettingsSection`(設定)。`assembleFdroidDebug` が通る(debug APK 74.9MB。`libllamabridge.so` 6.5MB)
  - 済(テストあり): タイムラインへの差し込み。shared に小さなインターフェース `TimelineTitleTranslations` を置き、`FeedStateRepository` が一覧を公開する前に訳題を埋め、保存の通知で差し替える。`FeedItem.translatedTitle` を追加。`:shared:jvmTest --tests '*FeedStateRepository*'` は 25 件(既存 21、追加 4)すべて通る
  - 済(ビルドのみ): 行の表示(訳題を主、原題を小さく副)。設定は「読み方」の設定画面の末尾(翻訳のオン/オフ、モデルのダウンロード・中断・削除、常体/敬体、ライセンスの表示)
  - 済(実機で確認、2026-11-16): フィード別の設定。フィードの編集画面に「タイトルの翻訳」(自動/常に翻訳する/翻訳しない)。人が TechCrunch で「翻訳しない」→ 原題に戻る、「自動」→ 訳題が戻る、を確認。DB でも mode が保存され、推定言語(`other`)は保たれている
  - 実機での確認(2026-11-16、人と対話で。クラッシュなし):
    - 済: アプリ内からモデルをダウンロードでき、中断後に再開できる。126MB の時点でアプリを強制終了 → 開き直すと「ダウンロード: 125MB / 573MB」→ 続きから完了。別の回のログで `on_disk=200000000 http=206 continue_from=200000000`、検証後にインストール
    - 済: 英語フィードのタイトルに訳題が表示され、日本語フィードは翻訳されない。日本語フィード 20 件は訳 0 件(`estimated_lang=ja`)。英語は Android Developers' Blog 5 件、TechCrunch 10 件
    - 済(単体テストのみ。人の判断で完了、2026-11-16): 日本語フィードの、かなを含まないタイトルが翻訳されない。実機のフィードにかなを含まないタイトルが無かった。単体テスト(`LanguageGateTest`、`TitleTranslatorTest`)では確認済み
    - 済: 中国語フィードのタイトルが、日本語と誤判定されずに翻訳される(3 件中 3 件。タイトルが 5 件に満たないので推定は未決定のまま、文字種で判定)
    - 済: 一度訳したタイトルは、モデルをロードせずに表示される(アプリを入れ直した後、PSS 約 250MB のまま訳題が出ていた。ロード時は約 1.2GB)
    - 済: 訳が保存されると、一覧を開き直さずに訳題へ切り替わる(人が中国語のタイトルで確認)
    - 済: 常体と敬体を切り替えると、古い文体の訳が表示されず、訳し直される。常体に変えた直後の 5 秒で 18 件が新しい `config_hash` で保存された(18 件中 8 件は訳文が変化。例「ご利用ください」→「利用できる」)。古い条件の行は残るが参照されない
    - 済(人の判定で合格、2026-11-16): 翻訳が動いている間のスクロール。`dumpsys gfxinfo` で、アプリを起動し直してから約 4.5 秒の自動スクロール(上下 7 往復)を測った。翻訳ありの回は、文体を敬体に変えて 9 件を訳し直させた(訳し直しは約 2.4 秒で、スクロールの前半と重なる。モデルのロードを含む)

      | 条件 | 遅れたフレームの割合 | 50% | 90% | 99% | 描画フレーム数 |
      | --- | --- | --- | --- | --- | --- |
      | 翻訳なし(4回) | 3.6〜6.6% | 7〜8ms | 12〜16ms | 22〜28ms | 488〜511 |
      | 翻訳あり(3回) | 7.5〜12.7% | 8ms | 16〜19ms | 30〜44ms | 441〜480 |

      遅れるフレームは増えるが、長い停止は無い。人の目では、文体を切り替えた回に引っかかりを判断できなかった。
    - 対策を試した結果(2026-11-16、人の指示で実施): どれも改善しなかった。既定(4 スレッド、優先度 0)のままにした
      - 推論スレッドの優先度を下げる(nice 10、専用スレッドから llama.cpp の計算スレッドに継承): 遅れたフレーム 8.8〜14.6%(同じ時間帯の既定は 7.6〜11.9%)。翻訳の速さもほぼ同じ
      - スレッド数を減らす: 2 スレッドで 12.4〜15.7%(翻訳は約2倍の時間)、1 スレッドで 4.7〜10.4%(約3倍の時間)。負荷を減らしても遅れは比例して減らない
      - この一連の計測は、端末が熱くなった状態(熱の状態 3)を含み、翻訳なしの基準まで 7.6% に悪化していた。設定間の差より熱の影響の方が大きい
    - 冷えた状態(熱の状態 0〜1)で、条件を交互に測り直した結果(各2回、訳し直しは 14 件で約 4 秒):

      | 条件 | 遅れたフレームの割合 | 90% | 99% |
      | --- | --- | --- | --- |
      | 翻訳なし | 4.5%、6.0% | 14ms | 23ms、29ms |
      | 翻訳あり(既定) | 8.6%、9.4% | 16〜17ms | 44ms、48ms |
      | 翻訳あり、一覧への反映だけ止めた場合 | 7.7%、7.8% | 15〜16ms | 44ms、53ms |

      翻訳による増加は約 3〜4 ポイント。そのうち訳題の反映(行の高さが変わることによる描き直し)は約 1 ポイントで、残りは推論とモデルのロードによる
  - 実機で分かったこと: バッチは USB 給電中に自動で動いた(5 件を約 2 秒)。中国語の同じ語(「科技爱好者周刊」)が 3 件で別々の訳になった(用語の揺れ。Phase 3 の用語集の対象)
- Phase 1: 完了し main にマージ済み。完了条件9つを実機で確認した(2026-11-14〜15、人と対話で)
  - 新規モジュール `tailnet/`: `TailnetController`(共通)、`TailnetManager`、`TailnetProxySelector`、`TailnetGateInterceptor`(起動待ちと利用中の印)、`TailnetProxyAuthenticator`、`NetworkStateReporter`、`TailnetSettings`。tsbridge は v0.1.0 の AAR を `tailnet/libs/` に置いた
  - 差し込み: GReader 用の OkHttp エンジン、画像ローダー、バックグラウンド同期の Worker(`SyncNetworkGate`)、FreshRSS アカウント画面の Tailscale の欄。変更した既存ファイルは FORK_CHANGES.md
  - release ビルドの ProGuard: 追加の設定は不要と確認した(2026-11-15)。`:androidApp:minifyFdroidReleaseWithR8` が通り、tsbridge の AAR 同梱のルールで `go.*` と tsbridge のクラスが名前を保ったまま残る。release の APK の作成には署名用の `keystore.properties`(秘密情報。人が用意する)が要るため、`assembleFdroidRelease` は試していない
  - 完了条件の確認(2026-11-14、人と対話で):
    - 済: 公式 Tailscale アプリなしで、初回ログインから同期まで完了(ノード名 `tailfeed`、Expiry disabled)
    - 済: フィードのアイコンが表示される(FreshRSS への通信は `route=proxy`)
    - 済: tsnet が停止している状態から同期すると、自動で起動して成功(停止 23:13:53 → 同期で起動 23:14:00 → 接続 23:14:02)
    - 済: 記事本文の取得がプロキシを通っていない(本文と画像の表示中、`TailnetRoute` のログ 0 行、Go のプロキシへの要求 0 件)
    - 済: 同期中にバックグラウンドへ移しても、最後の通信が終わるまで tsnet は止まらない(検証用の「本文を2秒遅らせる」「停止まで10秒」で確認)
    - 済: 本文の受信が印の上限(検証用 0.5 秒)に達すると、通信をキャンセルしてから印を返し、その後で tsnet が止まる
    - 済: タスク一覧から消した状態でのバックグラウンド同期。同期の Worker(`FeedDownloadWorker`)がバックグラウンドのまま tsnet を起動し、5件とも 200 で SUCCESS(23:56:54〜57)。ただし定期実行のジョブそのものは、Android がタスク一覧から消されたアプリの通信を `APP_BACKGROUND` でブロックしているため、ネットワーク条件が満たされず動かなかった(tsnet とは無関係で、上流の直結でも同じ)。確認は、同じ Worker をネットワーク条件なしで 30 秒後に1回動かす検証用ボタンで行った
    - 済: ログイン未完了と接続タイムアウトで、同期がエラーになり直結しない。公式 Tailscale アプリを接続した(直結なら届く)状態で、`Tailscale login required` と `Tailscale did not connect within 1s`(検証用の起動待ち1秒)のエラーになった。「起動の失敗」(tsbridge の Start が例外)は実機で再現していない。コード上は同じ経路(Error 状態 → ensureUp が例外 → I/O エラー、プロキシ選択は到達不能な宛先を返す)を通る
    - 済: 接続モード「システム」で 0a と同じ直結で動く(tsnet は停止し、同期とアイコンは公式アプリ経由で成功。`TailnetRoute` のログなし)
  - 再ログインの後、管理画面のノード名は `tailfeed-1`(古い `tailfeed` は人が削除)。`tailfeed-1` は Expiry disabled(人が確認)
  - 端末のアプリは、確認の最後にシステムモードにしたまま
  - debug ビルドだけの検証用の操作(停止まで10秒、印の上限0.5秒、本文を2秒遅らせる、起動待ち1秒、30秒後のバックグラウンド同期、ログイン状態を消す)を FreshRSS アカウント画面に残している
- Phase 0: 完了。Phase 0(0a、0b、0c、HUMAN_TASKS 9節)は完了し main にマージ済み。結果は docs/PLAN.md「Phase 0 の結果」記録は docs/spike/TRANSLATE_LOG.md
- 0b: 完了。CP1〜CP8 がすべて通り(2026-11-14 20:31)、人の判定で tsnet の埋め込みを採用した。feed-flow と tsbridge の両方で main にマージ済み(2026-11-14、人)。詳細と計測値は ../tsbridge/SPIKE_LOG.md の「0b の結果のまとめ」
  - 完了条件(CP1〜CP8、起動から疎通までの秒数、AAR のサイズの記録、公式 Tailscale アプリを止めた状態での確認)は満たした
  - 計測値: 起動から疎通まで、初回 2.9〜3.4 秒、同じプロセスでの再起動 4.3〜5.0 秒、永続ノードのアプリ再起動 2.7〜2.8 秒、端末の再起動後 3.2 秒。回線切替からの回復 4.9〜8.8 秒(4回)。AAR 8.2MB(arm64)
  - `tailscale.com` のソースへのパッチは不要。netmap のディスクキャッシュを envknob(`TS_USE_CACHED_NETMAP=false`)で止めた。キャッシュから起動すると、1回おきにサービスの仮想IPに届かなかったため
  - Phase 1 に持ち越す点: 画面オフやブラウザが前面のときにアプリが凍結され、tsnet も止まる。対話ログインの後にアプリへ戻る導線が要る。端末では AdGuard の VPN(tun0)が常時動いており、tsnet はこの上でも動いた
- 0a: 完了(main にマージ済み)。完了条件(実機で購読一覧と未読記事が同期され、既読がFreshRSSに反映される)を満たし、チェックリストもすべて済んだ
- 0aの基準線: phase/0a の先頭(fdroid debug、`io.github.katsuhidem.feedflow.debug`)
- 0aのチェックリストの進み具合(PLAN のチェックボックスは未更新):
  - 済: フォークと main の作成、upstream の追加(0a以前)
  - 済: 上流のエージェント設定の整理。`.mcp.json`、`.ai/skills` などは引き継ぎ時に削除済み。`.github/workflows`(12ファイル)と `renovate.json` を人の決定で削除(2026-11-14)
  - 済: `config/dummy-google-services.json` を debug と release に `google-services.json` としてコピー(gitignore の対象で、コミットされない)
  - 済: `:desktopApp` と `:benchmarks` を settings から外し、`baselineProfile` の依存を外した
  - 済: applicationId を `io.github.katsuhidem.feedflow`(debug は `.debug` 付き)、アプリ名を `Tailfeed`、アイコンを色替え(release は緑系、debug は紫系)
  - 済: `./gradlew --quiet --console=plain :androidApp:assembleFdroidDebug` が通る(2026-11-14 18:45)。aapt2 で、package `io.github.katsuhidem.feedflow.debug`、label `Tailfeed`、targetSdk 36 を確認
  - 済: FreshRSS の構築(人)
  - 済: 実機への導入(2026-11-14 18:50)。`adb install -r` が Success。`pm list packages` に `io.github.katsuhidem.feedflow.debug` が1行出る。起動して MainActivity が表示され、crash バッファは空
  - 済: 同期の確認(HUMAN_TASKS 6節)。人が7項目を確認(下の「人からの連絡」)。エージェントの照合でも、アプリとFreshRSSの数が一致
- 環境: docs/HUMAN_TASKS.md の1〜9節は完了(8節の「端末の熱さ」の1項目だけ未記録)。
- 端末のページサイズ: 4096
- FreshRSSの公開: Tailscale Services の `svc:freshrss`。URLは `https://freshrss.<tailnet名>.ts.net`。Mac miniは `tag:service-host` 付きのホスト。`base_url` はこのURLと一致(2026-11-14 に確認)。

## 次の作業

1. Phase 4(拡張)の各項目は、使ってみて不足を感じた順に着手する(PLAN)。どの項目から始めるかを人と決める
2. 機会があれば、動画や埋め込みのある記事で、モバイル回線のときに止まることを見る(Phase 4a の未確認の点)
3. 次のフェーズのブランチは、`phase/4q` の先頭(この STATUS の締めのコミット)から切る

## 人への依頼

- いま依頼していることはありません。日常で使ってみて気づいた点や、次に着手したい項目があれば知らせてください。

## 人からの連絡

- 2026-12-11: Phase 4q を `main` へマージするよう指示。

- 2026-12-11: モバイル回線でキャッシュがない場合は記事の開き方がリーダー(Webサイト)の場合でもフィードの内容を表示する設定を追加してほしい(Phase 4q)。

- 2026-12-11: Phase 4p を `main` へマージするよう指示。

- 2026-12-11: フィード同期中のツールチップに、今なにをどれだけ取得しているかの状況表示を追加してほしい。横幅を伸ばして省略表示を極力避け、件数が分かるものは `n/total` 表示にしてほしい。またオフラインコピー削除後に同期で再取得できるようにしてほしい(Phase 4p)。

- 2026-12-01: Phase 4o を `main` へマージするよう指示。

- 2026-12-01: 既読になって一定日数が経ったら記事本体と記事キャッシュ(画像を含む)を自動掃除する仕組みを追加してほしい。日数は設定で指定できるのがベスト(Phase 4o)。

- 2026-12-01: Phase 4n は問題なさそうなので一旦 `main` へマージするよう指示。

- 2026-12-01: Wi-Fi 接続時の同期処理でリーダーモードのコンテンツ(Web サイト表示含む)と画像をオフライン用にキャッシュしたい。Phase 4n の推奨設計案＋先読み済み未読記事のバックフィルありを承認。

- 2026-12-01: Phase 4m を実機確認して問題なし、`main` へのマージを指示。

- 2026-12-01: 参照アプリ(Fold8 で表示中)と同様に、リーダーモード上部にフィードの日時表示と、戻るボタン右に横移動可能な記事の `現在番号/全件数` 表示を追加してほしい(Phase 4m 推奨案を承認)。また `phase/4l` の `main` マージもエージェントに依頼。

- 2026-12-01: Fold8 の USB デバッグを許可した(Mac 側 `adb kill-server && adb start-server` で認識)。
- 2026-12-01: 詳細記事間のスワイプ移動を、妥協のシンプルビュー(プレビュー)ではなく実ビューにしたい。Phase 4l の推奨設計案を承認。

- 2026-11-24: `docs/detach-upstream` を `main` にマージした。
- 2026-11-24: 上流追従の制約によりコンフリクトを気にするあまり修正方針が狭まっている点を問題視し、cherry-pick 前提の廃止・既存コードの直接変更の許可・`FORK_CHANGES.md` 凍結・`upstream` リモート削除の方針を承認。

- 2026-11-14: Mac mini の停電後の自動起動(`autorestart`)はオフのままにする。
- 2026-11-14: Mac mini を再起動した。ログイン画面のままでは Fold8 から接続できず、ログインして2〜3分たつと接続できた。phase/0c を main にマージした。
- 2026-11-14: docs/PLAN.md「Phase 0 の結果」を読んで確かめた。問題なし。
- 2026-11-14: HUMAN_TASKS 9節の手順1(`tsbridge-spike` の失効と authkey の削除)と手順2(ノード `tsb-spike` の削除)を行った。
- 2026-11-14: 本文翻訳の既定は「通常 0.8B、高品質な翻訳だけ 2B に切り替え」。
- 2026-11-14: 2B の訳文も別 AI に評価させた結果を渡す(docs/spike/eval-result.md に記録)。
- 2026-11-14: 0c の判断は「2Bで同じ10本を評価し直す」。タイトルは 0.8B の結果で自動翻訳を採用できる見込み。
- 2026-11-14: 訳文の評価は人では難しかったため、別の AI に評価させた結果を渡す(docs/spike/eval-result.md に記録)。
- 2026-11-14: 品質の確認はまず 0.8B で行う。2B は、0.8B の訳文を読んで品質が足りないと判断したときに入手する(HUMAN_TASKS 8節の手順どおり)。
- 2026-11-14: 評価用の英語記事10本を選んだ(docs/spike/eval-articles.txt)。内訳の分類はエージェントに任せる。
- 2026-11-14: 0c 用のモデルを入手した。`pfnet/plamo-3-translate-0.8b-GGUF` の `plamo-3-translate-0.8b-Q4_K_M.gguf`。ライセンスへの同意は求められなかった。
- 2026-11-14: feed-flow と tsbridge の phase/0b を main にマージした。0c に進め、HUMAN_TASKS 8節を1つずつ対話で進める。
- 2026-11-14: 0b の撤退の判定は「採用する」。
- 2026-11-14: `ls -l ~/.config/tsbridge/` を確認した。authkey、denylist、spike.env の3つだけで、すべて `-rw-------`。
- 2026-11-14: 7節は1手ずつ対話で進める。CP6 で、ノード `tsb-spike` に Ephemeral の表示がなく、Expiry disabled と表示された。CP7 で端末を再起動した。CP8 で Wi-Fi のオフとオンを2往復した。
- 2026-11-14: 0b から進める。

- 2026-11-14: `.github/workflows` と `renovate.json` は両方削除する。
- 2026-11-16: Fold8 をつないだ。FreshRSS に日本語のフィードと中国語のフィードを1件ずつ追加した。中国語のタイトルは見ている間に訳題へ切り替わった。アプリを開いた時点で英語の訳題はすでに出ていた。文体の切り替えは速くてよく分からなかった。
- 2026-11-19: プレビューの文字の大きさだけでも本物に寄せたら、違和感がかなり減りそう。
- 2026-11-19: スワイプは B-1(隣の記事はプレビューを並べる)で作り直す。
- 2026-11-19: いったん A 案で実装したが、他のアプリでも B 案を採用しており、その方が体感が良いので、スワイプの動きを改善したい。
- 2026-11-19: phase/4h を main にマージした。
- 2026-11-19: phase/4i を main にマージした。
- 2026-11-19: phase/4j を main にマージした。
- 2026-11-19: phase/4k を main にマージした。
- 2026-11-19: 記事の移動が楽になったので、一覧だけでなく詳細でもタイトルの訳を最初から出してほしい。
- 2026-11-19: phase/4g を main にマージした。
- 2026-11-19: 日本式の日付は「11/16 15:35」の書き方にする。
- 2026-11-19: 一覧の日付の書き方が日本式ではないので直してほしい。
- 2026-11-19: phase/4f を main にマージした。
- 2026-11-19: 指でスワイプを試して、問題なかった。
- 2026-11-19: スワイプの見た目は A(本文が指についてきて、次のページが滑り込む)にする。
- 2026-11-18: スライドのように、前後の画面がスワイプに追随して切り替わる挙動にしたい。
- 2026-11-18: リーダーモードなどの詳細表示で、左右のスワイプで記事の前後に移れるようにしたい。
- 2026-11-17: phase/4e を main にマージした。
- 2026-11-17: 設定をオフにして「nrsさんのフィード」の `?dup=1` 版を足して同期し、設定をオンに戻してもう一度同期した。
- 2026-11-17: 購読A(JSer.info)に `?dup=1` を付けた購読を足し、アプリで2回同期した。
- 2026-11-17: 不具合で既読にした元の記事 13 件は、未読に戻さなくてよい。
- 2026-11-17: FreshRSS に `?dup=1` 付きの購読を足し、アプリで2回同期した。
- 2026-11-17: 重複した記事の自動既読の計画(Phase 4e)を進める。
- 2026-11-17: トレンドやまとめ系のフィードで記事が重複することがあるので、DB に同じ URL があれば、新しく追加された方を自動で既読にしたい。
- 2026-11-17: phase/4d を main にマージした。
- 2026-11-17: 「Notionに保存」で Notion に保存できた。
- 2026-11-17: Notion への共有は「Notion アプリへ直接」の方式にする。
- 2026-11-17: リーダーモードのツールバーに、Notion へ直接リンクを共有するボタンを足したい。ウェブクリップとして使っているので、1アクションで共有したい。
- 2026-11-17: phase/4c を main にマージした(1回目の報告の時点では main が更新されておらず、2回目の実行で反映された)。
- 2026-11-17: リーダーモードで表示されるメニューの、読み上げとフィードバックのアイコンを消したい。
- 2026-11-17: phase/4b を main にマージした。
- 2026-11-17: 日本語の言い回しは問題ない。
- 2026-11-17: 設定の表記に日本語と英語が混じっているので、日本語に訳してほしい。対応方針(Phase 4b として、未訳の 341 件をフォークで訳す)を承認した。
- 2026-11-17: 設定を元に戻し、phase/4a を main にマージした。
- 2026-11-17: 購読Bを足し、設定を2つともオフにして、モバイル回線で同期した。購読Bの記事で、画像が最初から出た。
- 2026-11-17: 残りの確認のため、FreshRSS で購読を増やす(人の提案)。購読Aを足した。AdGuard をオンにしたまま、Wi-Fi のオフ、同期、Wi-Fi のオンを行った。
- 2026-11-17: 訳文が出ている記事で「画像を読み込む」を押した後も、訳文は残った。
- 2026-11-17: 本物のモバイル回線でも、画像は止まり、「画像を読み込む」で表示された。
- 2026-11-17: 検証用のスイッチをオフにした Wi-Fi では、画像が最初から出て、ボタンは出なかった。
- 2026-11-17: 画像のある記事(阮一峰的网络日志)をリーダーモードで開いた。
- 2026-11-17: 「通信量」の欄の2つのスイッチ(画像と動画を読み込まない、検証用のモバイル扱い)をオンにした。
- 2026-11-17: 画像と動画を止める設定(手順6〜9)の実装に進める。
- 2026-11-17: 機内モードで、開いたことのない記事の本文が全文表示された。
- 2026-11-17: Wi-Fi をオフにして先読みの設定をオンにし、同期した。そのあと Wi-Fi をオンに戻した。
- 2026-11-17: 手順1で、Wi-Fi のオフ(AdGuard はオフ)、AdGuard のオン、Wi-Fi のオンを順に行った。
- 2026-11-17: Phase 4a を始める。
- 2026-11-17: Phase 4a の計画の案を、docs/PLAN.md に追加してよい。
- 2026-11-17: 翻訳とは別に、次の2つを入れたい。(1) オフライン表示への対応。同期のときに、リーダーモードで行っている本文の取得も行う。通信量の制御のため、Wi-Fi 接続時だけ取得するオプションも足す。(2) モバイル回線で画像や動画を取得しないオプション。リーダーモードでは、翻訳のように、モバイル回線でも手動で画像を取得して表示できるボタンを置く。
- 2026-11-17: 修正の後、横長の画面でタイトルの訳文は本文と同じ幅に収まった。
- 2026-11-17: 横長の画面では、リーダーモードのタイトルの訳文が、余白を無視して突き抜けたような表示になっている(縦長では気づかなかった)。
- 2026-11-17: 文体を変えての再翻訳の実機確認は省く。端末の検証用のスイッチをオフに戻し、phase/3 を main にマージした。今日はここまで。
- 2026-11-17: 翻訳中のスクロールの完了条件は、2回目の計測結果で合格にする。
- 2026-11-17: 修正の後のやり直しは、期待どおりだった(「翻訳」→すぐ「再試行」→3つが訳される→開き直しで全部すぐ出る)。
- 2026-11-17: 失敗済みのブロックだけが残った記事で、「翻訳」を押しても「再試行」にならず、しばらくして翻訳された。
- 2026-11-17: 確認用の記事(スイッチ2つともオン)で、引用、リスト、改行だけの段落、表、コード、長文、失敗させた3つの段落は、どれも期待どおりだった。
- 2026-11-17: 修正の後、同じ日本語の記事で訳文は出なくなった。
- 2026-11-17: 日本語の記事で「翻訳」を押すと、訳文が出た(一部のブロック)。
- 2026-11-17: 「FreshRSS 1.30.2」で、リストの訳文は各項目に1回ずつ出て、コードは原文のまま残った。
- 2026-11-17: 中止と再試行は期待どおりだった(書きかけの訳文は残らず、再試行で最後まで訳された)。
- 2026-11-17: 翻訳の途中で次の記事へ切り替えても、前の記事の訳文は混ざらなかった。
- 2026-11-16: c2b150a48 で、翻訳済みの記事を開き直すと、「翻訳」を押さずに訳文が出た。
- 2026-11-16: 翻訳済みの記事を開き直したときは、キャッシュにある訳文を自動で表示する(モデルは読み込まない)。訳していない段落は「翻訳」を押したときだけ訳す。
- 2026-11-16: Phase 3 の最初の確認で、英語の記事に訳文が出た。開き直すと、「翻訳」を押さなくても訳文がすぐに表示された。
- 2026-11-16: phase/2 を main にマージした。Phase 3 を始める。
- 2026-11-16: 「かなを含まない日本語タイトル」の完了条件は、単体テストでの確認で完了とする。
- 2026-11-16: フィード別の設定を実機で試し、期待どおりだった。
- 2026-11-16: スクロールの完了条件は、計測結果のとおりで合格にする。
- 2026-11-16: スクロールの対策を試す。
- 2026-11-16: スクロールの引っかかりは自動スクロールで計測してよい。「スクロールして既読としてマーク」は人がオフにした。
- 2026-11-16: 一覧をスクロールすると複数の記事が既読になる挙動が気になる、との質問。上流の設定「スクロールして既読としてマーク」(既定でオン)によるもので、翻訳のコードは既読の状態に触れていない、と回答した。
- 2026-11-15: Fold8 をつないでいないので、実機確認が要らない部分から進める。
- 2026-11-14: HUMAN_TASKS 6節を一通り確認し、問題なさそう。
- 2026-11-14: URLは端末名ではなく freshrss のサービスにした。それが正になるように計画を書き直す。

## 判断の記録

- 2026-12-01: Phase 4n で Android `WebView` の `blockNetworkLoads = true` を使うと `shouldInterceptRequest` より前に全 HTTP 要求が遮断されキャッシュ画像も返せなくなるため、リーダーモードでは `blockNetworkLoads` をオフにしたうえで `ReaderCacheWebViewClient.shouldInterceptRequest()` 内で「(1) ディスクキャッシュ優先配信 → (2) モバイル制限中／オフライン時は未キャッシュ要求を空レスポンスで遮断 → (3) Wi-Fi／解除時は取得してキャッシュ保存」を一貫制御する構成にした。また実機検証で未読バックフィルが新着順固定だと古い順表示の先頭記事より先の新着が処理されることに気づいたため、`FeedAppearanceSettingsRepository.getFeedOrder()` に連動する形へ修正した。

- 2026-12-01: Phase 4m の記事位置表示(`現在番号/全件数`)では、未読のみ表示時に「記事を開いた直後に既読化される1件」が `countFeedsForFilter(is_read=0)` から落ちるずれを防ぐため、読み込み済み `readingOrder` のうち既読になった件数(`countReadFeedItemsIn`)を加算して、一覧スナップショットと完全に一致する分母(`1/1000` 等)を算出するようにした。日時要素には `translate="no"` を付け、`ReaderTranslationScript` のブロック収集対象から除外した。

- 2026-12-01: Phase 4l でプレビュー方式を廃止し、`ReaderModeViewModel` の3スロット管理(`ReaderPagerWindow`)と `key(articleId)` による実 `WebView` 並置へ刷新した。`ReaderModeViewModel` のキャッシュ再利用は `Success` のみに限定した(`ContentNotAvailable` をキャッシュ再利用すると一時的な取得失敗が再オープン時にリトライされなくなるため)。また `ReaderMode` の HTML 再生成キーから `isBookmarked` を外し、ブックマーク切替で `WebView` が再読み込みされないようにした。

- 2026-11-24: 人の承認により、上流(`prof18/feed-flow`)への cherry-pick 追従前提を廃止し、完全な独立コードベースとして運用する方針に改定した(`docs/PLAN.md`、`AGENTS.md`)。既存ファイル・ViewModel・UI・DB スキーマも含め、衝突回避のために設計を妥協せず直接変更してよい。`tailnet/`・`translation/` などの KMP モジュール分離は Phase 5(iOS 対応)と保守性のため維持する。`FORK_CHANGES.md` は `docs/STATUS.md` や `settings.gradle.kts` からの参照を壊さないよう削除せず、Phase 4k までの履歴として凍結した。ローカルの `upstream` リモートを削除した。

- 2026-11-14: .githooks/pre-commit の auth key の検出を、引き継ぎ文書の `tskey-[A-Za-z0-9]+` から `tskey-[a-z]+-[A-Za-z0-9]+` に変えた。元の式は docs/HUMAN_TASKS.md の説明文(`tskey-auth-…` と `'tskey-auth'`)に一致し、引き継ぎのコミット自体が止まるため。引き継ぎの確認に使う試験用の文字列と、実際のキーの形には引き続き一致する。
- 2026-11-14: 人の選択により、applicationId を `io.github.katsuhidem.feedflow`、アプリ名を `Tailfeed`、アイコンを元のアイコンの色替えにした。`namespace` と Kotlin のパッケージ名は変えていない。変更した既存ファイルは FORK_CHANGES.md にある。
- 2026-11-14: 人の指示により、FreshRSSのURLを、Mac miniのマシン名からサービス名(`svc:freshrss`)に変えた。docs/PLAN.md(前提と方針、FreshRSSの到達URL、MacでのFreshRSS構築、0bのtailnet側の準備、確かめる点、参照)と docs/HUMAN_TASKS.md(控えの表、3節、5節、6節、7節)を合わせて更新した。0bで確かめる点に「tsnetからサービスの仮想IPに届くか」を足した。
- 2026-11-16: 人の選択により、記事を開いたときにキャッシュ済みの訳文を自動で表示する。PLAN の Phase 3 は「翻訳ボタンを押すと翻訳する」としか書いていないので、決定の書き換えではなく補足として扱った。翻訳の設定がオフのときは収集もしない。
- 2026-11-16: 引用(`blockquote`)が直接文章を持つとき、訳文は引用の中に入れる(外に出ると引用の見た目から外れるため)。
- 2026-11-16: インラインコードの保護は、プレースホルダ方式(`[[1]]` の形、出現箇所ごとに別の番号)にした。0c の合成の入力ではプレースホルダも glossary も 20/20 で差が無かったが、プレースホルダは「各1回ずつ残っているか」を機械的に検証でき、コードの文字列そのものはモデルに渡らないので改変されない。原文に同じ形の文字列があるときは番号をずらす。
- 2026-11-17: Phase 4a の計画では、推奨として示した4点(「Wi-Fi」は Wi-Fi か有線で従量制でない回線、先読みの対象は上流のまま、オフラインでの画像は対象外、同期そのものはモバイル回線でも行う)を、そのまま決定として PLAN に書いた。人は案の全体を承認し、個別の点への指定は無かった。
- 2026-11-17: リーダーを閉じたら、その記事の翻訳の実行を止める。翻訳用の ViewModel が画面より長く生きるため、止めないと、一覧に戻った後も翻訳が続き、開き直したときに押していない続きが訳される。保存済みの訳文は、開き直せばキャッシュから出る。
- 2026-11-17: 残りの完了条件は、Phase 1 の検証用ボタンと同じ考え方で、debug ビルドだけの確認用の記事と失敗の注入で確かめることにした。端末の記事には該当する形が無く、失敗は実際の記事では狙って起こせないため。確認が終わった後も、debug ビルドには残す。
- 2026-11-17: 記事の本文の判定を、ブロックごとの文字種だけから、記事全体の言語の推定とブロックの長さも見る形に変えた(下の 2026-11-16 の判断の後半を置き換える)。日本語の記事の中の英語は、文1つ程度以上の長さ(引用文など)だけを訳す。しきい値(4 単位、30 単位、6 割)は実機の1記事と単体テストから決めた値で、使っていて合わなければ変える。
- 2026-11-16: 記事の本文では、フィードの推定言語やフィード別の設定を見ない。人が翻訳ボタンを押した記事なので、ブロックごとの文字種(かなの有無)だけで日本語かどうかを決める。記事の言語タグは、原文言語のヒントにだけ使う。
- 2026-11-16: 記事タイトル(`h1`)も1つのブロックとして訳す。サイト名の見出し(`h4`)は対象外にした。翻訳ボタンには、PLAN の「翻訳」「再試行」に加えて、実行中に押すと止める「中止」を持たせた(同じ画面でキャンセルして再試行する完了条件のため)。
- 2026-11-16: JavaScript と CSS は、上流の `ReaderModeHtmlAndCss.kt` には直接書かず、新しいファイル `ReaderTranslationScript.kt` に置いて2行で読み込む形にした(cherry-pick の衝突を減らすため)。
- 2026-11-16: フィード別の設定は、フィードの編集画面に置いた。選んだ時点で保存し、画面の保存ボタンとは連動させない(保存ボタンは上流の ViewModel の処理で、そこに翻訳の設定を混ぜないため)。
- 2026-11-16: 推論は `Dispatchers.IO` の共有スレッドではなく、専用の1本のスレッド(`llama-worker`)で動かすようにした。優先度を設定できるようにするためで、既定の優先度は 0(変更なし)。スレッド数と優先度は `translation` の設定ファイルの `debug_threads` と `debug_thread_priority` で上書きできる(画面はない)。計測の後、端末の設定は「有効、常体」だけに戻した。
- 2026-11-16: スクロールの計測のため、端末上のアプリの設定ファイルとキャッシュを adb(run-as)で直接書き換えた。文体を敬体に変えて訳し直しを起こし、繰り返しのために敬体の訳のキャッシュ行を消した。計測の後、文体は人が選んだ常体に戻した。敬体の訳 9 件はキャッシュに残っている(表示には使われない)。
- 2026-11-15: タイムラインへの差し込みは、Phase 1 の `SyncNetworkGate` と同じ形にした。shared は `translation/` に依存せず、インターフェース `TimelineTitleTranslations` だけを持つ。実装は androidApp。変更の購読(300ms でまとめる)と翻訳の投入は androidApp 側のスコープで行い、`FeedStateRepository` には結果を渡すだけにした。
- 2026-11-15: 表示時の翻訳の対象は「一覧に読み込んだページ」とした(1ページ 40 件、0.8B で約 8 秒)。PLAN の「画面に出ている未翻訳のタイトルだけ」より広い。行ごとの可視判定は上流の UI への変更が増えるため、実機で必要と分かってから入れる。
- 2026-11-15: バッチの対象は、タイムラインの未読の新しい順 200 件。フィードの言語推定に使う「直近のタイトル」は、DB を引かず、タイムラインとバッチで見たタイトル(フィードごとに最大 30 件)から取る。5 件に満たない間は推定せず、文字種だけで判定する。
- 2026-11-15: 翻訳の設定は、新しい画面を作らず「読み方」の設定画面の末尾に足した(上流の画面遷移への変更を避けるため)。文字列は翻訳リソースに入れず日本語を直接書いた(個人用ビルドのため。Tailscale の欄と同じ)。
- 2026-11-15: androidApp に `ndkVersion` を足した。無いと `libllamabridge.so` のデバッグ情報が取り除かれず、APK に 54MB のまま入る(足した後は 6.5MB)。
- 2026-11-15: ProGuard の確認(Phase 1 の残り)は別ブランチを作らず phase/2 で行った。設定の変更は不要だった。
- 2026-11-15: llama.cpp の JNI は、`translation/` ではなく別の Android ライブラリ `llama/` に置いた。KMP の Android ライブラリのプラグインが CMake(externalNativeBuild)を扱えないため。
- 2026-11-15: キャッシュの `model_rev` は、インストール済みファイルの実測ハッシュではなく、選んだモデルの `ModelSpec.sha256` を使う。ダウンロード時にこの値と照合しているので同じ値になり、モデルを消した後でもキャッシュ済みの訳題を表示できる。
- 2026-11-15: 中国語の言語コードは、モデルカードの一覧に合わせて `zh-hans` と `zh-hant` にした(0c のスパイクでは `zh` を使っていた)。フィードの文字列に含まれる `<|plamo:` は、制御トークンとして解釈されないようゼロ幅スペースで崩す。
- 2026-11-15: SQLite の UPSERT は使わない(minSdk 26 の SQLite は 3.18)。
- 2026-11-15: Phase 1 の完了条件の確認で、本物の定期実行のジョブが Android の通信ブロック(`APP_BACKGROUND`)で動かなかったため、同じ Worker を検証用ボタンで動かして確認した。
- 2026-11-14: 人の判断により、同期の途中でアプリがバックグラウンドへ移ると約5秒後から通信がタイムアウトする件は、Android の一般的な制約(バックグラウンドのアプリの凍結と通信制限)として Phase 1 では対処しない。tsnet に固有ではなく、上流の直結でも同じ制約を受ける。長い同期の取り損ねが問題になったら、手動の同期を WorkManager で実行する案を検討する。
- 2026-11-14: 人の判断により、上流の GReaderClient が debug ビルドで要求の URL(tailnet名を含む)を logcat に出すことは許容する。上流由来で debug ビルドだけのため。tailnet モジュール自身のログは引き続き伏せ字にする。
- 2026-11-14: 人の選択により、tsbridge の AAR はフォークにコミットする(`tailnet/libs/tsbridge-<版>.aar`、SHA-256 は `tailnet/libs/README.md`)。tsbridge は v0.1.0 のタグを打った。
- 2026-11-14: Phase 1 の新規コードのパッケージは `io.github.katsuhidem.tailnet`(モジュール `tailnet/`)と `com.prof18.feedflow.android.tailnet`(androidApp 内の組み立て)。既定の接続モードはシステム(0a と同じ直結)で、人が設定画面で切り替える。
- 2026-11-14: PLAN では `getGReaderModule` に `HttpClientEngine?` を渡すとしている。Koin の起動前にエンジンを作る必要があるため、`initKoin` にも同じ引数を足して渡した。バックグラウンド同期の Worker は、shared から tailnet に依存しないよう、`SyncNetworkGate` という小さなインターフェースを介して起動待ちと利用中の印を行う。
- 2026-11-14: FreshRSS の URL はログインが成功してから保存されるため、最初のログインでは画面に入力された URL を tailnet の対象として使う(`TailnetSetup.pendingLoginUrl`)。
- 2026-11-14: 人の判断により、Mac mini の停電後の自動起動はオフのまま。HUMAN_TASKS 2節の手順9(オンにする)とは異なる。停電後は人が電源を入れてログインするまで FreshRSS は使えない(FileVault のため自動ログインも使えない)。
- 2026-11-14: 人の判定により、0b は埋め込み(tsnet)を採用した。根拠は ../tsbridge/SPIKE_LOG.md の「0b の結果のまとめ」。PLAN.md への記録は、HUMAN_TASKS 9節の手順どおり 0c の後にまとめて行う。
- 2026-11-14: 0b の検証アプリは tsbridge リポジトリの `spikeapp/` に置いた。PLAN に置き場所の指定はなく、フォーク本体にスパイクのコードを入れないため。tsbridge のリモートには main が無かったので、手元の main(引き継ぎ時のコミット)をそのままプッシュし、作業は phase/0b で行っている。
- 2026-11-14: tsbridge の公開 API に、PLAN にない `TailnetIP()` と `SetDebugLogs(bool)` を足した。CP2 の IP の表示と、伏せ字付きの backend ログの切り替えのため。Phase 1 で残すかは 0b の終わりに決める。
- 2026-11-14: 人の決定により、`.github/workflows` と `renovate.json` を削除した。`.github` に残るもの(`actions/`、`scripts/`、`msix-*`、`FUNDING.yml`、AGENTS.md への symlink の `copilot-instructions.md`)は、workflows がなければ動かないので残した。

## 確認の記録

- 2026-11-14: HUMAN_TASKS 9節の確認コマンドをエージェントが両リポジトリで実行した(名前は表示せずに照合)。tailnet名とマシン名は、作業ツリーにも全履歴にも 0 件。`git log --all -S 'tskey-auth'` はフォークの 160975031(引き継ぎのコミット)を1件返すが、これは HUMAN_TASKS.md の説明文(`tskey-auth-…`)によるもので、実際のキーの形(`tskey-<種類>-<英数字8文字以上>`)は全履歴で 0 件。tsbridge は何も出ない。9節の最後の確認(0b を見送った場合)は、採用したので該当しない。

- 2026-11-14: 評価用記事10本の構成をエージェントが確認した(全件取得可、ログイン不要)。コードブロックを含む技術記事 4(1、2、8、10)、ニュース 2(6、9)、箇条書きや表が多い記事 3(4、5、7)、短い告知 1(3)。1,500語を超える長文は 5本(2、4、6、7、9)。目安の内訳に対してニュースが1本少なく、4と7は同じ書き手の同じ形式(代替製品の比較)。

- 2026-11-14 20:44: `~/models/plamo-3-translate-0.8b-Q4_K_M.gguf` は 573126848 バイト(547MiB、約 0.57GB)、先頭は `GGUF`。SHA-256 は `70891ec70dc7ab4205745a38307867c2881b99239f20327927633abfe4bc9ec6` で、Hugging Face の API が返す LFS の値と一致。

- 2026-11-14 19:01: 人の6節の確認の後、アプリのDB(run-as で複製)と FreshRSS の `cli/user-info.php` を照合。購読フィード 3 と 3、既読 37 と 37、未読 13 と 13 で一致。3件のフィードのアイコンURLは、すべてサービスのURLで始まる。アプリの既読の送信待ちは 0 件。Tailscale を切断したときの失敗は、人の確認だけで、エージェントは確かめていない。
- 2026-11-14 18:50: 端末は adb で `device`、Android 17、ページサイズ 4096。最初は USB デバッグの口(ADB インターフェース)が出ておらず、人が端末で USB デバッグを入れ直して解消した。
- 2026-11-14 18:26: HUMAN_TASKS 2節と5節確認1の読み取りコマンドはすべて期待どおり。curl はサービスのURLで 200、マシン名のURLでは接続できない。
- 2026-11-14 18:26: 5節確認3の1項目目に当たる確認。`/tmp/FreshRSS.log` は 18:13 に更新され、ユーザーの更新が OK で終わっている。再起動の2項目は未実施。

## 未解決の点


1. docs/PLAN.md の0aが参照する「エージェントへの引き継ぎ」タブが、リポジトリにない。workflows と renovate.json は人の決定で片付いたが、タブ自体は欠けたまま。
2. フォークの GitHub Actions の設定は有効のまま。main にマージ済みで workflows はなくなったので動かない。設定を無効にするかは人の判断。
3. PLAN の「上流の AGENTS.md と CLAUDE.md に追記する」に対し、実際は置き換えて上流の内容を docs/upstream/AGENTS.upstream.md に移している。「コードの規約」の節は空のまま。
4. PLAN 0a のチェックボックスが未チェックのまま。チェックの更新が「PLAN の決定の書き換え」に当たるか不明なため、進み具合はこの STATUS の「現在地」に書いている。
5. ダミーの google-services.json のパッケージ名は `com.prof18.feedflow` のままだが、applicationId を変えた後も fdroid の debug ビルドは通る。googlePlay フレーバーと release はビルドしていない。
6. HUMAN_TASKS 5節確認3の再起動の2項目が未実施。
7. PLAN の Phase 3 の手順13 は「翻訳ボタンを押すとブロックを集め、キャッシュにあるものを表示する」だが、実装は、記事を開いた時点でブロックを集め、キャッシュにある訳文を自動で表示する(人の選択、2026-11-16)。また、ボタンには「翻訳」「再試行」のほかに、実行中に押す「中止」がある。PLAN の本文は書き換えていない。合わせて直すかは人の判断。
8. PLAN の Phase 3 の完了条件のチェックボックスは未チェックのまま(4 と同じ理由)。文体を変えての再翻訳は、人の判断で実機確認を省いた(単体テスト `changingTheStyleRemovesOldTranslationsAndTranslatesAgain` で確認)。
9. 本文の高品質モデル(2B)への切り替えは未実装。PLAN では Phase 4 の「2Bモデルの選択」に当たり、着手は人が決める。
10. debug ビルドには、検証用のスイッチ(確認用の記事、失敗の注入)とボタン(確認用の記事の訳文を消す)が残っている。release ビルドでは表示も動作もしない(`BuildConfig.DEBUG` で分けている)が、release ビルドでの確認はしていない。

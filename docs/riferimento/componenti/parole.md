<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/parole.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Le parole dei componenti nelle lingue dell'app

Da F8.119, `LocalFluidLabels` legge le risorse Android in uso nell'app. Le stesse risorse servono
alla sincronizzazione (`FluidLabels.sync`), al foglio data e ora (`FluidLabels.dateTime`),
alla ricerca, ai filtri, al calendario e ai visori di `engine-ui`. L'engine fornisce l'inglese
in `values/` e l'italiano in `values-it/`.

Per tradurre l'azione che riporta la pagina in cima, aggiungi la voce in
`app/src/main/res/values-pt/strings.xml`.

```xml
<resources>
    <string name="fluid_label_scroll_to_top">Voltar ao topo</string>
</resources>
```

Android può scegliere una traduzione per ogni voce e ripiega sull'inglese quando manca.
Mantieni gli argomenti indicati nella tabella. `%1$s` è il primo testo, `%2$d` il secondo
argomento numerico e `%%` il segno di percentuale. Si possono riordinare gli argomenti
posizionali. Per `calendar.manyMarks` mantieni `%d`, come nell'API del calendario.
Le righe con `one` e `other` nella stessa cella sono risorse `plurals`. Per una lingua con
più forme, dichiarale nello stesso `plurals`. I campi distinti, come `chartBarsSummaryOne`
e `chartBarsSummary`, mantengono le proprie risorse di formato.

I parametri dei componenti e le parole fornite con `LocalFluidLabels` o
`LocalFluidFilterLabels` hanno la precedenza. Per cambiare una sola parola in codice
puoi partire da `LocalFluidLabels.current.copy(…)`. Da un `Context` puoi usare
`FluidLabels.fromResources(resources)`, `FluidSyncStrings.fromResources(resources)`
o `FluidDateTimeLabels.fromResources(resources)`. I costruttori, `english()` e `of(lingua)`
restano disponibili per scegliere le parole direttamente in Kotlin.

## Chiavi da tradurre

I campi sono relativi a `FluidLabels`. `dateTime.*` ha anche il campo piatto `dateTime…`
usato da `FluidLabels.copy(…)`. `viewer.resume.*` vale per `viewer.pages.resume`
e `viewer.text.resume`.

| Risorsa | Campo | Inglese |
|---|---|---|
| `fluid_label_close` | `close` | `Close` |
| `fluid_label_show_secret` | `showSecret` | `Show text` |
| `fluid_label_hide_secret` | `hideSecret` | `Hide text` |
| `fluid_label_actions` | `actions` | `Actions` |
| `fluid_label_back` | `back` | `Back` |
| `fluid_label_scroll_to_top` | `scrollToTop` | `Back to top` |
| `fluid_label_notification` | `notification` | `In-app notification` |
| `fluid_label_notification_expand` | `notificationExpand` | `Expand` |
| `fluid_label_notification_dismiss` | `notificationDismiss` | `Dismiss` |
| `fluid_label_notification_close` | `notificationClose` | `Close notification` |
| `fluid_label_section_index` | `sectionIndex` | `Section index` |
| `fluid_label_previous_section` | `previousSection` | `Previous section` |
| `fluid_label_next_section` | `nextSection` | `Next section` |
| `fluid_label_section_position` | `sectionPosition` | `%1$s, %2$d of %3$d` |
| `fluid_label_hide` | `hide` | `Hide` |
| `fluid_label_clear` | `clear` | `Clear` |
| `fluid_label_message` | `message` | `Message` |
| `fluid_label_sync_never_completed` | `sync.neverCompleted` | `Sync never completed` |
| `fluid_label_sync_completed` | `sync.completed` | `Sync completed` |
| `fluid_label_sync_in_progress` | `sync.inProgress` | `Updating` |
| `fluid_label_sync_partial` | `sync.partial` | `Sync partially done` |
| `fluid_label_sync_failed` | `sync.failed` | `Sync failed` |
| `fluid_label_sync_offline` | `sync.offline` | `No connection` |
| `fluid_label_sync_update_failed` | `sync.updateFailed` | `Update failed` |
| `fluid_label_sync_data_unavailable` | `sync.dataUnavailable` | `Data not available` |
| `fluid_label_sync_notice_guidance` | `sync.noticeGuidance` | `Until the school opens it, the sections tied to the year stay empty. You can look at the previous year from the picker in Settings.` |
| `fluid_label_sync_retry` | `sync.retry` | `Retry` |
| `fluid_label_sync_retry_now` | `sync.retryNow` | `Retry now` |
| `fluid_label_sync_details_title` | `sync.detailsTitle` | `Sync` |
| `fluid_label_sync_detail` | `sync.detail` | `Detail` |
| `fluid_label_sync_not_updated` | `sync.notUpdated` | `Not updated: %1$s` |
| `fluid_label_sync_year_not_open` | `sync.yearNotOpen` | `The selected year has not been opened by the school yet: the data shown is from the previous year.` |
| `fluid_label_sync_all_up_to_date` | `sync.allUpToDate` | `All data is up to date.` |
| `fluid_label_sync_never` | `sync.never` | `Never updated` |
| `fluid_label_sync_just_now` | `sync.justNow` | `Updated just now` |
| `fluid_label_sync_minutes_ago` | `sync.minutesAgo` | `Updated %1$d min ago` |
| `fluid_label_sync_hours_ago` | `sync.hoursAgo` | `Updated %1$d h ago` |
| `fluid_label_sync_updated_on` | `sync.updatedOn` | `Updated on %1$s` |
| `fluid_label_sync_offline_pending` | `sync.offlinePending` | `Offline · %1$d changes waiting` |
| `fluid_label_sync_offline_pending_one` | `sync.offlinePendingOne` | `Offline · 1 change waiting` |
| `fluid_label_selected` | `selected` | `Selected` |
| `fluid_label_not_selected` | `notSelected` | `Not selected` |
| `fluid_label_more_avatars` | `moreAvatars` | `and %1$d more` |
| `fluid_label_drawer` | `drawer` | `Side panel` |
| `fluid_label_close_drawer` | `closeDrawer` | `Close panel` |
| `fluid_label_tab_badge_new` | `tabBadgeNew` | `New` |
| `fluid_label_tab_badge_count` | `tabBadgeCount` | `%1$d new` |
| `fluid_label_token_invalid` | `tokenInvalid` | `invalid` |
| `fluid_label_token_remove` | `tokenRemove` | `Remove` |
| `fluid_label_token_edit` | `tokenEdit` | `Edit` |
| `fluid_label_token_count` | `tokenCount` | `Tokens` |
| `fluid_label_date_time_title` | `dateTime.title` | `Date and time` |
| `fluid_label_date_time_choose` | `dateTime.choose` | `Choose date and time` |
| `fluid_label_date_time_confirm` | `dateTime.confirm` | `Confirm` |
| `fluid_label_date_time_cancel` | `dateTime.cancel` | `Cancel` |
| `fluid_label_date_time_previous_month` | `dateTime.previousMonth` | `Previous month` |
| `fluid_label_date_time_next_month` | `dateTime.nextMonth` | `Next month` |
| `fluid_label_date_time_hour` | `dateTime.hour` | `Hour` |
| `fluid_label_date_time_minute` | `dateTime.minute` | `Minutes` |
| `fluid_label_date_time_increase` | `dateTime.increase` | `Increase` |
| `fluid_label_date_time_decrease` | `dateTime.decrease` | `Decrease` |
| `fluid_label_date_time_gap` | `dateTime.gap` | `This time does not exist in the chosen time zone. Choose another time.` |
| `fluid_label_date_time_overlap` | `dateTime.overlap` | `This time occurs twice. Choose the UTC offset.` |
| `fluid_label_date_time_invalid` | `dateTime.invalid` | `Choose a future time within the allowed limits.` |
| `fluid_label_chart_no_data` | `chartNoData` | `No data for this period` |
| `fluid_label_chart_invalid_data` | `chartInvalidData` | `Invalid data: the chart is not drawn` |
| `fluid_label_chart_invalid_sum` | `chartInvalidSum` | `The values add up to %1$s instead of %2$s: the chart is not drawn` |
| `fluid_label_chart_other` | `chartOther` | `Other` |
| `fluid_label_chart_loading` | `chartLoading` | `Loading chart` |
| `fluid_label_chart_donut_summary` | `chartDonutSummary` | `Breakdown in %1$d parts.` |
| `fluid_label_chart_donut_summary_one` | `chartDonutSummaryOne` | `Breakdown in %1$d part.` |
| `fluid_label_chart_largest` | `chartLargest` | `The largest: %1$s, %2$s.` |
| `fluid_label_chart_bars_summary` | `chartBarsSummary` | `Bar chart, %1$d items.` |
| `fluid_label_chart_bars_summary_one` | `chartBarsSummaryOne` | `Bar chart, %1$d item.` |
| `fluid_label_chart_stacked_summary` | `chartStackedSummary` | `Stacked bar chart, %1$d items.` |
| `fluid_label_chart_stacked_summary_one` | `chartStackedSummaryOne` | `Stacked bar chart, %1$d item.` |
| `fluid_label_chart_series_count` | `chartSeriesCount` | `%1$d series.` |
| `fluid_label_chart_highest` | `chartHighest` | `Highest value: %1$s, %2$s.` |
| `fluid_label_chart_line_summary` | `chartLineSummary` | `Trend, %1$d points, from %2$s to %3$s.` |
| `fluid_label_chart_line_summary_one` | `chartLineSummaryOne` | `Trend, %1$d point, %2$s.` |
| `fluid_label_chart_range` | `chartRange` | `Minimum %1$s, maximum %2$s.` |
| `fluid_label_chart_scale` | `chartScale` | `Scale: %1$s.` |
| `fluid_label_chart_slice_item` | `chartSliceItem` | `%1$s: %2$s (%3$s)` |
| `fluid_label_chart_group_item` | `chartGroupItem` | `%1$s – %2$s` |
| `fluid_label_chart_no_value` | `chartNoValue` | `no data` |
| `fluid_label_file_remote` | `fileRemote` | `Not downloaded` |
| `fluid_label_file_transferring` | `fileTransferring` | `Transferring` |
| `fluid_label_file_ready` | `fileReady` | `Downloaded` |
| `fluid_label_file_failed` | `fileFailed` | `Error` |
| `fluid_label_file_cancel` | `fileCancel` | `Cancel transfer` |
| `fluid_label_file_retry` | `fileRetry` | `Retry` |
| `fluid_label_file_remove` | `fileRemove` | `Remove file` |
| `fluid_label_file_image` | `fileImage` | `Image` |
| `fluid_label_file_document` | `fileDocument` | `Document` |
| `fluid_label_file_spreadsheet` | `fileSpreadsheet` | `Spreadsheet` |
| `fluid_label_file_presentation` | `filePresentation` | `Presentation` |
| `fluid_label_file_archive` | `fileArchive` | `Archive` |
| `fluid_label_file_audio` | `fileAudio` | `Audio file` |
| `fluid_label_file_video` | `fileVideo` | `Video file` |
| `fluid_label_file_text` | `fileText` | `Text or code` |
| `fluid_label_file_executable` | `fileExecutable` | `Executable or package, warning` |
| `fluid_label_file_other` | `fileOther` | `Unknown file` |
| `fluid_label_more` | `more` | `More` |
| `fluid_label_confirm` | `confirm` | `Confirm` |
| `fluid_label_live_text_more` | `liveTextMore` | `more` |
| `fluid_label_live_text_expand` | `liveTextExpand` | `Expand` |
| `fluid_label_live_text_collapse` | `liveTextCollapse` | `Collapse` |
| `fluid_label_live_text_collapsed` | `liveTextCollapsed` | `Text shortened` |
| `fluid_label_live_text_expanded` | `liveTextExpanded` | `Full text` |
| `fluid_label_live_text_remaining` | `liveTextRemaining` | `%1$s left` |
| `fluid_label_live_text_expired` | `liveTextExpired` | `Time's up` |
| `fluid_label_live_text_image_loading` | `liveTextImageLoading` | `Loading image` |
| `fluid_label_live_text_image_failed` | `liveTextImageFailed` | `Image not loaded` |
| `fluid_label_live_text_retry` | `liveTextRetry` | `Retry` |
| `fluid_label_content_states_no_results_for` | `contentStatesNoResultsFor` | `No Results for “%1$s”` |
| `fluid_label_content_states_no_results` | `contentStatesNoResults` | `No Results` |
| `fluid_label_content_states_no_results_detail` | `contentStatesNoResultsDetail` | `Check the spelling or try a new search.` |
| `fluid_label_content_states_offline` | `contentStatesOffline` | `You're Offline` |
| `fluid_label_content_states_offline_detail` | `contentStatesOfflineDetail` | `This page updates by itself when the connection is back.` |
| `fluid_label_content_states_error` | `contentStatesError` | `Something Went Wrong` |
| `fluid_label_content_states_error_detail` | `contentStatesErrorDetail` | `It's not your fault. You can try again in a moment.` |
| `fluid_label_content_states_retry` | `contentStatesRetry` | `Try Again` |
| `fluid_label_content_states_retrying` | `contentStatesRetrying` | `Trying again…` |
| `fluid_label_content_states_retried` | `contentStatesRetried` | `Done` |
| `fluid_label_content_states_retry_failed` | `contentStatesRetryFailed` | `It didn't work` |
| `fluid_label_content_states_permission` | `contentStatesPermission` | `Permission Needed` |
| `fluid_label_content_states_permission_detail` | `contentStatesPermissionDetail` | `This page needs a permission that is turned off.` |
| `fluid_label_content_states_open_settings` | `contentStatesOpenSettings` | `Open Settings` |
| `fluid_label_content_states_empty` | `contentStatesEmpty` | `Nothing Here Yet` |
| `fluid_label_content_states_empty_detail` | `contentStatesEmptyDetail` | `When there's something, you'll find it here.` |
| `fluid_label_content_states_loading` | `contentStatesLoading` | `Loading` |
| `fluid_label_viewer_frame_counter` | `viewer.frame.counter` | `%1$d of %2$d` |
| `fluid_label_viewer_frame_info` | `viewer.frame.info` | `Info` |
| `fluid_label_viewer_frame_done` | `viewer.frame.done` | `Done` |
| `fluid_label_viewer_frame_empty` | `viewer.frame.empty` | `No files` |
| `fluid_label_viewer_frame_show_controls` | `viewer.frame.showControls` | `Show controls` |
| `fluid_label_viewer_frame_hide_controls` | `viewer.frame.hideControls` | `Hide controls` |
| `fluid_label_viewer_frame_close` | `viewer.frame.close` | `Close` |
| `fluid_label_viewer_frame_copy` | `viewer.frame.copy` | `Copy value` |
| `fluid_label_viewer_frame_file` | `viewer.frame.file` | `File` |
| `fluid_label_viewer_frame_name` | `viewer.frame.name` | `Name` |
| `fluid_label_viewer_frame_type` | `viewer.frame.type` | `Kind` |
| `fluid_label_viewer_frame_size` | `viewer.frame.size` | `Size` |
| `fluid_label_viewer_frame_open_with` | `viewer.frame.openWith` | `Open with…` |
| `fluid_label_viewer_frame_share` | `viewer.frame.share` | `Share` |
| `fluid_label_viewer_frame_action_failed` | `viewer.frame.actionFailed` | `Couldn’t complete the action` |
| `fluid_label_viewer_frame_pages` | `viewer.frame.pages` | `one: %1$d page; other: %1$d pages` |
| `fluid_label_viewer_frame_lines` | `viewer.frame.lines` | `one: %1$d line; other: %1$d lines` |
| `fluid_label_viewer_frame_location` | `viewer.frame.location` | `Location` |
| `fluid_label_viewer_frame_coordinates` | `viewer.frame.coordinates` | `Coordinates` |
| `fluid_label_viewer_frame_open_map` | `viewer.frame.openMap` | `Open in Maps` |
| `fluid_label_viewer_frame_chapters` | `viewer.frame.chapters` | `Chapters` |
| `fluid_label_viewer_frame_more` | `viewer.frame.more` | `More` |
| `fluid_label_viewer_frame_sheets` | `viewer.frame.sheets` | `one: %1$d sheet; other: %1$d sheets` |
| `fluid_label_viewer_frame_copy_file` | `viewer.frame.copyFile` | `Copy` |
| `fluid_label_viewer_frame_print` | `viewer.frame.print` | `Print` |
| `fluid_label_viewer_frame_rename` | `viewer.frame.rename` | `Rename` |
| `fluid_label_viewer_frame_move` | `viewer.frame.move` | `Move` |
| `fluid_label_viewer_frame_duplicate` | `viewer.frame.duplicate` | `Duplicate` |
| `fluid_label_viewer_frame_delete` | `viewer.frame.delete` | `Delete` |
| `fluid_label_viewer_frame_file_menu` | `viewer.frame.fileMenu` | `Show file actions` |
| `fluid_label_viewer_frame_open_in_default_app` | `viewer.frame.openInDefaultApp` | `Open in Default App` |
| `fluid_label_viewer_frame_no_other_app` | `viewer.frame.noOtherApp` | `No other app opens this file` |
| `fluid_label_viewer_frame_show_in_folder` | `viewer.frame.showInFolder` | `Show in Folder` |
| `fluid_label_viewer_frame_print_fallback_name` | `viewer.frame.printFallbackName` | `document` |
| `fluid_label_viewer_image_play` | `viewer.image.play` | `Play animation` |
| `fluid_label_viewer_image_pause` | `viewer.image.pause` | `Pause animation` |
| `fluid_label_viewer_media_play` | `viewer.media.play` | `Play` |
| `fluid_label_viewer_media_pause` | `viewer.media.pause` | `Pause` |
| `fluid_label_viewer_media_position` | `viewer.media.position` | `Playback position` |
| `fluid_label_viewer_media_skip_back` | `viewer.media.skipBack` | `Back 15 seconds` |
| `fluid_label_viewer_media_skip_forward` | `viewer.media.skipForward` | `Forward 15 seconds` |
| `fluid_label_viewer_media_unknown_duration` | `viewer.media.unknownDuration` | `Unknown duration` |
| `fluid_label_viewer_media_time` | `viewer.media.time` | `%1$s of %2$s` |
| `fluid_label_viewer_media_chapters` | `viewer.media.chapters` | `Chapters` |
| `fluid_label_viewer_media_current_chapter` | `viewer.media.currentChapter` | `Chapter %1$d of %2$d` |
| `fluid_label_viewer_media_speed` | `viewer.media.speed` | `Speed` |
| `fluid_label_viewer_media_output` | `viewer.media.output` | `Audio output` |
| `fluid_label_viewer_media_more` | `viewer.media.more` | `More` |
| `fluid_label_viewer_media_sleep_timer` | `viewer.media.sleepTimer` | `Sleep timer` |
| `fluid_label_viewer_media_sleep_off` | `viewer.media.sleepOff` | `Off` |
| `fluid_label_viewer_media_sleep_minutes_hour` | `viewer.media.sleepMinutes (60)` | `1 hour` |
| `fluid_label_viewer_media_sleep_minutes` | `viewer.media.sleepMinutes (minuti)` | `one: %1$d minute; other: %1$d minutes` |
| `fluid_label_viewer_media_sleep_end_of_track` | `viewer.media.sleepEndOfTrack` | `End of track` |
| `fluid_label_viewer_pages_counter` | `viewer.pages.counter` | `%1$d of %2$d` |
| `fluid_label_viewer_pages_page` | `viewer.pages.page` | `Page %1$d of %2$d` |
| `fluid_label_viewer_pages_thumbnails` | `viewer.pages.thumbnails` | `Page thumbnails` |
| `fluid_label_viewer_pages_empty` | `viewer.pages.empty` | `No pages` |
| `fluid_label_viewer_pages_loading` | `viewer.pages.loading` | `Loading page` |
| `fluid_label_viewer_pages_error` | `viewer.pages.error` | `Couldn’t show the page` |
| `fluid_label_viewer_pages_retry` | `viewer.pages.retry` | `Retry` |
| `fluid_label_viewer_pages_zoom_in` | `viewer.pages.zoomIn` | `Zoom in` |
| `fluid_label_viewer_pages_zoom_out` | `viewer.pages.zoomOut` | `Zoom out` |
| `fluid_label_viewer_pages_zoom` | `viewer.pages.zoom` | `Zoom %1$d%%` |
| `fluid_label_viewer_pages_find` | `viewer.pages.find` | `Find` |
| `fluid_label_viewer_pages_search_error` | `viewer.pages.searchError` | `Couldn’t search the document` |
| `fluid_label_viewer_pages_present` | `viewer.pages.present` | `Present` |
| `fluid_label_viewer_pages_end_presentation` | `viewer.pages.endPresentation` | `End presentation` |
| `fluid_label_viewer_pages_more` | `viewer.pages.more` | `More` |
| `fluid_label_viewer_pages_go_to_page` | `viewer.pages.goToPage` | `Go to page…` |
| `fluid_label_viewer_pages_go_to_slide` | `viewer.pages.goToSlide` | `Go to slide…` |
| `fluid_label_viewer_pages_page_number` | `viewer.pages.pageNumber` | `Page number` |
| `fluid_label_viewer_pages_slide_number` | `viewer.pages.slideNumber` | `Slide number` |
| `fluid_label_viewer_pages_range` | `viewer.pages.range` | `From 1 to %1$d` |
| `fluid_label_viewer_pages_go` | `viewer.pages.go` | `Go` |
| `fluid_label_viewer_pages_cancel` | `viewer.pages.cancel` | `Cancel` |
| `fluid_label_viewer_pages_page_thumbnails` | `viewer.pages.pageThumbnails` | `Thumbnails` |
| `fluid_label_viewer_pages_speaker_notes` | `viewer.pages.speakerNotes` | `Speaker notes` |
| `fluid_label_viewer_pages_slide_notes` | `viewer.pages.slideNotes` | `Slide %1$d of %2$d` |
| `fluid_label_viewer_pages_no_notes` | `viewer.pages.noNotes` | `No notes for this slide` |
| `fluid_label_viewer_pages_fit_width` | `viewer.pages.fitWidth` | `Fit to width` |
| `fluid_label_viewer_pages_scrubber` | `viewer.pages.scrubber` | `Scroll the document` |
| `fluid_label_viewer_resume_page` | `viewer.resume.page` | `Resume from page %1$d` |
| `fluid_label_viewer_resume_line` | `viewer.resume.line` | `Resume from line %1$d` |
| `fluid_label_viewer_resume_changed` | `viewer.resume.changed` | `The file has changed since you last read it` |
| `fluid_label_viewer_resume_dismiss` | `viewer.resume.dismiss` | `Dismiss` |
| `fluid_label_viewer_pages_password_title` | `viewer.pages.passwordTitle` | `Protected document` |
| `fluid_label_viewer_pages_password_message` | `viewer.pages.passwordMessage` | `This document is protected by a password.` |
| `fluid_label_viewer_pages_password_message_for` | `viewer.pages.passwordMessageFor` | `“%1$s” is protected by a password.` |
| `fluid_label_viewer_pages_password` | `viewer.pages.password` | `Password` |
| `fluid_label_viewer_pages_unlock` | `viewer.pages.unlock` | `Open` |
| `fluid_label_viewer_pages_password_wrong` | `viewer.pages.passwordWrong` | `Wrong password. Try again.` |
| `fluid_label_viewer_pages_password_failed` | `viewer.pages.passwordFailed` | `Couldn’t open it.` |
| `fluid_label_viewer_pages_outline` | `viewer.pages.outline` | `Contents` |
| `fluid_label_viewer_pages_outline_entry` | `viewer.pages.outlineEntry` | `%1$s, page %2$d` |
| `fluid_label_viewer_pages_outline_untitled` | `viewer.pages.outlineUntitled` | `Untitled` |
| `fluid_label_viewer_pages_link_to_page` | `viewer.pages.linkToPage` | `Go to page %1$d` |
| `fluid_label_viewer_pages_link_external` | `viewer.pages.linkExternal` | `Link: %1$s` |
| `fluid_label_viewer_pages_copy` | `viewer.pages.copy` | `Copy` |
| `fluid_label_viewer_pages_select_all` | `viewer.pages.selectAll` | `Select all` |
| `fluid_label_viewer_pages_selection_start` | `viewer.pages.selectionStart` | `Start of selection` |
| `fluid_label_viewer_pages_selection_end` | `viewer.pages.selectionEnd` | `End of selection` |
| `fluid_label_viewer_pages_copy_page_text` | `viewer.pages.copyPageText` | `Copy page text` |
| `fluid_label_viewer_pages_copy_text` | `viewer.pages.copyText` | `Copy text` |
| `fluid_label_viewer_pages_copy_text_none` | `viewer.pages.copyTextNone` | `This document has no text to copy.` |
| `fluid_label_viewer_pages_copy_text_truncated` | `viewer.pages.copyTextTruncated` | `The text is too long: copied up to page %1$d of %2$d.` |
| `fluid_label_viewer_pages_share` | `viewer.pages.share` | `Share` |
| `fluid_label_viewer_text_find` | `viewer.text.find` | `Find` |
| `fluid_label_viewer_text_wrap` | `viewer.text.wrap` | `Wrap lines` |
| `fluid_label_viewer_text_loading` | `viewer.text.loading` | `Loading` |
| `fluid_label_viewer_text_failed` | `viewer.text.failed` | `Couldn’t read the file` |
| `fluid_label_viewer_text_retry` | `viewer.text.retry` | `Retry` |
| `fluid_label_viewer_text_empty` | `viewer.text.empty` | `The file is empty` |
| `fluid_label_viewer_text_text_size` | `viewer.text.textSize` | `Text size` |
| `fluid_label_viewer_text_more` | `viewer.text.more` | `More` |
| `fluid_label_viewer_text_go_to_line` | `viewer.text.goToLine` | `Go to line…` |
| `fluid_label_viewer_text_line_number` | `viewer.text.lineNumber` | `Line number` |
| `fluid_label_viewer_text_line_range_unknown` | `viewer.text.lineRange (senza totale)` | `The line number` |
| `fluid_label_viewer_text_line_range` | `viewer.text.lineRange (con totale)` | `From 1 to %1$d` |
| `fluid_label_viewer_text_go` | `viewer.text.go` | `Go` |
| `fluid_label_viewer_text_cancel` | `viewer.text.cancel` | `Cancel` |
| `fluid_label_viewer_text_line_numbers` | `viewer.text.lineNumbers` | `Line numbers` |
| `fluid_label_viewer_text_copy_text` | `viewer.text.copyText` | `Copy text` |
| `fluid_label_viewer_unknown_open_with` | `viewer.unknown.openWith` | `Open with…` |
| `fluid_label_viewer_unknown_share` | `viewer.unknown.share` | `Share` |
| `fluid_label_viewer_unknown_unknown_size` | `viewer.unknown.unknownSize` | `Unknown size` |
| `fluid_label_viewer_unknown_empty_file` | `viewer.unknown.emptyFile` | `Empty file` |
| `fluid_label_viewer_unknown_no_preview` | `viewer.unknown.noPreview` | `No preview for this kind of file` |
| `fluid_label_viewer_unknown_executable_warning` | `viewer.unknown.executableWarning` | `This is an app or a program: open it only if you trust whoever sent it.` |
| `fluid_label_viewer_unknown_open_failed` | `viewer.unknown.openFailed` | `No app can open this file` |
| `fluid_label_viewer_unknown_share_failed` | `viewer.unknown.shareFailed` | `This file can’t be shared` |
| `fluid_label_viewer_unknown_show_bytes` | `viewer.unknown.showBytes` | `Show the first bytes` |
| `fluid_label_viewer_unknown_hide_bytes` | `viewer.unknown.hideBytes` | `Hide the bytes` |
| `fluid_label_viewer_unknown_bytes_failed` | `viewer.unknown.bytesFailed` | `The bytes can’t be read` |
| `fluid_label_viewer_unknown_android_package` | `viewer.unknown.androidPackage` | `Android package` |
| `fluid_label_viewer_unknown_executable_type` | `viewer.unknown.executableType` | `Executable file` |
| `fluid_label_viewer_unknown_apk_warning` | `viewer.unknown.apkWarning` | `This is an app to install. Open it only if you trust whoever sent it: it can read your data.` |
| `fluid_label_viewer_grid_empty` | `viewer.grid.empty` | `Empty sheet` |
| `fluid_label_viewer_grid_no_sheets` | `viewer.grid.noSheets` | `No sheets` |
| `fluid_label_viewer_grid_error` | `viewer.grid.error` | `Couldn’t read the cells` |
| `fluid_label_viewer_grid_retry` | `viewer.grid.retry` | `Retry` |
| `fluid_label_viewer_grid_sheets` | `viewer.grid.sheets` | `Sheets` |
| `fluid_label_viewer_grid_sheet` | `viewer.grid.sheet` | `%1$s, sheet %2$d of %3$d` |
| `fluid_label_viewer_grid_row` | `viewer.grid.row` | `Row %1$d` |
| `fluid_label_viewer_grid_scroll_end` | `viewer.grid.scrollEnd` | `Next columns` |
| `fluid_label_viewer_grid_scroll_start` | `viewer.grid.scrollStart` | `Previous columns` |
| `fluid_label_viewer_grid_zoom_in` | `viewer.grid.zoomIn` | `Zoom in` |
| `fluid_label_viewer_grid_zoom_out` | `viewer.grid.zoomOut` | `Zoom out` |
| `fluid_label_viewer_grid_zoom` | `viewer.grid.zoom` | `Zoom %1$d%%` |
| `fluid_label_viewer_grid_more` | `viewer.grid.more` | `More` |
| `fluid_label_viewer_grid_go_to_cell` | `viewer.grid.goToCell` | `Go to cell…` |
| `fluid_label_viewer_grid_cell` | `viewer.grid.cell` | `Cell` |
| `fluid_label_viewer_grid_cell_hint` | `viewer.grid.cellHint` | `For example B12` |
| `fluid_label_viewer_grid_go` | `viewer.grid.go` | `Go` |
| `fluid_label_viewer_grid_cancel` | `viewer.grid.cancel` | `Cancel` |
| `fluid_label_viewer_grid_actual_size` | `viewer.grid.actualSize` | `Actual size` |
| `fluid_label_viewer_image_viewer_zoom_in` | `viewer.imageViewer.zoomIn` | `Zoom in` |
| `fluid_label_viewer_image_viewer_zoom_out` | `viewer.imageViewer.zoomOut` | `Zoom out` |
| `fluid_label_viewer_image_viewer_zoom_state` | `viewer.imageViewer.zoomState` | `Zoom %1$d%%` |
| `fluid_label_viewer_share_copy` | `viewer.share.copy` | `Copy` |
| `fluid_label_viewer_share_copied` | `viewer.share.copied` | `Copied` |
| `fluid_label_viewer_share_save_to_files` | `viewer.share.saveToFiles` | `Save to Files` |
| `fluid_label_viewer_share_saved` | `viewer.share.saved` | `Saved` |
| `fluid_label_viewer_share_save_failed` | `viewer.share.saveFailed` | `Not saved` |
| `fluid_label_viewer_share_show_qr` | `viewer.share.showQr` | `Show as QR Code` |
| `fluid_label_viewer_share_print` | `viewer.share.print` | `Print` |
| `fluid_label_viewer_share_more_apps` | `viewer.share.moreApps` | `More Apps…` |
| `fluid_label_viewer_share_more` | `viewer.share.more` | `More` |
| `fluid_label_viewer_share_close` | `viewer.share.close` | `Close` |
| `fluid_label_viewer_share_done` | `viewer.share.done` | `Done` |
| `fluid_label_viewer_share_qr_hint` | `viewer.share.qrHint` | `Scan it with another phone's camera.` |
| `fluid_label_viewer_share_qr_description` | `viewer.share.qrDescription` | `QR code for %s` |
| `fluid_label_viewer_share_preview_of` | `viewer.share.previewOf` | `Preview of %s` |
| `fluid_label_viewer_share_text` | `viewer.share.text` | `Text` |
| `fluid_label_viewer_share_image` | `viewer.share.image` | `Image` |
| `fluid_label_viewer_share_pdf` | `viewer.share.pdf` | `PDF Document` |
| `fluid_label_viewer_share_video` | `viewer.share.video` | `Video` |
| `fluid_label_viewer_share_audio` | `viewer.share.audio` | `Audio` |
| `fluid_label_viewer_share_file` | `viewer.share.file` | `File` |
| `fluid_label_viewer_share_photos` | `viewer.share.photos` | `%d photos` |
| `fluid_label_viewer_share_items` | `viewer.share.items` | `%d items` |
| `fluid_label_viewer_share_chooser_title` | `viewer.share.chooserTitle` | `Share` |
| `fluid_label_viewer_share_options` | `viewer.share.options` | `Options` |
| `fluid_label_viewer_share_preparing_file` | `viewer.share.preparingFile` | `Preparing the file…` |
| `fluid_label_viewer_share_file_missing` | `viewer.share.fileMissing` | `The file is no longer there: it may have been moved or deleted.` |
| `fluid_label_viewer_share_file_unreadable` | `viewer.share.fileUnreadable` | `The file can't be read, so it can't be shared.` |
| `fluid_label_viewer_share_file_too_large` | `viewer.share.fileTooLarge` | `The file is too large to share from here: %1$s, at most %2$s.` |
| `fluid_label_viewer_share_file_no_space` | `viewer.share.fileNoSpace` | `There isn't enough free space to prepare the file (%1$s).` |
| `fluid_label_viewer_share_saving` | `viewer.share.saving` | `Saving…` |
| `fluid_label_search_search` | `search.search` | `Search` |
| `fluid_label_search_clear` | `search.clear` | `Clear` |
| `fluid_label_search_close` | `search.close` | `Close search` |
| `fluid_label_search_previous` | `search.previous` | `Previous result` |
| `fluid_label_search_next` | `search.next` | `Next result` |
| `fluid_label_search_no_results` | `search.noResults` | `No results` |
| `fluid_label_search_counter_spoken` | `search.counterSpoken` | `%1$d of %2$d` |
| `fluid_label_search_send` | `search.send` | `Send` |
| `fluid_label_search_message` | `search.message` | `Message` |
| `fluid_label_search_note` | `search.note` | `Note` |
| `fluid_label_search_assistant` | `search.assistant` | `Ask the assistant` |
| `fluid_label_search_find_in_page` | `search.findInPage` | `Find on Page` |
| `fluid_label_search_dictate` | `search.dictate` | `Dictation` |
| `fluid_label_search_stop` | `search.stop` | `Stop` |
| `fluid_label_search_token_remove` | `search.tokenRemove` | `Remove` |
| `fluid_label_search_token_selected` | `search.tokenSelected` | `selected: delete again to remove it` |
| `fluid_label_search_tokens_gathered` | `search.tokensGathered` | `%1$d more` |
| `fluid_label_filters_filters` | `filters.filters` | `Filters` |
| `fluid_label_filters_more` | `filters.more` | `More` |
| `fluid_label_filters_active_count` | `filters.activeCount` | `%1$s · %2$d` |
| `fluid_label_filters_active_spoken` | `filters.activeSpoken` | `active: %1$d` |
| `fluid_label_filters_any_value` | `filters.anyValue` | `Any` |
| `fluid_label_filters_remove_recent` | `filters.removeRecent` | `Remove from recents` |
| `fluid_label_filters_no_results` | `filters.noResults` | `No results` |
| `fluid_label_filters_period` | `filters.period` | `Period` |
| `fluid_label_filters_other_period` | `filters.otherPeriod` | `Other` |
| `fluid_label_calendar_previous_month` | `calendar.previousMonth` | `Previous month` |
| `fluid_label_calendar_next_month` | `calendar.nextMonth` | `Next month` |
| `fluid_label_calendar_previous_week` | `calendar.previousWeek` | `Previous week` |
| `fluid_label_calendar_next_week` | `calendar.nextWeek` | `Next week` |
| `fluid_label_calendar_today` | `calendar.today` | `today` |
| `fluid_label_calendar_range_start` | `calendar.rangeStart` | `start of range` |
| `fluid_label_calendar_range_end` | `calendar.rangeEnd` | `end of range` |
| `fluid_label_calendar_in_range` | `calendar.inRange` | `in range` |
| `fluid_label_calendar_one_mark` | `calendar.oneMark` | `1 event` |
| `fluid_label_calendar_many_marks` | `calendar.manyMarks` | `%d events` |
| `fluid_label_calendar_no_date` | `calendar.noDate` | `No date` |
| `fluid_label_calendar_from_date` | `calendar.fromDate` | `From %s` |
| `fluid_label_calendar_days` | `calendar.days` | `%d days` |
| `fluid_label_calendar_show_month_year` | `calendar.showMonthYear` | `Choose month and year` |
| `fluid_label_calendar_hide_month_year` | `calendar.hideMonthYear` | `Back to days` |
| `fluid_label_calendar_month_wheel` | `calendar.monthWheel` | `Month` |
| `fluid_label_calendar_year_wheel` | `calendar.yearWheel` | `Year` |
| `fluid_label_calendar_range_single_day` | `calendar.rangeSingleDay` | `start and end of range` |
| `fluid_label_cancel` | `cancel` | `Cancel` |
| `fluid_label_save` | `save` | `Save` |
| `fluid_label_undo` | `undo` | `Undo` |
| `fluid_label_go` | `go` | `Go` |
| `fluid_label_fast_scroll` | `fastScroll` | `Fast scroll` |
| `fluid_label_licenses_title` | `licensesTitle` | `Licenses and credits` |
| `fluid_label_licenses_footnote` | `licensesFootnote` | `Fluid Engine %1$s includes these third-party works, including GPL-3.0 code (LibrePods): this app is distributed under the same license, and the source code is available to anyone who receives it. The full licenses are in the engine repository, under LICENSES/.` |
| `fluid_label_audio_position` | `audioPosition` | `Audio position` |
| `fluid_label_audio_step_back` | `audioStepBack` | `Back 15 seconds` |
| `fluid_label_audio_step_forward` | `audioStepForward` | `Forward 15 seconds` |
| `fluid_label_audio_position_of` | `audioPositionOf` | `%1$s of %2$s` |
| `fluid_label_waveform_zoom_in` | `waveformZoomIn` | `Zoom in on waveform` |
| `fluid_label_waveform_zoom_out` | `waveformZoomOut` | `Zoom out of waveform` |
| `fluid_label_scrubber_position` | `scrubberPosition` | `Position` |
| `fluid_label_scrubber_step_back` | `scrubberStepBack` | `Back` |
| `fluid_label_scrubber_step_forward` | `scrubberStepForward` | `Forward` |
| `fluid_label_range_start` | `rangeStart` | `Minimum` |
| `fluid_label_range_end` | `rangeEnd` | `Maximum` |
| `fluid_label_selected_number` | `selectedNumber` | `Selected, number %1$d` |
| `fluid_label_previous_field` | `previousField` | `Previous field` |
| `fluid_label_next_field` | `nextField` | `Next field` |
| `fluid_label_keyboard_done` | `keyboardDone` | `Done` |
| `fluid_label_attach` | `attach` | `Attach` |
| `fluid_label_photo` | `photo` | `Photo` |
| `fluid_label_dictation` | `dictation` | `Dictation` |
| `fluid_label_writing_tools` | `writingTools` | `Writing Tools` |
| `fluid_label_redo` | `redo` | `Redo` |
| `fluid_label_tab_badge_elsewhere` | `tabBadgeElsewhere` | `New in another tab` |
| `fluid_label_sidebar` | `sidebar` | `Sidebar` |
| `fluid_label_sidebar_expanded` | `sidebarExpanded` | `Expanded` |
| `fluid_label_sidebar_collapsed` | `sidebarCollapsed` | `Collapsed` |
| `fluid_label_close_sidebar` | `closeSidebar` | `Close sidebar` |
| `fluid_label_licenses_sources` | `licensesSources` | `Source code` |

package dev.antigravity.fluidengine.ui.fluid

import android.content.res.Resources
import android.text.Annotation
import android.text.Spanned
import androidx.annotation.PluralsRes
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareLabels
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidGridPresetStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidImagePresetStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaPresetStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagesPresetStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidTextPresetStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidUnknownPresetStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerResumeStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerWords
import java.util.Locale

internal fun Resources.readFluidLabels(): FluidLabels {
  val dateTime = readFluidDateTimeLabels()
  return FluidLabels(
    close = getString(R.string.fluid_label_close),
    showSecret = getString(R.string.fluid_label_show_secret),
    hideSecret = getString(R.string.fluid_label_hide_secret),
    actions = getString(R.string.fluid_label_actions),
    back = getString(R.string.fluid_label_back),
    scrollToTop = getString(R.string.fluid_label_scroll_to_top),
    notification = getString(R.string.fluid_label_notification),
    notificationExpand = getString(R.string.fluid_label_notification_expand),
    notificationDismiss = getString(R.string.fluid_label_notification_dismiss),
    notificationClose = getString(R.string.fluid_label_notification_close),
    sectionIndex = getString(R.string.fluid_label_section_index),
    previousSection = getString(R.string.fluid_label_previous_section),
    nextSection = getString(R.string.fluid_label_next_section),
    sectionPosition = getString(R.string.fluid_label_section_position).let { pattern ->
      { label, position, total -> pattern.formatLabel(label, position, total) }
    },
    hide = getString(R.string.fluid_label_hide),
    clear = getString(R.string.fluid_label_clear),
    message = getString(R.string.fluid_label_message),
    sync = readFluidSyncStrings(),
    selected = getString(R.string.fluid_label_selected),
    notSelected = getString(R.string.fluid_label_not_selected),
    moreAvatars = getString(R.string.fluid_label_more_avatars),
    drawer = getString(R.string.fluid_label_drawer),
    closeDrawer = getString(R.string.fluid_label_close_drawer),
    tabBadgeNew = getString(R.string.fluid_label_tab_badge_new),
    tabBadgeCount = getString(R.string.fluid_label_tab_badge_count),
    tokenInvalid = getString(R.string.fluid_label_token_invalid),
    tokenRemove = getString(R.string.fluid_label_token_remove),
    tokenEdit = getString(R.string.fluid_label_token_edit),
    tokenCount = getString(R.string.fluid_label_token_count),
    dateTimeTitle = dateTime.title,
    dateTimeChoose = dateTime.choose,
    dateTimeConfirm = dateTime.confirm,
    dateTimeCancel = dateTime.cancel,
    dateTimePreviousMonth = dateTime.previousMonth,
    dateTimeNextMonth = dateTime.nextMonth,
    dateTimeHour = dateTime.hour,
    dateTimeMinute = dateTime.minute,
    dateTimeIncrease = dateTime.increase,
    dateTimeDecrease = dateTime.decrease,
    dateTimeGap = dateTime.gap,
    dateTimeOverlap = dateTime.overlap,
    dateTimeInvalid = dateTime.invalid,
    chartNoData = getString(R.string.fluid_label_chart_no_data),
    chartInvalidData = getString(R.string.fluid_label_chart_invalid_data),
    chartInvalidSum = getString(R.string.fluid_label_chart_invalid_sum),
    chartOther = getString(R.string.fluid_label_chart_other),
    chartLoading = getString(R.string.fluid_label_chart_loading),
    chartDonutSummary = getString(R.string.fluid_label_chart_donut_summary),
    chartDonutSummaryOne = getString(R.string.fluid_label_chart_donut_summary_one),
    chartLargest = getString(R.string.fluid_label_chart_largest),
    chartBarsSummary = getString(R.string.fluid_label_chart_bars_summary),
    chartBarsSummaryOne = getString(R.string.fluid_label_chart_bars_summary_one),
    chartStackedSummary = getString(R.string.fluid_label_chart_stacked_summary),
    chartStackedSummaryOne = getString(R.string.fluid_label_chart_stacked_summary_one),
    chartSeriesCount = getString(R.string.fluid_label_chart_series_count),
    chartHighest = getString(R.string.fluid_label_chart_highest),
    chartLineSummary = getString(R.string.fluid_label_chart_line_summary),
    chartLineSummaryOne = getString(R.string.fluid_label_chart_line_summary_one),
    chartRange = getString(R.string.fluid_label_chart_range),
    chartScale = getString(R.string.fluid_label_chart_scale),
    chartSliceItem = getString(R.string.fluid_label_chart_slice_item),
    chartGroupItem = getString(R.string.fluid_label_chart_group_item),
    chartNoValue = getString(R.string.fluid_label_chart_no_value),
    fileRemote = getString(R.string.fluid_label_file_remote),
    fileTransferring = getString(R.string.fluid_label_file_transferring),
    fileReady = getString(R.string.fluid_label_file_ready),
    fileFailed = getString(R.string.fluid_label_file_failed),
    fileCancel = getString(R.string.fluid_label_file_cancel),
    fileRetry = getString(R.string.fluid_label_file_retry),
    fileRemove = getString(R.string.fluid_label_file_remove),
    fileImage = getString(R.string.fluid_label_file_image),
    fileDocument = getString(R.string.fluid_label_file_document),
    fileSpreadsheet = getString(R.string.fluid_label_file_spreadsheet),
    filePresentation = getString(R.string.fluid_label_file_presentation),
    fileArchive = getString(R.string.fluid_label_file_archive),
    fileAudio = getString(R.string.fluid_label_file_audio),
    fileVideo = getString(R.string.fluid_label_file_video),
    fileText = getString(R.string.fluid_label_file_text),
    fileExecutable = getString(R.string.fluid_label_file_executable),
    fileOther = getString(R.string.fluid_label_file_other),
    more = getString(R.string.fluid_label_more),
    confirm = getString(R.string.fluid_label_confirm),
    liveTextMore = getString(R.string.fluid_label_live_text_more),
    liveTextExpand = getString(R.string.fluid_label_live_text_expand),
    liveTextCollapse = getString(R.string.fluid_label_live_text_collapse),
    liveTextCollapsed = getString(R.string.fluid_label_live_text_collapsed),
    liveTextExpanded = getString(R.string.fluid_label_live_text_expanded),
    liveTextRemaining = getString(R.string.fluid_label_live_text_remaining),
    liveTextExpired = getString(R.string.fluid_label_live_text_expired),
    liveTextImageLoading = getString(R.string.fluid_label_live_text_image_loading),
    liveTextImageFailed = getString(R.string.fluid_label_live_text_image_failed),
    liveTextRetry = getString(R.string.fluid_label_live_text_retry),
    contentStatesNoResultsFor = getString(R.string.fluid_label_content_states_no_results_for),
    contentStatesNoResults = getString(R.string.fluid_label_content_states_no_results),
    contentStatesNoResultsDetail = getString(R.string.fluid_label_content_states_no_results_detail),
    contentStatesOffline = getString(R.string.fluid_label_content_states_offline),
    contentStatesOfflineDetail = getString(R.string.fluid_label_content_states_offline_detail),
    contentStatesError = getString(R.string.fluid_label_content_states_error),
    contentStatesErrorDetail = getString(R.string.fluid_label_content_states_error_detail),
    contentStatesRetry = getString(R.string.fluid_label_content_states_retry),
    contentStatesRetrying = getString(R.string.fluid_label_content_states_retrying),
    contentStatesRetried = getString(R.string.fluid_label_content_states_retried),
    contentStatesRetryFailed = getString(R.string.fluid_label_content_states_retry_failed),
    contentStatesPermission = getString(R.string.fluid_label_content_states_permission),
    contentStatesPermissionDetail = getString(R.string.fluid_label_content_states_permission_detail),
    contentStatesOpenSettings = getString(R.string.fluid_label_content_states_open_settings),
    contentStatesEmpty = getString(R.string.fluid_label_content_states_empty),
    contentStatesEmptyDetail = getString(R.string.fluid_label_content_states_empty_detail),
    contentStatesLoading = getString(R.string.fluid_label_content_states_loading),
    viewer = readFluidViewerWords(),
    search = readFluidSearchLabels(),
    filters = readFluidFilterLabels(),
    calendar = readFluidCalendarLabels(),
    cancel = getString(R.string.fluid_label_cancel),
    save = getString(R.string.fluid_label_save),
    undo = getString(R.string.fluid_label_undo),
    go = getString(R.string.fluid_label_go),
    fastScroll = getString(R.string.fluid_label_fast_scroll),
    licensesTitle = getString(R.string.fluid_label_licenses_title),
    licensesFootnote = getString(R.string.fluid_label_licenses_footnote),
    audioPosition = getString(R.string.fluid_label_audio_position),
    audioStepBack = getString(R.string.fluid_label_audio_step_back),
    audioStepForward = getString(R.string.fluid_label_audio_step_forward),
    audioPositionOf = getString(R.string.fluid_label_audio_position_of),
    waveformZoomIn = getString(R.string.fluid_label_waveform_zoom_in),
    waveformZoomOut = getString(R.string.fluid_label_waveform_zoom_out),
    scrubberPosition = getString(R.string.fluid_label_scrubber_position),
    scrubberStepBack = getString(R.string.fluid_label_scrubber_step_back),
    scrubberStepForward = getString(R.string.fluid_label_scrubber_step_forward),
    rangeStart = getString(R.string.fluid_label_range_start),
    rangeEnd = getString(R.string.fluid_label_range_end),
    selectedNumber = getString(R.string.fluid_label_selected_number),
    previousField = getString(R.string.fluid_label_previous_field),
    nextField = getString(R.string.fluid_label_next_field),
    keyboardDone = getString(R.string.fluid_label_keyboard_done),
    attach = getString(R.string.fluid_label_attach),
    photo = getString(R.string.fluid_label_photo),
    dictation = getString(R.string.fluid_label_dictation),
    writingTools = getString(R.string.fluid_label_writing_tools),
    redo = getString(R.string.fluid_label_redo),
    tabBadgeElsewhere = getString(R.string.fluid_label_tab_badge_elsewhere),
    sidebar = getString(R.string.fluid_label_sidebar),
    sidebarExpanded = getString(R.string.fluid_label_sidebar_expanded),
    sidebarCollapsed = getString(R.string.fluid_label_sidebar_collapsed),
    closeSidebar = getString(R.string.fluid_label_close_sidebar),
    licensesSources = getString(R.string.fluid_label_licenses_sources),
  )
}

internal fun Resources.readFluidSyncStrings(): FluidSyncStrings = FluidSyncStrings(
  neverCompleted = getString(R.string.fluid_label_sync_never_completed),
  completed = getString(R.string.fluid_label_sync_completed),
  inProgress = getString(R.string.fluid_label_sync_in_progress),
  partial = getString(R.string.fluid_label_sync_partial),
  failed = getString(R.string.fluid_label_sync_failed),
  offline = getString(R.string.fluid_label_sync_offline),
  updateFailed = getString(R.string.fluid_label_sync_update_failed),
  dataUnavailable = getString(R.string.fluid_label_sync_data_unavailable),
  noticeGuidance = getString(R.string.fluid_label_sync_notice_guidance),
  retry = getString(R.string.fluid_label_sync_retry),
  retryNow = getString(R.string.fluid_label_sync_retry_now),
  detailsTitle = getString(R.string.fluid_label_sync_details_title),
  detail = getString(R.string.fluid_label_sync_detail),
  notUpdated = getString(R.string.fluid_label_sync_not_updated).let { pattern ->
      { sections -> pattern.formatLabel(sections) }
    },
  yearNotOpen = getString(R.string.fluid_label_sync_year_not_open),
  allUpToDate = getString(R.string.fluid_label_sync_all_up_to_date),
  never = getString(R.string.fluid_label_sync_never),
  justNow = getString(R.string.fluid_label_sync_just_now),
  minutesAgo = getString(R.string.fluid_label_sync_minutes_ago).let { pattern ->
      { value -> pattern.formatLabel(value) }
    },
  hoursAgo = getString(R.string.fluid_label_sync_hours_ago).let { pattern ->
      { value -> pattern.formatLabel(value) }
    },
  updatedOn = getString(R.string.fluid_label_sync_updated_on).let { pattern ->
      { date -> pattern.formatLabel(date) }
    },
  offlinePending = getString(R.string.fluid_label_sync_offline_pending),
  offlinePendingOne = getString(R.string.fluid_label_sync_offline_pending_one),
)

internal fun Resources.readFluidDateTimeLabels(): FluidDateTimeLabels = FluidDateTimeLabels(
  title = getString(R.string.fluid_label_date_time_title),
  choose = getString(R.string.fluid_label_date_time_choose),
  confirm = getString(R.string.fluid_label_date_time_confirm),
  cancel = getString(R.string.fluid_label_date_time_cancel),
  previousMonth = getString(R.string.fluid_label_date_time_previous_month),
  nextMonth = getString(R.string.fluid_label_date_time_next_month),
  hour = getString(R.string.fluid_label_date_time_hour),
  minute = getString(R.string.fluid_label_date_time_minute),
  increase = getString(R.string.fluid_label_date_time_increase),
  decrease = getString(R.string.fluid_label_date_time_decrease),
  gap = getString(R.string.fluid_label_date_time_gap),
  overlap = getString(R.string.fluid_label_date_time_overlap),
  invalid = getString(R.string.fluid_label_date_time_invalid),
)

private fun Resources.readFluidViewerWords(): FluidViewerWords = FluidViewerWords(
  frame = readFluidViewerStrings(),
  image = readFluidImagePresetStrings(),
  media = readFluidMediaPresetStrings(),
  pages = readFluidPagesPresetStrings(),
  text = readFluidTextPresetStrings(),
  unknown = readFluidUnknownPresetStrings(),
  grid = readFluidGridPresetStrings(),
  imageViewer = readFluidImageViewerStrings(),
  share = readFluidShareLabels(),
)

private fun Resources.readFluidViewerStrings(): FluidViewerStrings = FluidViewerStrings(
  counter = getString(R.string.fluid_label_viewer_frame_counter).let { pattern ->
      { current, count -> pattern.formatLabel(current, count) }
    },
  info = getString(R.string.fluid_label_viewer_frame_info),
  done = getString(R.string.fluid_label_viewer_frame_done),
  empty = getString(R.string.fluid_label_viewer_frame_empty),
  showControls = getString(R.string.fluid_label_viewer_frame_show_controls),
  hideControls = getString(R.string.fluid_label_viewer_frame_hide_controls),
  close = getString(R.string.fluid_label_viewer_frame_close),
  copy = getString(R.string.fluid_label_viewer_frame_copy),
  file = getString(R.string.fluid_label_viewer_frame_file),
  name = getString(R.string.fluid_label_viewer_frame_name),
  type = getString(R.string.fluid_label_viewer_frame_type),
  size = getString(R.string.fluid_label_viewer_frame_size),
  openWith = getString(R.string.fluid_label_viewer_frame_open_with),
  share = getString(R.string.fluid_label_viewer_frame_share),
  actionFailed = getString(R.string.fluid_label_viewer_frame_action_failed),
  pages = pluralLabel(R.plurals.fluid_label_viewer_frame_pages) { language, count ->
    FluidViewerWords.of(language).frame.pages(count)
  },
  lines = pluralLabel(R.plurals.fluid_label_viewer_frame_lines) { language, count ->
    FluidViewerWords.of(language).frame.lines(count)
  },
  location = getString(R.string.fluid_label_viewer_frame_location),
  coordinates = getString(R.string.fluid_label_viewer_frame_coordinates),
  openMap = getString(R.string.fluid_label_viewer_frame_open_map),
  chapters = getString(R.string.fluid_label_viewer_frame_chapters),
  more = getString(R.string.fluid_label_viewer_frame_more),
  sheets = pluralLabel(R.plurals.fluid_label_viewer_frame_sheets) { language, count ->
    FluidViewerWords.of(language).frame.sheets(count)
  },
  copyFile = getString(R.string.fluid_label_viewer_frame_copy_file),
  print = getString(R.string.fluid_label_viewer_frame_print),
  rename = getString(R.string.fluid_label_viewer_frame_rename),
  move = getString(R.string.fluid_label_viewer_frame_move),
  duplicate = getString(R.string.fluid_label_viewer_frame_duplicate),
  delete = getString(R.string.fluid_label_viewer_frame_delete),
  fileMenu = getString(R.string.fluid_label_viewer_frame_file_menu),
  openInDefaultApp = getString(R.string.fluid_label_viewer_frame_open_in_default_app),
  noOtherApp = getString(R.string.fluid_label_viewer_frame_no_other_app),
  showInFolder = getString(R.string.fluid_label_viewer_frame_show_in_folder),
  printFallbackName = getString(R.string.fluid_label_viewer_frame_print_fallback_name),
)

private fun Resources.readFluidImagePresetStrings(): FluidImagePresetStrings = FluidImagePresetStrings(
  play = getString(R.string.fluid_label_viewer_image_play),
  pause = getString(R.string.fluid_label_viewer_image_pause),
)

private fun Resources.readFluidMediaPresetStrings(): FluidMediaPresetStrings {
  val sleepHour = getString(R.string.fluid_label_viewer_media_sleep_minutes_hour)
  val sleepMinutes = pluralLabel(R.plurals.fluid_label_viewer_media_sleep_minutes) { language, count ->
    FluidViewerWords.of(language).media.sleepMinutes(count)
  }
  return FluidMediaPresetStrings(
    play = getString(R.string.fluid_label_viewer_media_play),
    pause = getString(R.string.fluid_label_viewer_media_pause),
    position = getString(R.string.fluid_label_viewer_media_position),
    skipBack = getString(R.string.fluid_label_viewer_media_skip_back),
    skipForward = getString(R.string.fluid_label_viewer_media_skip_forward),
    unknownDuration = getString(R.string.fluid_label_viewer_media_unknown_duration),
    time = getString(R.string.fluid_label_viewer_media_time).let { pattern ->
      { elapsed, total -> pattern.formatLabel(elapsed, total) }
    },
    chapters = getString(R.string.fluid_label_viewer_media_chapters),
    currentChapter = getString(R.string.fluid_label_viewer_media_current_chapter).let { pattern ->
      { index, count -> pattern.formatLabel(index, count) }
    },
    speed = getString(R.string.fluid_label_viewer_media_speed),
    output = getString(R.string.fluid_label_viewer_media_output),
    more = getString(R.string.fluid_label_viewer_media_more),
    sleepTimer = getString(R.string.fluid_label_viewer_media_sleep_timer),
    sleepOff = getString(R.string.fluid_label_viewer_media_sleep_off),
    sleepMinutes = { minutes -> if (minutes == 60) sleepHour else sleepMinutes(minutes) },
    sleepEndOfTrack = getString(R.string.fluid_label_viewer_media_sleep_end_of_track),
  )
}

private fun Resources.readFluidPagesPresetStrings(): FluidPagesPresetStrings = FluidPagesPresetStrings(
  counter = getString(R.string.fluid_label_viewer_pages_counter).let { pattern ->
      { current, count -> pattern.formatLabel(current, count) }
    },
  page = getString(R.string.fluid_label_viewer_pages_page).let { pattern ->
      { current, count -> pattern.formatLabel(current, count) }
    },
  thumbnails = getString(R.string.fluid_label_viewer_pages_thumbnails),
  empty = getString(R.string.fluid_label_viewer_pages_empty),
  loading = getString(R.string.fluid_label_viewer_pages_loading),
  error = getString(R.string.fluid_label_viewer_pages_error),
  retry = getString(R.string.fluid_label_viewer_pages_retry),
  zoomIn = getString(R.string.fluid_label_viewer_pages_zoom_in),
  zoomOut = getString(R.string.fluid_label_viewer_pages_zoom_out),
  zoom = getString(R.string.fluid_label_viewer_pages_zoom).let { pattern ->
      { percent -> pattern.formatLabel(percent) }
    },
  find = getString(R.string.fluid_label_viewer_pages_find),
  searchError = getString(R.string.fluid_label_viewer_pages_search_error),
  present = getString(R.string.fluid_label_viewer_pages_present),
  endPresentation = getString(R.string.fluid_label_viewer_pages_end_presentation),
  more = getString(R.string.fluid_label_viewer_pages_more),
  goToPage = getString(R.string.fluid_label_viewer_pages_go_to_page),
  goToSlide = getString(R.string.fluid_label_viewer_pages_go_to_slide),
  pageNumber = getString(R.string.fluid_label_viewer_pages_page_number),
  slideNumber = getString(R.string.fluid_label_viewer_pages_slide_number),
  range = getString(R.string.fluid_label_viewer_pages_range).let { pattern ->
      { count -> pattern.formatLabel(count) }
    },
  go = getString(R.string.fluid_label_viewer_pages_go),
  cancel = getString(R.string.fluid_label_viewer_pages_cancel),
  pageThumbnails = getString(R.string.fluid_label_viewer_pages_page_thumbnails),
  speakerNotes = getString(R.string.fluid_label_viewer_pages_speaker_notes),
  slideNotes = getString(R.string.fluid_label_viewer_pages_slide_notes).let { pattern ->
      { current, count -> pattern.formatLabel(current, count) }
    },
  noNotes = getString(R.string.fluid_label_viewer_pages_no_notes),
  fitWidth = getString(R.string.fluid_label_viewer_pages_fit_width),
  scrubber = getString(R.string.fluid_label_viewer_pages_scrubber),
  resume = readFluidViewerResumeStrings(),
  passwordTitle = getString(R.string.fluid_label_viewer_pages_password_title),
  passwordMessage = getString(R.string.fluid_label_viewer_pages_password_message),
  passwordMessageFor = getString(R.string.fluid_label_viewer_pages_password_message_for).let { pattern ->
      { name -> pattern.formatLabel(name) }
    },
  password = getString(R.string.fluid_label_viewer_pages_password),
  unlock = getString(R.string.fluid_label_viewer_pages_unlock),
  passwordWrong = getString(R.string.fluid_label_viewer_pages_password_wrong),
  passwordFailed = getString(R.string.fluid_label_viewer_pages_password_failed),
  outline = getString(R.string.fluid_label_viewer_pages_outline),
  outlineEntry = getString(R.string.fluid_label_viewer_pages_outline_entry).let { pattern ->
      { title, page -> pattern.formatLabel(title, page) }
    },
  outlineUntitled = getString(R.string.fluid_label_viewer_pages_outline_untitled),
  linkToPage = getString(R.string.fluid_label_viewer_pages_link_to_page).let { pattern ->
      { page -> pattern.formatLabel(page) }
    },
  linkExternal = getString(R.string.fluid_label_viewer_pages_link_external).let { pattern ->
      { host -> pattern.formatLabel(host) }
    },
  copy = getString(R.string.fluid_label_viewer_pages_copy),
  selectAll = getString(R.string.fluid_label_viewer_pages_select_all),
  selectionStart = getString(R.string.fluid_label_viewer_pages_selection_start),
  selectionEnd = getString(R.string.fluid_label_viewer_pages_selection_end),
  copyPageText = getString(R.string.fluid_label_viewer_pages_copy_page_text),
  copyText = getString(R.string.fluid_label_viewer_pages_copy_text),
  copyTextNone = getString(R.string.fluid_label_viewer_pages_copy_text_none),
  copyTextTruncated = getString(R.string.fluid_label_viewer_pages_copy_text_truncated).let { pattern ->
      { page, count -> pattern.formatLabel(page, count) }
    },
  share = getString(R.string.fluid_label_viewer_pages_share),
)

private fun Resources.readFluidViewerResumeStrings(): FluidViewerResumeStrings = FluidViewerResumeStrings(
  page = getString(R.string.fluid_label_viewer_resume_page).let { pattern ->
      { page -> pattern.formatLabel(page) }
    },
  line = getString(R.string.fluid_label_viewer_resume_line).let { pattern ->
      { line -> pattern.formatLabel(line) }
    },
  changed = getString(R.string.fluid_label_viewer_resume_changed),
  dismiss = getString(R.string.fluid_label_viewer_resume_dismiss),
)

private fun Resources.readFluidTextPresetStrings(): FluidTextPresetStrings {
  val lineRangeUnknown = getString(R.string.fluid_label_viewer_text_line_range_unknown)
  val lineRange = getString(R.string.fluid_label_viewer_text_line_range)
  return FluidTextPresetStrings(
    find = getString(R.string.fluid_label_viewer_text_find),
    wrap = getString(R.string.fluid_label_viewer_text_wrap),
    loading = getString(R.string.fluid_label_viewer_text_loading),
    failed = getString(R.string.fluid_label_viewer_text_failed),
    retry = getString(R.string.fluid_label_viewer_text_retry),
    empty = getString(R.string.fluid_label_viewer_text_empty),
    textSize = getString(R.string.fluid_label_viewer_text_text_size),
    more = getString(R.string.fluid_label_viewer_text_more),
    goToLine = getString(R.string.fluid_label_viewer_text_go_to_line),
    lineNumber = getString(R.string.fluid_label_viewer_text_line_number),
    lineRange = { count -> if (count == null) lineRangeUnknown else lineRange.formatLabel(count) },
    go = getString(R.string.fluid_label_viewer_text_go),
    cancel = getString(R.string.fluid_label_viewer_text_cancel),
    lineNumbers = getString(R.string.fluid_label_viewer_text_line_numbers),
    copyText = getString(R.string.fluid_label_viewer_text_copy_text),
    resume = readFluidViewerResumeStrings(),
  )
}

private fun Resources.readFluidUnknownPresetStrings(): FluidUnknownPresetStrings = FluidUnknownPresetStrings(
  openWith = getString(R.string.fluid_label_viewer_unknown_open_with),
  share = getString(R.string.fluid_label_viewer_unknown_share),
  unknownSize = getString(R.string.fluid_label_viewer_unknown_unknown_size),
  emptyFile = getString(R.string.fluid_label_viewer_unknown_empty_file),
  noPreview = getString(R.string.fluid_label_viewer_unknown_no_preview),
  executableWarning = getString(R.string.fluid_label_viewer_unknown_executable_warning),
  openFailed = getString(R.string.fluid_label_viewer_unknown_open_failed),
  shareFailed = getString(R.string.fluid_label_viewer_unknown_share_failed),
  showBytes = getString(R.string.fluid_label_viewer_unknown_show_bytes),
  hideBytes = getString(R.string.fluid_label_viewer_unknown_hide_bytes),
  bytesFailed = getString(R.string.fluid_label_viewer_unknown_bytes_failed),
  androidPackage = getString(R.string.fluid_label_viewer_unknown_android_package),
  executableType = getString(R.string.fluid_label_viewer_unknown_executable_type),
  apkWarning = getString(R.string.fluid_label_viewer_unknown_apk_warning),
)

private fun Resources.readFluidGridPresetStrings(): FluidGridPresetStrings = FluidGridPresetStrings(
  empty = getString(R.string.fluid_label_viewer_grid_empty),
  noSheets = getString(R.string.fluid_label_viewer_grid_no_sheets),
  error = getString(R.string.fluid_label_viewer_grid_error),
  retry = getString(R.string.fluid_label_viewer_grid_retry),
  sheets = getString(R.string.fluid_label_viewer_grid_sheets),
  sheet = getString(R.string.fluid_label_viewer_grid_sheet).let { pattern ->
      { name, current, count -> if (count <= 1) name else pattern.formatLabel(name, current, count) }
    },
  row = getString(R.string.fluid_label_viewer_grid_row).let { pattern ->
      { row -> pattern.formatLabel(row) }
    },
  scrollEnd = getString(R.string.fluid_label_viewer_grid_scroll_end),
  scrollStart = getString(R.string.fluid_label_viewer_grid_scroll_start),
  zoomIn = getString(R.string.fluid_label_viewer_grid_zoom_in),
  zoomOut = getString(R.string.fluid_label_viewer_grid_zoom_out),
  zoom = getString(R.string.fluid_label_viewer_grid_zoom).let { pattern ->
      { percent -> pattern.formatLabel(percent) }
    },
  more = getString(R.string.fluid_label_viewer_grid_more),
  goToCell = getString(R.string.fluid_label_viewer_grid_go_to_cell),
  cell = getString(R.string.fluid_label_viewer_grid_cell),
  cellHint = getString(R.string.fluid_label_viewer_grid_cell_hint),
  go = getString(R.string.fluid_label_viewer_grid_go),
  cancel = getString(R.string.fluid_label_viewer_grid_cancel),
  actualSize = getString(R.string.fluid_label_viewer_grid_actual_size),
)

private fun Resources.readFluidImageViewerStrings(): FluidImageViewerStrings = FluidImageViewerStrings(
  zoomIn = getString(R.string.fluid_label_viewer_image_viewer_zoom_in),
  zoomOut = getString(R.string.fluid_label_viewer_image_viewer_zoom_out),
  zoomState = getString(R.string.fluid_label_viewer_image_viewer_zoom_state).let { pattern ->
      { percent -> pattern.formatLabel(percent) }
    },
)

private fun Resources.readFluidShareLabels(): FluidShareLabels = FluidShareLabels(
  copy = getString(R.string.fluid_label_viewer_share_copy),
  copied = getString(R.string.fluid_label_viewer_share_copied),
  saveToFiles = getString(R.string.fluid_label_viewer_share_save_to_files),
  saved = getString(R.string.fluid_label_viewer_share_saved),
  saveFailed = getString(R.string.fluid_label_viewer_share_save_failed),
  showQr = getString(R.string.fluid_label_viewer_share_show_qr),
  print = getString(R.string.fluid_label_viewer_share_print),
  moreApps = getString(R.string.fluid_label_viewer_share_more_apps),
  more = getString(R.string.fluid_label_viewer_share_more),
  close = getString(R.string.fluid_label_viewer_share_close),
  done = getString(R.string.fluid_label_viewer_share_done),
  qrHint = getString(R.string.fluid_label_viewer_share_qr_hint),
  qrDescription = getString(R.string.fluid_label_viewer_share_qr_description),
  previewOf = getString(R.string.fluid_label_viewer_share_preview_of),
  text = getString(R.string.fluid_label_viewer_share_text),
  image = getString(R.string.fluid_label_viewer_share_image),
  pdf = getString(R.string.fluid_label_viewer_share_pdf),
  video = getString(R.string.fluid_label_viewer_share_video),
  audio = getString(R.string.fluid_label_viewer_share_audio),
  file = getString(R.string.fluid_label_viewer_share_file),
  photos = getString(R.string.fluid_label_viewer_share_photos),
  items = getString(R.string.fluid_label_viewer_share_items),
  chooserTitle = getString(R.string.fluid_label_viewer_share_chooser_title),
  options = getString(R.string.fluid_label_viewer_share_options),
  preparingFile = getString(R.string.fluid_label_viewer_share_preparing_file),
  fileMissing = getString(R.string.fluid_label_viewer_share_file_missing),
  fileUnreadable = getString(R.string.fluid_label_viewer_share_file_unreadable),
  fileTooLarge = getString(R.string.fluid_label_viewer_share_file_too_large),
  fileNoSpace = getString(R.string.fluid_label_viewer_share_file_no_space),
  saving = getString(R.string.fluid_label_viewer_share_saving),
)

private fun Resources.readFluidSearchLabels(): FluidSearchLabels = FluidSearchLabels(
  search = getString(R.string.fluid_label_search_search),
  clear = getString(R.string.fluid_label_search_clear),
  close = getString(R.string.fluid_label_search_close),
  previous = getString(R.string.fluid_label_search_previous),
  next = getString(R.string.fluid_label_search_next),
  noResults = getString(R.string.fluid_label_search_no_results),
  counterSpoken = getString(R.string.fluid_label_search_counter_spoken).let { pattern ->
      { current, total -> pattern.formatLabel(current, total) }
    },
  send = getString(R.string.fluid_label_search_send),
  message = getString(R.string.fluid_label_search_message),
  note = getString(R.string.fluid_label_search_note),
  assistant = getString(R.string.fluid_label_search_assistant),
  findInPage = getString(R.string.fluid_label_search_find_in_page),
  dictate = getString(R.string.fluid_label_search_dictate),
  stop = getString(R.string.fluid_label_search_stop),
  tokenRemove = getString(R.string.fluid_label_search_token_remove),
  tokenSelected = getString(R.string.fluid_label_search_token_selected),
  tokensGathered = getString(R.string.fluid_label_search_tokens_gathered).let { pattern ->
      { count -> pattern.formatLabel(count) }
    },
)

private fun Resources.readFluidFilterLabels(): FluidFilterLabels = FluidFilterLabels(
  filters = getString(R.string.fluid_label_filters_filters),
  more = getString(R.string.fluid_label_filters_more),
  activeCount = getString(R.string.fluid_label_filters_active_count),
  activeSpoken = getString(R.string.fluid_label_filters_active_spoken),
  anyValue = getString(R.string.fluid_label_filters_any_value),
  removeRecent = getString(R.string.fluid_label_filters_remove_recent),
  noResults = getString(R.string.fluid_label_filters_no_results),
  period = getString(R.string.fluid_label_filters_period),
  otherPeriod = getString(R.string.fluid_label_filters_other_period),
)

private fun Resources.readFluidCalendarLabels(): FluidCalendarLabels = FluidCalendarLabels(
  previousMonth = getString(R.string.fluid_label_calendar_previous_month),
  nextMonth = getString(R.string.fluid_label_calendar_next_month),
  previousWeek = getString(R.string.fluid_label_calendar_previous_week),
  nextWeek = getString(R.string.fluid_label_calendar_next_week),
  today = getString(R.string.fluid_label_calendar_today),
  rangeStart = getString(R.string.fluid_label_calendar_range_start),
  rangeEnd = getString(R.string.fluid_label_calendar_range_end),
  inRange = getString(R.string.fluid_label_calendar_in_range),
  oneMark = getString(R.string.fluid_label_calendar_one_mark),
  manyMarks = getString(R.string.fluid_label_calendar_many_marks),
  noDate = getString(R.string.fluid_label_calendar_no_date),
  fromDate = getString(R.string.fluid_label_calendar_from_date),
  days = getString(R.string.fluid_label_calendar_days),
  showMonthYear = getString(R.string.fluid_label_calendar_show_month_year),
  hideMonthYear = getString(R.string.fluid_label_calendar_hide_month_year),
  monthWheel = getString(R.string.fluid_label_calendar_month_wheel),
  yearWheel = getString(R.string.fluid_label_calendar_year_wheel),
  rangeSingleDay = getString(R.string.fluid_label_calendar_range_single_day),
)

// Mantiene le stesse cifre delle funzioni Kotlin che interpolavano un intero.
private fun String.formatLabel(vararg args: Any): String = String.format(Locale.ROOT, this, *args)

private fun Resources.pluralLabel(
  @PluralsRes id: Int,
  legacy: (FluidLanguage, Int) -> String,
): (Int) -> String = { count ->
  val text = getQuantityText(id, count.coerceAtLeast(0))
  // Android usa le regole della lingua in uso anche se ha ripiegato su un plurale inglese o italiano.
  // Solo le nostre risorse hanno l'annotazione, quindi un plurale dell'app segue le sue regole.
  val bundled = (text as? Spanned)?.getSpans(0, text.length, Annotation::class.java)
    ?.firstOrNull { it.key == "fluid_legacy_quantity" }?.value
  val category = if (count == 1) "one" else "other"
  if (bundled != null && bundled.substringAfter('-') != category) {
    val language = if (bundled.startsWith("it-")) FluidLanguage.Italian else FluidLanguage.English
    legacy(language, count)
  } else {
    text.toString().formatLabel(count)
  }
}

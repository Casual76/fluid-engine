package dev.antigravity.fluidengine.sample.r39m

import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyChannelInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCheck
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyDigestInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyFix
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyHealth
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyLiveState
import dev.antigravity.fluidengine.foundation.notify.FluidNotifySettings
import dev.antigravity.fluidengine.foundation.notify.FluidReminderDelivery
import dev.antigravity.fluidengine.foundation.notify.FluidReminderInfo
import kotlinx.coroutines.flow.MutableStateFlow

/** R39 · M-163 · Il centro finto delle pagine delle notifiche: canali scelti dalla prova, due controlli di salute. */
internal class R39MCenter(
  channels: List<FluidNotifyChannelInfo>,
  digest: Boolean = false,
  live: FluidNotifyLiveState = FluidNotifyLiveState.NotSupported,
) : FluidNotifyCenter {
  override val settings = MutableStateFlow(
    FluidNotifySettings(
      notificationsAllowed = true,
      channels = channels,
      digest = FluidNotifyDigestInfo(enabled = digest, times = listOf(8 * 60, 18 * 60)),
      live = live,
    ),
  )
  override val reminders = MutableStateFlow(emptyList<FluidReminderInfo>())
  override val deliveries = MutableStateFlow(emptyList<FluidReminderDelivery>())
  override val health = MutableStateFlow(
    FluidNotifyHealth(
      checks = listOf(
        FluidNotifyCheck("permission", "Notifiche accese", "Le notifiche arrivano.", ok = true),
        FluidNotifyCheck("exact", "Promemoria al minuto", "Servono gli allarmi esatti.", ok = false, fix = FluidNotifyFix.ExactAlarms, fixLabel = "Apri"),
      ),
    ),
  )

  override fun refresh() = Unit
  override fun setChannelInDigest(channelId: String, inDigest: Boolean) = Unit
  override fun setDigest(enabled: Boolean, times: List<Int>) = Unit
  override fun cancelReminder(id: String) = Unit
  override fun open(fix: FluidNotifyFix): Boolean = true
}

internal fun r39mChannel(id: String, name: String, group: String? = null, inDigest: Boolean = true) =
  FluidNotifyChannelInfo(id, name, "Quando arriva: $name", inDigest = inDigest, group = group)

/** Due account con canali omonimi, ognuno nel suo gruppo. */
internal val R39M_TWO_ACCOUNTS: List<FluidNotifyChannelInfo> = listOf(
  r39mChannel("a:msg", "Messaggi", "Mario"), r39mChannel("a:agenda", "Agenda", "Mario"),
  r39mChannel("b:msg", "Messaggi", "Giulia"), r39mChannel("b:agenda", "Agenda", "Giulia"),
)

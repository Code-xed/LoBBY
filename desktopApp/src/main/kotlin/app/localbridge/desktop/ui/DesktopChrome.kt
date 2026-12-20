package app.localbridge.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.DesktopSection
import app.localbridge.desktop.core.DesktopPlatform
import app.localbridge.shared.StatusPill
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyOutlinedButton
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Gear
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.bold.X

@Composable
internal fun DesktopSidebar(controller: DesktopController) {
    val spec = androidx.compose.material3.MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.width(238.dp).fillMaxHeight(),
        shape = RoundedCornerShape(28.dp),
        color = spec.surface.copy(alpha = 0.68f),
        border = BorderStroke(1.dp, spec.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Text(
                text = "LoBBY",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.2).sp,
                color = spec.onSurface
            )
            Text(
                text = "Local file bridge",
                fontSize = 12.sp,
                color = spec.onSurfaceVariant,
                letterSpacing = 0.4.sp
            )
            Spacer(Modifier.height(18.dp))
            StatusPill(
                active = controller.receiverRunning,
                activeText = "VISIBLE :${controller.serverPort}",
                idleText = if (controller.settings.autoOffMinutes > 0) "AUTO-OFF ${controller.settings.autoOffMinutes}M" else "RECEIVER OFFLINE"
            )
            Spacer(Modifier.height(22.dp))
            NavItem(
                label = "Devices",
                icon = PhosphorIcons.Bold.Devices,
                selected = controller.section == DesktopSection.DEVICES,
                badge = controller.incomingOffers.count { it.status == "pending" } +
                    controller.pairingRequests.size,
                onClick = { controller.navigate(DesktopSection.DEVICES) }
            )
            NavItem(
                label = "Transfers",
                icon = PhosphorIcons.Bold.Tray,
                selected = controller.section == DesktopSection.TRANSFERS,
                badge = if (controller.hasUnseenTransfers) 1 else 0,
                onClick = { controller.navigate(DesktopSection.TRANSFERS) }
            )
            NavItem(
                label = "Settings",
                icon = PhosphorIcons.Bold.Gear,
                selected = controller.section == DesktopSection.SETTINGS,
                badge = 0,
                onClick = { controller.navigate(DesktopSection.SETTINGS) }
            )
            Spacer(Modifier.weight(1f))
            SmallIdentityCard(controller)
            Spacer(Modifier.height(12.dp))
            LobbyOutlinedButton(
                onClick = controller::openDownloadFolder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(PhosphorIcons.Bold.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                Text("Downloads", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${DesktopPlatform.displayName} · protocol v1",
                fontSize = 10.sp,
                color = spec.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SmallIdentityCard(controller: DesktopController) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow.copy(alpha = 0.8f)
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            DeviceAvatarV2(
                name = controller.settings.deviceName,
                trusted = false,
                size = 38.dp,
                avatarId = controller.settings.avatarId,
                avatarColorId = controller.settings.avatarColorId
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = controller.settings.deviceName.removePrefix("LoBBY-"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = controller.identity().deviceId.take(12) + "…",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badge: Int,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.secondaryContainer else Color.Transparent
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (badge > 0) {
                Surface(shape = CircleShape, color = colors.primary) {
                    Text(
                        text = badge.coerceAtMost(9).toString(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ScreenHeader(
    title: String,
    subtitle: String,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp
            )
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing
        )
    }
}

@Composable
internal fun SectionHeader(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

@Composable
internal fun ErrorCard(message: String) {
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
    }
}

@Composable
internal fun NoticeBar(controller: DesktopController, modifier: Modifier = Modifier) {
    val notice = controller.notice ?: return
    Surface(
        modifier = modifier.padding(24.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 8.dp
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = notice, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(10.dp))
            IconButton(onClick = controller::dismissNotice, modifier = Modifier.size(22.dp)) {
                Icon(PhosphorIcons.Bold.X, contentDescription = "Dismiss", modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
internal fun EmptyState(icon: ImageVector, title: String, text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = text,
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp,
                modifier = Modifier.width(460.dp)
            )
        }
    }
}
